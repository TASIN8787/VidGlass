package com.vidglass.app.data.vault

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.vidglass.app.core.util.DispatcherProvider
import com.vidglass.app.data.local.db.VaultDao
import com.vidglass.app.data.local.db.VaultEntity
import com.vidglass.app.data.local.prefs.FoundationPreferences
import com.vidglass.app.data.local.prefs.SettingsDataStore
import com.vidglass.app.domain.model.VaultLockPolicy
import com.vidglass.app.domain.model.VaultUiState
import com.vidglass.app.domain.model.VaultVideoItem
import com.vidglass.app.domain.model.VideoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Manages VidGlass's optional, user-enabled Private Vault.
 *
 * Security guarantees:
 * - Zero plaintext video temp files or cached thumbnails are ever written to disk.
 * - Imported files are copied and encrypted via Android Keystore AES-256-GCM envelope encryption
 *   into `filesDir/vault/<uuid>.vgv`; original shared-storage files are never modified or deleted.
 * - Vault titles are stored encrypted in Room and decrypted into memory ONLY while unlocked.
 * - Vault automatically locks when the app is backgrounded per the user's [VaultLockPolicy].
 * - Never logs vault filenames, PINs, or file contents.
 */
class PrivateVaultRepository(
    context: Context,
    private val vaultDao: VaultDao,
    private val settingsDataStore: SettingsDataStore,
    private val cryptoEngine: VaultCryptoEngine,
    private val keyProvider: VaultKeyProvider,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) {
    private val appContext = context.applicationContext
    private val vaultDir: File by lazy { File(appContext.filesDir, VAULT_DIR_NAME) }
    private val lockCoordinator = PrivateVaultLockCoordinator()
    private val importMutex = Mutex()

    private val isUnlockedFlow = MutableStateFlow(false)
    private val isImportingFlow = MutableStateFlow(false)
    private val statusMessageFlow = MutableStateFlow<String?>(null)
    private val errorMessageFlow = MutableStateFlow<String?>(null)
    private val failedAttemptsFlow = MutableStateFlow(0)
    private val lockoutSecFlow = MutableStateFlow(0)
    private val decryptedItemsFlow = MutableStateFlow<List<VaultVideoItem>>(emptyList())
    private val biometricAvailableFlow = MutableStateFlow(false)

    private val latestPrefs = MutableStateFlow(FoundationPreferences())

    private val processObserver = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) {
            val policy = latestPrefs.value.vaultLockPolicy
            if (lockCoordinator.onAppBackgrounded(isUnlockedFlow.value, policy)) {
                lockVaultNow(status = "Vault locked automatically in background.")
            }
        }

        override fun onStart(owner: LifecycleOwner) {
            val policy = latestPrefs.value.vaultLockPolicy
            if (lockCoordinator.shouldLockOnForeground(isUnlockedFlow.value, policy)) {
                lockVaultNow(status = "Vault locked after background timeout.")
            }
        }
    }

    init {
        // Query BiometricManager off the main thread to avoid cold-launch Binder IPC stalls
        applicationScope.launch(dispatchers.io) {
            biometricAvailableFlow.value =
                VaultBiometricHelper.isDeviceBiometricOrCredentialAvailable(appContext)
        }

        applicationScope.launch {
            settingsDataStore.preferencesFlow.collect { prefs ->
                latestPrefs.value = prefs
                if (!prefs.vaultConfigured && isUnlockedFlow.value) {
                    lockVaultNow()
                }
            }
        }

        // Observe Room vault_items and decrypt titles into memory ONLY while unlocked
        applicationScope.launch(dispatchers.io) {
            combine(isUnlockedFlow, vaultDao.observeAllItems()) { unlocked, entities ->
                if (!unlocked) {
                    emptyList()
                } else {
                    entities.mapNotNull { entity -> decryptMetadataRow(entity) }
                }
            }.collect { items ->
                decryptedItemsFlow.value = items
            }
        }

        // Register ProcessLifecycleOwner on Main thread so backgrounding auto-locks reliably
        applicationScope.launch(dispatchers.main) {
            runCatching {
                ProcessLifecycleOwner.get().lifecycle.addObserver(processObserver)
            }
        }
    }

    private data class VaultTransientState(
        val unlocked: Boolean,
        val importing: Boolean,
        val status: String?,
        val error: String?,
        val failedAttempts: Int,
        val lockoutSec: Int,
        val items: List<VaultVideoItem>,
    )

    private val transientFlow = combine(
        combine(isUnlockedFlow, isImportingFlow, statusMessageFlow, errorMessageFlow) { u, i, s, e ->
            arrayOf<Any?>(u, i, s, e)
        },
        combine(failedAttemptsFlow, lockoutSecFlow, decryptedItemsFlow) { f, l, items ->
            Triple(f, l, items)
        },
    ) { first, second ->
        VaultTransientState(
            unlocked = first[0] as Boolean,
            importing = first[1] as Boolean,
            status = first[2] as String?,
            error = first[3] as String?,
            failedAttempts = second.first,
            lockoutSec = second.second,
            items = second.third,
        )
    }

    val vaultState: StateFlow<VaultUiState> = combine(
        settingsDataStore.preferencesFlow,
        vaultDao.observeCount(),
        vaultDao.observeTotalEncryptedBytes(),
        transientFlow,
        biometricAvailableFlow,
    ) { prefs, count, totalBytes, transient, bioAvailable ->
        VaultUiState(
            isConfigured = prefs.vaultConfigured,
            isUnlocked = prefs.vaultConfigured && transient.unlocked,
            biometricAvailable = bioAvailable,
            biometricEnabled = prefs.vaultBiometricEnabled,
            lockPolicy = prefs.vaultLockPolicy,
            itemCount = count,
            totalEncryptedBytes = totalBytes,
            isImporting = transient.importing,
            statusMessage = transient.status,
            errorMessage = transient.error,
            failedAttemptCount = transient.failedAttempts,
            lockoutRemainingSec = transient.lockoutSec,
            unlockedItems = if (prefs.vaultConfigured && transient.unlocked) transient.items else emptyList(),
        )
    }.stateIn(
        scope = applicationScope,
        started = SharingStarted.Eagerly,
        initialValue = VaultUiState(),
    )

    fun clearFeedback() {
        statusMessageFlow.value = null
        errorMessageFlow.value = null
    }

    suspend fun setupVault(
        pin: String,
        confirmPin: String,
        enableBiometric: Boolean,
        lockPolicy: VaultLockPolicy,
        acknowledgedDataLossWarning: Boolean,
    ): Boolean = withContext(dispatchers.io) {
        errorMessageFlow.value = null
        statusMessageFlow.value = null

        if (!acknowledgedDataLossWarning) {
            errorMessageFlow.value = "Please confirm that uninstalling VidGlass or clearing app data removes vault files."
            return@withContext false
        }
        if (!VaultPinHasher.isValidPinFormat(pin)) {
            errorMessageFlow.value = "Vault PIN must be 4 to 8 digits."
            return@withContext false
        }
        if (pin != confirmPin) {
            errorMessageFlow.value = "PIN entries do not match."
            return@withContext false
        }

        return@withContext runCatching {
            // Initialize Keystore AES-256-GCM master KEK and private vault directory upfront
            keyProvider.getOrCreateMasterKey()
            ensureVaultDirectory()
            val digest = VaultPinHasher.createDigest(pin)
            val biometricAllowed = enableBiometric &&
                VaultBiometricHelper.isDeviceBiometricOrCredentialAvailable(appContext)
            settingsDataStore.saveVaultConfiguration(
                pinHashBase64 = digest.hashBase64,
                pinSaltBase64 = digest.saltBase64,
                biometricEnabled = biometricAllowed,
                lockPolicy = lockPolicy,
            )
            lockCoordinator.recordUnlockSuccess()
            failedAttemptsFlow.value = 0
            lockoutSecFlow.value = 0
            isUnlockedFlow.value = true
            statusMessageFlow.value = "Private Vault enabled with Android Keystore AES-256-GCM encryption."
            true
        }.getOrElse {
            errorMessageFlow.value = "Unable to initialize hardware-backed keystore encryption on this device."
            false
        }
    }

    suspend fun unlockWithPin(pin: String): Boolean = withContext(dispatchers.io) {
        errorMessageFlow.value = null
        statusMessageFlow.value = null

        if (lockCoordinator.isLockedOut()) {
            val remaining = lockCoordinator.lockoutRemainingSeconds()
            lockoutSecFlow.value = remaining
            errorMessageFlow.value = "Too many failed attempts. Try again in ${remaining}s."
            return@withContext false
        }

        val prefs = settingsDataStore.preferencesFlow.first()
        if (!prefs.vaultConfigured) {
            errorMessageFlow.value = "Private Vault is not configured."
            return@withContext false
        }

        val verified = VaultPinHasher.verify(
            pin = pin,
            expectedHashBase64 = prefs.vaultPinHashBase64,
            saltBase64 = prefs.vaultPinSaltBase64,
        )
        if (verified) {
            lockCoordinator.recordUnlockSuccess()
            failedAttemptsFlow.value = 0
            lockoutSecFlow.value = 0
            isUnlockedFlow.value = true
            statusMessageFlow.value = "Vault unlocked."
            true
        } else {
            val attempts = lockCoordinator.recordFailedPinAttempt()
            val remainingLockout = lockCoordinator.lockoutRemainingSeconds()
            failedAttemptsFlow.value = attempts
            lockoutSecFlow.value = remainingLockout
            errorMessageFlow.value = if (remainingLockout > 0) {
                "Incorrect PIN ($attempts failed attempts). Locked for ${remainingLockout}s."
            } else {
                val left = (PrivateVaultLockCoordinator.MAX_ATTEMPTS_BEFORE_LOCKOUT - attempts).coerceAtLeast(0)
                "Incorrect Vault PIN. $left ${if (left == 1) "attempt" else "attempts"} remaining before temporary cooldown."
            }
            false
        }
    }

    fun onBiometricUnlockSucceeded() {
        if (!latestPrefs.value.vaultConfigured) return
        lockCoordinator.recordUnlockSuccess()
        failedAttemptsFlow.value = 0
        lockoutSecFlow.value = 0
        errorMessageFlow.value = null
        statusMessageFlow.value = "Vault unlocked."
        isUnlockedFlow.value = true
    }

    fun onBiometricUnlockError(message: String) {
        errorMessageFlow.value = message
    }

    fun lockVaultNow(status: String? = "Private Vault locked.") {
        isUnlockedFlow.value = false
        decryptedItemsFlow.value = emptyList()
        lockCoordinator.clearBackgroundMarker()
        errorMessageFlow.value = null
        statusMessageFlow.value = status
    }

    suspend fun updateLockPolicy(policy: VaultLockPolicy) {
        settingsDataStore.setVaultLockPolicy(policy)
        statusMessageFlow.value = "Auto-lock policy: ${policy.label}"
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        val available = VaultBiometricHelper.isDeviceBiometricOrCredentialAvailable(appContext)
        settingsDataStore.setVaultBiometricEnabled(enabled && available)
    }

    /**
     * Imports a copy of [video] into the encrypted Private Vault.
     * The original video in shared storage is NEVER moved, modified, or deleted.
     */
    suspend fun importVideoCopy(video: VideoItem): Boolean =
        importUriCopy(
            uri = Uri.parse(video.contentUri),
            fallbackTitle = video.title,
            fallbackDurationMs = video.durationMs,
            fallbackWidth = video.width,
            fallbackHeight = video.height,
            fallbackMime = video.mimeType,
        )

    /**
     * Imports an encrypted copy from any user-selected `content://` video URI into app-private
     * `filesDir/vault/<uuid>.vgv` without altering the source file.
     */
    suspend fun importUriCopy(
        uri: Uri,
        fallbackTitle: String? = null,
        fallbackDurationMs: Long = 0L,
        fallbackWidth: Int = 0,
        fallbackHeight: Int = 0,
        fallbackMime: String? = null,
    ): Boolean = withContext(dispatchers.io) {
        if (!latestPrefs.value.vaultConfigured || !isUnlockedFlow.value) {
            errorMessageFlow.value = "Unlock Private Vault before importing videos."
            return@withContext false
        }

        importMutex.withLock {
            isImportingFlow.value = true
            errorMessageFlow.value = null
            statusMessageFlow.value = null
            var destFile: File? = null
            try {
                ensureVaultDirectory()
                val itemId = UUID.randomUUID().toString()
                val encryptedFileName = "$itemId.vgv"
                val targetFile = File(vaultDir, encryptedFileName)
                destFile = targetFile

                val meta = extractSourceMetadata(
                    uri = uri,
                    fallbackTitle = fallbackTitle,
                    fallbackDurationMs = fallbackDurationMs,
                    fallbackWidth = fallbackWidth,
                    fallbackHeight = fallbackHeight,
                    fallbackMime = fallbackMime,
                )

                val inputStream = appContext.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("The selected video is no longer accessible.")

                val encryptedResult = inputStream.use { stream ->
                    cryptoEngine.encryptStreamToFile(stream, targetFile)
                }

                val encryptedTitleBlob = cryptoEngine.encryptUtf8(meta.title)
                val entity = VaultEntity(
                    id = itemId,
                    encryptedTitleBlob = encryptedTitleBlob,
                    encryptedFileName = encryptedFileName,
                    durationMs = meta.durationMs,
                    plaintextSizeBytes = encryptedResult.plaintextBytes,
                    encryptedSizeBytes = encryptedResult.encryptedBytes,
                    width = meta.width,
                    height = meta.height,
                    mimeType = meta.mimeType,
                    importedAtEpochMs = System.currentTimeMillis(),
                )
                vaultDao.insert(entity)
                statusMessageFlow.value = "Encrypted copy imported. Your original video remains untouched."
                true
            } catch (_: SecurityException) {
                runCatching { destFile?.delete() }
                errorMessageFlow.value = "Permission denied while reading the selected video."
                false
            } catch (e: Exception) {
                runCatching { destFile?.delete() }
                errorMessageFlow.value = e.message ?: "Unable to encrypt and import this video."
                false
            } finally {
                isImportingFlow.value = false
            }
        }
    }

    suspend fun removeVaultItem(itemId: String) = withContext(dispatchers.io) {
        if (!isUnlockedFlow.value) return@withContext
        val existing = vaultDao.getById(itemId) ?: return@withContext
        runCatching { File(vaultDir, existing.encryptedFileName).delete() }
        vaultDao.deleteById(itemId)
        statusMessageFlow.value = "Encrypted copy removed from Private Vault."
    }

    suspend fun disableAndWipeVault() = withContext(dispatchers.io) {
        val all = vaultDao.getAllItemsSnapshot()
        all.forEach { entity ->
            runCatching { File(vaultDir, entity.encryptedFileName).delete() }
        }
        runCatching {
            if (vaultDir.exists()) {
                vaultDir.listFiles()?.forEach { it.deleteRecursively() }
            }
        }
        vaultDao.deleteAll()
        keyProvider.deleteMasterKey()
        settingsDataStore.clearVaultConfiguration()
        lockCoordinator.recordUnlockSuccess()
        isUnlockedFlow.value = false
        decryptedItemsFlow.value = emptyList()
        failedAttemptsFlow.value = 0
        lockoutSecFlow.value = 0
        errorMessageFlow.value = null
        statusMessageFlow.value = "Private Vault disabled and all encrypted copies wiped."
    }

    private fun decryptMetadataRow(entity: VaultEntity): VaultVideoItem? {
        val file = File(vaultDir, entity.encryptedFileName)
        if (!file.exists()) return null
        val decryptedTitle = runCatching { cryptoEngine.decryptUtf8(entity.encryptedTitleBlob) }
            .getOrDefault("Encrypted Video")
        return VaultVideoItem(
            id = entity.id,
            displayTitle = decryptedTitle,
            durationMs = entity.durationMs,
            plaintextSizeBytes = entity.plaintextSizeBytes,
            encryptedSizeBytes = entity.encryptedSizeBytes,
            width = entity.width,
            height = entity.height,
            mimeType = entity.mimeType,
            importedAtEpochMs = entity.importedAtEpochMs,
            encryptedFilePath = file.absolutePath,
        )
    }

    private fun ensureVaultDirectory() {
        if (!vaultDir.exists()) {
            vaultDir.mkdirs()
        }
        val noMedia = File(vaultDir, ".nomedia")
        if (!noMedia.exists()) {
            runCatching { noMedia.createNewFile() }
        }
    }

    private data class SourceVideoMeta(
        val title: String,
        val durationMs: Long,
        val width: Int,
        val height: Int,
        val mimeType: String,
    )

    private fun extractSourceMetadata(
        uri: Uri,
        fallbackTitle: String?,
        fallbackDurationMs: Long,
        fallbackWidth: Int,
        fallbackHeight: Int,
        fallbackMime: String?,
    ): SourceVideoMeta {
        var title = fallbackTitle?.takeIf { it.isNotBlank() } ?: "Private Video"
        runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (col >= 0 && !cursor.isNull(col)) {
                        val queried = cursor.getString(col)
                        if (!queried.isNullOrBlank()) title = queried
                    }
                }
            }
        }

        var durationMs = fallbackDurationMs
        var width = fallbackWidth
        var height = fallbackHeight
        if (durationMs <= 0L || width <= 0 || height <= 0) {
            val retriever = MediaMetadataRetriever()
            runCatching {
                retriever.setDataSource(appContext, uri)
                if (durationMs <= 0L) {
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0L
                }
                if (width <= 0) {
                    width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                        ?.toIntOrNull() ?: 0
                }
                if (height <= 0) {
                    height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                        ?.toIntOrNull() ?: 0
                }
            }
            runCatching { retriever.release() }
        }

        val mime = fallbackMime?.takeIf { it.isNotBlank() }
            ?: appContext.contentResolver.getType(uri)
            ?: "video/mp4"

        return SourceVideoMeta(
            title = title,
            durationMs = durationMs.coerceAtLeast(0L),
            width = width.coerceAtLeast(0),
            height = height.coerceAtLeast(0),
            mimeType = mime,
        )
    }

    companion object {
        const val VAULT_DIR_NAME = "vault"
    }
}
