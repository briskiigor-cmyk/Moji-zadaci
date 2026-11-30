"""
Lokalni poslužitelj za Smart Home dashboard (LSC Smart Connect / Tuya uređaji).

Pokretanje:
    pip install tinytuya
    python server.py
Zatim u pregledniku otvorite http://localhost:8080

Poslužitelj:
  - poslužuje index.html
  - čita config.json (popis uređaja)
  - svjetla upravlja lokalno (IP + local_key) ili preko Tuya clouda
  - senzore vode čita preko clouda (baterijski senzori spavaju pa ne odgovaraju lokalno)
  - za kamere traži HLS video stream od Tuya clouda
"""

import json
import os
import sys
import threading
import time
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse

try:
    import tinytuya
except ImportError:
    sys.exit("Nedostaje biblioteka tinytuya. Instalirajte je naredbom:  pip install tinytuya")

BASE = os.path.dirname(os.path.abspath(__file__))
CONFIG_PATH = os.path.join(BASE, "config.json")

if not os.path.exists(CONFIG_PATH):
    sys.exit("Nema config.json. Pokrenite 'python napravi_config.py' ili kopirajte config.example.json u config.json.")

with open(CONFIG_PATH, encoding="utf-8") as f:
    CONFIG = json.load(f)

HOST = CONFIG.get("host", "127.0.0.1")
PORT = int(CONFIG.get("port", 8080))
CLOUD_CACHE_S = int(CONFIG.get("cloud_poll_seconds", 30))
LOCAL_CACHE_S = 2

# ---------------------------------------------------------------- Tuya cloud
_cloud = None
_cloud_lock = threading.Lock()


def cloud():
    global _cloud
    c = CONFIG.get("cloud") or {}
    if not c.get("api_key") or not c.get("api_secret"):
        raise RuntimeError("Tuya cloud nije podešen (api_key / api_secret u config.json)")
    with _cloud_lock:
        if _cloud is None:
            _cloud = tinytuya.Cloud(
                apiRegion=c.get("region", "eu"),
                apiKey=c["api_key"],
                apiSecret=c["api_secret"],
            )
        return _cloud


def cloud_status(device_id):
    """Vraća rječnik {code: value} za uređaj iz clouda."""
    res = cloud().getstatus(device_id)
    if not res or not res.get("success"):
        raise RuntimeError(f"Cloud greška: {res.get('msg') if res else 'nema odgovora'}")
    return {item["code"]: item["value"] for item in res.get("result", [])}


def cloud_command(device_id, commands):
    res = cloud().sendcommand(device_id, {"commands": commands})
    if not res or not res.get("success"):
        raise RuntimeError(f"Cloud greška: {res.get('msg') if res else 'nema odgovora'}")


# ---------------------------------------------------------------- pomoćne
_cache = {}
_locks = {}


def cached(key, ttl, fn):
    lock = _locks.setdefault(key, threading.Lock())
    with lock:
        hit = _cache.get(key)
        if hit and time.time() - hit[0] < ttl:
            return hit[1]
        val = fn()
        _cache[key] = (time.time(), val)
        return val


def invalidate(key):
    _cache.pop(key, None)


def is_local(dev):
    return bool(dev.get("ip") and dev.get("local_key"))


def local_device(dev):
    d = tinytuya.Device(
        dev["device_id"],
        address=dev["ip"],
        local_key=dev["local_key"],
        version=float(dev.get("version", 3.3)),
        connection_timeout=3,
    )
    d.set_socketRetryLimit(1)
    return d


def find(kind, dev_id):
    for dev in CONFIG.get(kind, []):
        if dev["id"] == dev_id:
            return dev
    raise KeyError(dev_id)


# ---------------------------------------------------------------- svjetla
# Tuya žarulje dolaze u dvije "generacije", a utičnice/prekidači nemaju dimanje:
#   v2:  DP 20 = uključeno, DP 22 = jačina 10-1000   (cloud: switch_led, bright_value_v2)
#   v1:  DP 1  = uključeno, DP 3  = jačina 25-255    (cloud: switch_led, bright_value)
#   plug: DP 1 = uključeno                           (cloud: switch_1 / switch)

def _pct(raw, lo, hi):
    return max(1, min(100, round((raw - lo) * 100 / (hi - lo))))


def _raw(pct, lo, hi):
    return int(lo + (hi - lo) * pct / 100)


def light_status(dev):
    if is_local(dev):
        data = local_device(dev).status()
        if not data or "dps" not in data:
            raise RuntimeError((data or {}).get("Error", "uređaj ne odgovara"))
        dps = data["dps"]
        if "20" in dps:
            return {"on": bool(dps["20"]), "level": _pct(dps.get("22", 1000), 10, 1000), "dimmable": True}
        if "3" in dps and isinstance(dps.get("3"), int):
            return {"on": bool(dps.get("1")), "level": _pct(dps["3"], 25, 255), "dimmable": True}
        return {"on": bool(dps.get("1")), "level": 100, "dimmable": False}

    st = cloud_status(dev["device_id"])
    if "bright_value_v2" in st:
        return {"on": bool(st.get("switch_led")), "level": _pct(st["bright_value_v2"], 10, 1000), "dimmable": True}
    if "bright_value" in st:
        return {"on": bool(st.get("switch_led")), "level": _pct(st["bright_value"], 25, 255), "dimmable": True}
    for code in ("switch_led", "switch_1", "switch"):
        if code in st:
            return {"on": bool(st[code]), "level": 100, "dimmable": False}
    raise RuntimeError("nepoznat tip svjetla")


