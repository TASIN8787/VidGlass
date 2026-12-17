package com.vidglass.app.feature.vault

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vidglass.app.BuildConfig
import com.vidglass.app.core.designsystem.VidGlassTheme
import com.vidglass.app.core.designsystem.rememberVidGlassHaptics
import com.vidglass.app.core.designsystem.components.AmbientGlowPlacement
import com.vidglass.app.core.designsystem.components.GlassBackground
import com.vidglass.app.core.designsystem.components.GlassBadge
import com.vidglass.app.core.designsystem.components.GlassCard
import com.vidglass.app.core.designsystem.components.GlassConfirmDialog
import com.vidglass.app.core.designsystem.components.GlassEmptyState
import com.vidglass.app.core.designsystem.components.GlassSettingRow
import com.vidglass.app.core.designsystem.components.GlassSwitch
import com.vidglass.app.core.designsystem.components.VidGlassAmberButton
import com.vidglass.app.core.designsystem.components.VidGlassIconButton
import com.vidglass.app.core.designsystem.components.VidGlassSecondaryButton
import com.vidglass.app.core.util.Formatters
import com.vidglass.app.domain.model.VaultLockPolicy
import com.vidglass.app.domain.model.VaultUiState
import com.vidglass.app.domain.model.VaultVideoItem

