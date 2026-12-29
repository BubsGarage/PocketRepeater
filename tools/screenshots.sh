#!/usr/bin/env bash
# Takes the README / website screenshots from the phone over USB (adb).
# Cleans up the status bar (12:00, full battery, no notifications) while it runs,
# shrinks the shots to 540 px wide, and rebuilds the gallery in README.md.
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=docs/screenshots
mkdir -p "$OUT"

adb get-state >/dev/null 2>&1 || { echo "No phone found. Plug it in with USB debugging on."; exit 1; }

demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null 2>&1 || true; }
adb shell settings put global sysui_demo_allowed 1 >/dev/null 2>&1 || true
demo enter
demo clock -e hhmm 1200
demo battery -e level 100 -e plugged false
demo network -e wifi show -e level 4
demo notifications -e visible false
trap 'demo exit' EXIT

# name | what to open | caption on the page
SHOTS=(
  "main-menu|the main menu, scrolled to the top|Main menu"
  "results|search results with a few repeaters marked|Search results"
  "trip|the trip planner after planning a trip, scrolled so the list shows|Trip planner"
  "map|FIND > Repeater map with a few pins and one picked|Repeater map"
  "trip-map|the trip planner, then Show it on the map|Trip on the map"
  "line-of-sight|a repeater's details, then Check line of sight|Line of sight"
  "push|the Push screen with repeaters ready to write|Pushing to the radio"
  "channels|RADIO > Channels, in Rearrange|Rearranging channels"
  "groups|RADIO > Channel groups|Channel groups"
  "themes|CONFIG > Color theme|Color themes"
)

echo "Tip: the main menu and search show your location. Set FIND > Location to a nearby town first if you'd rather not show your grid square."
echo
for s in "${SHOTS[@]}"; do
  IFS='|' read -r name what cap <<<"$s"
  read -r -p "Open $what, then press Enter (s = skip): " a
  [ "${a:-}" = s ] && continue
  adb exec-out screencap -p > "$OUT/$name.png"
  echo "  saved $OUT/$name.png"
done

# 540 px wide for the web
python3 - "$OUT" <<'PY'
import sys, glob
try:
    from PIL import Image
except ImportError:
    print("(Pillow not installed: pip install --user pillow to shrink the images; leaving them full size)")
    sys.exit(0)
for f in glob.glob(sys.argv[1] + "/*.png"):
    im = Image.open(f).convert("RGB")
    if im.width > 540:
        im.resize((540, round(im.height * 540 / im.width)), Image.LANCZOS).save(f)
PY

# rebuild the README gallery from whatever shots exist, three to a row
python3 - "$OUT" "${SHOTS[@]}" <<'PY'
import sys, os, re
out, shots = sys.argv[1], [s.split("|") for s in sys.argv[2:]]
imgs = ['<img src="%s/%s.png" width="240" alt="%s">' % (out, n, c) for n, _, c in shots if os.path.exists("%s/%s.png" % (out, n))]
rows = ["<p>\n" + "\n".join(imgs[i:i + 3]) + "\n</p>" for i in range(0, len(imgs), 3)]
r = open("README.md").read()
block = "<!-- screenshots -->\n" + "\n".join(rows) + "\n<!-- /screenshots -->"
r = re.sub(r"<!-- screenshots -->.*?<!-- /screenshots -->", lambda m: block, r, flags=re.S)
open("README.md", "w").write(r)
print("README gallery: %d screenshots" % len(imgs))
PY
