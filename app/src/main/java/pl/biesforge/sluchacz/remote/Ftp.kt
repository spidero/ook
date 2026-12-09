package pl.biesforge.sluchacz.remote

import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import pl.biesforge.sluchacz.data.Source
import pl.biesforge.sluchacz.data.SourceType
import java.io.IOException
import java.time.Duration

object Ftp {
    fun connect(s: Source): FTPClient {
        val u = s.uri
        val host = u.host ?: throw IOException("Missing host in FTP URL")
        val c: FTPClient = if (s.type == SourceType.FTPS) FTPSClient(false) else FTPClient()
        c.controlEncoding = "UTF-8"
        c.setConnectTimeout(15_000)
        c.setDefaultTimeout(20_000)
        c.setDataTimeout(Duration.ofSeconds(30))
        c.connect(host, if (u.port > 0) u.port else 21)
        if (!FTPReply.isPositiveCompletion(c.replyCode)) {
            close(c)
            throw IOException("FTP: connection rejected (${c.replyCode})")
        }
        c.setSoTimeout(30_000)
        val user = s.user.ifEmpty { "anonymous" }
        val pass = if (s.user.isEmpty()) "anonymous@" else s.password
        if (!c.login(user, pass)) {
            close(c)
            throw IOException("FTP: invalid username or password")
        }
        if (c is FTPSClient) {
            c.execPBSZ(0)
            c.execPROT("P")
        }
        runCatching { c.sendCommand("OPTS", "UTF8 ON") }
        c.setFileType(FTP.BINARY_FILE_TYPE)
        if (s.ftpPassive) c.enterLocalPassiveMode() else c.enterLocalActiveMode()
        return c
    }

    /** Rozmiar pliku przez komendę SIZE; -1 gdy serwer nie wspiera. */
    fun size(c: FTPClient, path: String): Long = runCatching {
        if (c.sendCommand("SIZE", path) == 213) {
            c.replyString.trim().substringAfter(' ').trim().toLong()
        } else -1L
    }.getOrDefault(-1L)

    fun close(c: FTPClient) {
        runCatching {
            if (c.isConnected) {
                runCatching { c.logout() }
                c.disconnect()
            }
        }
    }
}

object FtpBrowser : RemoteBrowser {
    override fun list(source: Source, path: String): List<RemoteEntry> {
        val dir = if (path.endsWith("/")) path else "$path/"
        val c = Ftp.connect(source)
        try {
            if (!c.changeWorkingDirectory(dir)) throw IOException("FTP: folder not found: $dir")
            val files = c.listFiles() ?: emptyArray()
            return files.filterNotNull()
                .filter { it.name != "." && it.name != ".." }
                .mapNotNull { f ->
                    when {
                        f.isDirectory -> RemoteEntry(f.name, "$dir${f.name}/", true)
                        (f.isFile || f.isSymbolicLink) && (AudioFiles.isAudio(f.name) || CoverFiles.isImage(f.name)) ->
                            RemoteEntry(f.name, "$dir${f.name}", false, f.size)
                        else -> null
                    }
                }
                .sortedWith(NaturalOrder.entries)
        } finally {
            Ftp.close(c)
        }
    }
}
