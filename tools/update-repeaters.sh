#!/usr/bin/env bash
# Downloads HearHam's repeater lists into the app's assets, so PocketRepeater
# ships with them and works fully offline from the first launch.
# Run from the project folder:  ./tools/update-repeaters.sh
set -euo pipefail
cd "$(dirname "$0")/.."
A="app/src/main/assets"
mkdir -p "$A/gmrs"

echo "Downloading HearHam ham repeater list..."
curl -fL --retry 3 -A "PocketRepeater-build" -o "$A/hearham.json.tmp" "https://hearham.com/api/repeaters/v1"
COUNT=$(python3 - "$A/hearham.json.tmp" <<'PY'
import json, sys
d = json.load(open(sys.argv[1]))
if isinstance(d, dict):
    d = max((v for v in d.values() if isinstance(v, list)), key=len, default=[])
print(len(d))
PY
)
if [ "${COUNT:-0}" -lt 1000 ]; then
  echo "Download looks wrong (only ${COUNT:-0} records). Keeping the old file." >&2
  rm -f "$A/hearham.json.tmp"
  exit 1
fi
mv "$A/hearham.json.tmp" "$A/hearham.json"
echo "Saved $A/hearham.json ($COUNT repeaters)."
echo "First record (so field names can be checked):"
python3 - "$A/hearham.json" <<'PY'
import json, sys
d = json.load(open(sys.argv[1]))
if isinstance(d, dict):
    d = max((v for v in d.values() if isinstance(v, list)), key=len, default=[])
print(json.dumps(d[0], indent=1)[:1500] if d else "(empty)")
PY

# GMRS comes from myGMRS: tools/import-mygmrs.py. HearHam's old GMRS state files are no longer used.
rm -f "$A"/gmrs/california.csv "$A"/gmrs/oregon.csv "$A"/gmrs/washington.csv "$A"/gmrs/idaho.csv

# Winlink access points: Pat's copy of Winlink's gateway status (MIT, github.com/la5nta/pat), cut down to the
# VHF/UHF packet 1200 channels the app uses.
echo "Downloading the Winlink gateway list (from the Pat project)..."
curl -fL --retry 3 -A "PocketRepeater-build" -o "$A/winlink.json.gz.tmp" \
  "https://raw.githubusercontent.com/la5nta/pat/master/internal/cmsapi/gateway_status.json.gz"
if python3 tools/filter-winlink.py "$A/winlink.json.gz.tmp" "$A/winlink.json.tmp"; then
  mv "$A/winlink.json.tmp" "$A/winlink.json"
  echo "Saved $A/winlink.json."
else
  echo "Winlink list looks wrong. Keeping the old file." >&2
  rm -f "$A/winlink.json.tmp"
fi
rm -f "$A/winlink.json.gz.tmp"
