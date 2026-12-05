package pl.biesforge.sluchacz.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import org.apache.commons.net.ftp.FTPClient
import pl.biesforge.sluchacz.data.Source
import pl.biesforge.sluchacz.remote.Ftp
import java.io.IOException
import java.io.InputStream

/**
 * DataSource dla ExoPlayera czytający plik z FTP/FTPS. Przewijanie = komenda REST (restart offset),
 * więc działa skakanie po pliku bez ściągania całości.
 */
class FtpDataSource(private val source: Source) : BaseDataSource(/* isNetwork = */ true) {
    private var client: FTPClient? = null
    private var stream: InputStream? = null
    private var uri: Uri? = null
    private var bytesRemaining: Long = C.LENGTH_UNSET.toLong()
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        val path = dataSpec.uri.path ?: throw IOException("Brak ścieżki")
        transferInitializing(dataSpec)

        val c = Ftp.connect(source)
        client = c
        val size = Ftp.size(c, path)
        if (dataSpec.position > 0) c.setRestartOffset(dataSpec.position)
        stream = c.retrieveFileStream(path)
            ?: throw IOException("FTP: nie można otworzyć pliku: ${c.replyString?.trim()}")

        bytesRemaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            size >= 0 -> size - dataSpec.position
            else -> C.LENGTH_UNSET.toLong()
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val toRead = if (bytesRemaining == C.LENGTH_UNSET.toLong()) length
        else minOf(length.toLong(), bytesRemaining).toInt()
        val n = stream?.read(buffer, offset, toRead) ?: throw IOException("Strumień zamknięty")
        if (n == -1) return C.RESULT_END_OF_INPUT
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) bytesRemaining -= n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        runCatching { stream?.close() }
        stream = null
        // Nie czekamy na completePendingCommand – przy przerwanym transferze potrafi wisieć.
        client?.let { Ftp.close(it) }
        client = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }
}
