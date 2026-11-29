package com.beam.tv.dlna

import android.util.Log
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class HttpRequest(
    val method: String,
    val path: String,
    /** Header names are lower-cased. */
    val headers: Map<String, String>,
    val body: String,
    val remote: InetAddress,
) {
    fun header(name: String): String? = headers[name.lowercase()]
}

class HttpResponse(
    val status: Int,
    val contentType: String? = null,
    val body: ByteArray = ByteArray(0),
    val headers: Map<String, String> = emptyMap(),
) {
    companion object {
        fun xml(xml: String, status: Int = 200) =
            HttpResponse(status, "text/xml; charset=\"utf-8\"", xml.toByteArray(Charsets.UTF_8))

        fun empty(status: Int, headers: Map<String, String> = emptyMap()) =
            HttpResponse(status, headers = headers)
    }
}

/**
 * Deliberately tiny HTTP/1.1 server — enough for UPnP description, SOAP control
 * and GENA subscription traffic. One request per connection.
 */
class MiniHttpServer(private val handler: (HttpRequest) -> HttpResponse) {
    private var socket: ServerSocket? = null
    private var pool: ExecutorService? = null

    val port: Int get() = socket?.localPort ?: 0

    fun start(preferredPort: Int) {
        // Phones remember the port from discovery, so try hard to keep it. Right after a
        // restart the old listener can take a moment to release it (seen on Android 7).
        var bound: ServerSocket? = null
        for (attempt in 0 until 10) {
            val s = ServerSocket().apply { reuseAddress = true }
            try {
                s.bind(InetSocketAddress(preferredPort))
                bound = s
                break
            } catch (e: IOException) {
                try { s.close() } catch (_: IOException) {}
                Thread.sleep(300)
            }
        }
        val ss = bound ?: ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(0))
        }
        socket = ss
        val workers = Executors.newFixedThreadPool(8)
        pool = workers
        thread(name = "beam-http", isDaemon = true) {
            while (!ss.isClosed) {
                val client = try {
                    ss.accept()
                } catch (e: IOException) {
                    break
                }
                try {
                    workers.execute { serve(client) }
                } catch (e: Exception) {
                    client.close()
                }
            }
        }
    }

    fun stop() {
        try { socket?.close() } catch (_: IOException) {}
        pool?.shutdownNow()
        socket = null
        pool = null
    }

    private fun serve(client: Socket) {
        try {
            client.use { s ->
                s.soTimeout = 15_000
                val input = BufferedInputStream(s.getInputStream())
                val req = parse(input, s.inetAddress) ?: return
                val resp = try {
                    handler(req)
                } catch (t: Throwable) {
                    Log.w(TAG, "handler failed for ${req.method} ${req.path}", t)
                    HttpResponse.empty(500)
                }
                write(s.getOutputStream(), resp, req.method == "HEAD")
            }
        } catch (e: Exception) {
            Log.d(TAG, "connection error: ${e.message}")
        }
    }

    private fun parse(input: InputStream, remote: InetAddress): HttpRequest? {
        val requestLine = readLine(input) ?: return null
        val parts = requestLine.split(" ")
        if (parts.size < 2) return null
        val headers = HashMap<String, String>()
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val idx = line.indexOf(':')
            if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
        }
        val body = when {
            headers["transfer-encoding"]?.contains("chunked", true) == true -> readChunked(input)
            else -> {
                val len = headers["content-length"]?.trim()?.toIntOrNull() ?: 0
                readFully(input, len.coerceIn(0, MAX_BODY))
            }
        }
        val path = parts[1].substringBefore('?')
        return HttpRequest(parts[0].uppercase(), path, headers, String(body, Charsets.UTF_8), remote)
    }

    private fun readLine(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) return if (buf.size() == 0) null else buf.toString("UTF-8")
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
            if (buf.size() > 16 * 1024) return null
        }
        return buf.toString("UTF-8")
    }

    private fun readFully(input: InputStream, len: Int): ByteArray {
        val out = ByteArray(len)
        var off = 0
        while (off < len) {
            val n = input.read(out, off, len - off)
            if (n < 0) break
            off += n
        }
        return if (off == len) out else out.copyOf(off)
    }

    private fun readChunked(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        while (true) {
            val sizeLine = readLine(input) ?: break
            val size = sizeLine.substringBefore(';').trim().toIntOrNull(16) ?: break
            if (size == 0) {
                readLine(input)
                break
            }
            out.write(readFully(input, size))
            readLine(input)
            if (out.size() > MAX_BODY) break
        }
        return out.toByteArray()
    }

    private fun write(out: OutputStream, resp: HttpResponse, headOnly: Boolean) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(resp.status).append(' ').append(reason(resp.status)).append("\r\n")
        resp.contentType?.let { sb.append("Content-Type: ").append(it).append("\r\n") }
        sb.append("Content-Length: ").append(resp.body.size).append("\r\n")
        sb.append("Server: ").append(Upnp.SERVER).append("\r\n")
        sb.append("Connection: close\r\n")
        resp.headers.forEach { (k, v) -> sb.append(k).append(": ").append(v).append("\r\n") }
        sb.append("\r\n")
        out.write(sb.toString().toByteArray(Charsets.UTF_8))
        if (!headOnly) out.write(resp.body)
        out.flush()
    }

    private fun reason(code: Int) = when (code) {
        200 -> "OK"
        400 -> "Bad Request"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        412 -> "Precondition Failed"
        500 -> "Internal Server Error"
        else -> "Status"
    }

    companion object {
        private const val TAG = "BeamHttp"
        private const val MAX_BODY = 512 * 1024
    }
}
