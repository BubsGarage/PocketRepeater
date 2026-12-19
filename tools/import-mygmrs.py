#!/usr/bin/env python3
"""Turns a myGMRS repeater export (name,city,state,output_mhz,input_mhz,tone_out,tone_in,...,access,updated)
into PocketRepeater's built-in GMRS list, app/src/main/assets/gmrs/mygmrs.csv.

The export has towns, not coordinates, so each repeater is placed at its town's centre (from tools/data/us_cities.csv,
MIT, and the zipcodes package if it's installed: pip install zipcodes). Repeaters whose town can't be found are left out
and listed in tools/mygmrs-unplaced.txt so they can be fixed by hand in tools/data/places-extra.csv (state,place,lat,lon).

Usage: tools/import-mygmrs.py path/to/gmrs_repeaters.csv
"""
import csv, re, sys, os, difflib, collections

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "app/src/main/assets/gmrs/mygmrs.csv")
UNPLACED = os.path.join(ROOT, "tools/mygmrs-unplaced.txt")
ABBR = {'st': 'saint', 'ste': 'sainte', 'mt': 'mount', 'mtn': 'mountain', 'ft': 'fort', 'pt': 'point', 'n': 'north',
        's': 'south', 'e': 'east', 'w': 'west', 'twp': 'township', 'hts': 'heights', 'spgs': 'springs', 'spg': 'springs',
        'vly': 'valley', 'lk': 'lake', 'bch': 'beach'}
DROP = {'city', 'town', 'village', 'township', 'of', 'the', 'cdp', 'borough', 'area', 'local', 'metro', 'downtown'}


def norm(s):
    s = s.lower().strip()
    s = re.sub(r"[.'`’]", "", s)
    s = re.sub(r"[-/,()]", " ", s)
    w = [ABBR.get(x, x) for x in s.split()]
    w2 = [x for x in w if x not in DROP]
    return " ".join(w2 or w)


places, source, counties = {}, {}, collections.defaultdict(list)


def add(st, name, ll, src):
    k = (st, norm(name))
    if k[1] and k not in places:
        places[k] = ll
        source[k] = src


def county_key(name):
    return norm(re.sub(r"\b(county|parish|municipio|borough|census area)\b", "", name, flags=re.I))


def load_places():
    extra = os.path.join(ROOT, "tools/data/places-extra.csv")
    if os.path.exists(extra):
        for x in csv.DictReader(open(extra, encoding="utf-8")):
            add(x["state"].strip(), x["place"], (float(x["lat"]), float(x["lon"])), "extra")
    for x in csv.DictReader(open(os.path.join(ROOT, "tools/data/us_cities.csv"), encoding="utf-8")):
        ll = (float(x["LATITUDE"]), float(x["LONGITUDE"]))
        add(x["STATE_CODE"], x["CITY"], ll, "city")
        counties[(x["STATE_CODE"], county_key(x["COUNTY"]))].append(ll)
    try:
        import zipcodes
        for z in zipcodes.list_all():
            if not z.get("lat"):
                continue
            ll = (float(z["lat"]), float(z["long"]))
            for n in [z["city"]] + list(z.get("acceptable_cities") or []):
                add(z["state"], n, ll, "zip")
            counties[(z["state"], county_key(z.get("county") or ""))].append(ll)
    except ImportError:
        print("(zipcodes package not installed: fewer small towns will be found. pip install zipcodes)")


def parts(s):
    s = re.sub(r"\b(california|texas|florida|ny|nc|usa)\b\.?$", "", s.strip(), flags=re.I)
    return [s] + [p for p in re.split(r"\s*[/,&;]\s*|\s+-\s+|\s+and\s+|\s+or\s+|[()]", s) if p and p.strip()]


