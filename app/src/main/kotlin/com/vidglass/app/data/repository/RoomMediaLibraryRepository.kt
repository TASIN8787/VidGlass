package com.vidglass.app.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.vidglass.app.core.util.DispatcherProvider
import com.vidglass.app.data.local.db.PlaylistDao
import com.vidglass.app.data.local.db.PlaylistEntity
import com.vidglass.app.data.local.db.PlaylistVideoCrossRef
import com.vidglass.app.data.local.db.VideoDao
import com.vidglass.app.data.local.db.VideoEntity
import com.vidglass.app.data.local.db.toDomain
import com.vidglass.app.data.local.prefs.SettingsDataStore
import com.vidglass.app.data.scanner.DeviceStorageStatsProvider
import com.vidglass.app.data.scanner.DeviceVolumeBytes
import com.vidglass.app.data.scanner.MediaRecordDeduplicator
import com.vidglass.app.data.scanner.MediaScanFilterOptions
import com.vidglass.app.data.scanner.MediaStoreScanner
import com.vidglass.app.data.scanner.SafTreeScanner
import com.vidglass.app.data.scanner.ScanExecutionSummary
import com.vidglass.app.data.scanner.VideoCategoryClassifier
import com.vidglass.app.domain.model.FolderSummary
import com.vidglass.app.domain.model.PermissionState
import com.vidglass.app.domain.model.PlaylistSummary
import com.vidglass.app.domain.model.ScanState
import com.vidglass.app.domain.model.StorageSummary
import com.vidglass.app.domain.model.VideoCategory
import com.vidglass.app.domain.model.VideoItem
import com.vidglass.app.domain.model.VideoSortOption
import com.vidglass.app.domain.repository.MediaLibraryRepository
import com.vidglass.app.domain.repository.SettingsGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Production Room + Paging 3 + MediaStore + SAF video library repository.
 * Zero main-thread I/O; progressive chunked Room upserts keep the UI responsive for thousands
 * of videos while preserving user favourites and resume positions across rescans.
 */
