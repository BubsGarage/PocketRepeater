<img src="icon-512.png" width="96" alt="PocketRepeater icon">

# PocketRepeater

**Hamer Radio Labs** · Program repeaters into a BTECH UV-Pro over Bluetooth, from an Android phone, fully offline.

> Status: **0.1.1 test build.** Connects, reads every channel, and saves a backup. Nothing is written to the radio yet.

## What 0.1.0 does

- Finds the radio over Bluetooth LE and connects (no cable, no computer)
- Reads radio info, current channel group, and every channel in that group
- Shows the channels: name, RX frequency, offset, tones, bandwidth, power
- Saves a dated backup with each channel's exact bytes (for a future one-tap restore)
- Exports the backup anywhere with the Android file picker
- Encoder self-check: re-encodes every channel it reads and compares it byte-for-byte with the radio's copy, so writing can be trusted before it's turned on
- Probe (read only): finds out how many channel IDs the radio answers to
- All 14 HRL themes, picked from the same theme list as the other HRL apps

## Radios

Built for the BTECH UV-Pro. The same Bluetooth protocol is used by the UV-50PRO, GMRS-Pro, GMRS-50PRO, Vero VR-N76 / VR-N7600 and Radioddity GA-5WB (untested).

## Using it

1. Close the BTECH UV Programmer app (only one app can talk to the radio at a time).
2. Make sure the radio's Bluetooth is on.
3. FIND RADIO, tap your radio, then READ RADIO.

## Coming next

- Write one channel, then read it back to confirm
- Restore from backup
- Built-in repeater list from [HearHam](https://hearham.com) with distance, bearing and filters
- Load the closest repeaters into a channel group in one pass

## Credits

Bluetooth protocol documented by Kyle Husmann's [benlink](https://github.com/khusmann/benlink) (Apache-2.0).
Repeater data (coming): [HearHam.com](https://hearham.com).

Not affiliated with BTECH, Benshi, Vero or Radioddity. Use at your own risk; always keep a backup.
