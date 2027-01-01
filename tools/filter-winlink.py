#!/usr/bin/env python3
"""Keeps the VHF/UHF packet 1200 Winlink access points from Pat's gateway_status.json(.gz) snapshot.
Usage: filter-winlink.py <in.json[.gz]> <out.json>  Prints the count and newest status date."""
import gzip, json, sys
from email.utils import parsedate_to_datetime

src, dst = sys.argv[1], sys.argv[2]
raw = open(src, "rb").read()
if raw[:2] == b"\x1f\x8b":
    raw = gzip.decompress(raw)
d = json.loads(raw)
out, chans, newest = [], 0, None
for g in d.get("Gateways") or []:
    keep = []
    for c in g.get("GatewayChannels") or []:
        f = c.get("Frequency") or 0
        if f >= 30_000_000 and (c.get("SupportedModes") or "").strip() == "Packet 1200":
            keep.append({k: c.get(k) for k in ("Frequency", "SupportedModes", "Gridsquare", "OperatingHours") if c.get(k) not in (None, "")})
    if not keep:
        continue
    e = {k: g.get(k) for k in ("Callsign", "Latitude", "Longitude", "LastStatus") if g.get(k) not in (None, "")}
    com = " ".join((g.get("Comments") or "").split())
    if com:
        e["Comments"] = com[:160]
    e["GatewayChannels"] = keep
    out.append(e)
    chans += len(keep)
    try:
        t = parsedate_to_datetime(g.get("LastStatus"))
        newest = t if newest is None or t > newest else newest
    except Exception:
        pass
if chans < 100:
    sys.exit(f"Only {chans} channels: looks wrong, not saved.")
with open(dst, "w") as f:
    json.dump({"Gateways": out}, f, separators=(",", ":"))
print(f"{len(out)} gateways, {chans} channels, newest status {newest:%b %d %Y}")
