package com.pametnidom

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
private fun Section(title: String, hint: String = "") {
    val sk = LocalSkin.current
    Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        T(title, size = 16.sp, weight = FontWeight.SemiBold, color = sk.accent)
        if (hint.isNotBlank()) T(hint, size = 12.sp, color = sk.muted)
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
    onChange: (String) -> Unit,
) {
    val sk = LocalSkin.current
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { T(label, size = 13.sp, color = sk.muted) },
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = modifier.fillMaxWidth(),
        shape = sk.shape,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = sk.fg, unfocusedTextColor = sk.fg,
            focusedBorderColor = sk.accent, unfocusedBorderColor = sk.line,
            cursorColor = sk.accent,
        ),
    )
}

@Composable
fun SettingsDialog(prefs: Prefs, onClose: () -> Unit, onSaved: () -> Unit) {
    val sk = LocalSkin.current
    var city by remember { mutableStateOf(prefs.city) }
    var region by remember { mutableStateOf(prefs.tuyaRegion) }
    var tId by remember { mutableStateOf(prefs.tuyaId) }
    var tSecret by remember { mutableStateOf(prefs.tuyaSecret) }
    var tUid by remember { mutableStateOf(prefs.tuyaUid) }
    var tapoUser by remember { mutableStateOf(prefs.tapoUser) }
    var tapoPass by remember { mutableStateOf(prefs.tapoPass) }
    var camUser by remember { mutableStateOf(prefs.camUser) }
    var camPass by remember { mutableStateOf(prefs.camPass) }
    val rows = remember { mutableStateListOf<TapoCfg>().also { it.addAll(prefs.tapoDevices) } }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.92f)
                .background(sk.bg, sk.shape)
                .card()
                .padding(20.dp),
        ) {
            T("Postavke", size = 22.sp, weight = FontWeight.SemiBold)
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Section("Grad za vrijeme", "Npr. Sarajevo, Zagreb, Berlin. Koristi se besplatni Open-Meteo.")
                Field("Grad", city) { city = it }

                Section("Tuya i LSC", "Podaci iz Tuya Cloud projekta na iot.tuya.com (vidi INSTALACIJA.md).")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("eu" to "Evropa", "us" to "Amerika", "in" to "Indija", "cn" to "Kina")) { (id, name) ->
                        Chip(name, region == id, { region = id })
                    }
                }
                Field("Access ID", tId) { tId = it }
                Field("Access Secret", tSecret, secret = true) { tSecret = it }
                Field("UID (nije obavezno)", tUid) { tUid = it }

                Section("Tapo račun", "Isti email i lozinka kao u Tapo aplikaciji. Koristi se za utičnice i žarulje.")
                Field("Tapo email", tapoUser) { tapoUser = it }
                Field("Tapo lozinka", tapoPass, secret = true) { tapoPass = it }

                Section("Tapo kamere", "Camera Account iz Tapo aplikacije (Postavke kamere, Napredno).")
                Field("Camera Account korisnik", camUser) { camUser = it }
                Field("Camera Account lozinka", camPass, secret = true) { camPass = it }

                Section("Tapo uređaji", "Upiši IP adresu svakog uređaja (vidi je u Tapo aplikaciji ili na routeru).")
                rows.forEachIndexed { i, r ->
                    Column(
                        Modifier.fillMaxWidth().card().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Field("Naziv", r.name) { rows[i] = r.copy(name = it) }
                        Field("IP adresa", r.ip) { rows[i] = r.copy(ip = it) }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf("plug" to "Utičnica", "light" to "Lampa", "camera" to "Kamera").forEach { (k, n) ->
                                Chip(n, r.kind == k, { rows[i] = r.copy(kind = k) })
                            }
                            IconButton(onClick = { rows.removeAt(i) }) {
                                Icon(Icons.Default.Delete, "Obriši", tint = sk.muted)
                            }
                        }
                    }
                }
                TextButton(onClick = { rows.add(TapoCfg("", "", "plug")) }) {
                    Icon(Icons.Default.Add, null, tint = sk.accent)
                    T("  Dodaj Tapo uređaj", color = sk.accent)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onClose) { T("Zatvori", color = sk.muted) }
                Button(
                    onClick = {
                        prefs.city = city.trim()
                        prefs.lat = null
                        prefs.lon = null
                        prefs.tuyaRegion = region
                        prefs.tuyaId = tId.trim()
                        prefs.tuyaSecret = tSecret.trim()
                        prefs.tuyaUid = tUid.trim()
                        prefs.tapoUser = tapoUser.trim()
                        prefs.tapoPass = tapoPass
                        prefs.camUser = camUser.trim()
                        prefs.camPass = camPass
                        prefs.tapoDevices = rows
                            .filter { it.ip.isNotBlank() }
                            .map { it.copy(ip = it.ip.trim(), name = it.name.ifBlank { "Tapo " + it.ip.trim() }) }
                        onSaved()
                    },
                    shape = sk.shape,
                    colors = ButtonDefaults.buttonColors(containerColor = sk.accent, contentColor = sk.accentInk),
                ) {
                    T("Spremi", color = sk.accentInk, weight = FontWeight.SemiBold)
                }
            }
        }
    }
}
