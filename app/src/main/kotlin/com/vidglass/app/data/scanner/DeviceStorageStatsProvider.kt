package com.vidglass.app.data.scanner

import android.os.Environment
import android.os.StatFs

data class DeviceVolumeBytes(
    val usedBytes: Long,
    val totalBytes: Long,
)

class DeviceStorageStatsProvider {
    fun readPrimaryStorageBytes(): DeviceVolumeBytes = runCatching {
        val path = Environment.getExternalStorageDirectory()
        val stat = StatFs(path.path)
        val total = stat.totalBytes.coerceAtLeast(0L)
        val avail = stat.availableBytes.coerceIn(0L, total)
        DeviceVolumeBytes(
            usedBytes = (total - avail).coerceAtLeast(0L),
            totalBytes = total,
        )
    }.getOrDefault(DeviceVolumeBytes(usedBytes = 0L, totalBytes = 0L))
}
