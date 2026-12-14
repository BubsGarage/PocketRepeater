package com.bubsgarage.pocketrepeater;

import android.graphics.Color;

/**
 * HRL DOS colour themes: the one shared theme file for every Hamer Radio Labs phone app
 * (APRS2TAK, PocketPacket, PocketHF, PocketRecon and anything after).
 *
 * Exact values from the Go Bag Command style spec. Drop-in replacement for the HrlTheme.java
 * already in APRS2TAK and PocketPacket: same tokens, same 14 themes, same method names.
 * Change a theme here, then copy this file into each app so they all stay matched.
 *
 * Token roles (what each colour is for):
 *   LOGO0..LOGO4  logo / banner gradient, brightest to darkest (LOGO1-3 recolour the badge stripes)
 *   SEC0..SEC2    section colours; use sec(i) to cycle them down a menu
 *   HOT           selected item, key text, the white of the HRL lettering
 *   SUB           sub-headings and secondary text
 *   DIM           hints, disabled items, timestamps
 *   FRAME         box borders and divider lines
 *   ALERT         errors and warnings
 *   STN           a station / callsign heard recently
 *   STN_OLD       a station that has gone stale
 *   BLACK         the background, always pure black
 */
final class HrlTheme {
    // colour tokens
    static final int LOGO0 = 0, LOGO1 = 1, LOGO2 = 2, LOGO3 = 3, LOGO4 = 4;
    static final int SEC0 = 5, SEC1 = 6, SEC2 = 7;
    static final int HOT = 8, SUB = 9, DIM = 10, FRAME = 11, ALERT = 12, STN = 13, STN_OLD = 14;
    static final int BLACK = 15;

    /** Theme a fresh install starts on. */
    static final String DEFAULT = "hot pink";   // PocketRepeater starts on hot pink (the other HRL apps use dark orange)

    /** SharedPreferences key every app saves the picked theme under. */
    static final String KEY_THEME = "theme";

    // HRL artwork colours (the badge/logo PNGs and the app icons). Logos.java maps these to theme roles.
    static final int ART_WHITE = 0xFFFFFFFF, ART_RED = 0xFFE8452C, ART_ORANGE = 0xFFF28C28,
            ART_YELLOW = 0xFFF5C518, ART_GREY = 0xFFBDBDBD;
    /** Launcher-icon background behind the HRL badge. */
    static final int ICON_BG = 0xFF141414;
    // App codes on the launcher icons: 2TAK orange, PP yellow, HF red.
    static final int ICON_2TAK = ART_ORANGE, ICON_PP = ART_YELLOW, ICON_HF = ART_RED;

    // Shared type: DejaVu Sans Mono, files res/font/dejavu_sans_mono.ttf and dejavu_sans_mono_bold.ttf.

    final String name;
    final String note;
    private final int[] colors = new int[16];

    /** hex order: logo0..logo4, sec0..sec2, hot, sub, dim, frame, alert, stn, stn_old */
    HrlTheme(String name, String note, String... hex) {
        this.name = name;
        this.note = note;
        for (int i = 0; i < 15; i++) colors[i] = Color.parseColor(hex[i]);
        colors[BLACK] = Color.BLACK;
    }

    int color(int token) {
        return colors[token];
    }

    static int sec(int index) {
        return SEC0 + (index % 3);
    }

