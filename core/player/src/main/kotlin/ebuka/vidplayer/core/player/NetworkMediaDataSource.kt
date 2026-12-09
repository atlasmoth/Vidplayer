package ebuka.vidplayer.core.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File as SmbFile
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.util.EnumSet
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
class NetworkMediaDataSource(
    private val okHttpClient: OkHttpClient,
    private val credentialStore: NetworkCredentialStore,
) : BaseDataSource(true) {

    class Factory(
        private val okHttpClient: OkHttpClient,
        private val credentialStore: NetworkCredentialStore,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            NetworkMediaDataSource(okHttpClient, credentialStore)
    }

    private var currentUri: Uri? = null
    private var opened = false

    // SMB state
    private var smbClient: SMBClient? = null
    private var smbConnection: Connection? = null
    private var smbSession: Session? = null
    private var smbShare: DiskShare? = null
    private var smbFile: SmbFile? = null
    private var smbOffset: Long = 0L
    private var smbRemaining: Long = C.LENGTH_UNSET.toLong()

    // WebDAV state
    private var webDavResponse: Response? = null
    private var webDavStream: InputStream? = null
    private var webDavRemaining: Long = C.LENGTH_UNSET.toLong()

    override fun open(dataSpec: DataSpec): Long {
        currentUri = dataSpec.uri
        transferInitializing(dataSpec)

        val scheme = dataSpec.uri.scheme?.lowercase()
        val length = when (scheme) {
            "smb" -> openSmb(dataSpec)
            "webdav", "webdavs" -> openWebDav(dataSpec)
            else -> throw IOException("Unsupported network scheme: $scheme")
        }

        opened = true
        transferStarted(dataSpec)
        return length
    }

    private fun openSmb(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        val host = uri.host ?: throw IOException("Missing SMB host")
        val port = if (uri.port > 0) uri.port else 445
        val segments = uri.pathSegments
        if (segments.size < 2) throw IOException("Invalid SMB path: ${uri.path}")

        val shareName = segments.first()
        val filePath = segments.drop(1).joinToString("\\")

        val creds = credentialStore.get(host)
        val userInfo = uri.userInfo
        val username = creds?.username?.takeIf { it.isNotBlank() }
            ?: userInfo?.substringBefore(':')?.takeIf { it.isNotBlank() }
            ?: ""
        val password = creds?.password?.takeIf { it.isNotBlank() }
            ?: userInfo?.substringAfter(':', "")
            ?: ""
        val domain = creds?.domain.orEmpty()

        val auth = if (username.isBlank()) {
            AuthenticationContext.guest()
        } else {
            AuthenticationContext(username, password.toCharArray(), domain)
        }

        val config = SmbConfig.builder()
            .withTimeout(15, TimeUnit.SECONDS)
            .withSoTimeout(30, TimeUnit.SECONDS)
            .withReadBufferSize(256 * 1024)
            .build()

        val client = SMBClient(config)
        val conn = client.connect(host, port)
        val session = conn.authenticate(auth)
        val share = session.connectShare(shareName) as? DiskShare
            ?: throw IOException("SMB share '$shareName' is not a disk share")

        val file = share.openFile(
            filePath,
            EnumSet.of(AccessMask.GENERIC_READ),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            null,
        )

        smbClient = client
        smbConnection = conn
        smbSession = session
        smbShare = share
        smbFile = file

        val totalSize = file.fileInformation.standardInformation.endOfFile
        smbOffset = dataSpec.position.coerceAtLeast(0L)
        if (smbOffset > totalSize) {
            throw IOException("Position $smbOffset exceeds SMB file size $totalSize")
        }

        val bytesAvailable = totalSize - smbOffset
        smbRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            minOf(dataSpec.length, bytesAvailable)
        } else {
            bytesAvailable
        }
        return smbRemaining
    }

    private fun openWebDav(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        val httpScheme = if (uri.scheme.equals("webdavs", ignoreCase = true)) "https" else "http"
        val httpUrl = uri.buildUpon().scheme(httpScheme).build().toString()
        val host = uri.host
        val creds = credentialStore.get(host)

        val requestBuilder = Request.Builder().url(httpUrl)
        if (creds != null && creds.username.isNotBlank()) {
            requestBuilder.header("Authorization", Credentials.basic(creds.username, creds.password))
        }
        if (dataSpec.position > 0L || dataSpec.length != C.LENGTH_UNSET.toLong()) {
            val end = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                "${dataSpec.position + dataSpec.length - 1L}"
            } else ""
            requestBuilder.header("Range", "bytes=${dataSpec.position}-$end")
        }

        val response = okHttpClient.newCall(requestBuilder.build()).execute()
        if (!response.isSuccessful) {
            val code = response.code
            response.close()
            throw IOException("WebDAV HTTP error $code")
        }

        val body = response.body
        webDavResponse = response
        webDavStream = body.byteStream()
        val contentLength = body.contentLength()
        webDavRemaining = if (contentLength >= 0L) contentLength else C.LENGTH_UNSET.toLong()
        return webDavRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0

        val file = smbFile
        if (file != null) {
            if (smbRemaining == 0L) return C.RESULT_END_OF_INPUT
            val toRead = if (smbRemaining != C.LENGTH_UNSET.toLong()) {
                minOf(length.toLong(), smbRemaining).toInt()
            } else {
                length
            }
            val bytesRead = file.read(buffer, smbOffset, offset, toRead)
            if (bytesRead <= 0) return C.RESULT_END_OF_INPUT
            smbOffset += bytesRead
            if (smbRemaining != C.LENGTH_UNSET.toLong()) {
                smbRemaining -= bytesRead
            }
            bytesTransferred(bytesRead)
            return bytesRead
        }

        val stream = webDavStream ?: return C.RESULT_END_OF_INPUT
        if (webDavRemaining == 0L) return C.RESULT_END_OF_INPUT
        val toRead = if (webDavRemaining != C.LENGTH_UNSET.toLong()) {
            minOf(length.toLong(), webDavRemaining).toInt()
        } else {
            length
        }
        val bytesRead = stream.read(buffer, offset, toRead)
        if (bytesRead == -1) return C.RESULT_END_OF_INPUT
        if (webDavRemaining != C.LENGTH_UNSET.toLong()) {
            webDavRemaining -= bytesRead
        }
        bytesTransferred(bytesRead)
        return bytesRead
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        currentUri = null
        try { smbFile?.close() } catch (_: Exception) {}
        try { smbShare?.close() } catch (_: Exception) {}
        try { smbSession?.close() } catch (_: Exception) {}
        try { smbConnection?.close() } catch (_: Exception) {}
        try { smbClient?.close() } catch (_: Exception) {}
        smbFile = null
        smbShare = null
        smbSession = null
        smbConnection = null
        smbClient = null

        try { webDavStream?.close() } catch (_: Exception) {}
        try { webDavResponse?.close() } catch (_: Exception) {}
        webDavStream = null
        webDavResponse = null

        if (opened) {
            opened = false
            transferEnded()
        }
    }
}
