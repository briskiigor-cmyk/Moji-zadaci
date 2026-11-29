package com.pametnidom

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Lokalno upravljanje Tapo uređajima u istoj WiFi mreži (KLAP protokol novijih firmwarea).
 * Ovo je neslužbeni protokol: firmware update ga može promijeniti.
 */
object Tapo {
    private val http = Net.http.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    private class Resp(val code: Int, val bytes: ByteArray, val cookie: String?)
    private class Klap(val cookie: String, val key: ByteArray, val iv: ByteArray, val sig: ByteArray, var seq: Int)
    private class Expired : Exception()

    private val sessions = ConcurrentHashMap<String, Klap>()
    private val locks = ConcurrentHashMap<String, Any>()

    fun reset() {
        sessions.clear()
    }

    private fun post(url: String, body: ByteArray, cookie: String?): Resp {
        val rb = Request.Builder().url(url).post(body.toRequestBody("application/octet-stream".toMediaType()))
        if (cookie != null) rb.header("Cookie", cookie)
        http.newCall(rb.build()).execute().use { r ->
            val c = r.headers("Set-Cookie").firstOrNull { it.startsWith("TP_SESSIONID") }?.substringBefore(';')
            return Resp(r.code, r.body?.bytes() ?: ByteArray(0), c)
        }
    }

    private fun handshake(ip: String, user: String, pass: String): Klap {
        val local = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val r1 = post("http://$ip/app/handshake1", local, null)
        val cookie = r1.cookie
        if (r1.code != 200 || r1.bytes.size < 48 || cookie == null) {
            throw IOException("Tapo $ip: handshake nije uspio (HTTP ${r1.code}). Provjeri IP adresu i da je firmware ažuriran.")
        }
        val remote = r1.bytes.copyOfRange(0, 16)
        val serverHash = r1.bytes.copyOfRange(16, 48)
        val auth = Crypto.sha256(Crypto.sha1(user.toByteArray()), Crypto.sha1(pass.toByteArray()))
        val expected = Crypto.sha256(local, remote, auth)
        if (!expected.contentEquals(serverHash)) throw IOException("Pogrešan Tapo email ili lozinka")

        val r2 = post("http://$ip/app/handshake2", Crypto.sha256(remote, local, auth), cookie)
        if (r2.code != 200) throw IOException("Tapo $ip: prijava nije uspjela (HTTP ${r2.code})")

        val key = Crypto.sha256("lsk".toByteArray(), local, remote, auth).copyOfRange(0, 16)
        val ivFull = Crypto.sha256("iv".toByteArray(), local, remote, auth)
        val iv = ivFull.copyOfRange(0, 12)
        val seq = ByteBuffer.wrap(ivFull, 28, 4).int
        val sig = Crypto.sha256("ldk".toByteArray(), local, remote, auth).copyOfRange(0, 28)
        return Klap(cookie, key, iv, sig, seq)
    }

    private fun aes(mode: Int, s: Klap, seqBytes: ByteArray, data: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
        c.init(mode, SecretKeySpec(s.key, "AES"), IvParameterSpec(s.iv + seqBytes))
        return c.doFinal(data)
    }

    private fun exec(ip: String, s: Klap, json: String): JSONObject {
        s.seq += 1
        val seqBytes = ByteBuffer.allocate(4).putInt(s.seq).array()
        val enc = aes(Cipher.ENCRYPT_MODE, s, seqBytes, json.toByteArray())
        val signature = Crypto.sha256(s.sig, seqBytes, enc)
        val resp = post("http://$ip/app/request?seq=${s.seq}", signature + enc, s.cookie)
        if (resp.code == 403) throw Expired()
        if (resp.code != 200) throw IOException("Tapo $ip: HTTP ${resp.code}")
        if (resp.bytes.size <= 32) throw IOException("Tapo $ip: prazan odgovor")
        val plain = try {
            aes(Cipher.DECRYPT_MODE, s, seqBytes, resp.bytes.copyOfRange(32, resp.bytes.size))
        } catch (e: Exception) {
            throw Expired()
        }
        val out = JSONObject(String(plain))
        val err = out.optInt("error_code", 0)
        if (err == 9999) throw Expired()
        if (err != 0) throw IOException("Tapo $ip: greška $err")
        return out
    }

    private fun send(ip: String, user: String, pass: String, json: String): JSONObject {
        if (user.isBlank() || pass.isBlank()) throw IOException("Upiši Tapo email i lozinku u postavkama")
        val lock = locks.getOrPut(ip) { Any() }
        synchronized(lock) {
            for (attempt in 0 until 2) {
                val s = sessions[ip] ?: handshake(ip, user, pass).also { sessions[ip] = it }
                try {
                    return exec(ip, s, json)
                } catch (e: Expired) {
                    sessions.remove(ip)
                }
            }
        }
        throw IOException("Tapo $ip: sesija nije uspostavljena")
    }

    private fun kindOf(c: TapoCfg) = when (c.kind) {
        "light" -> Kind.LIGHT
        "camera" -> Kind.CAMERA
        else -> Kind.PLUG
    }

    fun camera(c: TapoCfg, camUser: String, camPass: String): Device {
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        val url = if (camUser.isBlank()) null else "rtsp://${enc(camUser)}:${enc(camPass)}@${c.ip}:554/stream1"
        return Device(
            id = "tapo:${c.ip}",
            name = c.name,
            brand = "Tapo",
            kind = Kind.CAMERA,
            source = Source.TAPO,
            status = if (url == null) "Upiši Camera Account u postavkama" else "Dodirni za sliku uživo",
            rtsp = url,
        )
    }

    fun read(c: TapoCfg, user: String, pass: String): Device {
        val info = send(c.ip, user, pass, """{"method":"get_device_info"}""").getJSONObject("result")
        val on = info.optBoolean("device_on", false)
        val level = if (info.has("brightness")) info.optInt("brightness") else null
        val kind = kindOf(c)
        var watts: Double? = null
        if (kind == Kind.PLUG && info.optString("model").startsWith("P11")) {
            try {
                val e = send(c.ip, user, pass, """{"method":"get_energy_usage"}""").getJSONObject("result")
                watts = e.optDouble("current_power") / 1000.0
            } catch (e: Exception) {
                // nije svaka utičnica mjeri potrošnju
            }
        }
        val status = when {
            !on -> "Isključeno"
            kind == Kind.LIGHT -> "Uključeno" + (level?.let { " · $it %" } ?: "")
            watts != null && !watts.isNaN() -> "Troši " + "%.1f".format(watts).replace('.', ',') + " W"
            else -> "Uključeno"
        }
        return Device(
            id = "tapo:${c.ip}",
            name = c.name,
            brand = "Tapo",
            kind = kind,
            source = Source.TAPO,
            on = on,
            level = if (kind == Kind.LIGHT) level else null,
            status = status,
        )
    }

    fun setOn(c: TapoCfg, user: String, pass: String, on: Boolean) {
        send(c.ip, user, pass, """{"method":"set_device_info","params":{"device_on":$on}}""")
    }

    fun setLevel(c: TapoCfg, user: String, pass: String, percent: Int) {
        send(c.ip, user, pass, """{"method":"set_device_info","params":{"brightness":${percent.coerceIn(1, 100)}}}""")
    }
}
