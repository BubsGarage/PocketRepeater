## PocketRepeater 0.5.6

- Push: "Start at channel" opens the whole group so you can see what's where, then tap the first channel to fill (or "First empty channel")

## PocketRepeater 0.5.5

- New channels set the same flag bit the UV-Pro sets on every channel it saves (flags d4, not d0), so writes match the radio byte for byte

## PocketRepeater 0.5.4

- After a push, the repeaters written to the radio are unmarked so the next search starts fresh (any that didn't fit stay marked)

## PocketRepeater 0.5.3

- Fix: writing checked the read-back byte for byte, so a channel the radio stored with a spare bit set counted as a failure. Now it checks the settings that matter
- Fix: a retry no longer mistakes channels written by the earlier try for outside changes; it carries on from where it stopped

## PocketRepeater 0.5.2

- Channel editor: the "changed on the radio" check matches channels by number and re-reads a channel before deciding it changed; the message says what changed and the log shows the bytes

## PocketRepeater 0.5.1

- Rearrange editor: tap an empty channel to put one of My repeaters in it, or type in a new one

## PocketRepeater 0.5.0

- In-app updates from GitHub releases: CONFIG > Updates, plus a quiet daily check
- Hot pink theme
- My repeaters: add your own repeaters by hand
- GMRS lists from HearHam read correctly; GMRS channels written normally
- Channel groups: switch, name, and pick the group before pushing
- Rearrange channels with on-screen arrows
- Rename repeaters before pushing
- HRL look throughout, HRL-style pop-ups
