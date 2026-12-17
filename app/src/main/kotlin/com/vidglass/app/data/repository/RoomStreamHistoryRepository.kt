package com.vidglass.app.data.repository

import com.vidglass.app.core.util.DispatcherProvider
import com.vidglass.app.data.local.db.StreamHistoryDao
import com.vidglass.app.data.local.db.StreamHistoryEntity
import com.vidglass.app.domain.model.StreamEntry
import com.vidglass.app.domain.model.StreamProtocol
import com.vidglass.app.domain.repository.StreamHistoryRepository
import com.vidglass.app.domain.usecase.ValidateStreamUrlUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.security.MessageDigest

/**
 * Room-backed [StreamHistoryRepository] storing sanitized direct stream URLs off the main thread.
 *
 * Security guarantees:
 * - Zero prepopulated fake URLs.
 * - Credentials (`user:pass@`) and sensitive query parameters (`token`, `sig`, `key`, `auth`, etc.)
 *   are stripped before writing to SQLite so secrets are never persisted in plaintext.
 */
class RoomStreamHistoryRepository(
    private val streamHistoryDao: StreamHistoryDao,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : StreamHistoryRepository {

    override val recentStreams: StateFlow<List<StreamEntry>> = streamHistoryDao.observeRecent()
        .map { entities -> entities.map { it.toDomain() } }
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList(),
        )

    override fun recordStream(entry: StreamEntry) {
        applicationScope.launch(dispatchers.io) {
            val safeUrl = ValidateStreamUrlUseCase.sanitizeForPersistence(entry.rawUrl)
            val safeDisplay = entry.displayUrl.ifBlank {
                ValidateStreamUrlUseCase.sanitizeForDisplay(safeUrl)
            }
            val stableId = computeStableId(safeUrl)
            val existing = streamHistoryDao.getById(stableId)
            streamHistoryDao.upsert(
                StreamHistoryEntity(
                    id = stableId,
                    title = entry.title,
                    safeUrl = safeUrl,
                    displayUrl = safeDisplay,
                    protocol = entry.protocol.name,
                    lastPlayedEpochMs = entry.lastPlayedEpochMs,
                    isFavourite = existing?.isFavourite ?: entry.isFavourite,
                ),
            )
        }
    }

    override fun removeStream(id: String) {
        applicationScope.launch(dispatchers.io) {
            streamHistoryDao.deleteById(id)
        }
    }

    override fun toggleFavourite(id: String) {
        applicationScope.launch(dispatchers.io) {
            streamHistoryDao.toggleFavourite(id)
        }
    }

    private fun StreamHistoryEntity.toDomain(): StreamEntry = StreamEntry(
        id = id,
        title = title,
        rawUrl = safeUrl,
        displayUrl = displayUrl,
        protocol = StreamProtocol.entries.firstOrNull { it.name == protocol } ?: StreamProtocol.Progressive,
        lastPlayedEpochMs = lastPlayedEpochMs,
        isFavourite = isFavourite,
    )

    private fun computeStableId(safeUrl: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(safeUrl.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}
