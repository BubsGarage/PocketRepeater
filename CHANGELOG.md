## PocketRepeater 1.10.2

- UV-5R Mini: RADIO > Channels now says which channels it's showing (1-255 of 999) and has the four parts right there
  to tap: 1-255, 256-510, 511-765, 766-999
- Marine channels (RADIO > Channels > Add ready-made channels) go in with transmit on, at low power, instead of receive only
  - 15 (receive only by the rules) and the Coast Guard and government channels (21A, 23A, 81A, 82A, 83A) stay receive only
  - The duplex channels (20, 24-28, 84-86) transmit on the ship side, 4.6 MHz below, from the Coast Guard's table

## PocketRepeater 1.10.1

- UV-5R Mini and UV-5G Mini: all 999 channels, not just 1-255
  - The app shows them in four parts, like a UV-Pro's channel groups: 1-255, 256-510, 511-765 and 766-999
    (RADIO > Channel groups). Pick a part to see, edit, push repeaters into or rearrange those channels
  - Channel numbers are the radio's own: CH 300 is channel 300 on the radio
  - Nothing changes on the radio when you switch parts: it still has all 999 in one list
  - Backups are saved per part. An older Mini backup counts as channels 1-255, and restoring it into another part warns first

## PocketRepeater 1.10.0

