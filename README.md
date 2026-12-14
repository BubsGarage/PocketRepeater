<img src="icon-512.png" width="96" alt="PocketRepeater icon">

# PocketRepeater

**Hamer Radio Labs** · Find repeaters and program them into a BTECH UV-Pro over Bluetooth, from an Android phone, offline.

> Status: **0.5.5 test build.** Writing to the radio turns on only after the encoder check passes on your radio.

## What it does

- **Connects to the radio** over Bluetooth LE (no cable, no computer), reads every channel in the current group and saves a dated backup
- **Finds repeaters offline** from HearHam's list built into the phone
  - Location: phone GPS, grid square, lat/lon, or a town from the list
  - Ham bands (2M, 1.25M, 70CM) or **GMRS**, radius 5-200 mi/km, FM only
  - Nearest first, with distance, direction, offset and tone
- **Mark** the repeaters you want, **name** them (up to 10 characters, or keep the callsign), then **push** them into the radio starting at any channel
  - The radio is read and backed up again first, and every channel is read back to check it
- **Channel groups**: switch the radio between its 6 groups and name them, and pick the group before pushing
- **Rearrange** a group: move, swap, rename or clear channels, then write only what changed
- **Restore** any backup, export backups as files
- The HRL look: 44-column DOS screens, 15 themes, CRT scan lines

## GMRS

Switch the search to GMRS to find GMRS repeaters. HearHam has GMRS lists for California, Oregon and Idaho (its Washington file is currently a copy of Oregon's). CONFIG > GMRS receive only writes GMRS channels with transmit off, if you only want to listen.

## My repeaters

Add repeaters that aren't in the lists: call/name, output, offset, tones, town and an optional location. With a location they show up in searches; either way you can mark and push them.

## Building

```bash
./tools/update-repeaters.sh   # downloads HearHam's lists into the app (needs internet)
./gradlew assembleDebug
```

## Radios

Built for the BTECH UV-Pro. The same protocol is used by the UV-50PRO, GMRS-Pro, GMRS-50PRO, Vero VR-N76 / VR-N7600 and Radioddity GA-5WB (untested).

## Credits

- Bluetooth protocol documented by Kyle Husmann's [benlink](https://github.com/khusmann/benlink) (Apache-2.0) and Ylian Saint-Hilaire's [HTCommander](https://github.com/Ylianst/HTCommander) (Apache-2.0, channel group commands)
- Repeater data: [HearHam.com](https://hearham.com), offered free for use in apps

Not affiliated with BTECH, Benshi, Vero or Radioddity. Use at your own risk; keep a backup.

## Updates

Once releases are on GitHub, CONFIG > Updates checks for a new version, downloads it in the app and installs it (a quiet check also runs once a day; it can be turned off). See RELEASING.md.
