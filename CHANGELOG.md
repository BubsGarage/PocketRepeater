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
