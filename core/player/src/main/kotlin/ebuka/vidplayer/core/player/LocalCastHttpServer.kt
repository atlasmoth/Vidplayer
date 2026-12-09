package ebuka.vidplayer.core.player

import android.content.Context
import android.net.Uri
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class LocalCastHttpServer(
    private val context: Context,
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var clientExecutor: ExecutorService? = null

    @Volatile
    private var activeUri: Uri? = null

    @Volatile
    private var activeMimeType: String = "video/mp4"

    @Volatile
    private var activeToken: String = ""

    fun startServing(uri: Uri, mimeType: String): String? {
        val lanIp = findLanIpv4Address() ?: return null
        activeUri = uri
        activeMimeType = mimeType
        activeToken = UUID.randomUUID().toString().take(8)

        val port = ensureStarted() ?: return null
        return "http://$lanIp:$port/stream/$activeToken"
    }

    fun stop() {
        running.set(false)
        activeUri = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        acceptThread?.interrupt()
        acceptThread = null
        clientExecutor?.shutdownNow()
        clientExecutor = null
    }

    @Synchronized
    private fun ensureStarted(): Int? {
        val existing = serverSocket
        if (running.get() && existing != null && !existing.isClosed) {
            return existing.localPort
        }

        val socket = try {
            ServerSocket(0)
        } catch (_: Exception) {
            return null
        }

        serverSocket = socket
        running.set(true)
        val pool = Executors.newCachedThreadPool()
        clientExecutor = pool

        acceptThread = Thread({
            while (running.get() && !socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                pool.execute { handleClient(client) }
            }
        }, "VidplayerCastHttp").apply {
            isDaemon = true
            start()
        }

        return socket.localPort
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            try {
                client.soTimeout = 15_000
                val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val path = parts[1]

                var rangeHeader: String? = null
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = line.substringAfter(':').trim()
                    }
                }

                val out = client.getOutputStream()
                if (method == "OPTIONS") {
                    writeSimpleResponse(out, "204 No Content", extraHeaders = "Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\nAccess-Control-Allow-Headers: Range\r\n")
                    return
                }

                val uri = activeUri
                if (uri == null || !path.contains(activeToken)) {
                    writeSimpleResponse(out, "404 Not Found")
                    return
                }

                val source = openSource(uri)
                if (source == null) {
                    writeSimpleResponse(out, "404 Not Found")
                    return
                }

                source.use { media ->
                    val totalLength = media.length
                    if (totalLength <= 0L) {
                        val header = buildString {
                            append("HTTP/1.1 200 OK\r\n")
                            append("Content-Type: $activeMimeType\r\n")
                            append("Access-Control-Allow-Origin: *\r\n")
                            append("Connection: close\r\n\r\n")
                        }
                        out.write(header.toByteArray())
                        if (method != "HEAD") {
                            media.stream.copyTo(out, 64 * 1024)
                        }
                        out.flush()
                        return
                    }

                    val (start, end, isPartial) = parseRange(rangeHeader, totalLength)
                    if (start >= totalLength || start > end) {
                        writeSimpleResponse(
                            out,
                            "416 Range Not Satisfiable",
                            extraHeaders = "Content-Range: bytes */$totalLength\r\n",
                        )
                        return
                    }

                    val contentLength = (end - start) + 1L
                    val statusLine = if (isPartial) "HTTP/1.1 206 Partial Content" else "HTTP/1.1 200 OK"
                    val headers = buildString {
                        append("$statusLine\r\n")
                        append("Content-Type: $activeMimeType\r\n")
                        append("Accept-Ranges: bytes\r\n")
                        append("Content-Length: $contentLength\r\n")
                        if (isPartial) {
                            append("Content-Range: bytes $start-$end/$totalLength\r\n")
                        }
                        append("Access-Control-Allow-Origin: *\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    out.write(headers.toByteArray())
                    out.flush()

                    if (method != "HEAD") {
                        if (start > 0L) media.seekTo(start)
                        copyExact(media.stream, out, contentLength)
                        out.flush()
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun parseRange(rangeHeader: String?, totalLength: Long): Triple<Long, Long, Boolean> {
        if (rangeHeader.isNullOrBlank() || !rangeHeader.startsWith("bytes=")) {
            return Triple(0L, totalLength - 1L, false)
        }
        val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
        val dashIndex = spec.indexOf('-')
        if (dashIndex < 0) return Triple(0L, totalLength - 1L, false)
        val startPart = spec.substring(0, dashIndex).trim()
        val endPart = spec.substring(dashIndex + 1).trim()

        val start: Long
        val end: Long
        if (startPart.isEmpty()) {
            val suffixLen = endPart.toLongOrNull() ?: return Triple(0L, totalLength - 1L, false)
            start = (totalLength - suffixLen).coerceAtLeast(0L)
            end = totalLength - 1L
        } else {
            start = startPart.toLongOrNull() ?: 0L
            end = (endPart.toLongOrNull() ?: (totalLength - 1L)).coerceAtMost(totalLength - 1L)
        }
        return Triple(start, end, true)
    }

    private fun copyExact(input: InputStream, output: OutputStream, bytesToCopy: Long) {
        val buffer = ByteArray(64 * 1024)
        var remaining = bytesToCopy
        while (remaining > 0L) {
            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
            val read = input.read(buffer, 0, toRead)
            if (read <= 0) break
            output.write(buffer, 0, read)
            remaining -= read
        }
    }

    private fun writeSimpleResponse(out: OutputStream, status: String, extraHeaders: String = "") {
        val payload = "HTTP/1.1 $status\r\nAccess-Control-Allow-Origin: *\r\n${extraHeaders}Content-Length: 0\r\nConnection: close\r\n\r\n"
        out.write(payload.toByteArray())
        out.flush()
    }

    private class MediaSourceHandle(
        val stream: InputStream,
        val length: Long,
        private val onSeek: (Long) -> Unit,
        private val onClose: () -> Unit,
    ) : AutoCloseable {
        fun seekTo(offset: Long) = onSeek(offset)
        override fun close() = onClose()
    }

    private fun openSource(uri: Uri): MediaSourceHandle? {
        if (uri.scheme == "file") {
            val path = uri.path ?: return null
            val file = File(path)
            if (!file.exists()) return null
            val fis = FileInputStream(file)
            return MediaSourceHandle(
                stream = fis,
                length = file.length(),
                onSeek = { offset -> fis.channel.position(offset) },
                onClose = { try { fis.close() } catch (_: Exception) {} },
            )
        }

        val afd = try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")
        } catch (_: Exception) {
            null
        } ?: return null

        val fis = afd.createInputStream()
        val length = afd.length.takeIf { it > 0L } ?: -1L
        return MediaSourceHandle(
            stream = fis,
            length = length,
            onSeek = { offset ->
                try {
                    fis.channel.position(offset)
                } catch (_: Exception) {
                    var remaining = offset
                    while (remaining > 0L) {
                        val skipped = fis.skip(remaining)
                        if (skipped <= 0L) break
                        remaining -= skipped
                    }
                }
            },
            onClose = {
                try { fis.close() } catch (_: Exception) {}
                try { afd.close() } catch (_: Exception) {}
            },
        )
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
