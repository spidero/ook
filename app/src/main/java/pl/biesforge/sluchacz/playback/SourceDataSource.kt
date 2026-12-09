package pl.biesforge.sluchacz.playback

import android.net.Uri
import androidx.media3.datasource.ContentDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import pl.biesforge.sluchacz.App
import pl.biesforge.sluchacz.data.SourceRepository
import pl.biesforge.sluchacz.data.SourceType
import pl.biesforge.sluchacz.remote.LocalBrowser
import pl.biesforge.sluchacz.remote.Remote
import java.io.IOException

/**
 * Wewnętrzne adresy plików mają postać  src://<idŹródła>/<ścieżka>.
 * Dzięki temu klucz cache jest stały (nie zależy od hasła ani hosta), a dane
 * logowania dokładamy dopiero tutaj, przy otwieraniu połączenia.
 */
object SourceUris {
    const val SCHEME = "src"
    fun of(sourceId: String, path: String): Uri =
        Uri.Builder().scheme(SCHEME).authority(sourceId).path(path).build()
}

class SourceDataSource(private val repo: SourceRepository) : DataSource {
    private val listeners = mutableListOf<TransferListener>()
    private var delegate: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        listeners += transferListener
    }

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        if (uri.scheme != SourceUris.SCHEME) {
            return openWith(http(null), dataSpec)
        }
        val source = repo.get(uri.authority.orEmpty())
            ?: throw IOException("Source was deleted (${uri.authority})")
        val path = uri.path ?: "/"
        return when (source.type) {
            SourceType.HTTP, SourceType.WEBDAV -> openWith(
                http(Remote.authHeader(source)),
                dataSpec.buildUpon().setUri(Remote.httpUrl(source, path)).build(),
            )
            SourceType.FTP, SourceType.FTPS -> openWith(FtpDataSource(source), dataSpec)
            SourceType.LOCAL -> openWith(
                ContentDataSource(App.instance),
                dataSpec.buildUpon().setUri(LocalBrowser.contentUri(App.instance, source.uri, path)).build(),
            )
        }
    }

    private fun http(auth: String?): DataSource = DefaultHttpDataSource.Factory()
        .setUserAgent("OokAudiobookPlayer/0.1 (Android)")
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(30_000)
        .setAllowCrossProtocolRedirects(true)
        .apply { if (auth != null) setDefaultRequestProperties(mapOf("Authorization" to auth)) }
        .createDataSource()

    private fun openWith(ds: DataSource, spec: DataSpec): Long {
        listeners.forEach { ds.addTransferListener(it) }
        delegate = ds
        return ds.open(spec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        delegate?.read(buffer, offset, length) ?: throw IOException("Source not opened")

    override fun getUri(): Uri? = delegate?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = delegate?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            delegate?.close()
        } finally {
            delegate = null
        }
    }

    class Factory(private val repo: SourceRepository) : DataSource.Factory {
        override fun createDataSource(): DataSource = SourceDataSource(repo)
    }
}