def light_set(dev, on=None, level=None):
    if is_local(dev):
        d = local_device(dev)
        dps = (d.status() or {}).get("dps", {})
        values = {}
        if "20" in dps:
            if on is not None:
                values["20"] = on
            if level is not None:
                values["22"] = _raw(level, 10, 1000)
        elif "3" in dps and isinstance(dps.get("3"), int):
            if on is not None:
                values["1"] = on
            if level is not None:
                values["3"] = _raw(level, 25, 255)
        elif on is not None:
            values["1"] = on
        if values:
            d.set_multiple_values(values)
        return

    st = cloud_status(dev["device_id"])
    cmds = []
    if "bright_value_v2" in st or "bright_value" in st:
        if on is not None:
            cmds.append({"code": "switch_led", "value": on})
        if level is not None:
            if "bright_value_v2" in st:
                cmds.append({"code": "bright_value_v2", "value": _raw(level, 10, 1000)})
            else:
                cmds.append({"code": "bright_value", "value": _raw(level, 25, 255)})
    elif on is not None:
        code = next((c for c in ("switch_led", "switch_1", "switch") if c in st), "switch_1")
        cmds.append({"code": code, "value": on})
    if cmds:
        cloud_command(dev["device_id"], cmds)


# ---------------------------------------------------------------- senzori vode
def _is_alarm(v):
    return v in (True, "1", "alarm", 1)


def sensor_status(dev):
    if is_local(dev) and not dev.get("battery", True):
        dps = (local_device(dev).status() or {}).get("dps", {})
        if not dps:
            raise RuntimeError("uređaj ne odgovara")
        return {"leak": _is_alarm(dps.get("1")), "battery": dps.get("4")}

    st = cloud_status(dev["device_id"])
    leak = _is_alarm(st.get("watersensor_state"))
    battery = st.get("battery_percentage")
    if battery is None and "battery_state" in st:
        battery = {"low": "niska", "middle": "srednja", "high": "puna"}.get(st["battery_state"], st["battery_state"])
    return {"leak": leak, "battery": battery}


# ---------------------------------------------------------------- kamere
def camera_stream(dev):
    """Traži od Tuya clouda privremeni HLS link (vrijedi nekoliko minuta)."""
    if dev.get("stream_url"):
        return {"url": dev["stream_url"]}
    res = cloud().cloudrequest(
        f"/v1.0/devices/{dev['device_id']}/stream/actions/allocate",
        action="POST",
        post={"type": "hls"},
    )
    if not res or not res.get("success"):
        raise RuntimeError(f"Cloud greška: {res.get('msg') if res else 'nema odgovora'}")
    return {"url": res["result"]["url"]}


# ---------------------------------------------------------------- HTTP
def safe(fn, *a):
    try:
        return fn(*a)
    except Exception as e:  # uređaj nedostupan ne smije srušiti cijeli dashboard
        return {"error": str(e)}


class Handler(SimpleHTTPRequestHandler):
    def __init__(self, *a, **kw):
        super().__init__(*a, directory=BASE, **kw)

    def log_message(self, fmt, *args):
        if "/api/status" not in str(args[0] if args else ""):
            super().log_message(fmt, *args)

    def send_json(self, data, code=200):
        body = json.dumps(data, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        path = urlparse(self.path).path
        if path == "/api/config":
            pick = lambda kind: [{"id": d["id"], "name": d["name"]} for d in CONFIG.get(kind, [])]
            return self.send_json({"cameras": pick("cameras"), "sensors": pick("sensors"), "lights": pick("lights")})
        if path == "/api/status":
            out = {"lights": {}, "sensors": {}}
            for d in CONFIG.get("lights", []):
                ttl = LOCAL_CACHE_S if is_local(d) else CLOUD_CACHE_S
                out["lights"][d["id"]] = safe(cached, "L" + d["id"], ttl, lambda d=d: light_status(d))
            for d in CONFIG.get("sensors", []):
                out["sensors"][d["id"]] = safe(cached, "S" + d["id"], CLOUD_CACHE_S, lambda d=d: sensor_status(d))
            return self.send_json(out)
        if path.startswith("/api/") or path.endswith(".json") or path.endswith(".py"):
            return self.send_error(404)  # ne poslužuj config.json s ključevima
        return super().do_GET()

    def do_POST(self):
        path = urlparse(self.path).path
        length = int(self.headers.get("Content-Length") or 0)
        try:
            body = json.loads(self.rfile.read(length) or b"{}")
        except ValueError:
            return self.send_json({"error": "neispravan JSON"}, 400)
        parts = path.strip("/").split("/")
        try:
            if len(parts) == 3 and parts[:2] == ["api", "light"]:
                dev = find("lights", parts[2])
                on = body.get("on")
                level = body.get("level")
                light_set(dev, on=bool(on) if on is not None else None,
                          level=int(level) if level is not None else None)
                invalidate("L" + dev["id"])
                return self.send_json({"ok": True})
            if len(parts) == 4 and parts[:2] == ["api", "camera"] and parts[3] == "stream":
                return self.send_json(camera_stream(find("cameras", parts[2])))
        except KeyError:
            return self.send_json({"error": "nepoznat uređaj"}, 404)
        except Exception as e:
            return self.send_json({"error": str(e)}, 502)
        return self.send_error(404)


if __name__ == "__main__":
    srv = ThreadingHTTPServer((HOST, PORT), Handler)
    shown = "localhost" if HOST in ("127.0.0.1", "0.0.0.0") else HOST
    print(f"Dashboard radi na http://{shown}:{PORT}  (Ctrl+C za izlaz)")
    try:
        srv.serve_forever()
    except KeyboardInterrupt:
        pass
