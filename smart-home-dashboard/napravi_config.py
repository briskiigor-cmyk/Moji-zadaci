"""
Automatski napravi config.json iz datoteka koje stvara tinytuya wizard.

Prije ovoga pokrenite (u ovoj mapi):
    python -m tinytuya wizard
To stvara tinytuya.json (API ključevi), devices.json (uređaji i local_key)
i snapshot.json (IP adrese pronađene na mreži).

Zatim:
    python napravi_config.py
"""

import json
import os
import re
import sys
import unicodedata

BASE = os.path.dirname(os.path.abspath(__file__))


def load(name):
    p = os.path.join(BASE, name)
    if not os.path.exists(p):
        return None
    with open(p, encoding="utf-8") as f:
        return json.load(f)


creds = load("tinytuya.json") or {}
devices = load("devices.json")
snapshot = load("snapshot.json") or {}

if not devices:
    sys.exit("Nema devices.json. Prvo pokrenite:  python -m tinytuya wizard")

ips = {d.get("id"): d for d in snapshot.get("devices", [])}

# Tuya kategorije uređaja
LIGHTS = {"dj", "dd", "xdd", "fwd", "fsd", "tgq", "tgkg", "kg", "cz", "pc", "dc", "tyndj"}
SENSORS = {"sj"}
CAMERAS = {"sp"}


def slug(name, used):
    ascii_name = unicodedata.normalize("NFKD", name.lower().replace("đ", "d")).encode("ascii", "ignore").decode()
    s = re.sub(r"[^a-z0-9]+", "-", ascii_name).strip("-") or "uredaj"
    base, i = s, 2
    while s in used:
        s, i = f"{base}-{i}", i + 1
    used.add(s)
    return s


used = set()
cfg = {
    "host": "127.0.0.1",
    "port": 8080,
    "cloud_poll_seconds": 30,
    "cloud": {
        "region": creds.get("apiRegion", "eu"),
        "api_key": creds.get("apiKey", ""),
        "api_secret": creds.get("apiSecret", ""),
    },
    "lights": [],
    "sensors": [],
    "cameras": [],
}
skipped = []

for d in devices:
    cat = d.get("category", "")
    name = d.get("name") or d.get("product_name") or d["id"]
    snap = ips.get(d["id"], {})
    entry = {"id": slug(name, used), "name": name, "device_id": d["id"]}
    if cat in LIGHTS:
        ip = snap.get("ip") or d.get("ip")
        # pod-uređaji (npr. Zigbee preko gatewaya) idu preko clouda
        if ip and d.get("key") and not d.get("sub"):
            entry.update(ip=ip, local_key=d["key"], version=str(snap.get("ver") or d.get("version") or "3.3"))
        cfg["lights"].append(entry)
    elif cat in SENSORS:
        cfg["sensors"].append(entry)
    elif cat in CAMERAS:
        cfg["cameras"].append(entry)
    else:
        skipped.append(f"{name} ({cat or 'nepoznato'})")

out = os.path.join(BASE, "config.json")
with open(out, "w", encoding="utf-8") as f:
    json.dump(cfg, f, ensure_ascii=False, indent=2)

print(f"Spremljeno: {out}")
print(f"  Svjetla/utičnice: {len(cfg['lights'])}  (lokalno: {sum(1 for l in cfg['lights'] if 'ip' in l)})")
print(f"  Senzori vode:     {len(cfg['sensors'])}")
print(f"  Kamere:           {len(cfg['cameras'])}")
if skipped:
    print("  Preskočeno (nije podržano u dashboardu): " + ", ".join(skipped))
if not cfg["cloud"]["api_key"]:
    print("  UPOZORENJE: nema Tuya cloud ključeva - senzori i kamere neće raditi.")