class RoomMediaLibraryRepository(
    private val videoDao: VideoDao,
    private val playlistDao: PlaylistDao,
    private val mediaStoreScanner: MediaStoreScanner,
    private val safTreeScanner: SafTreeScanner,
    private val storageStatsProvider: DeviceStorageStatsProvider,
    private val settingsDataStore: SettingsDataStore,
    private val settingsGateway: SettingsGateway,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    override val scanState: StateFlow<ScanState>,
    override val permissionState: StateFlow<PermissionState>,
) : MediaLibraryRepository {

    override val isPreviewDataMode: Boolean = false

    private val deviceVolumeBytes = MutableStateFlow(DeviceVolumeBytes(usedBytes = 0L, totalBytes = 0L))

    init {
        refreshDeviceStorageStatsAsync()
    }

    override val videos: StateFlow<List<VideoItem>> = videoDao
        .observeRecentSnapshot(limit = 200)
        .map { entities -> entities.map { it.toDomain() } }
        .flowOn(dispatchers.io)
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList(),
        )

    override val folders: StateFlow<List<FolderSummary>> = videoDao
        .observeFolderAggregates()
        .map { rows -> rows.map { it.toDomain() } }
        .flowOn(dispatchers.io)
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList(),
        )

    override val playlists: StateFlow<List<PlaylistSummary>> = playlistDao
        .observePlaylistSummaries()
        .map { rows ->
            rows.map { row ->
                PlaylistSummary(
                    id = row.id,
                    name = row.name,
                    videoCount = row.videoCount,
                    createdAtEpochMs = row.createdAtEpochMs,
                )
            }
        }
        .flowOn(dispatchers.io)
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList(),
        )

    override val storageSummary: StateFlow<StorageSummary> = combine(
        videoDao.observeVideoCount(),
        videoDao.observeTotalBytes(),
        deviceVolumeBytes,
    ) { count, videoBytes, volume ->
        StorageSummary(
            indexedVideoCount = count,
            indexedVideoBytes = videoBytes,
            deviceUsedBytes = volume.usedBytes,
            deviceTotalBytes = volume.totalBytes,
        )
    }
        .flowOn(dispatchers.io)
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = StorageSummary(0, 0L, 0L, 0L),
        )

    override fun pagedVideos(
        category: VideoCategory,
        query: String,
        sortOption: VideoSortOption,
        folderFilter: String?,
        playlistId: String?,
    ): Flow<PagingData<VideoItem>> {
        val params = buildQueryParams(category, query, sortOption, folderFilter)
        return Pager(
            config = PagingConfig(
                pageSize = PAGE_SIZE,
                prefetchDistance = PREFETCH_DISTANCE,
                enablePlaceholders = false,
                maxSize = MAX_CACHED_ITEMS,
            ),
            pagingSourceFactory = {
                if (playlistId != null) {
                    videoDao.pagingPlaylistVideos(
                        playlistId = playlistId,
                        query = params.query,
                        sortMode = params.sortMode,
                    )
                } else {
                    videoDao.pagingFilteredVideos(
                        folderName = params.folderName,
                        categoryTag = params.categoryTag,
                        favOnly = params.favOnly,
                        continueOnly = params.continueOnly,
                        recentsOnly = params.recentsOnly,
                        recentCutoffEpochSec = params.recentCutoffEpochSec,
                        query = params.query,
                        sortMode = params.sortMode,
                    )
                }
            },
        ).flow.map { pagingData ->
            pagingData.map { entity -> entity.toDomain() }
        }
    }

    override suspend fun getOrderedSnapshot(
        category: VideoCategory,
        query: String,
        sortOption: VideoSortOption,
        folderFilter: String?,
        playlistId: String?,
    ): List<VideoItem> = withContext(dispatchers.io) {
        val params = buildQueryParams(category, query, sortOption, folderFilter)
        val rows = if (playlistId != null) {
            videoDao.getPlaylistSnapshot(
                playlistId = playlistId,
                query = params.query,
                sortMode = params.sortMode,
                limit = 250,
            )
        } else {
            videoDao.getFilteredSnapshot(
                folderName = params.folderName,
                categoryTag = params.categoryTag,
                favOnly = params.favOnly,
                continueOnly = params.continueOnly,
                recentsOnly = params.recentsOnly,
                recentCutoffEpochSec = params.recentCutoffEpochSec,
                query = params.query,
                sortMode = params.sortMode,
                limit = 250,
            )
        }
        rows.map { it.toDomain() }
    }

    override fun queryVideos(
        category: VideoCategory,
        query: String,
        sortOption: VideoSortOption,
        folderFilter: String?,
    ): List<VideoItem> = videos.value

    override fun toggleFavourite(videoId: String) {
        applicationScope.launch(dispatchers.io) {
            videoDao.toggleFavourite(videoId)
        }
    }

    override fun setFavouritesBatch(videoIds: List<String>, isFavourite: Boolean) {
        if (videoIds.isEmpty()) return
        applicationScope.launch(dispatchers.io) {
            videoIds.chunked(DELETE_CHUNK_SIZE).forEach { batch ->
                videoDao.setFavouritesBatch(batch, isFavourite)
            }
        }
    }

    override fun createPlaylist(name: String, initialVideoIds: List<String>) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        applicationScope.launch(dispatchers.io) {
            val now = System.currentTimeMillis()
            val playlistId = java.util.UUID.randomUUID().toString()
            playlistDao.insertPlaylist(
                PlaylistEntity(
                    id = playlistId,
                    name = clean,
                    createdAtEpochMs = now,
                ),
            )
            if (initialVideoIds.isNotEmpty()) {
                val refs = initialVideoIds.distinct().map { vid ->
                    PlaylistVideoCrossRef(
                        playlistId = playlistId,
                        videoId = vid,
                        addedAtEpochMs = now,
                    )
                }
                playlistDao.insertRefs(refs)
            }
        }
    }

    override fun addVideosToPlaylist(playlistId: String, videoIds: List<String>) {
        if (videoIds.isEmpty()) return
        applicationScope.launch(dispatchers.io) {
            val now = System.currentTimeMillis()
            val refs = videoIds.distinct().map { vid ->
                PlaylistVideoCrossRef(
                    playlistId = playlistId,
                    videoId = vid,
                    addedAtEpochMs = now,
                )
            }
            playlistDao.insertRefs(refs)
        }
    }

    override fun removeVideoFromPlaylist(playlistId: String, videoId: String) {
        applicationScope.launch(dispatchers.io) {
            playlistDao.removeVideoFromPlaylist(playlistId, videoId)
        }
    }

    override fun deletePlaylist(playlistId: String) {
        applicationScope.launch(dispatchers.io) {
            playlistDao.deletePlaylist(playlistId)
        }
    }

    override fun updatePlaybackProgress(videoId: String, positionMs: Long) {
        applicationScope.launch(dispatchers.io) {
            videoDao.updatePlaybackProgress(
                id = videoId,
                positionMs = positionMs.coerceAtLeast(0L),
                playedAtEpochMs = System.currentTimeMillis(),
            )
        }
    }

    override fun addManuallyPickedVideos(items: List<VideoItem>) {
        if (items.isEmpty()) return
        applicationScope.launch(dispatchers.io) {
            val nowSec = System.currentTimeMillis() / 1000L
            val entities = items.map { item ->
                val category = VideoCategoryClassifier.classify(item.folderName, item.relativePath)
                VideoEntity(
                    id = item.id,
                    contentUri = item.contentUri,
                    displayName = item.title,
                    relativePath = item.relativePath,
                    bucketName = item.folderName,
                    durationMs = item.durationMs,
                    sizeBytes = item.sizeBytes,
                    mimeType = item.mimeType,
                    width = item.width,
                    height = item.height,
                    orientationDegrees = 0,
                    dateAddedEpochSec = nowSec,
                    dateModifiedEpochSec = item.dateModifiedEpochSec.takeIf { it > 0L } ?: nowSec,
                    volumeName = "picker",
                    sourceType = VideoEntity.SOURCE_PICKER,
                    thumbnailCacheKey = "${item.contentUri}@$nowSec",
                    categoryTag = category.name,
                )
            }
            videoDao.upsertScannedChunkPreservingUserState(entities)
        }
    }

    override fun clearScannedVideosOnRevocation() {
        applicationScope.launch(dispatchers.io) {
            videoDao.deleteAllMediaStoreEntries()
        }
    }

    override fun removeSafFolderEntries(treeUri: String) {
        applicationScope.launch(dispatchers.io) {
            videoDao.deleteSafEntriesForTree(treeUri)
        }
    }

    override suspend fun executeScanPass(
        isPartialAccess: Boolean,
        onProgress: (scannedCount: Int, indexedBytes: Long, currentVolume: String?) -> Unit,
    ): ScanExecutionSummary = withContext(dispatchers.io) {
        val prefs = settingsDataStore.preferencesFlow.first()
        val filterOptions = MediaScanFilterOptions(
            includeHiddenMedia = prefs.includeHiddenMedia,
            skipFilesUnder5Mb = prefs.skipFilesUnder5Mb,
            skipRemoteVolumes = prefs.skipRemoteVolumes,
        )
        val safFolders = prefs.safFolderUris
        val deduplicator = MediaRecordDeduplicator()

        var scannedCount = 0
        var indexedBytes = 0L

        // 1. Primary MediaStore multi-volume scan (chunked Room upserts for immediate progressive display)
        mediaStoreScanner.scanVolumes(
            options = filterOptions,
            deduplicator = deduplicator,
        ) { chunk, volumeName ->
            videoDao.upsertScannedChunkPreservingUserState(chunk)
            scannedCount += chunk.size
            indexedBytes += chunk.sumOf { it.sizeBytes }
            onProgress(scannedCount, indexedBytes, volumeName)
        }

        // 2. Optional user-granted SAF directory scan (deduplicated against MediaStore)
        safTreeScanner.scanGrantedFolders(
            treeUriStrings = safFolders,
            options = filterOptions,
            deduplicator = deduplicator,
        ) { chunk, folderLabel ->
            videoDao.upsertScannedChunkPreservingUserState(chunk)
            scannedCount += chunk.size
            indexedBytes += chunk.sumOf { it.sizeBytes }
            onProgress(scannedCount, indexedBytes, folderLabel)
        }

        // 3. Reconcile stale / deleted items without hitting SQLite bind limits
        val seenIds = deduplicator.snapshotSeenIds()
        val staleIds = videoDao.getAllScannedIds().filterNot { it in seenIds }
        if (staleIds.isNotEmpty()) {
            staleIds.chunked(DELETE_CHUNK_SIZE).forEach { batch ->
                videoDao.deleteByIds(batch)
            }
        }

        // 4. Refresh device storage summary & persist last scan timestamp off the main thread
        deviceVolumeBytes.value = storageStatsProvider.readPrimaryStorageBytes()
        val completedAt = System.currentTimeMillis()
        settingsDataStore.setLastScanEpochMs(completedAt)

        ScanExecutionSummary(
            totalCount = scannedCount,
            totalBytes = indexedBytes,
            completedAtEpochMs = completedAt,
        )
    }

    private fun refreshDeviceStorageStatsAsync() {
        applicationScope.launch(dispatchers.io) {
            deviceVolumeBytes.value = storageStatsProvider.readPrimaryStorageBytes()
        }
    }

    private data class QueryParams(
        val folderName: String?,
        val categoryTag: String?,
        val favOnly: Int,
        val continueOnly: Int,
        val recentsOnly: Int,
        val recentCutoffEpochSec: Long,
        val query: String,
        val sortMode: String,
    )

    private fun buildQueryParams(
        category: VideoCategory,
        query: String,
        sortOption: VideoSortOption,
        folderFilter: String?,
    ): QueryParams {
        val categoryTag = when (category) {
            VideoCategory.Camera,
            VideoCategory.Downloads,
            VideoCategory.Movies,
            VideoCategory.ScreenRecordings,
            VideoCategory.WhatsApp,
            -> category.name
            else -> null
        }
        val sortMode = when (sortOption) {
            VideoSortOption.DateNewest -> "DATE"
            VideoSortOption.NameAsc -> "NAME"
            VideoSortOption.DurationLongest -> "DURATION"
            VideoSortOption.SizeLargest -> "SIZE"
        }
        val sevenDaysAgoSec = (System.currentTimeMillis() / 1000L) - (7L * 24L * 3600L)
        return QueryParams(
            folderName = folderFilter,
            categoryTag = categoryTag,
            favOnly = if (category == VideoCategory.Favourites) 1 else 0,
            continueOnly = if (category == VideoCategory.ContinueWatching) 1 else 0,
            recentsOnly = if (category == VideoCategory.Recents) 1 else 0,
            recentCutoffEpochSec = sevenDaysAgoSec,
            query = query.trim(),
            sortMode = sortMode,
        )
    }

    companion object {
        private const val PAGE_SIZE = 40
        private const val PREFETCH_DISTANCE = 12
        private const val MAX_CACHED_ITEMS = 200
        private const val DELETE_CHUNK_SIZE = 450
    }
}
