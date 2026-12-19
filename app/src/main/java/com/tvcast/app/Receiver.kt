package com.tvcast.app

import org.json.JSONObject

/** Receptor próprio: a TV abre uma página no navegador e recebe comandos do celular. */
object Receiver {
    private val lock = Object()
    private val cmds = ArrayList<Pair<Long, String>>()
    private var seq = 0L

    @Volatile var lastSeen = 0L
    @Volatile var agent = ""
    @Volatile var pos = 0.0
    @Volatile var dur = 0.0
    @Volatile var paused = false
    @Volatile var endedCount = 0
    @Volatile var onEnded: (() -> Unit)? = null

    val connected get() = System.currentTimeMillis() - lastSeen < 7000

    fun send(o: JSONObject) = synchronized(lock) {
        seq++; cmds.add(seq to o.toString())
        while (cmds.size > 60) cmds.removeAt(0)
        lock.notifyAll()
    }

    fun send(type: String, vararg kv: Pair<String, Any>) =
        send(JSONObject().put("type", type).also { o -> kv.forEach { o.put(it.first, it.second) } })

    /** Long-poll chamado pela página da TV. */
    fun poll(since: Long, ua: String): String {
        agent = ua
        val end = System.currentTimeMillis() + 15000
        synchronized(lock) {
            if (since < 0L) { lastSeen = System.currentTimeMillis(); return """{"last":$seq,"cmds":[]}""" }
            while (true) {
                lastSeen = System.currentTimeMillis()
                val out = cmds.filter { it.first > since }
                if (out.isNotEmpty() || System.currentTimeMillis() >= end)
                    return """{"last":$seq,"cmds":[${out.joinToString(",") { it.second }}]}"""
                lock.wait(1000)
            }
        }
        return ""
    }

    fun state(q: Map<String, String>) {
        lastSeen = System.currentTimeMillis()
        pos = q["p"]?.toDoubleOrNull() ?: pos
        dur = q["d"]?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: dur
        paused = q["pa"] == "1"
        if (q["end"] == "1") { endedCount++; onEnded?.invoke() }
    }
}
