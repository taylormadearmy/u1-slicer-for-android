"""Extract numeric flow settings only from the pinned Orca generic filament presets."""
from pathlib import Path
import json
import math
import re

MAIN = Path(__file__).resolve().parents[1] / "app/src/main"
ROOT = MAIN / "cpp/orcaslicer/resources/profiles"
rows = {}


def number(profile, key):
    value = profile.get(key)
    if isinstance(value, list):
        value = value[0] if value else None
    try:
        n = float(value)
        return n if math.isfinite(n) and n > 0 else None
    except (TypeError, ValueError):
        return None


def flatten(name, profiles, seen=()):
    if name in seen or name not in profiles:
        return {}
    raw = profiles[name]
    base = flatten(raw.get("inherits"), profiles, (*seen, name))
    return base | {k: v for k, v in raw.items() if v not in (["nil"], "nil", [])}


def read(folder):
    profiles = {}
    for path in sorted(folder.rglob("*.json")):
        try:
            item = json.loads(path.read_text(encoding="utf-8-sig"))
        except json.JSONDecodeError:
            continue
        if isinstance(item, dict) and item.get("name"):
            profiles[item["name"]] = item
    return profiles


def add(machine, material, profile, origin):
    speed = number(profile, "filament_max_volumetric_speed")
    ratio = number(profile, "filament_flow_ratio")
    if speed and ratio and ratio <= 2:
        rows[machine, material.upper()] = (speed, ratio, origin)


system = read(ROOT / "OrcaFilamentLibrary/filament")
for vendor in sorted(ROOT.iterdir()):
    folder = vendor / "filament"
    if not folder.is_dir():
        continue
    local = system if vendor.name == "OrcaFilamentLibrary" else read(folder)
    profiles = system | local
    for name, raw in local.items():
        if "Generic " not in name:
            continue
        material = name.split("Generic ", 1)[1].split("@")[0].strip()
        material = re.sub(r" [0-9.]+(?:mm)? nozzle$", "", material)
        profile = flatten(name, profiles)
        if name.endswith(" @System") and vendor.name == "OrcaFilamentLibrary":
            add("*", material, profile, name)
        if vendor.name == "BBL":
            if name.endswith(" @base"):
                add("BBL", material, profile, name)
            if name.endswith(" @0.2 nozzle"):
                add("BBL02", material, profile, name)
        for printer in raw.get("compatible_printers") or []:
            if printer and raw.get("instantiation") != "false":
                add(printer, material, profile, name)

# Newer Bambu generic parents bundled by the app include flexible TPU.
bundled = read(MAIN / "assets/bambu_profile_chain")
for name in bundled:
    if name.startswith("Generic ") and name.endswith(" @base"):
        material = name.split(" @")[0][8:]
        if ("BBL", material.upper()) not in rows:
            add("BBL", material, flatten(name, bundled), name)

out = MAIN / "assets/filament-flow.tsv"
with out.open("w", encoding="utf8", newline="\n") as f:
    for key, values in sorted(rows.items()):
        print(*key, *values, sep="\t", file=f)
print(len(rows), "flow presets")
