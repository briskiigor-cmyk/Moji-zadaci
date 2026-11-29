package com.pametnidom

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Tuya Cloud (OpenAPI) klijent. Radi i za LSC uređaje, jer je LSC Smart Connect Tuya platforma.
 * Uređaji se čitaju preko tvog Smart Life / Tuya računa koji je povezan s tvojim Tuya Cloud projektom.
 */
class TuyaClient {
    private var token = ""
    private var tokenFor = ""
    private var tokenExp = 0L

    private fun base(region: String) = when (region) {
        "us" -> "https://openapi.tuyaus.com"
        "in" -> "https://openapi.tuyain.com"
        "cn" -> "https://openapi.tuyacn.com"
        else -> "https://openapi.tuyaeu.com"
    }

    private fun explain(code: Int, msg: String): String = when (code) {
        1004 -> "Tuya: neispravan potpis. Provjeri Access ID i Secret te datum i sat na tabletu."
        1106, 28841002, 28841105 ->
            "Tuya: nema dozvole. U Tuya projektu dodaj API usluge (IoT Core, Authorization Token Management, Smart Home Basic Service)."
        1010 -> "Tuya: token je istekao, pokušavam ponovo."
        2406 -> "Tuya: pretplata na API usluge je istekla. Produži je na iot.tuya.com."
        else -> "Tuya greška $code: $msg"
    }

    @Synchronized
    private fun ensureToken(cfg: TuyaCfg): String {
        val key = cfg.id + cfg.secret + cfg.region
        if (token.isNotEmpty() && tokenFor == key && System.currentTimeMillis() < tokenExp - 60_000) return token
        val r = call(cfg, "GET", "/v1.0/token?grant_type=1").getJSONObject("result")
        token = r.getString("access_token")
        tokenFor = key
        tokenExp = System.currentTimeMillis() + r.optLong("expire_time", 7000L) * 1000L
        return token
    }