private tailrec fun Context.findVaultActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findVaultActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateVaultScreen(
    vaultState: VaultUiState,
    onBack: () -> Unit,
    onSetupVault: (
        pin: String,
        confirmPin: String,
        enableBiometric: Boolean,
        lockPolicy: VaultLockPolicy,
        acknowledgedWarning: Boolean,
    ) -> Unit,
    onUnlockWithPin: (String) -> Unit,
    onTriggerBiometricUnlock: () -> Unit,
    onLockNow: () -> Unit,
    onImportVideosPicker: () -> Unit,
    onPlayVaultItem: (VaultVideoItem) -> Unit,
    onRemoveItem: (String) -> Unit,
    onUpdateLockPolicy: (VaultLockPolicy) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onDisableAndWipeVault: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val spacing = VidGlassTheme.spacing
    val context = LocalContext.current
    val haptics = rememberVidGlassHaptics()

    LaunchedEffect(vaultState.errorMessage) {
        if (!vaultState.errorMessage.isNullOrBlank()) {
            haptics.reject()
        }
    }
    LaunchedEffect(vaultState.isUnlocked) {
        if (vaultState.isUnlocked) {
            haptics.confirm()
        }
    }

    // Prevent screenshots / recents previews on release builds while Private Vault is unlocked
    DisposableEffect(vaultState.isUnlocked) {
        val window = context.findVaultActivity()?.window
        if (vaultState.isUnlocked && !BuildConfig.DEBUG) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (!BuildConfig.DEBUG) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    var showPolicySheet by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }
    var itemToDelete by remember { mutableStateOf<VaultVideoItem?>(null) }

    GlassBackground(
        glowPlacement = AmbientGlowPlacement.TopCenter,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.md, vertical = spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VidGlassIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    size = 44.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Private Vault",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = when {
                            !vaultState.isConfigured -> "Optional AES-256-GCM encrypted vault"
                            vaultState.isUnlocked -> "Unlocked \u2022 ${vaultState.lockPolicy.label}"
                            else -> "Locked \u2022 Authentication required"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (vaultState.isUnlocked) colors.accentAmberBright else colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (vaultState.isConfigured && vaultState.isUnlocked) {
                    VidGlassIconButton(
                        icon = Icons.Rounded.Timer,
                        contentDescription = "Auto-lock policy",
                        onClick = { showPolicySheet = true },
                        size = 44.dp,
                    )
                    VidGlassIconButton(
                        icon = Icons.Rounded.Lock,
                        contentDescription = "Lock Private Vault",
                        onClick = onLockNow,
                        highlighted = true,
                        size = 44.dp,
                    )
                }
            }

            // Main content by state: Setup vs Locked vs Unlocked
            when {
                !vaultState.isConfigured -> {
                    VaultSetupContent(
                        vaultState = vaultState,
                        onSetupVault = onSetupVault,
                        modifier = Modifier.weight(1f),
                    )
                }

                !vaultState.isUnlocked -> {
                    VaultLockedContent(
                        vaultState = vaultState,
                        onUnlockWithPin = onUnlockWithPin,
                        onTriggerBiometricUnlock = onTriggerBiometricUnlock,
                        modifier = Modifier.weight(1f),
                    )
                }

                else -> {
                    VaultUnlockedContent(
                        vaultState = vaultState,
                        onImportVideosPicker = onImportVideosPicker,
                        onPlayItem = onPlayVaultItem,
                        onRequestRemoveItem = { itemToDelete = it },
                        onOpenPolicySheet = { showPolicySheet = true },
                        onToggleBiometric = onToggleBiometric,
                        onRequestWipeVault = { showWipeConfirm = true },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    if (showPolicySheet) {
        ModalBottomSheet(
            onDismissRequest = { showPolicySheet = false },
            containerColor = Color(0xFF15161B),
            contentColor = colors.textPrimary,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Background Auto-Lock Policy",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                VaultLockPolicy.entries.forEach { policy ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.RadioButton) {
                                onUpdateLockPolicy(policy)
                                showPolicySheet = false
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = policy == vaultState.lockPolicy,
                            onClick = null,
                            colors = RadioButtonDefaults.colors(
                                selectedColor = colors.accentAmberBright,
                                unselectedColor = colors.textSecondary,
                            ),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = policy.label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.textPrimary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    itemToDelete?.let { target ->
        GlassConfirmDialog(
            title = "Remove Encrypted Copy?",
            body = "Remove \"${target.displayTitle}\" from Private Vault? Your original video in shared storage (if still present) is never modified.",
            confirmLabel = "Remove Copy",
            onConfirm = {
                onRemoveItem(target.id)
                itemToDelete = null
            },
            onDismiss = { itemToDelete = null },
            isDestructive = true,
        )
    }

    if (showWipeConfirm) {
        GlassConfirmDialog(
            title = "Disable & Wipe Private Vault?",
            body = "This permanently deletes all ${vaultState.itemCount} encrypted vault copies, removes the Android Keystore vault key, and turns off Private Vault. Original videos in shared storage are not touched.",
            confirmLabel = "Disable & Wipe",
            onConfirm = {
                showWipeConfirm = false
                onDisableAndWipeVault()
            },
            onDismiss = { showWipeConfirm = false },
            isDestructive = true,
        )
    }
}

@Composable
private fun VaultSetupContent(
    vaultState: VaultUiState,
    onSetupVault: (String, String, Boolean, VaultLockPolicy, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val spacing = VidGlassTheme.spacing

    var pin by rememberSaveable { mutableStateOf("") }
    var confirmPin by rememberSaveable { mutableStateOf("") }
    var enableBiometric by rememberSaveable { mutableStateOf(vaultState.biometricAvailable) }
    var selectedPolicy by rememberSaveable { mutableStateOf(VaultLockPolicy.Immediate) }
    var acknowledgedWarning by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        item(key = "setup_hero") {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                warmHighlight = true,
                strongSurface = true,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.accentAmber.copy(alpha = 0.18f))
                            .border(1.dp, colors.borderWarm, RoundedCornerShape(14.dp)),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EnhancedEncryption,
                            contentDescription = null,
                            tint = colors.accentAmberBright,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Set Up Private Vault",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = "Encrypt private copies inside app storage with Android Keystore AES-256-GCM.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "\u2022 Importing always creates an encrypted copy; original files are never moved or deleted.\n" +
                        "\u2022 Vault filenames and media never appear in your public library or thumbnail cache.\n" +
                        "\u2022 Auto-locks automatically when VidGlass leaves the foreground.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }

        item(key = "setup_pin_card") {
            GlassCard(modifier = Modifier.fillMaxWidth(), strongSurface = true) {
                Text(
                    text = "Create Vault PIN (4\u20138 digits)",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Used as your vault credential and secure fallback whenever biometrics are unavailable.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { input ->
                        if (input.length <= 8 && input.all { it.isDigit() }) pin = input
                    },
                    label = { Text("Vault PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = vaultPinFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { input ->
                        if (input.length <= 8 && input.all { it.isDigit() }) confirmPin = input
                    },
                    label = { Text("Confirm Vault PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = vaultPinFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(10.dp))
                GlassSettingRow(
                    title = "Biometric / Device Lock Unlock",
                    subtitle = if (vaultState.biometricAvailable) {
                        "Use fingerprint, face, or Android screen lock to unlock"
                    } else {
                        "Unavailable on this device (no screen lock or biometric enrolled)"
                    },
                    enabled = vaultState.biometricAvailable,
                ) {
                    GlassSwitch(
                        checked = enableBiometric && vaultState.biometricAvailable,
                        onCheckedChange = { enableBiometric = it },
                        enabled = vaultState.biometricAvailable,
                    )
                }
            }
        }

        item(key = "setup_policy") {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Auto-Lock Policy",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                VaultLockPolicy.entries.forEach { policy ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.RadioButton) { selectedPolicy = policy }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedPolicy == policy,
                            onClick = null,
                            colors = RadioButtonDefaults.colors(
                                selectedColor = colors.accentAmberBright,
                                unselectedColor = colors.textSecondary,
                            ),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = policy.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary,
                        )
                    }
                }
            }
        }

        item(key = "setup_warning") {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                warmHighlight = true,
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = colors.boostCaution,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Important Storage Disclosure",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.boostCaution,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Encrypted vault files are excluded from cloud backups and stored only in VidGlass app-private storage. Uninstalling VidGlass or clearing app data permanently deletes vault copies.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Checkbox) { acknowledgedWarning = !acknowledgedWarning }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = acknowledgedWarning,
                        onCheckedChange = { acknowledgedWarning = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = colors.accentAmberBright,
                            uncheckedColor = colors.textSecondary,
                            checkmarkColor = Color.Black,
                        ),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "I understand uninstalling or clearing app data permanently deletes vault copies.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textPrimary,
                    )
                }
            }
        }

        vaultState.errorMessage?.let { error ->
            item(key = "setup_error") {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.boostDanger,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }

        item(key = "setup_cta") {
            VidGlassAmberButton(
                text = "Enable Private Vault",
                leadingIcon = Icons.Rounded.Shield,
                enabled = pin.length >= 4 && confirmPin.length >= 4 && acknowledgedWarning,
                onClick = {
                    onSetupVault(
                        pin,
                        confirmPin,
                        enableBiometric,
                        selectedPolicy,
                        acknowledgedWarning,
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun VaultLockedContent(
    vaultState: VaultUiState,
    onUnlockWithPin: (String) -> Unit,
    onTriggerBiometricUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val spacing = VidGlassTheme.spacing
    var pinInput by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        item(key = "locked_card") {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                warmHighlight = true,
                strongSurface = true,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(colors.accentAmber.copy(alpha = 0.16f))
                            .border(1.dp, colors.borderWarm, CircleShape),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = colors.accentAmberBright,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    Text(
                        text = "Private Vault is Locked",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "${vaultState.itemCount} encrypted ${if (vaultState.itemCount == 1) "video" else "videos"} \u2022 ${Formatters.formatBytes(vaultState.totalEncryptedBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )

                    if (vaultState.biometricEnabled && vaultState.biometricAvailable) {
                        Spacer(modifier = Modifier.height(4.dp))
                        VidGlassAmberButton(
                            text = "Unlock with Biometrics",
                            leadingIcon = Icons.Rounded.Fingerprint,
                            onClick = onTriggerBiometricUnlock,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { input ->
                            if (input.length <= 8 && input.all { it.isDigit() }) pinInput = input
                        },
                        label = { Text("Enter Vault PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        colors = vaultPinFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    vaultState.errorMessage?.let { error ->
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.boostDanger,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    vaultState.statusMessage?.let { status ->
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.accentAmberBright,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    VidGlassAmberButton(
                        text = "Unlock Vault",
                        leadingIcon = Icons.Rounded.LockOpen,
                        enabled = pinInput.length >= 4,
                        onClick = {
                            onUnlockWithPin(pinInput)
                            pinInput = ""
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultUnlockedContent(
    vaultState: VaultUiState,
    onImportVideosPicker: () -> Unit,
    onPlayItem: (VaultVideoItem) -> Unit,
    onRequestRemoveItem: (VaultVideoItem) -> Unit,
    onOpenPolicySheet: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onRequestWipeVault: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VidGlassTheme.colors
    val spacing = VidGlassTheme.spacing

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        item(key = "vault_summary") {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                warmHighlight = true,
                strongSurface = true,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AES-256-GCM Protected",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.accentAmberBright,
                        )
                        Text(
                            text = "${vaultState.itemCount} Encrypted ${if (vaultState.itemCount == 1) "Copy" else "Copies"}",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary,
                        )
                        Text(
                            text = "Vault footprint: ${Formatters.formatBytes(vaultState.totalEncryptedBytes)} \u2022 Zero plaintext cache",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                    }
                    GlassBadge(text = "KEYSTORE", highlighted = true)
                }
                Spacer(modifier = Modifier.height(12.dp))
                VidGlassAmberButton(
                    text = if (vaultState.isImporting) "Encrypting Copy..." else "Import Encrypted Copy",
                    leadingIcon = Icons.Rounded.Add,
                    enabled = !vaultState.isImporting,
                    onClick = onImportVideosPicker,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (vaultState.isImporting) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            color = colors.accentAmberBright,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Streaming AES-256-GCM encryption (original file stays untouched)...",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                    }
                }
                vaultState.statusMessage?.let { msg ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.successGreen,
                    )
                }
                vaultState.errorMessage?.let { err ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.boostDanger,
                    )
                }
            }
        }

        if (vaultState.unlockedItems.isEmpty()) {
            item(key = "vault_empty") {
                GlassEmptyState(
                    icon = Icons.Rounded.EnhancedEncryption,
                    title = "No Encrypted Videos Yet",
                    description = "Import a video from your device or choose \"Copy to Private Vault\" in any video's Details sheet. Original files are never moved or deleted.",
                    actionLabel = "Import Encrypted Copy",
                    onAction = onImportVideosPicker,
                )
            }
        } else {
            items(vaultState.unlockedItems, key = { it.id }) { item ->
                VaultItemCard(
                    item = item,
                    onClick = { onPlayItem(item) },
                    onRemove = { onRequestRemoveItem(item) },
                )
            }
        }

        item(key = "vault_controls_card") {
            Spacer(modifier = Modifier.height(6.dp))
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Vault Security Controls",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                GlassSettingRow(
                    title = "Biometric / Device Lock Unlock",
                    subtitle = if (vaultState.biometricAvailable) {
                        "Allow device biometrics or screen lock"
                    } else {
                        "No device screen lock or biometric enrolled"
                    },
                    enabled = vaultState.biometricAvailable,
                ) {
                    GlassSwitch(
                        checked = vaultState.biometricEnabled && vaultState.biometricAvailable,
                        onCheckedChange = onToggleBiometric,
                        enabled = vaultState.biometricAvailable,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VidGlassSecondaryButton(
                        text = "Auto-Lock Policy",
                        leadingIcon = Icons.Rounded.Timer,
                        onClick = onOpenPolicySheet,
                        modifier = Modifier.weight(1f),
                    )
                    VidGlassSecondaryButton(
                        text = "Disable & Wipe",
                        leadingIcon = Icons.Rounded.DeleteOutline,
                        onClick = onRequestWipeVault,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultItemCard(
    item: VaultVideoItem,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = VidGlassTheme.colors
    val resBadge = Formatters.resolutionBadge(item.width, item.height)
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = VidGlassTheme.radii.md,
        contentPadding = PaddingValues(12.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(width = 76.dp, height = 52.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.accentAmber.copy(alpha = 0.14f))
                    .border(1.dp, colors.borderWarm, RoundedCornerShape(10.dp)),
            ) {
                Icon(
                    imageVector = Icons.Rounded.EnhancedEncryption,
                    contentDescription = "Encrypted vault video",
                    tint = colors.accentAmberBright,
                    modifier = Modifier.size(22.dp),
                )
                GlassBadge(
                    text = resBadge,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = item.displayTitle,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${Formatters.formatDuration(item.durationMs)} \u2022 ${Formatters.formatBytes(item.plaintextSizeBytes)} \u2022 AES-256-GCM",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Tap to play encrypted stream (zero temp files)",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accentAmberBright,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            VidGlassIconButton(
                icon = Icons.Rounded.DeleteOutline,
                contentDescription = "Remove from Private Vault",
                onClick = onRemove,
                size = 44.dp,
                iconSize = 20.dp,
            )
        }
    }
}

@Composable
private fun vaultPinFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = VidGlassTheme.colors.accentAmberBright,
    unfocusedBorderColor = VidGlassTheme.colors.borderSubtle,
    focusedTextColor = VidGlassTheme.colors.textPrimary,
    unfocusedTextColor = VidGlassTheme.colors.textPrimary,
    focusedLabelColor = VidGlassTheme.colors.accentAmberBright,
    unfocusedLabelColor = VidGlassTheme.colors.textSecondary,
    cursorColor = VidGlassTheme.colors.accentAmberBright,
)
