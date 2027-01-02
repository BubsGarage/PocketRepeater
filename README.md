<img src="icon-512.png" width="96" alt="PocketRepeater icon">

# PocketRepeater

**Hamer Radio Labs** · Find repeaters and program them into your Bluetooth handheld from an Android phone. No cable, no computer, works offline.

<!-- screenshots -->
<p>
<img src="docs/screenshots/main-menu.png" width="240" alt="Main menu">
<img src="docs/screenshots/trip.png" width="240" alt="Trip planner">
<img src="docs/screenshots/push.png" width="240" alt="Pushing to the radio">
</p>
<p>
<img src="docs/screenshots/main-menu-find.png" width="240" alt="Find repeaters menu">
<img src="docs/screenshots/channels.png" width="240" alt="Rearranging channels">
<img src="docs/screenshots/themes.png" width="240" alt="Color themes">
</p>
<!-- /screenshots -->

## What it does

- **Finds repeaters offline.** HearHam's list of 21,000+ ham repeaters and myGMRS's 4,000 GMRS repeaters are built in.
  - Search near your phone's GPS, a grid square, lat/lon, or a town
  - 2M, 1.25M and 70CM, or **GMRS** (nationwide), with a radius and an FM-only switch
  - Nearest first, with distance, direction, offset and tone
- **Mark, name and push.** Tap repeaters to mark them, give them names up to 10 characters, look at the channel group, and pick where they go. PocketRepeater writes them over Bluetooth.
  - It reads and backs up the radio first, then reads back every channel it writes to check it
  - Repeaters are unmarked once they're in the radio
- **Repeater map.** A full-screen map you can drag and zoom, with ham and GMRS repeaters as pins colored by band. Crowded pins group together, and marked repeaters and ones already in the radio stand out. Tap a pin for details, to mark it, or to check line of sight.
- **Line of sight.** Shows whether the ground blocks the path between you and a repeater: a plain answer, then a side view of the terrain. It allows for your antenna height, the earth's curve and the frequency. It's an estimate and doesn't count trees or buildings.
- **Repeater coverage.** Shades the area a repeater should reach on the map, from the terrain, the earth's curve, the frequency and both antenna heights. It says when a height is a guess or a location is only a town center. It's an estimate and doesn't count trees or buildings.
- **Offline maps.** Save the map and terrain for an area or along a trip, see how much space they use, and delete them. Pins and routes show even with no map at all.
- **Radar.** The repeaters around you by distance and direction, on the same map or on plain black.
- **Winlink access points on the map.** Winlink's VHF/UHF packet 1200 gateways show as envelopes beside the repeaters (dots for ham, diamonds for GMRS), from the gateway status list the Pat project keeps. It comes with the app and updates with the ham list. Push one to the radio as a simplex channel for packet.
- **Favorites.** Star repeaters in the list, on their details or on the map. Show only your favorites at any distance, and mark them all at once to push.
- **FM satellites.** Ready-made channels for the working FM ham satellites and the ISS, from AMSAT's list, with Doppler steps in pass order and the right tones.
- **Move to a new phone.** One file with your settings, favorites, My repeaters, names, spots, antenna heights and trip (and radio backups if you want). It shows what's inside and asks before replacing anything.
- **Trip planner.** Give it where you're starting and where you're going. It picks the repeaters you'll most likely reach along the drive, covering each stretch twice where it can and skipping what's already in the radio. Then it pushes them in driving order. It follows real roads when online and straight lines offline. See the trip on the map with your repeaters numbered in driving order, add or leave out others with a tap, and spot stretches with no coverage.
- **Channel groups.** Switch the radio between its groups and name them.
- **Rearrange.** Move channels with on-screen arrows; rename, swap, clear, or drop one of your own repeaters into an empty slot. Only changed channels are written.
- **Ready-made channels.** NOAA weather, ham calling, MURS, marine VHF and FRS/GMRS. Take a whole set or tick single channels, pick the group, and skip what's already in the radio. Weather and marine are receive only.
- **CHIRP import.** Open a CHIRP CSV and see every channel before anything is written: offsets, split, tones, DCS, wide/narrow and power. Edit names, see what the radio can't use and why, and get a warning for channels that transmit outside the ham bands.
- **My repeaters.** Add repeaters that aren't in the list.
- **Knows your radio.** Reads what the radio can tune, flags repeaters it can't use, skips channels the radio has locked, and warns when a listing's offset would transmit outside the ham bands.
- **Backups and restore.** Every read saves a backup; restore puts the radio back exactly.
- **In-app updates** from this page's releases.
- The HRL look: 44-column DOS screens and 15 themes, starting on hot pink.