    private fun call(cfg: TuyaCfg, method: String, path: String, body: String = ""): JSONObject {
        val isToken = path.startsWith("/v1.0/token")
        val tok = if (isToken) "" else ensureToken(cfg)
        val t = System.currentTimeMillis().toString()
        val nonce = UUID.randomUUID().toString()
        val stringToSign = method + "\n" + Crypto.sha256Hex(body.toByteArray()) + "\n" + "" + "\n" + path
        val sign = Crypto.hmacSha256Hex(cfg.secret, cfg.id + tok + t + nonce + stringToSign).uppercase()

        val rb = Request.Builder()
            .url(base(cfg.region) + path)
            .header("client_id", cfg.id)
            .header("sign", sign)
            .header("sign_method", "HMAC-SHA256")
            .header("t", t)
            .header("nonce", nonce)
        if (!isToken) rb.header("access_token", tok)
        if (method == "POST") rb.post(body.toRequestBody("application/json".toMediaType())) else rb.get()

        val text = Net.http.newCall(rb.build()).execute().use { it.body?.string().orEmpty() }
        val json = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw Exception("Tuya server je vratio neispravan odgovor")
        }
        if (!json.optBoolean("success", false)) {
            val code = json.optInt("code")
            if (code == 1010) tokenExp = 0L
            throw Exception(explain(code, json.optString("msg")))
        }
        return json
    }

    fun fetchDevices(cfg: TuyaCfg): List<Device> {
        val raw = mutableListOf<JSONObject>()
        try {
            var last = ""
            for (page in 0 until 10) {
                val q = (if (last.isEmpty()) "" else "last_row_key=$last&") + "size=100"
                val res = call(cfg, "GET", "/v1.0/iot-01/associated-users/devices?$q").optJSONObject("result") ?: break
                val arr = res.optJSONArray("devices") ?: JSONArray()
                for (i in 0 until arr.length()) raw.add(arr.getJSONObject(i))
                last = res.optString("last_row_key")
                if (!res.optBoolean("has_more", false) || last.isEmpty()) break
            }
        } catch (e: Exception) {
            if (cfg.uid.isBlank()) throw e
            raw.clear()
            val arr = call(cfg, "GET", "/v1.0/users/${cfg.uid}/devices").optJSONArray("result") ?: JSONArray()
            for (i in 0 until arr.length()) raw.add(arr.getJSONObject(i))
        }
        return raw.map { parse(cfg, it) }
    }

    private fun statusMap(cfg: TuyaCfg, o: JSONObject): Map<String, Any?> {
        var arr = o.optJSONArray("status")
        if (arr == null || arr.length() == 0) {
            arr = try {
                call(cfg, "GET", "/v1.0/devices/${o.getString("id")}/status").optJSONArray("result")
            } catch (e: Exception) {
                null
            }
        }
        val m = HashMap<String, Any?>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val s = arr.getJSONObject(i)
                m[s.getString("code")] = s.opt("value")
            }
        }
        return m
    }

    private fun Any?.num(): Double? = (this as? Number)?.toDouble()

    private fun f1(d: Double) = "%.1f".format(d).replace('.', ',')

    private fun parse(cfg: TuyaCfg, o: JSONObject): Device {
        val id = o.getString("id")
        val name = o.optString("name", "Tuya uređaj")
        val cat = o.optString("category")
        val online = o.optBoolean("online", true)
        val st = statusMap(cfg, o)
        val n = name.lowercase()

        val kind = when {
            cat in setOf("dj", "dd", "xdd", "fwd", "fwl", "dc", "tgq", "tyndj") -> Kind.LIGHT
            cat == "cz" || cat == "pc" -> Kind.PLUG
            cat in setOf("kg", "tdq") -> Kind.SWITCH
            cat == "mcs" -> if (n.contains("prozor") || n.contains("window")) Kind.WINDOW else Kind.DOOR
            cat == "sj" -> Kind.LEAK
            cat in setOf("wsdcg", "hjjcy", "pir") -> Kind.SENSOR
            cat in setOf("sp", "dghsxj") -> Kind.CAMERA
            else -> Kind.OTHER
        }

        val swCode = listOf("switch_1", "switch", "switch_led").firstOrNull { st[it] is Boolean }
        val on = swCode?.let { st[it] as Boolean }

        var levelCode: String? = null
        var level: Int? = null
        var lMin = 1
        var lMax = 100
        if (kind == Kind.LIGHT) {
            val v2 = st["bright_value_v2"].num()
            val v1 = st["bright_value"].num()
            if (v2 != null) {
                levelCode = "bright_value_v2"; lMin = 10; lMax = 1000
                level = (v2 / 10).toInt().coerceIn(1, 100)
            } else if (v1 != null) {
                levelCode = "bright_value"; lMin = 25; lMax = 255
                level = (v1 * 100 / 255).toInt().coerceIn(1, 100)
            }
        }

        var alert = false
        val status: String = if (!online) {
            "Nije dostupno"
        } else when (kind) {
            Kind.LIGHT -> if (on == true) "Uključeno" + (level?.let { " · $it %" } ?: "") else "Isključeno"
            Kind.PLUG -> if (on == true) {
                st["cur_power"].num()?.let { "Troši ${f1(it / 10)} W" } ?: "Uključeno"
            } else "Isključeno"
            Kind.SWITCH, Kind.OTHER -> when (on) {
                true -> "Uključeno"
                false -> "Isključeno"
                null -> ""
            }
            Kind.DOOR, Kind.WINDOW -> {
                val open = st["doorcontact_state"] as? Boolean == true
                if (kind == Kind.WINDOW && open) alert = true
                if (open) "Otvoreno" else "Zatvoreno"
            }
            Kind.LEAK -> {
                val wet = st["watersensor_state"]?.toString() == "alarm"
                if (wet) alert = true
                if (wet) "Curi voda" else "Suho"
            }
            Kind.SENSOR -> {
                val temp = (st["va_temperature"].num() ?: st["temp_current"].num())?.let { it / 10 }
                val hum = st["va_humidity"].num() ?: st["humidity_value"].num()
                listOfNotNull(temp?.let { f1(it) + " °C" }, hum?.let { "${it.toInt()} %" }).joinToString(" · ")
            }
            Kind.CAMERA -> "Slika uživo je u Tuya/LSC aplikaciji"
        }

        return Device(
            id = "tuya:$id",
            name = name,
            brand = "Tuya / LSC",
            kind = kind,
            source = Source.TUYA,
            online = online,
            on = on,
            level = level,
            status = status,
            alert = alert,
            switchCode = swCode,
            levelCode = levelCode,
            levelMin = lMin,
            levelMax = lMax,
        )
    }

    private fun command(cfg: TuyaCfg, deviceId: String, code: String, valueJson: String) {
        val body = """{"commands":[{"code":"$code","value":$valueJson}]}"""
        call(cfg, "POST", "/v1.0/devices/$deviceId/commands", body)
    }

    fun setSwitch(cfg: TuyaCfg, deviceId: String, code: String, value: Boolean) =
        command(cfg, deviceId.removePrefix("tuya:"), code, value.toString())

    fun setLevel(cfg: TuyaCfg, d: Device, percent: Int) {
        val code = d.levelCode ?: return
        val raw = (percent * d.levelMax / 100).coerceIn(d.levelMin, d.levelMax)
        command(cfg, d.id.removePrefix("tuya:"), code, raw.toString())
    }
}