    static final HrlTheme[] ALL = {
        new HrlTheme("green", "classic green screen",
                "#87ff00", "#5fff00", "#00ff00", "#00d700", "#00af00", "#00d700", "#00d700", "#00d700", "#87ff00", "#5fff00", "#008700", "#00af00", "#ff0000", "#ffff00", "#af8700"),
        new HrlTheme("blue", "cool blue terminal",
                "#00ffff", "#00d7ff", "#00afff", "#0087ff", "#005fff", "#00afff", "#00afff", "#00afff", "#00ffff", "#00d7ff", "#005f87", "#0087ff", "#ff0000", "#ffff00", "#af8700"),
        new HrlTheme("purple", "deep purple",
                "#ff87ff", "#d787ff", "#d75fff", "#af5fff", "#875fff", "#d75fff", "#d75fff", "#d75fff", "#ff87ff", "#d787ff", "#875faf", "#af5fff", "#ff0000", "#ffff00", "#af8700"),
        new HrlTheme("mix", "green, blue & purple",
                "#00ff00", "#00ffff", "#00afff", "#af5fff", "#ff87ff", "#00ff00", "#00afff", "#d75fff", "#ffffff", "#00ffff", "#005f87", "#af5fff", "#ff0000", "#ffff00", "#af8700"),
        new HrlTheme("amber", "old amber monitor",
                "#ffff00", "#ffd700", "#ffaf00", "#ff8700", "#ff5f00", "#ffaf00", "#ffaf00", "#ffaf00", "#ffff00", "#ffd700", "#875f00", "#ff8700", "#ff0000", "#00ffff", "#008787"),
        new HrlTheme("dark orange", "burnt orange glow",
                "#ff8700", "#d78700", "#d75f00", "#af5f00", "#875f00", "#d75f00", "#d75f00", "#d75f00", "#ffaf00", "#d78700", "#875f00", "#af5f00", "#ff0000", "#00ffff", "#008787"),
        new HrlTheme("red", "night-vision red",
                "#ff8787", "#ff5f5f", "#ff0000", "#d70000", "#af0000", "#ff0000", "#ff0000", "#ff0000", "#ff8787", "#ff5f5f", "#870000", "#af0000", "#ffffff", "#ffff00", "#af8700"),
        new HrlTheme("orange & green", "hunter orange & green",
                "#ffaf00", "#ff8700", "#d78700", "#87d700", "#00ff00", "#ff8700", "#00ff00", "#ffaf00", "#ffffff", "#afd787", "#af5f00", "#ff8700", "#ff0000", "#00ffff", "#008787"),
        new HrlTheme("synthwave", "80s neon sunset",
                "#ffff00", "#ffaf00", "#ff5faf", "#d700ff", "#8700ff", "#ff5faf", "#00ffff", "#d700ff", "#00ffff", "#d7afff", "#5f5f87", "#8700ff", "#ff0000", "#ffff00", "#af8700"),
        new HrlTheme("miami vice", "80s teal & pink",
                "#5fffff", "#00ffff", "#00d7d7", "#ff87d7", "#ff5fd7", "#00d7d7", "#ff87d7", "#5fffff", "#ffffff", "#afffff", "#008787", "#ff5fd7", "#ff0000", "#ffff00", "#af8700"),
        new HrlTheme("tron", "1982 light-cycle glow",
                "#d7ffff", "#afffff", "#87ffff", "#5fffff", "#00ffff", "#00ffff", "#ffaf00", "#00d7ff", "#ffffff", "#87ffff", "#005f87", "#00afff", "#ff0000", "#ffaf00", "#af5f00"),
        new HrlTheme("game boy", "1989 handheld greens",
                "#d7ff5f", "#afd700", "#afaf00", "#87af00", "#5f8700", "#afd700", "#87af00", "#afaf00", "#d7ff5f", "#afd787", "#5f5f00", "#5f8700", "#ff0000", "#ffffff", "#949494"),
        new HrlTheme("vaporwave", "90s pastel dream",
                "#ffafff", "#ff87ff", "#d7afff", "#afafff", "#87ffff", "#ffafff", "#87ffff", "#d7afff", "#ffffff", "#d7d7ff", "#875f87", "#af87ff", "#ff0000", "#87ffd7", "#008787"),
        new HrlTheme("hot pink", "neon bubblegum",
                "#ffafd7", "#ff87d7", "#ff5fd7", "#ff00af", "#d70087", "#ff5fd7", "#ff5fd7", "#ff5fd7", "#ffd7ff", "#ff87d7", "#875f87", "#d70087", "#ffff5f", "#00ffff", "#008787"),
        new HrlTheme("commodore 64", "1982 home computer",
                "#afd7ff", "#87d7ff", "#87afff", "#8787ff", "#875fff", "#87afff", "#afafff", "#8787ff", "#ffffff", "#afd7ff", "#5f5faf", "#5f5fff", "#ff0000", "#ffff00", "#af8700"),
    };

    static HrlTheme byName(String name) {
        for (HrlTheme t : ALL) if (t.name.equals(name)) return t;
        for (HrlTheme t : ALL) if (t.name.equals(DEFAULT)) return t;
        return ALL[0];
    }
}
