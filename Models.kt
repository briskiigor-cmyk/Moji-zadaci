package com.pametnidom

enum class Kind(val label: String) {
    LIGHT("Lampa"),
    PLUG("Utičnica"),
    SWITCH("Prekidač"),
    CAMERA("Kamera"),
    DOOR("Vrata"),
    WINDOW("Prozor"),
    LEAK("Voda"),
    SENSOR("Senzor"),
    OTHER("Uređaj"),
}

enum class Source { TUYA, TAPO }

data class Device(
    val id: String,
    val name: String,
    val brand: String,
    val kind: Kind,
    val source: Source,
    val online: Boolean = true,
    val on: Boolean? = null,
    val level: Int? = null,
    val status: String = "",
    val alert: Boolean = false,
    val rtsp: String? = null,
    val switchCode: String? = null,
    val levelCode: String? = null,
    val levelMin: Int = 1,
    val levelMax: Int = 100,
)

enum class Filter(val label: String) {
    ALL("Sve"),
    LIGHTS("Svjetla"),
    PLUGS("Utičnice"),
    SENSORS("Senzori"),
    CAMERAS("Kamere"),
}

fun Filter.matches(d: Device): Boolean = when (this) {
    Filter.ALL -> true
    Filter.LIGHTS -> d.kind == Kind.LIGHT
    Filter.PLUGS -> d.kind == Kind.PLUG || d.kind == Kind.SWITCH
    Filter.SENSORS -> d.kind == Kind.DOOR || d.kind == Kind.WINDOW || d.kind == Kind.LEAK || d.kind == Kind.SENSOR
    Filter.CAMERAS -> d.kind == Kind.CAMERA
}

/** kind: "plug", "light" ili "camera" */
data class TapoCfg(val name: String, val ip: String, val kind: String)

data class TuyaCfg(val region: String, val id: String, val secret: String, val uid: String)
