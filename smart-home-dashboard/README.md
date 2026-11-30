# Pametni dom – dashboard za LSC Smart Connect

LSC Smart Connect (Action) uređaji rade na **Tuya** platformi. Preglednik ne može izravno
razgovarati s njima, pa mali Python poslužitelj (`server.py`) radi kao posrednik:

| Uređaj | Kako se spaja | Napomena |
|---|---|---|
| Žarulje, LED trake, utičnice | **lokalno** preko Wi-Fi mreže (IP + `local_key`) | brzo, radi i bez interneta |
| Senzori vode | Tuya **cloud** | baterijski senzori spavaju pa ne odgovaraju lokalno; status se osvježava svakih 30 s |
| Kamere | Tuya **cloud** (HLS video) | treba uključiti uslugu *IoT Video Live Stream* (korak 3) |

Ako `index.html` otvorite dvoklikom, i dalje radi **simulacija** (oznaka „Simulacija” u naslovu).
Preko poslužitelja (`http://localhost:8080`) prikazuju se pravi uređaji (oznaka „Uživo”).

---

## 1. Instalirajte Python i tinytuya (jednom)

U Windows Terminalu:

```powershell
winget install Python.Python.3.12
```

Zatvorite i ponovno otvorite terminal, pa:

```powershell
pip install tinytuya
```

## 2. Tuya developer račun (besplatno)

1. Otvorite **https://platform.tuya.com** i registrirajte se.
2. **Cloud → Development → Create Cloud Project**
   - *Development Method:* **Smart Home**
   - *Data Center:* **Central Europe Data Center**
3. Nakon stvaranja projekta zapišite **Access ID** i **Access Secret** (kartica *Overview*).

## 3. Uključite potrebne API usluge

U projektu → **Service API → Go to Authorize** i dodajte:

- **IoT Core**
- **Authorization Token Management**
- **Smart Home Basic Service**
- **IoT Video Live Stream** (samo ako želite kamere)

> IoT Core je besplatan, ali Tuya ga daje kao „trial” koji povremeno istekne.
> Kad se to dogodi, u *Cloud → Cloud Services → IoT Core* besplatno ga produžite.

## 4. Povežite svoju aplikaciju s projektom

U projektu → **Devices → Link App Account → Add App Account** pojavit će se QR kôd.

- U aplikaciji **LSC Smart Connect** idite na *Ja / Me* i dodirnite ikonu za skeniranje (gore desno), pa skenirajte QR kôd.
- **Ako LSC aplikacija ne prihvati kôd:** instalirajte aplikaciju **Smart Life**, uklonite uređaje iz LSC aplikacije
  i ponovno ih dodajte u Smart Life (to su isti Tuya uređaji i rade jednako). Zatim skenirajte QR kôd iz Smart Life aplikacije.

Nakon povezivanja svi vaši uređaji trebaju se pojaviti na popisu u Tuya projektu.

## 5. Preuzmite ključeve uređaja

U mapi `smart-home-dashboard` otvorite terminal i pokrenite:

```powershell
python -m tinytuya wizard
```

Upišite Access ID, Access Secret, ID bilo kojeg uređaja (s popisa u Tuya projektu) i regiju **eu**.
Na pitanje treba li skenirati mrežu odgovorite **Y** (tako se pronađu IP adrese).

Nastanu datoteke `tinytuya.json`, `devices.json` i `snapshot.json`.

## 6. Napravite config.json

```powershell
python napravi_config.py
```

Skripta sama razvrsta uređaje (svjetla, senzori vode, kamere). U `config.json` možete promijeniti nazive
(`"name"`) ili obrisati uređaje koje ne želite na dashboardu.

## 7. Pokrenite dashboard

```powershell
python server.py
```

Otvorite **http://localhost:8080** u pregledniku.

---

## Rješavanje problema

- **Svjetlo piše „Nedostupno”** – provjerite je li upaljeno na struju. Ako mu se promijenila IP adresa,
  ponovno pokrenite `python -m tinytuya scan` i ispravite `"ip"` u `config.json`.
  Savjet: u routeru uređajima dodijelite **fiksnu IP adresu** (DHCP rezervacija).
- **Svjetlo ne reagira nakon ponovnog uparivanja** – uparivanjem se mijenja `local_key`. Ponovite korake 5 i 6.
- **„Cloud greška: … not subscribed”** – nije uključena neka usluga iz koraka 3.
- **Kamera ne prikazuje sliku** – Tuya daje privremeni link koji vrijedi nekoliko minuta. Dashboard ga sam obnavlja;
  ako preglednik ipak ne prikazuje video, kliknite **Otvori link** i otvorite ga u VLC-u.
  LSC kamere uglavnom nemaju RTSP, pa je cloud stream jedina opcija bez mijenjanja firmvera.
- **Svjetlo bez IP adrese u config.json** – radit će preko clouda (sporije, ovisi o internetu).

## Sigurnost

- `config.json`, `devices.json` i `tinytuya.json` sadrže **tajne ključeve** – nikad ih ne objavljujte
  (već su u `.gitignore`).
- Poslužitelj je po zadanim postavkama dostupan samo na ovom računalu. Ako ga želite otvarati s mobitela na
  kućnoj mreži, u `config.json` postavite `"host": "0.0.0.0"` i otvorite `http://IP-RAČUNALA:8080`.
  **Nemojte ga otvarati prema internetu** – dashboard nema lozinku.
