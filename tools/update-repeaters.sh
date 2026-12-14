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

for ST in california oregon washington idaho; do
  if curl -fsL --retry 2 -A "PocketRepeater-build" -o "$A/gmrs/$ST.csv.tmp" "https://hearham.com/gmrscsv/$ST.csv"; then
    mv "$A/gmrs/$ST.csv.tmp" "$A/gmrs/$ST.csv"
    echo "GMRS $ST: $(($(wc -l < "$A/gmrs/$ST.csv") - 1)) rows · header: $(head -1 "$A/gmrs/$ST.csv")"
  else
    rm -f "$A/gmrs/$ST.csv.tmp"
    echo "GMRS $ST: not available"
  fi
done
