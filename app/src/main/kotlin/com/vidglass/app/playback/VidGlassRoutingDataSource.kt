package com.vidglass.app.playback

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener

/**
 * Routes `vidglass-vault://` requests through [VaultDataSource] (zero-temp-file AES-256-GCM
 * decryption) and all standard local `content://` / `file://` / `http(s)://` URIs through Media3's
 * [DefaultDataSource].
 */
@OptIn(UnstableApi::class)
class VidGlassRoutingDataSource(
    private val defaultDataSource: DataSource,
    private val vaultDataSourceFactory: VaultDataSource.Factory,
) : DataSource {

    private var activeDataSource: DataSource? = null
    private var vaultInstance: DataSource? = null
    private val transferListeners = mutableListOf<TransferListener>()

    override fun addTransferListener(transferListener: TransferListener) {
        transferListeners.add(transferListener)
        defaultDataSource.addTransferListener(transferListener)
        vaultInstance?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val chosen = if (dataSpec.uri.scheme == VaultDataSource.SCHEME) {
            val v = vaultInstance ?: vaultDataSourceFactory.createDataSource().also { created ->
                transferListeners.forEach { created.addTransferListener(it) }
                vaultInstance = created
            }
            v
        } else {
            defaultDataSource
        }
        activeDataSource = chosen
        return chosen.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        activeDataSource?.read(buffer, offset, length) ?: -1

    override fun getUri(): Uri? = activeDataSource?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        activeDataSource?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            activeDataSource?.close()
        } finally {
            activeDataSource = null
        }
    }

    class Factory(
        context: Context,
        private val vaultDataSourceFactory: VaultDataSource.Factory,
    ) : DataSource.Factory {
        private val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("VidGlass/1.0 (Android; Media3)")
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)
            .setAllowCrossProtocolRedirects(true)

        private val defaultFactory = DefaultDataSource.Factory(
            context.applicationContext,
            httpFactory,
        )

        override fun createDataSource(): DataSource =
            VidGlassRoutingDataSource(
                defaultDataSource = defaultFactory.createDataSource(),
                vaultDataSourceFactory = vaultDataSourceFactory,
            )
    }
}