def locate(city, name, st, by_state, co):
    cands = parts(city)
    for c in cands:
        k = (st, norm(c))
        if k in places:
            return places[k], source[k]
    for c in cands:
        if re.search(r"\bcount|\bco\b|\bparish", c, re.I):
            k = (st, county_key(c.replace(" Co.", " County").replace(" Co ", " County ")))
            if k in co:
                return co[k], "county"
    for c in cands:
        m = difflib.get_close_matches(norm(c), by_state[st], 1, 0.88)
        if m:
            return places[(st, m[0])], "close"
    for c in cands:
        k = (st, county_key(c))
        if k in co:
            return co[k], "county"
    # the repeater's own name often has its town: "Clay Springs/Pinedale 600", "Crestline-725"
    for c in parts(re.sub(r"\d+|\b(gmrs|repeater|rptr|node|net|network)\b", " ", name, flags=re.I)):
        k = (st, norm(c))
        if len(k[1]) > 3 and k in places:
            return places[k], "name"
    return None, None


def tone(raw):
    raw = (raw or "").strip()
    m = re.match(r"(\d{3})\s*DPL", raw, re.I)
    if m:
        return "D" + m.group(1) + "N"
    m = re.match(r"(\d+(?:\.\d+)?)\s*Hz", raw, re.I)
    if m:
        return m.group(1)
    return ""


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    load_places()
    co = {k: (sum(a for a, b in v) / len(v), sum(b for a, b in v) / len(v)) for k, v in counties.items() if k[1]}
    by_state = collections.defaultdict(list)
    for (st, n) in places:
        by_state[st].append(n)
    rows = list(csv.DictReader(open(sys.argv[1], encoding="utf-8-sig")))
    # a repeater listed twice (same name, frequency and town): keep the newest listing
    def when(r):
        m = re.match(r"(\d+)/(\d+)/(\d+)", r.get("updated", ""))
        return (int(m.group(3)), int(m.group(1)), int(m.group(2))) if m else (0, 0, 0)
    newest = {}
    for r in rows:
        k = (r["name"].strip().lower(), r["output_mhz"].strip(), r["city"].strip().lower(), r["state"].strip().upper())
        if k not in newest or when(r) > when(newest[k]):
            newest[k] = r
    dupes = len(rows) - len(newest)
    rows = [r for r in rows if newest[(r["name"].strip().lower(), r["output_mhz"].strip(), r["city"].strip().lower(), r["state"].strip().upper())] is r]
    if dupes:
        print(f"{dupes} repeated listings dropped")
    how = collections.Counter()
    unplaced = []
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["callsign", "city", "state", "latitude", "longitude", "mode", "encode", "decode",
                    "frequency", "input", "access", "updated", "active"])
        for r in rows:
            st = r["state"].strip().upper()
            ll, h = locate(r["city"], r["name"], st, by_state, co)
            how[h or "unplaced"] += 1
            if not ll:
                unplaced.append(f'{st},{r["city"]},{r["name"]}')
                continue
            acc = r.get("access", "").strip()
            if "unlisted" in (r.get("tone_in_raw", "") + r.get("tone_out_raw", "")).lower():
                acc = (acc + "; tone unlisted").strip("; ")
            name = r["name"].strip() or (r["city"].strip() + " " + r["output_mhz"].strip()[-3:])
            w.writerow([name, r["city"].strip(), st, "%.5f" % ll[0], "%.5f" % ll[1], "FM",
                        tone(r.get("tone_in_raw") or r.get("tone_in")), tone(r.get("tone_out_raw") or r.get("tone_out")),
                        r["output_mhz"].strip(), r["input_mhz"].strip(), acc, r.get("updated", "").strip(), "TRUE"])
    with open(UNPLACED, "w", encoding="utf-8") as f:
        f.write("# state,city,name  (add a line to tools/data/places-extra.csv: state,place,lat,lon)\n")
        f.write("\n".join(unplaced) + "\n")
    placed = len(rows) - len(unplaced)
    print(f"{placed} of {len(rows)} repeaters placed ({100 * placed / len(rows):.1f}%): " +
          ", ".join(f"{k} {v}" for k, v in how.most_common()))
    print(f"wrote {os.path.relpath(OUT, ROOT)}; {len(unplaced)} not placed, listed in {os.path.relpath(UNPLACED, ROOT)}")


if __name__ == "__main__":
    main()
