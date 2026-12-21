package ebuka.vidplayer.core.data.network

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import ebuka.vidplayer.core.data.local.db.VideoDao
import ebuka.vidplayer.core.model.WifiTransferState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class WifiTransferServer(
    private val context: Context,
    private val videoDao: VideoDao,
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var pool: ExecutorService? = null

    private val _state = MutableStateFlow(WifiTransferState())
    val state: StateFlow<WifiTransferState> = _state.asStateFlow()

    fun toggle() {
        if (running.get()) stop() else start()
    }

    @Synchronized
    fun start() {
        if (running.get()) return
        val ip = findLanIpv4Address()
        if (ip == null) {
            _state.value = WifiTransferState(
                isRunning = false,
                errorMessage = "Connect to Wi-Fi to start transfer server",
            )
            return
        }

        val socket = try {
            ServerSocket(8765)
        } catch (_: Exception) {
            try {
                ServerSocket(0)
            } catch (e: Exception) {
                _state.value = WifiTransferState(isRunning = false, errorMessage = e.message)
                return
            }
        }

        serverSocket = socket
        running.set(true)
        val executor = Executors.newCachedThreadPool()
        pool = executor

        acceptThread = Thread({
            while (running.get() && !socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                executor.execute { handleClient(client) }
            }
        }, "VidplayerWifiTransfer").apply {
            isDaemon = true
            start()
        }

        _state.value = WifiTransferState(
            isRunning = true,
            serverUrl = "http://$ip:${socket.localPort}",
        )
    }

    @Synchronized
    fun stop() {
        running.set(false)
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
        acceptThread?.interrupt()
        acceptThread = null
        pool?.shutdownNow()
        pool = null
        _state.update { it.copy(isRunning = false, serverUrl = null, errorMessage = null) }
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            try {
                client.soTimeout = 30_000
                val input = BufferedInputStream(client.getInputStream(), 64 * 1024)
                val out = client.getOutputStream()

                val requestLine = readAsciiLine(input) ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val rawTarget = parts[1]
                val path = rawTarget.substringBefore('?')
                val query = rawTarget.substringAfter('?', "")

                var contentLength = -1L
                var rangeHeader: String? = null
                while (true) {
                    val line = readAsciiLine(input) ?: break
                    if (line.isEmpty()) break
                    when {
                        line.startsWith("Content-Length:", ignoreCase = true) ->
                            contentLength = line.substringAfter(':').trim().toLongOrNull() ?: -1L
                        line.startsWith("Range:", ignoreCase = true) ->
                            rangeHeader = line.substringAfter(':').trim()
                    }
                }

                when {
                    method == "GET" && path == "/" -> {
                        val html = buildDashboardHtml()
                        writeBytes(out, "200 OK", "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8))
                    }
                    method == "PUT" && path == "/upload" -> {
                        val rawName = query.split('&')
                            .firstOrNull { it.startsWith("name=") }
                            ?.substringAfter('=')
                            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
                            ?.substringAfterLast('/')
                            ?.substringAfterLast('\\')
                            ?.replace(Regex("[^A-Za-z0-9._\\- ]"), "_")
                            ?.trimStart('.')
                            ?.ifBlank { "upload_${System.currentTimeMillis()}.mp4" }
                            ?: "upload_${System.currentTimeMillis()}.mp4"

                        val saved = streamUploadToMovies(input, contentLength, rawName)
                        if (saved) {
                            _state.update {
                                it.copy(
                                    uploadedCount = it.uploadedCount + 1,
                                    lastUploadedFile = rawName,
                                )
                            }
                            writeBytes(out, "200 OK", "application/json", """{"ok":true,"name":"$rawName"}""".toByteArray())
                        } else {
                            writeBytes(out, "500 Internal Server Error", "application/json", """{"ok":false}""".toByteArray())
                        }
                    }
                    method == "GET" && path.startsWith("/stream/") -> {
                        val rawId = path.removePrefix("/stream/")
                        val videoId = runCatching { URLDecoder.decode(rawId, "UTF-8") }.getOrDefault(rawId)
                        val video = runBlocking { videoDao.getById(videoId) }
                        if (video == null) {
                            writeBytes(out, "404 Not Found", "text/plain", "Not found".toByteArray())
                        } else {
                            streamVideoResponse(out, Uri.parse(video.uri), video.mimeType ?: "video/mp4", rangeHeader)
                        }
                    }
                    else -> {
                        writeBytes(out, "404 Not Found", "text/plain", "Not found".toByteArray())
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun streamUploadToMovies(input: InputStream, contentLength: Long, fileName: String): Boolean {
        val resolver = context.contentResolver
        val ext = fileName.substringAfterLast('.', "mp4").lowercase()
        val mime = when (ext) {
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            else -> "video/mp4"
        }
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Vidplayer")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }

        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                val buffer = ByteArray(64 * 1024)
                var remaining = contentLength
                while (remaining != 0L) {
                    val toRead = if (remaining > 0L) minOf(buffer.size.toLong(), remaining).toInt() else buffer.size
                    val read = input.read(buffer, 0, toRead)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    if (remaining > 0L) remaining -= read
                }
            } ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            }
            true
        } catch (_: Exception) {
            resolver.delete(uri, null, null)
            false
        }
    }

    private fun streamVideoResponse(out: OutputStream, uri: Uri, mimeType: String, rangeHeader: String?) {
        val (stream, totalLen, closer) = openUri(uri) ?: run {
            writeBytes(out, "404 Not Found", "text/plain", "Unavailable".toByteArray())
            return
        }
        try {
            if (totalLen <= 0L) {
                val headers = "HTTP/1.1 200 OK\r\nContent-Type: $mimeType\r\nConnection: close\r\n\r\n"
                out.write(headers.toByteArray())
                stream.copyTo(out, 64 * 1024)
                out.flush()
                return
            }
            var start = 0L
            var end = totalLen - 1L
            var partial = false
            if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=")) {
                val spec = rangeHeader.removePrefix("bytes=").substringBefore(',')
                val dash = spec.indexOf('-')
                if (dash >= 0) {
                    val lastByte = (totalLen - 1L).coerceAtLeast(0L)
                    start = (spec.substring(0, dash).toLongOrNull() ?: 0L).coerceIn(0L, lastByte)
                    end = (spec.substring(dash + 1).toLongOrNull() ?: lastByte).coerceIn(start, lastByte)
                    partial = true
                }
            }
            val length = (end - start) + 1L
            val status = if (partial) "206 Partial Content" else "200 OK"
            val headers = buildString {
                append("HTTP/1.1 $status\r\n")
                append("Content-Type: $mimeType\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Content-Length: $length\r\n")
                if (partial) append("Content-Range: bytes $start-$end/$totalLen\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(headers.toByteArray())
            out.flush()
            if (start > 0L) {
                if (stream is FileInputStream) {
                    stream.channel.position(start)
                } else {
                    var rem = start
                    while (rem > 0L) {
                        val s = stream.skip(rem)
                        if (s <= 0L) break
                        rem -= s
                    }
                }
            }
            val buf = ByteArray(64 * 1024)
            var left = length
            while (left > 0L) {
                val r = stream.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (r <= 0) break
                out.write(buf, 0, r)
                left -= r
            }
            out.flush()
        } finally {
            closer()
        }
    }

    private fun openUri(uri: Uri): Triple<InputStream, Long, () -> Unit>? {
        if (uri.scheme == "file") {
            val file = uri.path?.let(::File)?.takeIf { it.exists() } ?: return null
            val fis = FileInputStream(file)
            return Triple(fis, file.length()) { try { fis.close() } catch (_: Exception) {} }
        }
        val afd = try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")
        } catch (_: Exception) {
            null
        } ?: return null
        val fis = afd.createInputStream()
        return Triple(fis, afd.length) {
            try { fis.close() } catch (_: Exception) {}
            try { afd.close() } catch (_: Exception) {}
        }
    }

    private fun buildDashboardHtml(): String = """
        <!doctype html>
        <html lang="en">
        <head>
        <meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
        <title>Vidplayer Wi-Fi Transfer</title>
        <style>
          body{margin:0;font-family:system-ui,-apple-system,sans-serif;background:#091017;color:#eef3f8;display:flex;justify-content:center;padding:32px 16px}
          .card{width:100%;max-width:640px;background:#111b24;border:1px solid #223344;border-radius:24px;padding:28px;box-shadow:0 16px 40px rgba(0,0,0,.45)}
          h1{margin:0 0 8px;font-size:24px;color:#ffb46b}
          p{margin:0 0 20px;color:#9bb0c4;font-size:14px}
          .drop{border:2px dashed #34506b;border-radius:18px;padding:42px 20px;text-align:center;cursor:pointer;transition:.2s}
          .drop.over{border-color:#ffb46b;background:#172634}
          input[type=file]{display:none}
          .btn{display:inline-block;margin-top:12px;background:#ffb46b;color:#1b1206;font-weight:700;padding:10px 22px;border-radius:999px}
          #log{margin-top:20px;font-size:13px;color:#c9d9e8;display:flex;flex-direction:column;gap:8px}
          .row{background:#0d161f;border-radius:12px;padding:10px 14px;display:flex;justify-content:space-between}
        </style>
        </head>
        <body>
        <div class="card">
          <h1>Vidplayer Wi-Fi Transfer</h1>
          <p>Drop videos here to send them directly to <b>Movies/Vidplayer</b> on your Android device at full LAN speed.</p>
          <label class="drop" id="drop">
            <div>Drag &amp; drop video files here</div>
            <div class="btn">Choose Videos</div>
            <input type="file" id="picker" multiple accept="video/*">
          </label>
          <div id="log"></div>
        </div>
        <script>
          const drop=document.getElementById('drop'),picker=document.getElementById('picker'),log=document.getElementById('log');
          ['dragenter','dragover'].forEach(e=>drop.addEventListener(e,ev=>{ev.preventDefault();drop.classList.add('over')}));
          ['dragleave','drop'].forEach(e=>drop.addEventListener(e,ev=>{ev.preventDefault();drop.classList.remove('over')}));
          drop.addEventListener('drop',ev=>uploadFiles(ev.dataTransfer.files));
          picker.addEventListener('change',ev=>uploadFiles(ev.target.files));
          function uploadFiles(files){
            [...files].forEach(file=>{
              const row=document.createElement('div');row.className='row';
              const name=document.createElement('span');name.textContent=file.name;
              const stat=document.createElement('span');stat.textContent='0%';
              row.append(name,stat);log.prepend(row);
              const xhr=new XMLHttpRequest();
              xhr.open('PUT','/upload?name='+encodeURIComponent(file.name));
              xhr.upload.onprogress=e=>{if(e.lengthComputable)stat.textContent=Math.round(e.loaded/e.total*100)+'%'};
              xhr.onload=()=>{stat.textContent=xhr.status===200?'Saved ✓':'Failed'};
              xhr.onerror=()=>{stat.textContent='Error'};
              xhr.send(file);
            });
          }
        </script>
        </body>
        </html>
    """.trimIndent()

    private fun readAsciiLine(input: InputStream): String? {
        val sb = StringBuilder()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) {
                if (prev == '\r'.code && sb.isNotEmpty()) sb.deleteCharAt(sb.length - 1)
                return sb.toString()
            }
            sb.append(b.toChar())
            prev = b
        }
    }

    private fun writeBytes(out: OutputStream, status: String, contentType: String, body: ByteArray) {
        val header = "HTTP/1.1 $status\r\nContent-Type: $contentType\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray())
        out.write(body)
        out.flush()
    }

    private fun findLanIpv4Address(): String? {
        val candidates = mutableListOf<Pair<String, String>>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val host = addr.hostAddress ?: continue
                        candidates += iface.name to host
                    }
                }
            }
        } catch (_: Exception) {
            return null
        }
        return candidates.firstOrNull { (name, _) ->
            name.startsWith("wlan", ignoreCase = true) || name.startsWith("eth", ignoreCase = true)
        }?.second ?: candidates.firstOrNull()?.second
    }
}
