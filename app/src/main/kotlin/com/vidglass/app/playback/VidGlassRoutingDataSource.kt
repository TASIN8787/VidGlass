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
 * [DefaultDataSource] configured dynamically with any transient per-stream HTTP headers
 * (`User-Agent`, `Referer`, `Origin`, `Cookie`).
 */
@OptIn(UnstableApi::class)
class VidGlassRoutingDataSource(
    private val appContext: Context,
    private val vaultDataSourceFactory: VaultDataSource.Factory,
    private val streamHeadersProvider: () -> Map<String, String>,
) : DataSource {

    private var activeDataSource: DataSource? = null
    private var vaultInstance: DataSource? = null
    private var cachedDefaultInstance: DataSource? = null
    private var cachedHeadersSnapshot: Map<String, String>? = null
    private val transferListeners = mutableListOf<TransferListener>()

    override fun addTransferListener(transferListener: TransferListener) {
        transferListeners.add(transferListener)
        cachedDefaultInstance?.addTransferListener(transferListener)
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
            val currentHeaders = streamHeadersProvider()
            if (cachedDefaultInstance == null || cachedHeadersSnapshot != currentHeaders) {
                val userAgent = currentHeaders["User-Agent"] ?: DEFAULT_USER_AGENT
                val requestProps = currentHeaders.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
                val httpFactory = DefaultHttpDataSource.Factory()
                    .setUserAgent(userAgent)
                    .setConnectTimeoutMs(15_000)
                    .setReadTimeoutMs(15_000)
                    .setAllowCrossProtocolRedirects(true)
                    .apply {
                        if (requestProps.isNotEmpty()) {
                            setDefaultRequestProperties(requestProps)
                        }
                    }
                cachedDefaultInstance = DefaultDataSource.Factory(appContext, httpFactory)
                    .createDataSource()
                    .also { created ->
                        transferListeners.forEach { created.addTransferListener(it) }
                    }
                cachedHeadersSnapshot = currentHeaders
            }
            cachedDefaultInstance!!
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
        private val streamHeadersProvider: () -> Map<String, String> = { emptyMap() },
    ) : DataSource.Factory {
        private val appContext = context.applicationContext

        override fun createDataSource(): DataSource =
            VidGlassRoutingDataSource(
                appContext = appContext,
                vaultDataSourceFactory = vaultDataSourceFactory,
                streamHeadersProvider = streamHeadersProvider,
            )
    }

    companion object {
        private const val DEFAULT_USER_AGENT = "VidGlass/1.1 (Android; Media3)"
    }
}
