package com.tvcast.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Favoritos e histórico guardados localmente (SharedPreferences). Nada sai do aparelho. */
class Store(ctx: Context) {
    private val sp = ctx.getSharedPreferences("tvcast", Context.MODE_PRIVATE)

    fun load(key: String): List<SavedLink> {
        val arr = runCatching { JSONArray(sp.getString(key, "[]")) }.getOrDefault(JSONArray())
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            SavedLink(o.getString("t"), o.getString("u"))
        }
    }

    fun save(key: String, items: List<SavedLink>) {
        val arr = JSONArray()
        items.forEach { arr.put(JSONObject().put("t", it.title).put("u", it.url)) }
        sp.edit().putString(key, arr.toString()).apply()
    }

    fun lastDeviceIp(): String? = sp.getString("last_ip", null)
    fun setLastDeviceIp(ip: String) = sp.edit().putString("last_ip", ip).apply()
}
