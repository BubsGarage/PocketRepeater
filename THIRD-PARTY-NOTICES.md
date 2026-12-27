# Third-party notices

PocketRepeater's code is its own (MIT). It builds on what these projects documented and published:

- **benlink** by Kyle Husmann (https://github.com/khusmann/benlink), Apache-2.0. The Bluetooth protocol for Benshi-based radios: message layout, channel records, device info and status.
- **HTCommander** by Ylian Saint-Hilaire (https://github.com/Ylianst/HTCommander), Apache-2.0. Channel group commands (switch, read and write names), the frequency-range reply, known radio names, and the compact BLE command layouts.
- **CHIRP** (https://chirpmyradio.com), GPLv3: the UV-5R Mini clone protocol, scrambling and channel layout come from what its baofeng_uv17Pro driver documents. PocketRepeater implements them itself; no CHIRP code is included.
- **myGMRS.com** GMRS repeater data (https://mygmrs.com), used with permission. Built into the app as app/src/main/assets/gmrs/mygmrs.csv. This data is NOT covered by PocketRepeater's MIT license: ask myGMRS before reusing it.
- **US-Cities-Database** by Kelvin S. do Prado (MIT, https://github.com/kelvins/US-Cities-Database) and the **zipcodes** package (MIT): town coordinates used to place the myGMRS repeaters. tools/data/us_cities.csv, with its license beside it.
- **HearHam.com** repeater data (https://hearham.com), offered free for use in applications. Ham list from the JSON API; GMRS lists from its per-state CSV files.
- **OpenStreetMap** (https://www.openstreetmap.org/copyright): the trip planner's place lookups (Nominatim) and driving routes (OSRM, https://project-osrm.org) use OpenStreetMap data, © OpenStreetMap contributors, ODbL. Only used while planning a trip with ROADS ONLINE.
- **OpenStreetMap map tiles** (https://tile.openstreetmap.org): the map under the radar, © OpenStreetMap contributors (https://www.openstreetmap.org/copyright), shown on the radar screen. Tiles are fetched only for the area on screen, cached for at least 7 days, with a user agent naming the app, per the OSM tile usage policy. Turn the map off for radar only.
- **Go Bag Command** (Bub's Garage): the trip planner's method (route sampling, coverage, fewest-repeater choice, place-code names).
- **DejaVu Sans Mono** font (https://dejavu-fonts.github.io), Bitstream Vera / DejaVu license.

PocketRepeater is not affiliated with BTECH, Benshi, Vero, Radioddity, HearHam or myGMRS.