- Favorite repeaters
  - Star one with ☆ in a list, on its details page, or on the map (tap a pin, then ☆ FAV). Favorites get a gold star on the map
  - FIND > Favorites lists them, and Mark all marks every favorite at once, ready to push to the radio
  - Favorites only (FIND > Favorites, or the map's MENU) shows just your favorites in REPEATERS and on the map, at any distance
  - Favorites are kept apart from marks, and they stay when the repeater lists update: if a listing changes, the app finds it
    again by call sign and frequency
- FM satellites (RADIO > Channels > Add ready-made channels): two sets, SO-50, AO-123 and the ISS, then RS95S, SO-131, IO-86 and AO-91
  - From AMSAT's FM Satellite Frequency Summary of Dec 17 2026. Satellites AMSAT lists as failing, unreliable or without a
    schedule are left out (PO-101, TEVEL2, CAS-3H), and SO-132 too (its uplink is on 10 m)
  - Five channels per satellite for the Doppler shift, numbered in pass order: 1 as it rises, 5 as it sets. AO-91 steps its
    70 cm transmit instead
  - The tones are in the channels (SO-50's 74.4 Hz arming channel too). ISS VOICE (145.800) is receive only
  - HELP > FM satellites explains how to step through the channels during a pass
  - The UV-Pro and the ham UV-5R Mini keep a different transmit and receive band in one channel. The GMRS UV-5G Mini can't
    transmit there, so the sets go in receive only on it
- Move to a new phone (CONFIG > Move to a new phone)
  - Saves your settings, marks, favorites, My repeaters, custom names, exact spots, antenna heights, trip and your own Winlink list
    to one file. It asks whether to put your radio backups in too
  - Saved maps and terrain are left out: save them again on the new phone
  - Restoring shows what's in the file first, and asks before replacing anything this phone already has (or keeps yours and
    adds only what's missing)
- Winlink access points come with the app now: Winlink's VHF/UHF packet 1200 gateways, from the gateway status list the Pat project keeps
  - A list comes with the app (Dec 6 2026). CONFIG > Update ham list, or MENU > Winlink list, gets the newest one
  - Tap one for its grid square, hours, last status and the sysop's comment. Mark it and push it to the radio as a simplex channel
  - MENU > Winlink list can also add your own list file (Pat's rmslist, or a CSV). MENU > Winlink access points turns them on and off

## PocketRepeater 1.9.0

- Repeater map: new pin shapes. A dot is a ham repeater, a diamond is a GMRS repeater, an envelope is a Winlink access point.
  The color still shows the band
- Winlink access points on the map (MENU > Winlink list): import a channel list downloaded from winlink.org, Pat's rmslist,
  or a CSV with call sign, grid square (or lat/lon) and frequency. Tap one for its call sign, frequency and mode; mark it and push
  it to the radio as a simplex channel. MENU > Winlink access points turns them on and off. The list stays on the phone and works offline

## PocketRepeater 1.8.0

- PocketCommander can show the nearest repeaters and open one of them on the map
- Your location updates by itself when the app opens, unless you typed one in. "Go to my location" on the map gets a fresh fix
- PocketCommander's REPEATERS button opens straight on the repeater map
- Works with PocketCommander, the HRL widget app: it shows when PocketRepeater has the radio, and can free it up
- Ready-made channels (RADIO > Channels > Add ready-made channels): NOAA weather, ham calling, MURS and marine VHF join FRS and GMRS
  - Take a whole set or tick single channels, and pick the group. Channels already in the radio are skipped, and one button checks
    all the groups for repeats
  - Weather and marine are receive only. MURS goes in with transmit on at high power (the FCC's MURS limit is 2 watts: Edit has Low)
  - Every frequency was checked against its official list: FCC, National Weather Service, Coast Guard and ARRL
- CHIRP CSV import (RADIO > Channels > Import a CHIRP CSV)
  - Shows every channel before anything is written. Handles offsets, split, tones, DCS, wide/narrow, power and scan skip
  - Long names are shortened to 10 characters, and you can change any of them
  - Channels the radio can't use are listed with the reason, and ones that would transmit outside the ham bands are marked
  - Writing uses the same backup and read-back check as the channel editor. Repeaters can also be copied to My repeaters
- Repeater coverage (a repeater's details > Show coverage): shades the area it should reach on the map
  - Uses the terrain, the earth's curve, the frequency, and both antenna heights. Says when a height is a guess, and warns when the
    repeater is only placed at its town's center
  - Works offline with saved terrain and says how much is missing. Shows progress, and you can cancel
  - An estimate: it doesn't count trees or buildings

## PocketRepeater 1.7.1

- Updated the credits. Nothing else changed since 1.7.0, which added the repeater map, trip map, line of sight and offline maps

## PocketRepeater 1.7.0

- Repeater map (FIND 2): a full-screen map you can drag, pinch and zoom, with ham and GMRS repeaters as pins colored by band
  - HAM, GMRS or BOTH, with your band and FM only filters. The search radius doesn't limit it
  - Crowded pins group into a number; tap it to spread them out, or for a list when they share one spot
  - Marked repeaters get a ring. Ones in the radio get a square, and square corners mean the radio has a channel with the same
    frequencies and tone under another name. GMRS has its own color now
  - Tap a pin to mark it, see its details or check line of sight. The radar is still there (FIND 3)
- Line of sight: does the ground block the path between you and a repeater? CLEAR, BORDERLINE or BLOCKED, then a side view of the
  terrain with the signal path. Uses your search location, GPS or a place you type, your antenna height, the earth's curve and the
  frequency. An estimate: it doesn't count trees or buildings
- Details page: tap [i] on any repeater in a list. Shows how exact its location is, and lets you set the exact spot (GMRS
  repeaters are only placed at their town's center) and its antenna height
- Trip map: the route with your repeaters numbered in driving order and others near the road dimmed. Tap one to add it or leave it
  out; the list follows. Stretches nothing in your plan reaches are dashed
- Leaving a repeater out of a trip now updates the gaps, and the trip is kept when the app closes
- Offline maps (CONFIG 8): save the map and terrain for an area or along a trip, see the space they use, delete them
- The map now comes from OpenFreeMap, drawn in your theme's colors, instead of OpenStreetMap's own tile server, which doesn't allow
  saving areas

## PocketRepeater 1.6.0

- Radar / map (FIND 2, and "View on the radar / map" on the search results): the repeaters around your location by distance
  and direction, coloured by band, with range rings and N/E/S/W. Tap a blip to see the repeater and mark it; marked ones get
  a ring. CLOSER and FARTHER change the range (the same radius as Search). Works fully offline
- With internet, the OpenStreetMap map is drawn under the radar, darkened and tinted to your theme. Only the area on screen is
  downloaded, and it stays saved for offline use (at least 7 days). "Map underneath" turns it off for radar only
- The trip planner's contact address is now contact@bubs-garage.com

## PocketRepeater 1.5.3

- UV-5R Mini / UV-5G Mini: channels cleared by other software (filled with zeros, shown as 0.0000 MHz) are now
  empty channels you can use. In 1.5.2 they were shown locked

## PocketRepeater 1.5.2

- UV-5R Mini / UV-5G Mini: a channel PocketRepeater can't rebuild exactly no longer stops writing the whole radio
  ("encoder mismatch"). That channel is shown locked and left exactly as it is, and every other channel can be
  written. The log still shows its bytes, so it can be supported properly later

## PocketRepeater 1.5.1

- Select several channels at once (thanks Ben, DN9LAE): RADIO > Channels > Rearrange / edit > Select channels
  - Tap channels to tick them, then Clear selected, Move selected to CH… (packs them together there) or Set power for selected
  - Select range ticks everything between the first and last ticked channel; Select all and Select none too
  - Channels the radio has locked are skipped
  - Nothing changes on the radio until you write, and Back leaves selecting without losing your edits

## PocketRepeater 1.5.0

- Radio handoff: connecting to a Bluetooth radio now asks PocketPacket and PocketHF to let go of it first,
  so there's no more force stopping. If the other app is in the middle of something, you're asked
  before it's cut off. All the apps need this update for it to work between them.
- Fixed connecting right after pairing: a slow first answer could make PocketRepeater pick the wrong
  command format ("compact"), and then the radio wouldn't read
- If the radio turns away a saved pairing (status 19), PocketRepeater now says how to pair again
- PocketRepeater won't hand the radio over while it's writing channels
- Scanning frees the radio from the other apps first, because a connected radio doesn't show up in a scan.
- If the radio can't be reached, there's a shortcut to Android's app settings, for when an app that
  isn't one of these has it.

## PocketRepeater 1.4.4

- Auto names: on the Push page, Names can be Callsign (as before), Auto or No name
  - Auto uses the repeater's town and band, shortened to fit the radio: ESCNDDO 2M, SMARCOS 70, LA 2M, SLO 70, SANTEE GM
  - The band always fits at the end (2M, 70, 220, 6M, 10M, 33, GM for GMRS)
  - A name you type for a repeater always wins

## PocketRepeater 1.4.3

- Channels > Rearrange / edit > Add FRS/GMRS channels: puts FRS 1-22 and/or the GMRS repeater channels 15R-22R (+5 MHz) in the first empty slots
  - FRS 8-14 go in narrow at low power (half a watt is the limit there); the rest go in wide at high power
  - Repeater channels have no tone: add the repeater's tone with Edit
  - Radios with the channels built in (like the UV-5G Mini) say so instead

## PocketRepeater 1.4.2

- Open-UV5R-Mini: 12-character channel names whose 10th character is a space (like "Hou Emerg Ct") are now kept as they are. Before, writing the radio would have shortened them to 10 characters. Found from a tester's read log: reading already worked, and writing hadn't been tried yet

## PocketRepeater 1.4.1

- RADIO > Create a backup: reads the whole radio, saves a backup in the app, then offers to save a copy to a file (Downloads, Drive...)

## PocketRepeater 1.4.0

- Tidier main menu
  - FIND > Search opens its own page with Location, Service, Bands, Radius, FM only and GO
  - CONFIG > Update ham list replaces the LISTS section (the GMRS list updates with the app)
  - Removed: New channel power, Tone squelch, Probe channel IDs, GMRS receive only, and the GMRS help page (its tips are now in How it works)
- New channels go in at high power with tone squelch off. Change either per channel in Edit
- Channels are always written with transmit on; the radio itself decides where it can transmit
- Edit: one-tap tone squelch (listen for the same tone you send)
- Channels: "Set power for all" switches every channel in the group to High, Medium or Low
- GMRS comes only from the built-in myGMRS list; HearHam's old GMRS state lists are no longer used

## PocketRepeater 1.3.1

- Channel editor: tap a channel, then "Edit" to change its name, receive and transmit frequencies, TX and RX tones, power, bandwidth and scan
  - Transmit can be turned back on for a receive-only channel, with quick choices for simplex, +5 MHz, -0.6 and +0.6 MHz
  - Tones are typed as 100.0 or D023; frequencies are checked against what the radio can tune

## PocketRepeater 1.3.0

- GMRS finder: about 4,000 GMRS repeaters from myGMRS.com are now built in (used with permission), so it works nationwide. Before, it had only a handful from HearHam.
  - Each repeater is placed at its town's centre, so distances are close but not exact
  - Tags in the list: ASK (permission required), MEMBERS / PAID (members only), REACT, TRAVELERS, TONE? (tone not published: contact the owner)
  - Downloading fresh lists still updates HearHam's lists and keeps the myGMRS list
- tools/import-mygmrs.py rebuilds the built-in GMRS list from a new myGMRS export
- Release script copies keystore.properties from ~/keys when it's missing

## PocketRepeater 1.2.4

- Put back the built-in repeater lists that were left out of 1.2.3, so a new install finds repeaters before its first download

## PocketRepeater 1.2.3

- Open-UV5R-Mini: fixed connecting dropping after a few seconds (status 22). The radio asks to pair as soon as the phone connects, and turns it away unless pairing mode is on, so Android hung up. PocketRepeater now:
  - says how to pair (BT CHIRP, press 5, type the KEY the radio shows) instead of showing a status number
  - waits while the pairing code is typed, then carries on with the same connection
- Packet size: the radio stays at 23 bytes and PocketRepeater sends 20-byte pieces to match (this was already the case)

## PocketRepeater 1.2.2

- Baofeng UV-5R Mini running the open firmware Open-UV5R-Mini (in testing): open BT CHIRP on the radio (MENU > BLUETOOTH > BT CHIRP) and pair the phone once (press 5 there for pairing mode, then type the code it shows)
  - its 64-byte settings areas are sent at their real size when the radio asks for that
  - every upload now ends the session properly, so the open firmware saves right away and the channels are read back and checked
- If a radio only talks to a paired phone, PocketRepeater starts Android's pairing prompt and says what to do
- Clearer message when a stock Mini restarts after an upload

## PocketRepeater 1.2.1

- New: Baofeng UV-5G Mini (tested) and UV-5R Mini (should work) over Bluetooth. Turn on MENU > Wireless CPS on the radio, then connect as usual.
  - Read, backup, push, rearrange and restore work on channels 1-255; channels past 255 are left as they are
  - Changes go to the radio as one full upload of its memory (the radio ignores single-block writes), then the radio restarts; reconnect to see the new channels
  - Each write reads the radio's own record first, so busy lockout, PTT ID, DTMF settings and 12-character names are kept
  - UV-5G Mini: channels 1-30 are the fixed GMRS channels and are skipped; it only transmits on GMRS, so ham repeaters go in receive-only
  - Protocol as worked out by CHIRP's UV-5R Mini driver
- The log lists the Bluetooth services of any radio that isn't a BTECH type, to help add more radios

## PocketRepeater 1.1.1

- GitHub page with screenshots, MIT license, and release and screenshot tools. The app is the same as 1.1.0.

## PocketRepeater 1.1.0

- New: Trip planner (FIND > Trip planner), from Go Bag Command. Give it FROM, an optional VIA and TO, and it picks the repeaters you'll most likely reach along the drive:
  - covers each stretch of road with two repeaters where it can, counts what's already in the radio, and adds the fewest new ones (you set the limit)
  - real roads when online (OpenStreetMap / OSRM, internet needed only while planning); straight lines and towns from the repeater list when offline
  - lists them in driving order with the mile, how far off the road, and gaps with no coverage
  - names them like PALOMAR 2M or ESCO 70, never repeating a name already in the radio; your own names win
  - Mark and push: they fill the channels in driving order
- Help: a Trip planner page

## PocketRepeater 1.0.0

First public release.

- Other radios: knows the names of BTECH, Vero, Radioddity and other Benshi-based radios; shows the radio's own name
- Reads what the radio can tune: repeaters it can't use are marked [NOT ON RADIO] and left out; ones it can only receive are written receive-only
- Warns when a listing's offset puts transmit outside the ham bands
- Skips channels the radio has locked (GMRS radios' built-in channels) when pushing and rearranging
- Radios without medium power get high instead; radios without channel groups hide the group options
- Falls back to the compact Bluetooth command layouts some firmware uses, if the radio doesn't answer the standard one
- Hot pink is the default theme for new installs
- My repeaters can be imported from a file (for moving to a new phone or install)
- Push: view the whole group and pick the start channel; repeaters are unmarked once written
- Channel editor: tap an empty channel to put one of My repeaters in it
- Writes check the settings that matter, not spare bits; a retry carries on where it stopped
- In-app updates from GitHub releases

Earlier test builds (0.1-0.5) added: Bluetooth connect, read and backup; offline HearHam ham and GMRS lists; location, band and radius search; mark, name and push; channel groups; rearrange editor; restore; HRL look and themes.
