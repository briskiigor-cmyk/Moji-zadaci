package com.pametnidom

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Sve postavke se čuvaju lokalno na tabletu (SharedPreferences). */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("pametni_dom", Context.MODE_PRIVATE)

    private fun get(key: String, def: String = ""): String = sp.getString(key, def) ?: def
    private fun put(key: String, value: String) {
        sp.edit().putString(key, value).apply()
    }

    var skin: String
        get() = get("skin", "ponoc")
        set(v) = put("skin", v)

    var city: String
        get() = get("city")
        set(v) = put("city", v)

    var lat: Double?
        get() = get("lat").toDoubleOrNull()
        set(v) = put("lat", v?.toString() ?: "")

    var lon: Double?
        get() = get("lon").toDoubleOrNull()
        set(v) = put("lon", v?.toString() ?: "")

    var tuyaRegion: String
        get() = get("tuyaRegion", "eu")
        set(v) = put("tuyaRegion", v)

    var tuyaId: String
        get() = get("tuyaId")
        set(v) = put("tuyaId", v)

    var tuyaSecret: String
        get() = get("tuyaSecret")
        set(v) = put("tuyaSecret", v)

    var tuyaUid: String
        get() = get("tuyaUid")
        set(v) = put("tuyaUid", v)

    var tapoUser: String
        get() = get("tapoUser")
        set(v) = put("tapoUser", v)

    var tapoPass: String
        get() = get("tapoPass")
        set(v) = put("tapoPass", v)

    var camUser: String
        get() = get("camUser")
        set(v) = put("camUser", v)

    var camPass: String
        get() = get("camPass")
        set(v) = put("camPass", v)

    var tapoDevices: List<TapoCfg>
        get() {
            val out = mutableListOf<TapoCfg>()
            try {
                val arr = JSONArray(get("tapoDevices", "[]"))
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    out.add(TapoCfg(o.optString("name"), o.optString("ip"), o.optString("kind", "plug")))
                }
            } catch (e: Exception) {
                // pokvaren zapis, vrati praznu listu
            }
            return out
        }
        set(v) {
            val arr = JSONArray()
            v.forEach {
                arr.put(JSONObject().put("name", it.name).put("ip", it.ip).put("kind", it.kind))
            }
            put("tapoDevices", arr.toString())
        }

    fun tuyaCfg(): TuyaCfg? =
        if (tuyaId.isBlank() || tuyaSecret.isBlank()) null
        else TuyaCfg(tuyaRegion, tuyaId.trim(), tuyaSecret.trim(), tuyaUid.trim())
}
