package com.pametnidom

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DashboardViewModel(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    private val tuya = TuyaClient()

    data class UiState(
        val skinId: String,
        val tuyaDevices: List<Device> = emptyList(),
        val tapoDevices: List<Device> = emptyList(),
        val weather: Weather? = null,
        val weatherNote: String = "",
        val filter: Filter = Filter.ALL,
        val errors: Map<String, String> = emptyMap(),
        val showSettings: Boolean = false,
        val camera: Device? = null,
    ) {
        val devices: List<Device> get() = tuyaDevices + tapoDevices
    }

    private val _state = MutableStateFlow(
        UiState(
            skinId = prefs.skin,
            showSettings = prefs.tuyaCfg() == null && prefs.tapoDevices.isEmpty(),
        ),
    )
    val state: StateFlow<UiState> = _state

    init {
        // Tuya: svakih 90 s (Tuya Cloud ima mjesečno ograničenje poziva)
        viewModelScope.launch(Dispatchers.IO) { while (true) { loadTuya(); delay(90_000) } }
        // Tapo: lokalno, svakih 20 s
        viewModelScope.launch(Dispatchers.IO) { while (true) { loadTapo(); delay(20_000) } }
        // Vrijeme: svakih 30 min
        viewModelScope.launch(Dispatchers.IO) { while (true) { loadWeather(); delay(30 * 60_000L) } }
    }

    private fun setError(key: String, msg: String?) {
        _state.update { it.copy(errors = if (msg == null) it.errors - key else it.errors + (key to msg)) }
    }

    private fun loadTuya() {
        val cfg = prefs.tuyaCfg()
        if (cfg == null) {
            _state.update { it.copy(tuyaDevices = emptyList()) }
            setError("Tuya", null)
            return
        }
        try {
            val list = tuya.fetchDevices(cfg)
            _state.update { it.copy(tuyaDevices = list) }
            setError("Tuya", null)
        } catch (e: Exception) {
            setError("Tuya", e.message ?: "nepoznata greška")
        }
    }

    private suspend fun loadTapo() {
        val cfgs = prefs.tapoDevices
        if (cfgs.isEmpty()) {
            _state.update { it.copy(tapoDevices = emptyList(), errors = it.errors.filterKeys { k -> !k.startsWith("Tapo") }) }
            return
        }
        val user = prefs.tapoUser
        val pass = prefs.tapoPass
        val errs = mutableMapOf<String, String>()
        val list = coroutineScope {
            cfgs.map { c ->
                async(Dispatchers.IO) {
                    try {
                        if (c.kind == "camera") Tapo.camera(c, prefs.camUser, prefs.camPass) else Tapo.read(c, user, pass)
                    } catch (e: Exception) {
                        synchronized(errs) { errs["Tapo ${c.name}"] = e.message ?: "greška" }
                        Device(
                            id = "tapo:${c.ip}", name = c.name, brand = "Tapo",
                            kind = when (c.kind) { "light" -> Kind.LIGHT; "camera" -> Kind.CAMERA; else -> Kind.PLUG },
                            source = Source.TAPO, online = false, status = "Nije dostupno",
                        )
                    }
                }
            }.awaitAll()
        }
        _state.update {
            it.copy(tapoDevices = list, errors = it.errors.filterKeys { k -> !k.startsWith("Tapo") } + errs)
        }
    }

    private fun loadWeather() {
        val city = prefs.city
        if (city.isBlank()) {
            _state.update { it.copy(weather = null, weatherNote = "Upiši grad u postavkama za vrijeme") }
            return
        }
        try {
            var lat = prefs.lat
            var lon = prefs.lon
            if (lat == null || lon == null) {
                val g = WeatherApi.geocode(city) ?: throw Exception("grad \"$city\" nije pronađen")
                lat = g.first
                lon = g.second
                prefs.lat = lat
                prefs.lon = lon
            }
            val w = WeatherApi.fetch(lat!!, lon!!)
            _state.update { it.copy(weather = w, weatherNote = "") }
        } catch (e: Exception) {
            _state.update { it.copy(weatherNote = "Vrijeme: " + (e.message ?: "greška")) }
        }
    }

    fun refreshAll() {
        viewModelScope.launch(Dispatchers.IO) { loadTuya() }
        viewModelScope.launch(Dispatchers.IO) { loadTapo() }
        viewModelScope.launch(Dispatchers.IO) { loadWeather() }
    }

    private fun patch(id: String, f: (Device) -> Device) {
        _state.update { s ->
            s.copy(
                tuyaDevices = s.tuyaDevices.map { if (it.id == id) f(it) else it },
                tapoDevices = s.tapoDevices.map { if (it.id == id) f(it) else it },
            )
        }
    }

    private fun tapoCfg(d: Device): TapoCfg =
        prefs.tapoDevices.first { "tapo:${it.ip}" == d.id }

    fun toggle(d: Device) {
        val newOn = d.on != true
        patch(d.id) { it.copy(on = newOn, status = if (newOn) "Uključeno" else "Isključeno") }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                when (d.source) {
                    Source.TUYA -> tuya.setSwitch(prefs.tuyaCfg()!!, d.id, d.switchCode!!, newOn)
                    Source.TAPO -> Tapo.setOn(tapoCfg(d), prefs.tapoUser, prefs.tapoPass, newOn)
                }
                setError(d.name, null)
                delay(1500)
            } catch (e: Exception) {
                setError(d.name, e.message ?: "naredba nije uspjela")
            }
            if (d.source == Source.TUYA) loadTuya() else loadTapo()
        }
    }

    fun setLevel(d: Device, percent: Int) {
        patch(d.id) { it.copy(level = percent, status = "Uključeno · $percent %") }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                when (d.source) {
                    Source.TUYA -> tuya.setLevel(prefs.tuyaCfg()!!, d, percent)
                    Source.TAPO -> Tapo.setLevel(tapoCfg(d), prefs.tapoUser, prefs.tapoPass, percent)
                }
                setError(d.name, null)
            } catch (e: Exception) {
                setError(d.name, e.message ?: "naredba nije uspjela")
            }
        }
    }

    fun setSkin(id: String) {
        prefs.skin = id
        _state.update { it.copy(skinId = id) }
    }

    fun setFilter(f: Filter) {
        _state.update { it.copy(filter = f) }
    }

    fun openSettings(open: Boolean) {
        _state.update { it.copy(showSettings = open) }
    }

    fun openCamera(d: Device?) {
        _state.update { it.copy(camera = d) }
    }

    fun settingsSaved() {
        Tapo.reset()
        _state.update { it.copy(showSettings = false, weather = null, errors = emptyMap()) }
        refreshAll()
    }
}
