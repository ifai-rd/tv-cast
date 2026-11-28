package com.beam.tv.dlna

import android.util.Log
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/** GENA eventing: lets controllers subscribe to LastChange notifications. */
class EventPublisher {
    private class Subscription(
        val service: String,
        val callbacks: List<String>,
        @Volatile var expiresAt: Long,
        val seq: AtomicLong = AtomicLong(0),
    )

    private val subs = ConcurrentHashMap<String, Subscription>()
    private val executor = Executors.newSingleThreadExecutor()

    /** Handles SUBSCRIBE. Returns the response and, for new subscriptions, the SID. */
    fun subscribe(service: String, req: HttpRequest, initialEvent: () -> String): HttpResponse {
        val timeoutSec = req.header("timeout")?.substringAfter("Second-", "1800")?.toLongOrNull()?.coerceIn(60, 7200) ?: 1800
        val existingSid = req.header("sid")
        if (existingSid != null) {
            val sub = subs[existingSid] ?: return HttpResponse.empty(412)
            sub.expiresAt = System.currentTimeMillis() + timeoutSec * 1000
            return HttpResponse.empty(200, mapOf("SID" to existingSid, "TIMEOUT" to "Second-$timeoutSec"))
        }
        val callbackHeader = req.header("callback") ?: return HttpResponse.empty(412)
        val callbacks = Regex("<([^>]+)>").findAll(callbackHeader).map { it.groupValues[1] }.toList()
        if (callbacks.isEmpty()) return HttpResponse.empty(412)
        val sid = "uuid:" + UUID.randomUUID()
        val sub = Subscription(service, callbacks, System.currentTimeMillis() + timeoutSec * 1000)
        subs[sid] = sub
        executor.execute {
            Thread.sleep(200)
            send(sid, sub, initialEvent())
        }
        return HttpResponse.empty(200, mapOf("SID" to sid, "TIMEOUT" to "Second-$timeoutSec"))
    }

    fun unsubscribe(req: HttpRequest): HttpResponse {
        val sid = req.header("sid") ?: return HttpResponse.empty(412)
        subs.remove(sid)
        return HttpResponse.empty(200)
    }

    fun publish(service: String, lastChange: String) {
        val now = System.currentTimeMillis()
        subs.entries.removeAll { it.value.expiresAt < now }
        subs.forEach { (sid, sub) ->
            if (sub.service == service) executor.execute { send(sid, sub, lastChange) }
        }
    }

    fun clear() = subs.clear()

    private fun send(sid: String, sub: Subscription, lastChange: String) {
        val body = """<?xml version="1.0" encoding="utf-8"?><e:propertyset xmlns:e="urn:schemas-upnp-org:event-1-0"><e:property><LastChange>${Upnp.escape(lastChange)}</LastChange></e:property></e:propertyset>"""
            .toByteArray(Charsets.UTF_8)
        val seq = sub.seq.getAndIncrement()
        for (cb in sub.callbacks) {
            try {
                val url = URL(cb)
                val port = if (url.port > 0) url.port else 80
                Socket().use { s ->
                    s.connect(InetSocketAddress(url.host, port), 2000)
                    s.soTimeout = 3000
                    val head = buildString {
                        append("NOTIFY ${url.file.ifEmpty { "/" }} HTTP/1.1\r\n")
                        append("HOST: ${url.host}:$port\r\n")
                        append("CONTENT-TYPE: text/xml; charset=\"utf-8\"\r\n")
                        append("NT: upnp:event\r\n")
                        append("NTS: upnp:propchange\r\n")
                        append("SID: $sid\r\n")
                        append("SEQ: $seq\r\n")
                        append("CONTENT-LENGTH: ${body.size}\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    val out = s.getOutputStream()
                    out.write(head.toByteArray(Charsets.UTF_8))
                    out.write(body)
                    out.flush()
                    s.getInputStream().read(ByteArray(256))
                }
                return
            } catch (e: Exception) {
                Log.d("BeamEvents", "notify $cb failed: ${e.message}")
            }
        }
    }
}