## Radios

| Radio | Status |
| --- | --- |
| BTECH UV-Pro | Tested |
| BTECH UV-50PRO, GMRS-Pro, GMRS-50PRO | Should work, untested |
| Vero VR-N76, VR-N7500, VR-N7600 | Should work, untested |
| Radioddity GA-5WB, other Benshi-based radios | Should work, untested |
| Baofeng UV-5G Mini | Tested (turn on MENU > Wireless CPS) |
| Baofeng UV-5R Mini | Should work, untested |
| Baofeng UV-5R Mini with Open-UV5R-Mini firmware | In testing (BT CHIRP open, phone paired) |

The BTECH, Vero and Radioddity radios share one Bluetooth protocol; the Baofeng Minis use their own, which PocketRepeater also speaks. On a Mini, all 999 channels are shown in four parts (1-255, 256-510, 511-765, 766-999) under **RADIO > Channel groups**. If yours misbehaves, open **CONFIG > Log**, tap **Copy log** and open an issue with it.

## Install

Download `PocketRepeater-<version>.apk` from the [latest release](https://github.com/BubsGarage/PocketRepeater/releases/latest) and open it on the phone (Android 8 or newer). After that, **CONFIG > Updates** keeps it current.

## Use it

1. Close the BTECH (or Vero) app: only one app can talk to the radio at a time. Turn the radio's Bluetooth on.
2. **RADIO > Connect radio**, scan, tap your radio. It reads every channel and saves a backup.
3. **FIND > Location**, then **Search**. Tap repeaters to mark them.
4. **Push marked to radio**: pick the group and start channel, rename if you like, **WRITE**.

## Building

```bash
./tools/update-repeaters.sh   # downloads HearHam's ham list into the app
./tools/import-mygmrs.py gmrs_repeaters.csv   # rebuilds the built-in GMRS list from a myGMRS export
./gradlew assembleDebug
./gradlew testDebugUnitTest   # the tests run on the computer, no phone needed
```

Screenshots: `./tools/screenshots.sh` (phone on USB). Releasing: `./tools/release.sh`, see [RELEASING.md](RELEASING.md).

## Credits

PocketRepeater is MIT licensed. The Bluetooth protocol was documented by [benlink](https://github.com/khusmann/benlink) and [HTCommander](https://github.com/Ylianst/HTCommander) (both Apache-2.0); ham repeater data comes from [HearHam.com](https://hearham.com) and GMRS repeater data from [myGMRS.com](https://mygmrs.com), used with permission (the myGMRS data is not covered by the MIT license). Maps are from [OpenFreeMap](https://openfreemap.org) © [OpenMapTiles](https://openmaptiles.org), data from [OpenStreetMap](https://www.openstreetmap.org/copyright). Terrain data is courtesy of the U.S. Geological Survey (3DEP, SRTM, GMTED2010) and NOAA (ETOPO1). Ready-made channels are checked against the FCC rules (47 CFR 95), the [National Weather Service](https://www.weather.gov/nwr/), the [U.S. Coast Guard Navigation Center](https://www.navcen.uscg.gov/us-vhf-channel-information) and the [ARRL band plan](https://www.arrl.org/band-plan). CHIRP files are read from [CHIRP's published column descriptions](https://chirpmyradio.com/projects/chirp/wiki/MemoryEditorColumns); no CHIRP code is included. Details in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).

Not affiliated with BTECH, Benshi, Vero, Radioddity or CHIRP. Use at your own risk; keep a backup. You're responsible for transmitting only where your license allows.
