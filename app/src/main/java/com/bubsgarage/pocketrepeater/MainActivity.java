package com.bubsgarage.pocketrepeater;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

import com.bubsgarage.pocketrepeater.core.UpdateCheck;
import com.bubsgarage.pocketrepeater.core.UpdateDownload;

import static com.bubsgarage.pocketrepeater.HrlTheme.ALERT;
import static com.bubsgarage.pocketrepeater.HrlTheme.DIM;
import static com.bubsgarage.pocketrepeater.HrlTheme.FRAME;
import static com.bubsgarage.pocketrepeater.HrlTheme.HOT;
import static com.bubsgarage.pocketrepeater.HrlTheme.LOGO0;
import static com.bubsgarage.pocketrepeater.HrlTheme.LOGO1;
import static com.bubsgarage.pocketrepeater.HrlTheme.LOGO2;
import static com.bubsgarage.pocketrepeater.HrlTheme.LOGO3;
import static com.bubsgarage.pocketrepeater.HrlTheme.LOGO4;
import static com.bubsgarage.pocketrepeater.HrlTheme.SEC0;
import static com.bubsgarage.pocketrepeater.HrlTheme.STN;
import static com.bubsgarage.pocketrepeater.HrlTheme.SUB;

/**
 * PocketRepeater's screens, drawn on the HRL 44-column grid (TermView) in the same
 * style as PocketPacket, PocketHF, PocketRecon, APRS2TAK and Go Bag Command.
 */
@SuppressLint("MissingPermission")
public class MainActivity extends Activity implements RadioLink.Listener {

    static final String PREFS = "pocketrepeater";
    static final String KEY_THEME = HrlTheme.KEY_THEME;
    static final String KEY_CRT = "crt";
    static final String KEY_LAST_ADDR = "lastRadioAddr", KEY_LAST_NAME = "lastRadioName";
    static final String KEY_UNITS = "units";        // "mi" or "km"
    static final String KEY_POWER = "power";        // "H", "M", "L"
    static final String KEY_TSQL = "tsql";
    static final String KEY_GMRS = "gmrs";          // search GMRS instead of ham
    static final String KEY_BANDS = "bands";
    static final String KEY_RADIUS = "radiusIdx";
    static final String KEY_FMONLY = "fmOnly";
    static final String KEY_LOC_LAT = "locLat", KEY_LOC_LON = "locLon", KEY_LOC_LABEL = "locLabel";
    static final String KEY_MARKS = "marks";
    static final String KEY_TRIP_FROM = "tripFrom", KEY_TRIP_VIA = "tripVia", KEY_TRIP_TO = "tripTo";
    static final String KEY_TRIP_REACH = "tripReach", KEY_TRIP_MAX = "tripMax", KEY_TRIP_ROADS = "tripRoads";
    static final String KEY_TRIP_ORDER = "tripOrder";    // keys of the marked trip repeaters, in driving order
    static final String KEY_START = "startCh";
    static final String KEY_GMRS_RX = "gmrsRxOnly";     // optional: write GMRS channels with transmit off

    static final String REPO = "BubsGarage/PocketRepeater";

    // update check (GitHub releases), same as PocketPacket
    static final String KEY_UPD_AUTO = "updAuto";       // check once a day when the app opens (default on)
    static final String KEY_UPD_LAST = "updLast";       // when we last asked GitHub (ms)
    static final String KEY_UPD_VER = "updVer";         // newest version GitHub has ("1.1")
    static final String KEY_UPD_APK = "updApk";         // its APK download link
    static final String KEY_UPD_PAGE = "updPage";       // its release page
    static final String KEY_UPD_NOTES = "updNotes";     // its release notes
    static final String KEY_UPD_SKIP = "updSkip";       // "Not now" hides the main-screen banner for this version
    private static final long UPD_EVERY = 24L * 3600 * 1000;
    private boolean updChecking = false;
    // in-app update download: the app fetches the APK itself, then hands it to Android's installer
    private static final int DL_IDLE = 0, DL_RUNNING = 1, DL_READY = 2, DL_FAILED = 3;
    private int dlState = DL_IDLE;
    private String dlVer = "";
    private long dlDone = 0, dlTotal = -1, dlLastDraw = 0;
    private String dlError = "";
    private File dlFile = null;
    private AtomicBoolean dlCancel = null;
    private boolean installPending = false;     // waiting for "Allow from this source"

    static final String HAM_URL = "https://hearham.com/api/repeaters/v1";

    private static final int[] RADII = {5, 10, 25, 50, 100, 200};
    private static final int MAX_RESULTS = 200;
    private static final Pattern RADIO_NAME = Pattern.compile("(?i).*(UV-?PRO|UV-?50|GMRS-?PRO|GMRS-?50|VR-?N7|GA-?5|DB50|AP-2|ZASTONE|BTECH|BENSHI|5R ?MINI|5G ?MINI|5RMINI|MINI-?5|UV-?5R|BAOFENG).*");

    private static final int REQ_BT = 1, REQ_LOC = 2, REQ_EXPORT = 3, REQ_BT_ON = 4, REQ_CHIRP = 5, REQ_WINLINK = 6,
            REQ_MOVE_SAVE = 7, REQ_MOVE_OPEN = 8;
    private static final int COLS = TermView.COLS;
    private static final int W = COLS - 4;           // usable width inside a ║ frame ║
    private static final int ST_OK = 0, ST_FAIL = 1, ST_INFO = 2;

    private static boolean booted = false;            // boot splash once per app start

    private SharedPreferences prefs;
    private HrlTheme theme;
    private boolean crt;
    private Typeface regular, bold;
    private TermView body, footer;
    private ScrollView scroll;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayDeque<String> stack = new ArrayDeque<>();
    private String screen = "main";

    private String message = "";
    private int messageTok = HOT;
    private long messageUntil = 0;

    // boot animation state
    private boolean booting = false;
    private int bootPhase = 0;
    private TermView.Img splashImg;
    private final List<String> biosText = new ArrayList<>();
    private final List<String> biosTag = new ArrayList<>();
    private final List<Integer> biosTagTok = new ArrayList<>();
    private int typed = 0;

    // radio
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private RadioLink link;
    private Repeater form;                            // repeater being added or edited
    private boolean formOffsetSet;
    private int formSlot = -1;                         // editor channel to fill once the form is saved                    // user typed an offset (don't replace it with the standard one)
    private BluetoothLeScanner scanner;
    private boolean scanning;
    private final Map<String, ScanResult> found = new LinkedHashMap<>();
    private volatile Proto.DevInfo devInfo;
    private volatile Proto.HtStatus htStatus;
    private final List<Channel> channels = Collections.synchronizedList(new ArrayList<>());
    private volatile int encoderOk = -1, encoderTotal = 0;
    private volatile File lastBackup;
    private volatile String busy = null;              // what the radio worker is doing, or null
    private int probeResult = -1;
    private volatile String[] groupNames = new String[0];
    private volatile List<Proto.Band> radioBands = new ArrayList<>();   // what the radio can tune, empty = unknown
    static final int FIT_OK = 0, FIT_RX_ONLY = 1, FIT_NO = 2;

    // channel editor: a working copy of the group, and the bytes it started from
    private List<Channel> draft = null;
    private List<byte[]> draftBase = null;
    private int lastMoved = -1;                        // highlighted so you can follow a channel as it moves
    private java.util.TreeSet<Integer> picked;           // channel editor: ticked slots while selecting, null otherwise

    // repeater lists
    private volatile boolean listsLoading = false;
    private List<Repeater> results = new ArrayList<>();

    // GPS
    private LocationManager lm;
    private LocationListener gpsListener;

    private final StringBuilder log = new StringBuilder();
    private SharedPreferences names;                   // repeater key -> channel name the user picked
    private volatile TripPlanner.Plan trip;             // the last trip plan (kept until the app closes)
    private volatile boolean tripBusy;
    private static final int[] TRIP_REACH = {10, 15, 20, 25, 30};
    private static final int[] TRIP_MAX = {5, 10, 15, 20, 30};

    // ================================================================ lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        names = getSharedPreferences(PREFS + "_names", MODE_PRIVATE);
        spots = getSharedPreferences(PREFS + "_spots", MODE_PRIVATE);
        ants = getSharedPreferences(PREFS + "_antennas", MODE_PRIVATE);
        favs = getSharedPreferences(PREFS + "_favorites", MODE_PRIVATE);
        theme = HrlTheme.byName(prefs.getString(KEY_THEME, HrlTheme.DEFAULT));
        crt = prefs.getBoolean(KEY_CRT, false);
        try {
            regular = getResources().getFont(R.font.dejavu_sans_mono);
            bold = getResources().getFont(R.font.dejavu_sans_mono_bold);
        } catch (Exception e) {
            regular = Typeface.MONOSPACE;
            bold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
        }
        Logos.load(this);
        link = new RadioLink(this, this);
        RadioHandoff.setHolder(handoff);
        CommanderHost.radio = handoff;
        CommanderLink.watch(this);
        File[] old = Backup.list(this);
        if (old.length > 0) lastBackup = old[0];
        loadLists();
        loadMine();
        if (afterRestart != null) {
            final String m = afterRestart;
            afterRestart = null;
            handler.postDelayed(() -> showMessage(m, STN), 900);
        }

        Window win = getWindow();
        win.setBackgroundDrawable(new ColorDrawable(Color.BLACK));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setBackgroundColor(Color.BLACK);
        body = new TermView(this, regular, bold);
        scroll.addView(body, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        footer = new TermView(this, regular, bold);

        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        makeMapView();
        root.addView(mapBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(footer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);

        // Draw edge to edge with padding for the status / navigation bars.
        root.setOnApplyWindowInsetsListener((v, in) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets b = in.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout());
                v.setPadding(b.left, b.top, b.right, b.bottom);
                return WindowInsets.CONSUMED;
            }
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                    in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in.consumeSystemWindowInsets();
        });

        if (savedInstanceState == null && wantsMap(getIntent())) {
            booted = true;                       // straight there, no boot screen
            render(true);
            handler.post(this::showMap);
        } else if (!booted) {
            booted = true;
            startBoot();
        } else {
            render(true);
        }
    }

    /** PocketCommander's REPEATERS button. Not when Android reopens an old one from the recent apps. */
    private static boolean wantsMap(Intent i) {
        return i != null && "map".equals(i.getStringExtra("open"))
                && (i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0;
    }

    private void showMap() {
        if (booting) finishBoot();
        if (!screen.equals("map")) openMap(false);
        long hz = getIntent().getLongExtra("hz", 0);
        if (hz > 0) showRepeater(hz, 40);
        else findMe(true);
    }

    /** Picks the repeater on this frequency nearest to the place in the intent, or to the search location. */
    private void showRepeater(long hz, int tries) {
        if (!screen.equals("map")) return;
        if (listsLoading && tries > 0) {
            handler.postDelayed(() -> showRepeater(hz, tries - 1), 500);
            return;
        }
        double la = getIntent().getDoubleExtra("lat", hasLoc() ? locLat() : 999), lo = getIntent().getDoubleExtra("lon", hasLoc() ? locLon() : 999);
        Repeater best = null;
        double near = Double.MAX_VALUE;
        for (Repeater r : Repeaters.filtered(true, true, new HashSet<>(Arrays.asList("2M", "1.25M", "70CM", "6M", "10M", "33CM", "OTHER")), false)) {
            if (Math.abs(r.outHz - hz) > 1000) continue;
            double d = la > 90 ? 0 : Geo.km(la, lo, r.lat, r.lon);
            if (d >= near) continue;
            near = d;
            best = r;
        }
        if (best == null) {
            showMessage("No repeater listed on " + String.format(Locale.US, "%.3f", hz / 1e6), ALERT);
            return;
        }
        String kind = best.gmrs ? "gmrs" : "ham";
        if (!mapShow().equals("both") && !mapShow().equals(kind)) setMapShow(kind);
        mapSel = best;
        mapView.center(best.lat, best.lon, 15);
        render(false);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (!wantsMap(i)) return;
        setIntent(i);
        showMap();
    }

    @Override
    protected void onDestroy() {
        stopScan();
        stopGps();
        if (areaCancel != null) areaCancel.set(true);
        clearCover();
        if (tiles != null) tiles.close();
        if (terrainStore != null) terrainStore.close();
        link.close();
        RadioHandoff.clearHolder(handoff);
        if (CommanderHost.radio == handoff) CommanderHost.radio = null;
        CommanderLink.push(this);
        worker.shutdownNow();
        loader.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (booting) {
            finishBoot();
        } else if (picked != null && screen.equals("chans")) {
            picked = null;   // back leaves selecting first, keeping the edits
            render(false);
        } else if (!stack.isEmpty()) {
            spotFor = null;
            if (screen.equals("map")) saveMapPlace();
            screen = stack.pop();
            render(true);
        } else {
            super.onBackPressed();
        }
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!booting) {
                if (screen.equals("main") || screen.equals("radio") || screen.equals("push")
                        || (screen.equals("map") && mapSel == null && spotFor == null && !mapHint().equals(hintShown))) render(false);
                renderFooter();
            }
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        RadioHandoff.setScreen(t -> {
            showMessage(t, ALERT);
            if (!booting) render(false);
        });
        if (!booting) render(false);
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 1000);
        findMe(false);
        if (prefs.getBoolean(KEY_UPD_AUTO, true)
                && System.currentTimeMillis() - prefs.getLong(KEY_UPD_LAST, 0) > UPD_EVERY) checkForUpdates(false);
        if (installPending && dlState == DL_READY) {
            // back from Android's "Install unknown apps" screen
            if (getPackageManager().canRequestPackageInstalls()) {
                installUpdate();
            } else {
                installPending = false;
                showMessage("Installing isn't allowed yet. Tap Install to try again.", ALERT);
            }
        }
        if (dlState == DL_IDLE && updateVersion().isEmpty()) clearUpdateFiles();   // tidy up after updating
    }

    @Override
    protected void onPause() {
        RadioHandoff.setScreen(null);
        handler.removeCallbacks(tick);
        saveMapPlace();
        super.onPause();
    }

    /** Redraw from any thread. */
    private void refresh() {
        handler.post(() -> {
            if (!booting) render(false);
        });
    }

    // ================================================================ navigation and drawing

    private void go(String s) {
        stack.push(screen);
        screen = s;
        render(true);
    }

    private void render(boolean toTop) {
        boolean map = onMap() && !booting;
        mapBox.setVisibility(map ? View.VISIBLE : View.GONE);
        scroll.setVisibility(map ? View.GONE : View.VISIBLE);
        if (map) {
            renderMap();
            renderFooter();
            return;
        }
        List<TermView.Row> rows = new ArrayList<>();
        List<TermView.Img> imgs = new ArrayList<>();
        switch (screen) {
            case "group": buildGroup(rows, imgs); break;
            case "detail": buildDetail(rows, imgs); break;
            case "sight": buildSight(rows, imgs); break;
            case "cover": buildCover(rows, imgs); break;
            case "save": buildSave(rows, imgs); break;
            case "areas": buildAreas(rows, imgs); break;
            case "radio": buildRadio(rows, imgs); break;
            case "chans": buildChannels(rows, imgs); break;
            case "groups": buildGroups(rows, imgs); break;
            case "sets": buildSets(rows, imgs); break;
            case "setpick": buildSetPick(rows, imgs); break;
            case "chirp": buildChirp(rows, imgs); break;
            case "mine": buildMine(rows, imgs); break;
            case "editrep": buildRepeaterForm(rows, imgs); break;
            case "restore": buildRestore(rows, imgs); break;
            case "loc": buildLocation(rows, imgs); break;
            case "bands": buildBands(rows, imgs); break;
            case "search": buildSearch(rows, imgs); break;
            case "results": buildResults(rows, imgs); break;
            case "favs": buildFavs(rows, imgs); break;
            case "move": buildMove(rows, imgs); break;
            case "radar": buildRadar(rows, imgs); break;
            case "trip": buildTrip(rows, imgs); break;
            case "marked": buildMarked(rows, imgs); break;
            case "push": buildPush(rows, imgs); break;
            case "pickstart": buildPickStart(rows, imgs); break;
            case "log": buildLog(rows, imgs); break;
            case "themes": buildThemes(rows, imgs); break;
            case "update": buildUpdate(rows, imgs); break;
            default:
                if (screen.startsWith("help:")) buildHelp(rows, imgs, screen.substring(5));
                else buildMain(rows, imgs);
        }
        body.setTheme(theme, crt);
        body.setMinRows(0);
        body.setContent(rows, imgs);
        if (toTop) scroll.scrollTo(0, 0);
        renderFooter();
    }

    private void renderFooter() {
        List<TermView.Row> f = new ArrayList<>();
        if (!message.isEmpty() && System.currentTimeMillis() < messageUntil) {
            for (String line : wrap(message, COLS - 2)) f.add(center(line, messageTok, true));
        } else if (busy != null) {
            message = "";
            f.add(center(fit(busy, COLS - 2), HOT, true));
        } else {
            message = "";
            f.add(new TermView.Row());
        }
        String hint;
        if (booting) hint = "TAP TO SKIP";
        else if (screen.equals("main")) hint = "TAP AN ITEM    BACK = EXIT";
        else if (onMap()) hint = "DRAG / PINCH TO MOVE    [ BACK ]";
        else hint = "TAP AN ITEM    [ BACK = MENU ]";
        TermView.Row h = center(hint, DIM, true);
        if (!booting && !screen.equals("main")) {
            h.tap = col -> onBackPressed();
            h.pressTok = DIM;
        } else {
            h.noPress();
        }
        f.add(h);
        footer.setTheme(theme, false);
        footer.setContent(f, null);
    }

    private void showMessage(String text, int tok) {
        handler.post(() -> {
            message = text;
            messageTok = tok;
            messageUntil = System.currentTimeMillis() + 6000;
            renderFooter();
            handler.postDelayed(this::renderFooter, 6100);
        });
    }

    private void setBusy(String what) {
        busy = what;
        handler.post(this::renderFooter);
    }

    // ================================================================ main menu

    /** 4-wide block letters in the Go Bag Command / APRS2TAK banner style. */
    private static final String[][] BANNER = {
            {"P", "███ ", "█  █", "███ ", "█   ", "█   "},
            {"O", " ██ ", "█  █", "█  █", "█  █", " ██ "},
            {"C", " ███", "█   ", "█   ", "█   ", " ███"},
            {"K", "█  █", "█ █ ", "██  ", "█ █ ", "█  █"},
            {"E", "████", "█   ", "███ ", "█   ", "████"},
            {"T", "████", " ██ ", " ██ ", " ██ ", " ██ "},
            {"R", "███ ", "█  █", "███ ", "█ █ ", "█  █"},
            {"A", " ██ ", "█  █", "████", "█  █", "█  █"},
    };

    private static String glyph(char c, int row) {
        for (String[] g : BANNER) if (g[0].charAt(0) == c) return g[row + 1];
        return "    ";
    }

    private void banner(List<TermView.Row> rows, String word) {
        int[] toks = {LOGO0, LOGO1, LOGO2, LOGO3, LOGO4};
        for (int i = 0; i < 5; i++) {
            StringBuilder sb = new StringBuilder();
            for (int k = 0; k < word.length(); k++) {
                if (k > 0) sb.append(' ');
                sb.append(glyph(word.charAt(k), i));
            }
            String line = sb.toString();
            int pad = Math.max(0, (COLS - line.length()) / 2);
            rows.add(new TermView.Row().add(spaces(pad), SEC0).add(line, toks[i]));
        }
    }

    private boolean connected() {
        return link.isReady();
    }

    private boolean gmrsMode() {
        return prefs.getBoolean(KEY_GMRS, false);
    }

    private Set<String> bands() {
        return new HashSet<>(prefs.getStringSet(KEY_BANDS, new HashSet<>(Arrays.asList("2M", "70CM"))));
    }

    private String bandsText() {
        if (gmrsMode()) return "GMRS";
        List<String> b = new ArrayList<>();
        for (String x : Repeaters.HAM_BANDS) if (bands().contains(x)) b.add(x);
        return b.isEmpty() ? "NONE" : String.join(" ", b);
    }

    private boolean km() {
        return "km".equals(prefs.getString(KEY_UNITS, "mi"));
    }

    private int radiusIdx() {
        return Math.max(0, Math.min(RADII.length - 1, prefs.getInt(KEY_RADIUS, 2)));
    }

    private String radiusText() {
        return RADII[radiusIdx()] + (km() ? " KM" : " MI");
    }

    private double radiusKm() {
        return km() ? RADII[radiusIdx()] : RADII[radiusIdx()] * Geo.KM_PER_MI;
    }

    private boolean hasLoc() {
        return prefs.contains(KEY_LOC_LAT);
    }

    private double locLat() {
        return Double.parseDouble(prefs.getString(KEY_LOC_LAT, "0"));
    }

    private double locLon() {
        return Double.parseDouble(prefs.getString(KEY_LOC_LON, "0"));
    }

    private String locLabel() {
        return hasLoc() ? prefs.getString(KEY_LOC_LABEL, "set") : "not set";
    }

    private Set<String> marks() {
        return new HashSet<>(prefs.getStringSet(KEY_MARKS, new HashSet<>()));
    }

    /** The channel number to show for slot id: on a UV-5R Mini, counted across its 999 (its groups are windows of them). */
    private int chNo(int id) {
        MiniRadio mr = link == null ? null : link.mini();
        return mr == null ? id + 1 : mr.first() + id + 1;
    }

    /** chNo for a slot in group g. */
    private int chNoIn(int g, int id) {
        MiniRadio mr = link == null ? null : link.mini();
        return mr == null ? id + 1 : MiniRadio.first(g) + id + 1;
    }

    private int channelCount() {
        MiniRadio mr = link == null ? null : link.mini();
        if (mr != null) return mr.size();            // the group it's on: the last one is shorter
        Proto.DevInfo d = devInfo;
        return d != null && d.channelCount > 0 ? d.channelCount : 30;
    }

    private boolean encoderGood() {
        return encoderOk >= 0 && encoderOk == encoderTotal && encoderTotal > 0;
    }

    private void buildMain(List<TermView.Row> rows, List<TermView.Img> imgs) {
        boolean conn = connected();
        int nMarks = marks().size();

        rows.add(new TermView.Row());
        imgs.add(new TermView.Img(Logos.badge(theme), 1, 1, 12, 6));
        rows.add(indent(14).add(" POCKETREPEATER ", HOT, true, true));
        rows.add(indent(14).add("Bluetooth repeater programmer", SUB));
        rows.add(indent(14).add(utcClock(), HOT));
        rows.add(indent(14).add(localClock(), SUB));
        rows.add(modeLine(indent(14), 30));
        rows.add(new TermView.Row());
        rows.add(new TermView.Row());
        banner(rows, "POCKET");
        rows.add(new TermView.Row());
        banner(rows, "REPEATER");
        rows.add(center("═══ by Hamer Radio Labs ═══", SUB, true));
        rows.add(new TermView.Row());
        String upd = updateVersion();
        if (!upd.isEmpty() && !upd.equals(prefs.getString(KEY_UPD_SKIP, ""))) {
            TermView.Row ur = center("► UPDATE v" + upd + " READY · TAP ◄", ALERT, true);
            ur.tap = c -> go("update");
            ur.pressTok = SEC0;
            rows.add(ur);
            rows.add(new TermView.Row());
        }

        // STATUS panel
        List<TermView.Row> st = new ArrayList<>();
        st.add(label("RADIO").add(fit(conn ? link.deviceName : "not connected", W - 10), conn ? STN : DIM, conn));
        Proto.HtStatus hs = htStatus;
        Proto.DevInfo di = devInfo;
        if (di != null) {
            String g = (hs != null && hs.currentRegion >= 0 ? groupLabel(hs.currentRegion) + " of " + di.regionCount : di.regionCount + " groups")
                    + "  ·  " + channels.size() + " ch";
            st.add(label("GROUP").add(fit(g, W - 10), SEC0, false));
        } else {
            st.add(label("GROUP").add("not read yet", DIM));
        }
        st.add(label("ENCODER").add(encoderOk < 0 ? "not checked" : encoderOk + "/" + encoderTotal + (encoderGood() ? " match" : " MISMATCH"),
                encoderOk < 0 ? DIM : encoderGood() ? STN : ALERT, encoderGood()));
        st.add(label("LOCATION").add(fit(locLabel(), W - 10), hasLoc() ? SEC0 : ALERT, false));
        st.add(label("SEARCH").add(fit(bandsText() + "  ·  " + radiusText(), W - 10), SEC0, false));
        String lists = listsLoading ? "loading..." : String.format(Locale.US, "%,d ham  ·  %,d GMRS", Repeaters.ham.size(), Repeaters.gmrs.size());
        st.add(label("LISTS").add(fit(lists, W - 10), Repeaters.ham.isEmpty() && !listsLoading ? ALERT : SEC0, false));
        st.add(label("MARKED").add(nMarks + (nMarks == 1 ? " repeater" : " repeaters"), nMarks > 0 ? HOT : DIM, nMarks > 0));
        File lb = lastBackup;
        st.add(label("BACKUP").add(fit(lb == null ? "none yet" : backupWhen(lb), W - 10), lb == null ? DIM : SEC0, false));
        panel(rows, "STATUS", SEC0, st);

        int sR = HrlTheme.sec(0), sF = HrlTheme.sec(1), sC = HrlTheme.sec(3), sH = HrlTheme.sec(4);

        // [R] RADIO
        List<TermView.Row> rd = new ArrayList<>();
        rd.add(item(sR, 1, "Connect radio", SEC0, conn ? "[CONNECTED]" : "[OFF]", conn ? HOT : DIM, c -> go("radio")));
        rd.add(item(sR, 2, "Read radio", SEC0, null, conn ? HOT : DIM, c -> readRadio()));
        rd.add(item(sR, 3, "Channels: view & rearrange", SEC0, "[" + channels.size() + "]", HOT, c -> go("chans")));
        int cg = curGroup();
        rd.add(item(sR, 4, "Channel groups", SEC0, !hasGroups() ? "[NONE]" : cg >= 0 ? "[" + fit(groupLabel(cg), 13) + "]" : "[" + groupNames.length + "]",
                hasGroups() ? HOT : DIM, c -> {
                    if (hasGroups()) go("groups");
                    else showMessage("This radio doesn't have channel groups", DIM);
                }));
        rd.add(item(sR, 5, "Create a backup", SEC0, conn ? "[SAVE]" : null, conn ? HOT : DIM, c -> backupNow()));
        rd.add(item(sR, 6, "Restore a backup", SEC0, "[" + Backup.list(this).length + "]", HOT, c -> go("restore")));
        rd.add(item(sR, 7, "Export last backup", SEC0, "[FILE]", SUB, c -> exportBackup()));
        rd.add(item(sR, 8, "Disconnect", SEC0, null, conn ? HOT : DIM, c -> disconnect()));
        section(rows, sR, 'R', "RADIO", rd);

        // [F] FIND REPEATERS
        List<TermView.Row> fr = new ArrayList<>();
        fr.add(item(sF, 1, "Search", SEC0, "[" + fit((gmrsMode() ? "GMRS" : "HAM") + " " + radiusText(), 14) + "]", HOT, c -> go("search")));
        TripPlanner.Plan tp = trip;
        fr.add(item(sF, 2, "Repeater map", SEC0, "[VIEW]", HOT, c -> openMap(false)));
        fr.add(item(sF, 3, "Radar", SEC0, "[VIEW]", HOT, c -> go("radar")));
        fr.add(item(sF, 4, "Trip planner", SEC0, tripBusy ? "[PLANNING]" : tp != null ? "[" + tp.picks.size() + " RPT]" : "[ROUTE]",
                HOT, c -> go("trip")));
        fr.add(item(sF, 5, "My repeaters", SEC0, "[" + Repeaters.mine.size() + "]", HOT, c -> go("mine")));
        fr.add(item(sF, 6, "Marked", SEC0, "[" + nMarks + "]", nMarks > 0 ? HOT : DIM, c -> go("marked")));
        fr.add(item(sF, 7, "Push marked to radio", SEC0, nMarks > 0 ? "[" + nMarks + "]" : null, nMarks > 0 ? HOT : DIM, c -> go("push")));
        int nFav = favs.getAll().size();
        fr.add(item(sF, 8, "Favorites", SEC0, "[" + (favOnly() ? "★ ONLY " : "") + nFav + "]", nFav > 0 ? HOT : DIM, c -> go("favs")));
        section(rows, sF, 'F', "FIND REPEATERS", fr);

        // [C] CONFIG
        List<TermView.Row> cf = new ArrayList<>();
        cf.add(item(sC, 1, "Color theme", SEC0, theme.name, SUB, c -> go("themes")));
        cf.add(item(sC, 2, "CRT scan lines", SEC0, crt ? "[ON]" : "[OFF]", crt ? HOT : DIM, c -> toggleCrt()));
        cf.add(item(sC, 3, "Distance units", SEC0, km() ? "KM" : "MILES", SUB, c -> {
            prefs.edit().putString(KEY_UNITS, km() ? "mi" : "km").apply();
            render(false);
        }));
        cf.add(item(sC, 4, "Update ham list", SEC0, listsLoading ? "[LOADING]" : String.format(Locale.US, "[%,d]", Repeaters.ham.size()),
                Repeaters.ham.isEmpty() && !listsLoading ? ALERT : SUB, c -> confirm(
                "Download the latest ham repeater list from HearHam, and Winlink's access point list? Needs internet once; "
                        + "everything else works offline. (The GMRS list comes with app updates.)", this::downloadLists)));
        cf.add(item(sC, 5, "Log", SEC0, "[VIEW]", SUB, c -> go("log")));
        String uv = updateVersion();
        cf.add(item(sC, 6, "Updates", SEC0, updChecking ? "[CHECKING]" : uv.isEmpty() ? "[CHECK]" : "[v" + uv + " NEW]",
                uv.isEmpty() ? DIM : ALERT, c -> { if (updateVersion().isEmpty()) checkForUpdates(true); else go("update"); }));
        boolean ua = prefs.getBoolean(KEY_UPD_AUTO, true);
        cf.add(item(sC, 7, "Auto update check", SEC0, ua ? "[DAILY]" : "[OFF]", ua ? HOT : DIM, c -> {
            prefs.edit().putBoolean(KEY_UPD_AUTO, !prefs.getBoolean(KEY_UPD_AUTO, true)).apply();
            render(false);
        }));
        cf.add(item(sC, 8, "Offline maps", SEC0, dlArea != null ? "[LOADING]" : "[" + savedAreas() + "]", SUB, c -> go("areas")));
        cf.add(item(sC, 9, "Move to a new phone", SEC0, "[FILE]", SUB, c -> moveMenu()));
        section(rows, sC, 'C', "CONFIG", cf);

        // [H] HELP
        List<TermView.Row> hl = new ArrayList<>();
        hl.add(item(sH, 1, "How it works", SEC0, null, HOT, c -> go("help:how")));
        hl.add(item(sH, 2, "Trip planner", SEC0, null, HOT, c -> go("help:trip")));
        hl.add(item(sH, 3, "Maps & line of sight", SEC0, null, HOT, c -> go("help:maps")));
        hl.add(item(sH, 4, "FM satellites", SEC0, null, HOT, c -> go("help:sats")));
        hl.add(item(sH, 5, "About & credits", SEC0, null, HOT, c -> go("help:about")));
        section(rows, sH, 'H', "HELP", hl);
        rows.add(new TermView.Row());
    }

    private int savedAreas() {
        File[] l = areasDir().listFiles();
        return l == null ? 0 : l.length;
    }

    private String shortLoc() {
        return hasLoc() ? Geo.grid(locLat(), locLon()) : "SET";
    }

    // ================================================================ tool pages

    private void pageHeader(List<TermView.Row> rows, List<TermView.Img> imgs, String title, String desc) {
        rows.add(new TermView.Row());
        imgs.add(new TermView.Img(Logos.badge(theme), 1, 1, 8, 4));
        rows.add(indent(10).add(" " + title + " ", HOT, true, true));
        rows.add(indent(10).add(fit(desc, COLS - 10), SUB));
        rows.add(indent(10).add(utcClock(), HOT));
        rows.add(modeLine(indent(10), COLS - 10));
        rows.add(new TermView.Row());
    }

    /** "UV-PRO  ·  [ CONNECTED ]  v1.0" (the radio's own name) — the state always shows, the version only if it fits. */
    private TermView.Row modeLine(TermView.Row r, int width) {
        boolean conn = connected();
        String badge = busy != null ? " BUSY " : conn ? " CONNECTED " : " NO RADIO ";
        String ver = "  v" + versionName();
        String rn = fit(radioName(), 10);
        String head = rn + "  ·  ";
        if (head.length() + badge.length() + ver.length() > width) head = rn + " · ";
        if (head.length() + badge.length() > width) head = "";
        r.add(head, SUB).add(badge, busy != null ? HOT : conn ? STN : DIM, true, true);
        if (head.length() + badge.length() + ver.length() <= width) r.add(ver, DIM);
        return r;
    }

    /** Wraps content rows (each at most W wide) in the double-line HRL frame. */
    private void frame(List<TermView.Row> rows, List<TermView.Row> content) {
        rows.add(new TermView.Row().add("╔═╡", FRAME).add(" HRL ", HOT, true, true).add("╞", FRAME)
                .add("▰", LOGO3).add("▰", LOGO2).add("▰", LOGO1).add(rep('═', COLS - 13) + "╗", FRAME));
        for (TermView.Row c : content) {
            TermView.Row r = new TermView.Row().add("║ ", FRAME);
            r.spans.addAll(c.spans);
            r.add(spaces(Math.max(0, COLS - 3 - c.length())), FRAME).add("║", FRAME);
            r.tap = c.tap;
            r.pressTok = c.pressTok;
            if (c.pressTo == 0) r.noPress();
            else {
                r.pressFrom = 1;
                r.pressTo = COLS - 1;
            }
            rows.add(r);
        }
        rows.add(new TermView.Row().add("╚" + rep('═', COLS - 2) + "╝", FRAME));
        rows.add(new TermView.Row());
    }

    private TermView.Row button(String label, int tok, Runnable action) {
        TermView.Row r = new TermView.Row().add(" ► ", HOT).add("[ " + fit(label, W - 8) + " ]", tok);
        r.tap = c -> action.run();
        r.pressTok = SEC0;
        return r;
    }

    private static TermView.Row text(String s, int tok) {
        return new TermView.Row().add(fit(s, W), tok, false).noPress();
    }

    private static void para(List<TermView.Row> c, String s, int tok) {
        for (String l : wrap(s, W)) c.add(text(l, tok));
    }

    private static TermView.Row blank() {
        return new TermView.Row().noPress();
    }

    // ================================================================ radio: connect

    private void buildRadio(List<TermView.Row> rows, List<TermView.Img> imgs) {
        pageHeader(rows, imgs, "CONNECT RADIO", "Bluetooth link to the radio");
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        if (connected()) {
            c.add(new TermView.Row().add("CONNECTED  ", SEC0, false).add(fit(link.deviceName, W - 11), STN).noPress());
            Proto.DevInfo d = devInfo;
            if (d != null) {
                c.add(text("Firmware " + d.softVersion() + "  ·  " + d.channelCount + " ch  ·  " + d.regionCount + " groups", SUB));
                c.add(text("GMRS radio: " + (d.gmrs ? "yes" : "no") + "  ·  DMR: " + (d.supportDmr ? "yes" : "no")
                        + "  ·  medium power: " + (d.supportMediumPower ? "yes" : "no"), SUB));
            }
            List<Proto.Band> bl = radioBands;
            if (!bl.isEmpty()) {
                StringBuilder sb = new StringBuilder("Tunes: ");
                for (int k = 0; k < bl.size(); k++) sb.append(k > 0 ? ", " : "").append(bl.get(k));
                para(c, sb.toString(), SUB);
            }
            if (!link.framingName().equals("standard")) c.add(text("Command format: " + link.framingName(), SUB));
            c.add(blank());
            c.add(button("Read radio again", HOT, this::readRadio));
            c.add(button("Radio channels", HOT, () -> go("chans")));
            c.add(button("Disconnect", SEC0, this::disconnect));
            c.add(blank());
        } else {
            para(c, "1. Close the radio's own app (BTECH, Baofeng OLA...): one app at a time can talk to the radio. PocketPacket and PocketHF let go by themselves.", SEC0);
            para(c, "2. Make sure the radio's Bluetooth is on.", SEC0);
            para(c, "3. Scan, then tap your radio. It reads the radio and saves a backup right away.", SEC0);
            c.add(blank());
            para(c, "Tested on the BTECH UV-Pro. Should also work (untested): UV-50PRO, GMRS-Pro, GMRS-50PRO, "
                    + "Vero VR-N76 / VR-N7500 / VR-N7600, Radioddity GA-5WB and other radios that use the same "
                    + "Bluetooth protocol. If yours misbehaves, send the log (CONFIG > Log).", DIM);
            c.add(blank());
            para(c, "Baofeng UV-5G Mini (tested) and UV-5R Mini (should work): first turn on MENU > Wireless CPS on the radio. "
                    + "Changes go in as one upload; a stock radio then restarts, so reconnect to see them. "
                    + "Open-UV5R-Mini firmware (in testing): open MENU > BLUETOOTH > BT CHIRP and pair the phone once (press 5 there). "
                    + "PocketRepeater shows its 999 channels in parts: 1-255, 256-510, 511-765 and 766-999 (RADIO > Channel groups). "
                    + "On the 5G Mini, channels 1-30 are the fixed GMRS channels and are skipped.", DIM);
            c.add(blank());
            c.add(button(scanning ? "Scanning..." : "Scan for radios", HOT, this::findRadio));
            c.add(blank());
            if (found.isEmpty()) {
                c.add(text(scanning ? "Listening for radios..." : "Nothing found yet.", DIM));
            } else {
                List<ScanResult> list = new ArrayList<>(found.values());
                list.sort((x, y) -> {
                    int rx = isRadio(x) ? 0 : 1, ry = isRadio(y) ? 0 : 1;
                    if (rx != ry) return rx - ry;
                    return y.getRssi() - x.getRssi();
                });
                for (ScanResult r : list) {
                    final BluetoothDevice dev = r.getDevice();
                    String name = devName(r);
                    boolean radio = isRadio(r);
                    TermView.Row a = new TermView.Row().add(radio ? "► " : "  ", HOT)
                            .add(fit(name != null ? name : "(no name)", W - 2), radio ? STN : DIM, radio);
                    a.tap = col -> connect(dev);
                    a.pressTok = SEC0;
                    TermView.Row b = new TermView.Row().add("  " + dev.getAddress() + "  " + r.getRssi() + " dBm", DIM, false);
                    b.tap = col -> connect(dev);
                    b.pressTok = SEC0;
                    c.add(a);
                    c.add(b);
                }
            }
            c.add(blank());
        }
        frame(rows, c);
    }

    private boolean haveBtPerms() {
        String[] need = Build.VERSION.SDK_INT >= 31
                ? new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT}
                : new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
        List<String> missing = new ArrayList<>();
        for (String p : need) if (!granted(p)) missing.add(p);
        if (missing.isEmpty()) return true;
        requestPermissions(missing.toArray(new String[0]), REQ_BT);
        return false;
    }

    private BluetoothAdapter adapter() {
        BluetoothManager bm = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        return bm != null ? bm.getAdapter() : null;
    }

    private void findRadio() {
        if (!haveBtPerms()) return;
        BluetoothAdapter a = adapter();
        if (a == null) {
            showMessage("This phone has no Bluetooth", ALERT);
            return;
        }
        if (!a.isEnabled()) {
            startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQ_BT_ON);
            return;
        }
        if (busy != null) {
            showMessage("Busy: " + busy, ALERT);
            return;
        }
        // A radio that's connected to another app doesn't show up in a scan, so get it free first.
        setBusy("Getting the radio...");
        RadioHandoff.claim(this, prefs.getString(KEY_LAST_ADDR, ""), prefs.getString(KEY_LAST_NAME, ""), () -> {
            setBusy(null);
            if (!isFinishing() && !isDestroyed()) scanNow(a);
        }, why -> {
            setBusy(null);
            showMessage(why == null ? "Scan cancelled" : why, why == null ? DIM : ALERT);
            refresh();
        });
    }

    private void scanNow(BluetoothAdapter a) {
        scanner = a.getBluetoothLeScanner();
        if (scanner == null) {
            showMessage("Bluetooth LE scanner not available", ALERT);
            return;
        }
        stopScan();
        found.clear();
        scanning = true;
        scanner.startScan(null, new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCb);
        render(false);
        handler.postDelayed(() -> {
            if (scanning) {
                stopScan();
                render(false);
                showMessage(found.isEmpty() ? "No Bluetooth devices found. Is the radio's Bluetooth on?"
                        : "Scan done. Tap your radio. Not listed? Another app may be connected to it.",
                        found.isEmpty() ? ALERT : HOT);
            }
        }, 8000);
    }

    private void stopScan() {
        if (scanning && scanner != null) {
            try {
                scanner.stopScan(scanCb);
            } catch (Exception ignored) {
            }
        }
        scanning = false;
    }

    private final ScanCallback scanCb = new ScanCallback() {
        @Override
        public void onScanResult(int type, ScanResult r) {
            if (devName(r) == null && !isRadio(r)) return;
            boolean isNew = !found.containsKey(r.getDevice().getAddress());
            found.put(r.getDevice().getAddress(), r);
            if (isNew && screen.equals("radio")) handler.post(() -> render(false));
        }
    };

    private static String devName(ScanResult r) {
        String name = r.getDevice().getName();
        if (name == null && r.getScanRecord() != null) name = r.getScanRecord().getDeviceName();
        return name;
    }

    private static boolean isRadio(ScanResult r) {
        String name = devName(r);
        if (name != null && RADIO_NAME.matcher(name).matches()) return true;
        if (r.getScanRecord() != null && r.getScanRecord().getServiceUuids() != null) {
            for (ParcelUuid u : r.getScanRecord().getServiceUuids()) {
                if (u.getUuid().equals(RadioLink.SERVICE)) return true;
            }
        }
        return false;
    }

    /** Lets the other HRL apps take the Bluetooth radio (RadioHandoff). */
    private final RadioHandoff.Holder handoff = new RadioHandoff.Holder() {
        @Override
        public boolean holding() {
            return link.holding();
        }

        @Override
        public String address() {
            return link.address();
        }

        @Override
        public String name() {
            return link.deviceName;
        }

        @Override
        public String busy() {
            String b = busy;
            if (b == null) return null;
            return b.startsWith("Connecting") ? "connecting" : "reading the radio";
        }

        /** Only reading and connecting are safe to cut off. Anything else may be part of a write. */
        @Override
        public boolean locked() {
            String b = busy;
            return b != null && !b.startsWith("Reading") && !b.startsWith("Connecting");
        }

        @Override
        public void release(android.content.Context c) {
            link.giveUp();
            devInfo = null;
            htStatus = null;
            refresh();
        }
    };

    private void connect(BluetoothDevice d) {
        if (busy != null) {
            showMessage("Busy: " + busy, ALERT);
            return;
        }
        stopScan();
        setBusy("Getting the radio...");
        RadioHandoff.claim(this, d.getAddress(), d.getName(), () -> {
            setBusy(null);
            if (!isFinishing() && !isDestroyed()) connectNow(d);
        }, why -> {
            setBusy(null);
            showMessage(why == null ? "Not connected" : why, why == null ? DIM : ALERT);
            refresh();
        });
    }

    private void connectNow(BluetoothDevice d) {
        setBusy("Connecting to " + (d.getName() != null ? d.getName() : d.getAddress()) + "...");
        render(false);
        worker.execute(() -> {
            try {
                if (link.connect(d, 15000)) {
                    setBusy(null);
                    prefs.edit().putString(KEY_LAST_ADDR, d.getAddress()).putString(KEY_LAST_NAME, link.deviceName).apply();
                    showMessage("Connected to " + link.deviceName, STN);
                    readAll();
                } else {
                    setBusy(null);
                    String why = "Couldn't connect: " + link.failReason();
                    showMessage(why, ALERT);
                    // not when the reason is already known (pairing, the Mini's menu setting, or a handoff)
                    if (why.contains("timed out") || why.contains("(status ") || why.contains("connectGatt")) {
                        runOnUiThread(() -> RadioHandoff.offerAppSettings(this, why));
                    }
                }
            } catch (InterruptedException ignored) {
            } finally {
                setBusy(null);
                refresh();
            }
        });
    }

    private void disconnect() {
        stopScan();
        link.close();
        devInfo = null;
        htStatus = null;
        groupCache = Collections.emptyMap();
        refresh();
        showMessage("Disconnected", DIM);
    }

    @Override
    public void onDisconnected() {
        groupCache = Collections.emptyMap();
        showMessage("Radio disconnected", ALERT);
        refresh();
    }

    @Override
    public void onLog(String line) {
        String ts = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        synchronized (log) {
            log.append(ts).append(' ').append(line).append('\n');
            if (log.length() > 80000) log.delete(0, log.length() - 60000);
        }
        if (screen.equals("log")) refresh();
    }

    // ================================================================ radio: read

    private void readRadio() {
        if (!connected()) {
            showMessage("Connect the radio first", ALERT);
            go("radio");
            return;
        }
        if (busy != null) {
            showMessage("Busy: " + busy, ALERT);
            return;
        }
        worker.execute(() -> {
            try {
                readAll();
            } catch (InterruptedException ignored) {
            } finally {
                setBusy(null);
                refresh();
            }
        });
    }

    /** RADIO > Create a backup: reads the whole radio fresh, saves it, then offers to copy it to a file. */
    private void backupNow() {
        if (!connected()) {
            showMessage("Connect the radio first", ALERT);
            go("radio");
            return;
        }
        if (busy != null) {
            showMessage("Busy: " + busy, ALERT);
            return;
        }
        worker.execute(() -> {
            boolean ok = false;
            try {
                ok = readAll();
            } catch (InterruptedException ignored) {
            } finally {
                setBusy(null);
                refresh();
            }
            File b = lastBackup;
            if (ok && b != null) runOnUiThread(() -> confirm("Backup saved in the app (" + b.getName() + "). "
                    + "Also save a copy to a file, like Downloads or Drive, in case the phone is lost or the app is removed?",
                    this::exportBackup));
        });
    }

    /** Worker thread. Reads info, status and every channel, checks the encoder, saves a backup. */
    private boolean readAll() throws InterruptedException {
        try {
            setBusy("Reading radio info...");
            Proto.Msg m = link.request(Proto.getDevInfo(), 3000);
            if (m == null || m.status() != Proto.OK) {
                showMessage("Radio didn't answer the info request" + (m != null ? " (" + Proto.statusName(m.status()) + ")" : ""), ALERT);
                return false;
            }
            devInfo = Proto.DevInfo.decode(m.body);
            onLog("device: " + devInfo.toString().replace('\n', ' '));
            m = link.request(Proto.getHtStatus(), 3000);
            htStatus = m != null && m.status() == Proto.OK ? Proto.HtStatus.decode(m.body) : null;
            m = link.request(Proto.readFreqRange(), 2000);
            if (m != null && m.status() == Proto.OK) {
                List<Proto.Band> b = Proto.parseFreqRange(m.body);
                if (!b.isEmpty()) radioBands = b;
                onLog("bands: " + (b.isEmpty() ? "(none reported)" : b.toString()));
            } else {
                onLog("bands: radio didn't say");
            }

            int count = channelCount();
            List<Channel> got = new ArrayList<>();
            int ok = 0;
            for (int i = 0; i < count; i++) {
                setBusy("Reading channel " + chNo(i) + " (" + (i + 1) + " of " + count + ")...");
                m = link.request(Proto.readRfCh(i), 3000);
                if (m == null) {
                    showMessage("Radio stopped answering at channel " + chNo(i) + ". Nothing was changed.", ALERT);
                    return false;
                }
                if (m.status() != Proto.OK) {
                    onLog("channel " + chNo(i) + ": " + Proto.statusName(m.status()));
                    continue;
                }
                Channel ch = Channel.decode(m.body, 1, m.body.length - 1);
                if (Arrays.equals(ch.encode(), ch.raw)) ok++;
                else onLog("ENCODER MISMATCH ch " + chNo(i) + "\n  radio " + Bits.hex(ch.raw) + "\n  ours  " + Bits.hex(ch.encode()));
                got.add(ch);
            }
            synchronized (channels) {
                channels.clear();
                channels.addAll(got);
            }
            MiniRadio mr = link.mini();
            if (mr != null) {
                // channels the app can't rebuild exactly are locked and kept as they are, so they don't stop writing:
                // channels that aren't changed go back to the radio byte for byte
                int kept = mr.keptHere();
                onLog("mini: " + mr.model + ", channels " + MiniRadio.label(mr.group()) + " read"
                        + (kept > 0 ? "; " + kept + " kept as they are (shown locked)" : "")
                        + (mr.gmrs && mr.group() == 0 ? "; channels 1-30 are fixed GMRS" : ""));
                if (kept > 0) showMessage(kept + " channel" + (kept == 1 ? "" : "s")
                        + " locked and kept as they are: PocketRepeater can't rebuild them exactly. The rest can be written.", ALERT);
            }
            String[] gn = new String[Math.max(0, devInfo.regionCount)];
            for (int g = 0; g < gn.length; g++) {
                setBusy("Reading group names " + (g + 1) + " of " + gn.length + "...");
                m = link.request(Proto.readRegionName(g), 2000);
                gn[g] = m != null && m.status() == Proto.OK ? Proto.regionName(m.body) : "";
            }
            groupNames = gn;
            encoderOk = ok;
            encoderTotal = got.size();
            String json = Backup.build(versionName(), link.deviceName, devInfo, htStatus, got);
            lastBackup = Backup.save(this, json);
            showMessage("Read " + got.size() + " channels · backup saved · encoder " + ok + "/" + got.size(),
                    ok == got.size() ? STN : ALERT);
            return true;
        } catch (InterruptedException e) {
            throw e;
        } catch (Exception e) {
            onLog("error: " + e);
            showMessage("Error while reading: " + e.getMessage(), ALERT);
            return false;
        }
    }


    // ================================================================ radio: channels

    private int curGroup() {
        Proto.HtStatus hs = htStatus;
        return hs != null && hs.extended ? hs.currentRegion : -1;
    }

    /** "G2 HOME" or "G2". */
    private String groupLabel(int g) {
        String[] gn = groupNames;
        String n = g >= 0 && g < gn.length && gn[g] != null ? gn[g].trim() : "";
        return "G" + (g + 1) + (n.isEmpty() ? "" : " " + n);
    }

    private List<Channel> channelsById() {
        List<Channel> list;
        synchronized (channels) {
            list = new ArrayList<>(channels);
        }
        Collections.sort(list, (x, y) -> x.id - y.id);
        return list;
    }

    private void buildChannels(List<TermView.Row> rows, List<TermView.Img> imgs) {
        int g = curGroup();
        boolean editing = draft != null;
        pageHeader(rows, imgs, editing ? "EDIT CHANNELS" : "RADIO CHANNELS",
                (g >= 0 ? groupLabel(g) : "Current group") + (editing ? " · not written yet" : " as last read"));
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        List<Channel> list = editing ? draft : channelsById();
        if (list.isEmpty()) {
            para(c, "Nothing read yet. Connect the radio and it reads every channel in the current group.", DIM);
            c.add(blank());
            c.add(button("Connect radio", HOT, () -> go("radio")));
        } else {
            if (!editing) {
                MiniRadio mv = link == null ? null : link.mini();
                if (mv != null) {                // the Mini's 999 channels, a part at a time: make it obvious
                    para(c, "Showing CH " + MiniRadio.label(mv.group()) + " of 999. Tap a part to see it:", SUB);
                    TermView.Row pr = new TermView.Row().add(" ", DIM);
                    final int[] starts = new int[MiniRadio.GROUPS];
                    int col = 3;
                    for (int gi = 0; gi < MiniRadio.GROUPS; gi++) {
                        String t = "[" + MiniRadio.label(gi) + "]";
                        starts[gi] = col;
                        pr.add(t + (gi < MiniRadio.GROUPS - 1 ? " " : ""), gi == mv.group() ? HOT : SEC0, gi == mv.group());
                        col += t.length() + 1;
                    }
                    pr.tap = x -> {
                        for (int gi = MiniRadio.GROUPS - 1; gi >= 0; gi--) if (x >= starts[gi]) {
                            switchGroup(gi);
                            return;
                        }
                    };
                    pr.pressTok = SEC0;
                    c.add(pr);
                    c.add(blank());
                }
                c.add(button("Rearrange / edit channels", HOT, this::startEdit));
                if (hasGroups() && mv == null) c.add(button("Channel groups", SEC0, () -> go("groups")));
                c.add(button("Add ready-made channels", SEC0, () -> go("sets")));
                c.add(button("Import a CHIRP CSV", SEC0, this::pickChirp));
                c.add(button("Read radio again", SEC0, this::readRadio));
            } else {
                int n = changedCount();
                if (picked != null) {
                    int k = picked.size();
                    para(c, "Tap channels to tick them. Then clear, move or set the power of all the ticked ones at once. "
                            + "Nothing changes on the radio until you write.", DIM);
                    c.add(blank());
                    c.add(button("Clear selected (" + k + ")", k > 0 ? HOT : DIM, this::clearPicked));
                    c.add(button("Move selected to CH…", k > 0 ? SEC0 : DIM, this::movePicked));
                    c.add(button("Set power for selected", k > 0 ? SEC0 : DIM, this::powerPicked));
                    c.add(button("Select range (first to last ticked)", k > 1 ? SEC0 : DIM, this::pickRange));
                    c.add(button("Select all", SEC0, this::pickAll));
                    c.add(button("Select none", k > 0 ? SEC0 : DIM, () -> {
                        picked.clear();
                        render(false);
                    }));
                    c.add(button("Done selecting", HOT, () -> {
                        picked = null;
                        render(false);
                    }));
                    c.add(blank());
                    c.add(new TermView.Row().add("  CH NAME       RX MHZ   OFFSET  PICK", DIM).noPress());
                    c.add(new TermView.Row().add(rep('─', W), FRAME).noPress());
                    for (int i = 0; i < list.size(); i++) c.add(editRow(list.get(i), i, list.size()));
                    c.add(blank());
                    frame(rows, c);
                    return;
                }
                para(c, "Tap ▲ ▼ to move a channel. Tap its name for more: edit (tones, power, frequency), move, swap, rename, clear, or put one of My repeaters in it. "
                        + "Select picks several at once. Nothing changes on the radio until you write. * = changed.", DIM);
                c.add(blank());
                c.add(button(n > 0 ? "WRITE " + n + " CHANGED CHANNEL" + (n == 1 ? "" : "S") : "No changes yet",
                        n > 0 ? HOT : DIM, this::writeEdits));
                c.add(button("Select channels (clear, move or set power of several)", SEC0, () -> {
                    picked = new java.util.TreeSet<>();
                    render(false);
                    showMessage("Tap channels to tick them", HOT);
                }));
                c.add(button("Set power for all", SEC0, this::powerForAll));
                c.add(button("Add ready-made channels", SEC0, () -> go("sets")));
                c.add(button("Import a CHIRP CSV", SEC0, this::pickChirp));
                c.add(button("Discard changes", SEC0, () -> {
                    if (changedCount() == 0) {
                        endEdit();
                        return;
                    }
                    confirm("Throw away your changes? The radio hasn't been touched.", this::endEdit);
                }));
            }
            c.add(blank());
            c.add(new TermView.Row().add(editing ? "  CH NAME       RX MHZ   OFFSET  MOVE" : "  CH NAME       RX MHZ   OFFSET TONE", DIM).noPress());
            c.add(new TermView.Row().add(rep('─', W), FRAME).noPress());
            for (int i = 0; i < list.size(); i++) {
                Channel ch = list.get(i);
                if (editing) {
                    c.add(editRow(ch, i, list.size()));
                    continue;
                }
                boolean changed = editing && changed(i);
                TermView.Row r = new TermView.Row().add(changed ? "*" : " ", ALERT)
                        .add(String.format(Locale.US, "%02d ", chNo(ch.id)), changed ? ALERT : HOT);
                if (ch.isEmpty()) {
                    r.add("(empty)", DIM, false);
                } else {
                    String tone = ch.toneSummary().replace("TSQL ", "TS").replace("T ", "T").replace(" / R ", "/");
                    r.add(pad(ch.name(), 10) + " ", HrlTheme.sec(i), true)
                            .add(String.format(Locale.US, "%-8s %-6s %s", fit(Channel.mhz(ch.rxHz), 8),
                                    ch.txDisable ? "RXONLY" : ch.offset().equals("simplex") ? "simplx" : ch.offset(),
                                    fit(tone, 8)), SEC0, false);
                }
                if (editing) {
                    final int idx = i;
                    r.tap = col -> channelMenu(idx);
                    r.pressTok = SEC0;
                } else {
                    r.noPress();
                }
                c.add(r);
            }
        }
        c.add(blank());
        frame(rows, c);
    }

    // ---------------------------------------------------------------- channel editor

    // Edit row layout inside the frame (40 columns):
    //   *  03 NAME______ 146.7300 -0.600  [▲][▼]
    //   0  1  4          15       24      31 34
    private static final int ARROW_UP = 31, ARROW_DOWN = 34;

    private TermView.Row editRow(Channel ch, int i, int size) {
        if (ch.fixedFreq) {
            TermView.Row r = new TermView.Row().add(" ", ALERT).add(String.format(Locale.US, "%02d ", chNo(ch.id)), DIM)
                    .add(pad(ch.name().isEmpty() ? "-" : ch.name(), 10) + " " + fit(Channel.mhz(ch.rxHz), 8) + " (locked)", DIM, false);
            MiniRadio mk = link == null ? null : link.mini();
            boolean keptCh = mk != null && mk.isKeptHere(i);
            r.tap = col -> showMessage(keptCh ? "CH " + chNo(i) + " is kept as it is: PocketRepeater can't rebuild it exactly. "
                    + "Change it in other software if you need to." : "CH " + chNo(i) + " is locked by the radio", keptCh ? ALERT : DIM);
            r.pressTok = DIM;
            return r;
        }
        boolean changed = changed(i);
        boolean sel = picked != null ? picked.contains(i) : i == lastMoved;
        TermView.Row r = new TermView.Row().add(changed ? "*" : " ", ALERT)
                .add(String.format(Locale.US, "%02d ", chNo(ch.id)), changed ? ALERT : HOT);
        if (ch.isEmpty()) {
            r.add(pad("(empty)", 26), sel ? HOT : DIM, sel, false);
        } else {
            String off = ch.txDisable ? "RXONLY" : ch.offset().equals("simplex") ? "simplx" : ch.offset();
            r.add(pad(ch.name().isEmpty() ? "-" : ch.name(), 10), sel ? HOT : HrlTheme.sec(i), true, sel)
                    .add(" " + String.format(Locale.US, "%-8s %-6s", fit(Channel.mhz(ch.rxHz), 8), fit(off, 6)), SEC0, false);
        }
        if (picked != null) {
            r.add(" ", DIM).add(sel ? "[■]" : "[ ]", sel ? HOT : SEC0);
            r.tap = col -> {
                if (!picked.remove(i)) picked.add(i);
                render(false);
            };
            r.pressTok = SEC0;
            return r;
        }
        r.add(" ", DIM).add(i > 0 ? "[▲]" : "   ", HOT).add(i < size - 1 ? "[▼]" : "   ", HOT);
        // The tap column counts the whole screen; the frame adds "║ " (2 columns) in front.
        r.tap = col -> {
            int cc = col - 2;
            if (cc >= ARROW_UP - 1 && cc < ARROW_DOWN) moveChannel(i, i - 1, true);
            else if (cc >= ARROW_DOWN && cc <= ARROW_DOWN + 4) moveChannel(i, i + 1, true);
            else channelMenu(i);
        };
        r.pressTok = SEC0;
        return r;
    }

    private void startEdit() {
        if (!openDraft()) return;
        lastMoved = -1;
        picked = null;
        render(true);
        showMessage("Editing. Tap ▲ ▼ to move channels.", HOT);
    }

    /** Starts a working copy of the group if there isn't one yet. False (and says why) if it can't. */
    private boolean openDraft() {
        if (draft != null) return true;
        List<Channel> list = channelsById();
        if (list.isEmpty()) {
            showMessage("Read the radio first", ALERT);
            return false;
        }
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id != i) {
                showMessage("Channel " + chNo(i) + " wasn't read. Read the radio again first.", ALERT);
                return false;
            }
        }
        List<Channel> d = new ArrayList<>();
        List<byte[]> base = new ArrayList<>();
        for (Channel ch : list) {
            d.add(ch.copy());
            base.add(ch.raw.clone());
        }
        draft = d;
        draftBase = base;
        return true;
    }

    private void endEdit() {
        lastMoved = -1;
        picked = null;
        draft = null;
        draftBase = null;
        render(false);
    }

    private boolean changed(int i) {
        return draft != null && draftBase != null && i < draftBase.size()
                && !Arrays.equals(draft.get(i).encode(), draftBase.get(i));
    }

    private int changedCount() {
        if (draft == null) return 0;
        int n = 0;
        for (int i = 0; i < draft.size(); i++) if (changed(i)) n++;
        return n;
    }

    private void renumber() {
        for (int i = 0; i < draft.size(); i++) draft.get(i).id = i;
        render(false);
    }

    /** True if any channel from a to b (inclusive) is locked by the radio. */
    private boolean lockedBetween(int a, int b) {
        for (int k = Math.min(a, b); k <= Math.max(a, b); k++) if (draft.get(k).fixedFreq) return true;
        return false;
    }

    private void moveChannel(int from, int to, boolean quiet) {
        if (draft == null || to < 0 || to >= draft.size() || from == to) return;
        if (lockedBetween(from, to)) {
            showMessage("Can't move past a channel the radio has locked", ALERT);
            return;
        }
        Channel ch = draft.remove(from);
        draft.add(to, ch);
        lastMoved = to;
        renumber();
        if (!quiet) showMessage((ch.isEmpty() ? "Empty slot" : ch.name()) + " moved to CH " + chNo(to), HOT);
    }

    private void swapChannels(int a, int b) {
        if (draft == null || b < 0 || b >= draft.size() || a == b) return;
        if (draft.get(a).fixedFreq || draft.get(b).fixedFreq) {
            showMessage("That channel is locked by the radio", ALERT);
            return;
        }
        Collections.swap(draft, a, b);
        lastMoved = b;
        renumber();
        showMessage("Swapped CH " + chNo(a) + " and CH " + chNo(b), HOT);
    }

    /** Asks for a channel number, then runs the action with its 0-based index. */
    private void askChannel(String title, String info, java.util.function.IntConsumer then) {
        int n = draft == null ? 0 : draft.size(), b = chNo(0) - 1;
        textDialog(title, info + " (" + (b + 1) + "-" + (b + n) + ")", "", false, v -> {
            try {
                int ch = Integer.parseInt(v.trim()) - b;
                if (ch < 1 || ch > n) throw new NumberFormatException();
                then.accept(ch - 1);
                return true;
            } catch (NumberFormatException e) {
                showMessage("Pick a channel from " + (b + 1) + " to " + (b + n), ALERT);
                return false;
            }
        });
    }

    private void channelMenu(int i) {
        if (draft == null || i >= draft.size()) return;
        Channel ch = draft.get(i);
        String title = "CH " + chNo(i) + "  " + (ch.isEmpty() ? "(empty)" : ch.name() + "  " + Channel.mhz(ch.rxHz));
        List<String> opts = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        if (ch.isEmpty()) {
            opts.add("Put one of My repeaters here…");
            acts.add(() -> pickMine(i));
            opts.add("Type in a new repeater here…");
            acts.add(() -> openForm(null, i));
        }
        opts.add("Move to channel…");
        acts.add(() -> askChannel("MOVE TO", "Move CH " + chNo(i) + " to which channel? The others shift to make room.", to -> moveChannel(i, to, false)));
        opts.add("Swap with channel…");
        acts.add(() -> askChannel("SWAP WITH", "Swap CH " + chNo(i) + " with which channel?", to -> swapChannels(i, to)));
        if (!ch.isEmpty()) {
            opts.add("Edit (name, tones, frequency…)");
            acts.add(() -> editChannel(i));
            opts.add("Rename…");
            acts.add(() -> renameChannel(i));
            opts.add("Replace with one of My repeaters…");
            acts.add(() -> pickMine(i));
            opts.add("Clear (make empty)");
            acts.add(() -> clearChannel(i));
        }
        opts.add("Undo changes to this slot");
        acts.add(() -> undoSlot(i));
        menuDialog(title, null, opts.toArray(new String[0]), -1, "CANCEL", which -> acts.get(which).run());
    }

    /** Lists My repeaters; the one picked goes into channel slot i of the draft. */
    private void pickMine(int i) {
        List<Repeater> list;
        synchronized (Repeaters.mine) {
            list = new ArrayList<>(Repeaters.mine);
        }
        if (list.isEmpty()) {
            menuDialog("MY REPEATERS", "You haven't added any yet. Type one in now and it goes into CH " + chNo(i) + ".",
                    new String[]{"Type in a new repeater…"}, -1, "CANCEL", w -> openForm(null, i));
            return;
        }
        String[] items = new String[list.size() + 1];
        for (int k = 0; k < list.size(); k++) {
            Repeater r = list.get(k);
            items[k] = pad(fit(nameFor(r), 10), 10) + " " + r.freq() + (r.tone().isEmpty() ? "" : " " + r.tone());
        }
        items[list.size()] = "+ Type in a new one…";
        menuDialog("PUT IN CH " + chNo(i), "Pick one of your repeaters.", items, -1, "CANCEL", w -> {
            if (w == list.size()) openForm(null, i);
            else placeRepeater(i, list.get(w));
        });
    }

    /** Programs draft slot i with repeater r (name, power and tone squelch as for pushing). */
    private void placeRepeater(int i, Repeater r) {
        if (draft == null || i < 0 || i >= draft.size()) return;
        Channel ch = draft.get(i);
        if (fitFor(r) == FIT_NO) {
            showMessage(nameFor(r) + " " + r.freq() + " is outside what this radio can tune", ALERT);
            return;
        }
        if (ch.fixedFreq) {
            showMessage("CH " + (i + 1) + " is locked by the radio", ALERT);
            return;
        }
        ch.program(r, nameFor(r), newPower(), false, rxOnlyFor(r));
        ch.id = i;
        lastMoved = i;
        render(false);
        showMessage(nameFor(r) + " goes in CH " + chNo(i) + " when you write", HOT);
    }

    /** Edits one draft channel field by field; comes back here after each change until DONE. */
    private void editChannel(int i) {
        if (draft == null || i < 0 || i >= draft.size()) return;
        Channel ch = draft.get(i);
        boolean locked = ch.fixedFreq;
        String none = "none";
        String[] items = {
                "Name        " + (ch.name().isEmpty() ? "(none)" : ch.name()),
                "Receive     " + Channel.mhz(ch.rxHz) + (locked ? " (locked)" : ""),
                "Transmit    " + (ch.txDisable ? "OFF (receive only)" : Channel.mhz(ch.txHz) + " " + ch.offset()),
                "TX tone     " + (ch.txSub == 0 ? none : Channel.subAudio(ch.txSub)),
                "RX tone     " + (ch.rxSub == 0 ? none : Channel.subAudio(ch.rxSub)),
                "Tone squelch " + (ch.rxSub != 0 && ch.rxSub == ch.txSub ? "ON (RX = TX tone)" : ch.rxSub != 0 ? "custom RX tone" : "OFF"),
                "Power       " + ch.power(),
                "Bandwidth   " + (ch.wide ? "wide" : "narrow"),
                "Scan        " + (ch.scan ? "on" : "off"),
        };
        menuDialog("EDIT CH " + chNo(i), "Tap a setting to change it. Changes go to the radio when you write.", items, -1, "DONE", w -> {
            switch (w) {
                case 0:
                    renameChannel(i, () -> editChannel(i));
                    break;
                case 1:
                    if (locked) {
                        showMessage("CH " + chNo(i) + "'s frequency is locked by the radio", ALERT);
                        editChannel(i);
                        break;
                    }
                    askMhz("RECEIVE", "The repeater's output, in MHz (what the radio listens on).", ch.rxHz, hz -> {
                        long off = ch.txHz - ch.rxHz;
                        ch.rxHz = hz;
                        if (!ch.txDisable) ch.txHz = hz + off;   // keep the same offset
                    }, i);
                    break;
                case 2:
                    transmitMenu(i);
                    break;
                case 3:
                    askTone("TX TONE", "The tone the radio sends to open the repeater: 100.0, D023, or blank for none.", ch.txSub,
                            v -> ch.txSub = v, i);
                    break;
                case 4:
                    askTone("RX TONE", "The tone the radio listens for (tone squelch): 100.0, D023, or blank for none.", ch.rxSub,
                            v -> ch.rxSub = v, i);
                    break;
                case 5:
                    if (ch.rxSub != 0) {
                        ch.rxSub = 0;
                    } else if (ch.txSub != 0) {
                        ch.rxSub = ch.txSub;
                    } else {
                        showMessage("Set a TX tone first: tone squelch listens for the same tone", ALERT);
                    }
                    edited(i);
                    break;
                case 6: {
                    Proto.DevInfo d = devInfo;
                    boolean med = d == null || d.supportMediumPower;
                    String[] p = med ? new String[]{"High", "Medium", "Low"} : new String[]{"High", "Low"};
                    int cur = ch.maxPower ? 0 : ch.medPower && med ? 1 : p.length - 1;
                    menuDialog("POWER", null, p, cur, "BACK", k -> {
                        ch.maxPower = k == 0;
                        ch.medPower = med && k == 1;
                        edited(i);
                    });
                    break;
                }
                case 7:
                    ch.wide = !ch.wide;
                    edited(i);
                    break;
                case 8:
                    ch.scan = !ch.scan;
                    edited(i);
                    break;
                default:
                    break;
            }
        });
    }

    /** Sets every programmed, unlocked channel in the draft to one power level. */
    private void powerForAll() {
        if (draft == null) return;
        Proto.DevInfo d = devInfo;
        boolean med = d == null || d.supportMediumPower;
        String[] p = med ? new String[]{"High", "Medium", "Low"} : new String[]{"High", "Low"};
        menuDialog("POWER FOR ALL", "Every programmed channel in this group (locked ones too, if the radio allows). "
                + "Nothing changes on the radio until you write.", p, -1, "CANCEL", k -> {
            int n = 0;
            for (Channel ch : draft) {
                if (ch.isEmpty() || ch.fixedTxPower) continue;
                boolean hi = k == 0, md = med && k == 1;
                if (ch.maxPower != hi || ch.medPower != md) n++;
                ch.maxPower = hi;
                ch.medPower = md;
            }
            render(false);
            showMessage(n == 0 ? "Every channel was already " + p[k] : n + " channel" + (n == 1 ? "" : "s") + " set to " + p[k] + ": write to save", HOT);
        });
    }

    private void edited(int i) {
        lastMoved = i;
        render(false);
        editChannel(i);
    }

    private void transmitMenu(int i) {
        Channel ch = draft.get(i);
        String[] opts = {"Transmit ON, same as receive (simplex)", "Transmit ON, +5 MHz (GMRS / 70cm style)",
                "Transmit ON, -0.6 MHz (2m style)", "Transmit ON, +0.6 MHz (2m style)", "Transmit ON, type the frequency…",
                "Transmit OFF (receive only)"};
        menuDialog("TRANSMIT", "Now: " + (ch.txDisable ? "off" : Channel.mhz(ch.txHz) + " (" + ch.offset() + ")"), opts, -1, "BACK", k -> {
            if (k == 5) {
                ch.txDisable = true;
                edited(i);
                return;
            }
            if (k == 4) {
                askMhz("TRANSMIT", "The repeater's input, in MHz (what the radio transmits on).", ch.txDisable ? ch.rxHz : ch.txHz, hz -> {
                    ch.txHz = hz;
                    ch.txDisable = false;
                }, i);
                return;
            }
            long[] off = {0, 5_000_000, -600_000, 600_000};
            ch.txHz = ch.rxHz + off[k];
            ch.txDisable = false;
            edited(i);
        });
    }

    private void askMhz(String title, String info, long now, java.util.function.LongConsumer set, int i) {
        textDialog(title, info, now > 0 ? Channel.mhz(now) : "", false, v -> {
            long hz;
            try {
                hz = Math.round(Double.parseDouble(v.trim()) * 1e6);
            } catch (NumberFormatException e) {
                showMessage("Type the frequency in MHz, like 462.675", ALERT);
                return false;
            }
            boolean ok = false;
            for (Proto.Band b : radioBands) if (b.has(hz)) ok = true;
            if (radioBands.isEmpty()) ok = hz >= 18_000_000 && hz <= 1_000_000_000;
            if (!ok) {
                showMessage(Channel.mhz(hz) + " is outside what this radio can tune", ALERT);
                return false;
            }
            set.accept(hz);
            edited(i);
            return true;
        });
    }

    private void askTone(String title, String info, int now, java.util.function.IntConsumer set, int i) {
        textDialog(title, info, Channel.subAudio(now), false, v -> {
            String t = v.trim();
            int code = t.isEmpty() || t.equalsIgnoreCase("none") || t.equalsIgnoreCase("off") ? 0 : Repeaters.toneCode(
                    t.matches("(?i)\\d{3}") && !t.contains(".") && Integer.parseInt(t) < 67 ? "D" + t : t);
            if (!t.isEmpty() && code == 0 && !t.equalsIgnoreCase("none") && !t.equalsIgnoreCase("off")) {
                showMessage("Use a CTCSS tone like 100.0 or a DCS code like D023", ALERT);
                return false;
            }
            if (code > 0 && code < 6700 && Arrays.binarySearch(Uv5rMini.DCS, code) < 0) {
                showMessage("D" + String.format(Locale.US, "%03d", code) + " isn't a standard DCS code", ALERT);
                return false;
            }
            set.accept(code);
            edited(i);
            return true;
        });
    }

    private void renameChannel(int i) {
        renameChannel(i, null);
    }

    private void renameChannel(int i, Runnable after) {
        Channel ch = draft.get(i);
        textDialog("CHANNEL NAME", "CH " + chNo(i) + ". Up to 10 characters, shown on the radio. Blank = no name.",
                ch.name(), false, v -> {
                    String n = v.trim();
                    if (!n.isEmpty() && !Repeater.validName(n)) {
                        showMessage(n.length() > 10 ? "Too long: " + n.length() + " characters, the radio holds 10"
                                : "Use plain letters, numbers and symbols", ALERT);
                        return false;
                    }
                    ch.setName(n);
                    render(false);
                    if (after != null) after.run();
                    return true;
                });
    }

    private void clearChannel(int i) {
        if (clearSlot(i)) showMessage("CH " + chNo(i) + " will be cleared", HOT);
    }

    /** Empties draft slot i (not shown on screen until the next render). False if the radio has it locked. */
    private boolean clearSlot(int i) {
        if (draft.get(i).fixedFreq) {
            showMessage("CH " + (i + 1) + " is locked by the radio", ALERT);
            return false;
        }
        // Copy one of the radio's own empty slots if there is one, so it matches exactly.
        Channel empty = null;
        for (byte[] b : draftBase) {
            Channel e = Channel.decode(b, 0, b.length);
            if (e.isEmpty() && e.name().isEmpty()) {
                empty = e;
                break;
            }
        }
        if (empty == null) {
            empty = draft.get(i).copy();
            empty.clear();
        }
        empty.id = i;
        draft.set(i, empty);
        render(false);
        return true;
    }

    // ------------------------------------------------ selecting several channels

    private void clearPicked() {
        if (picked == null || picked.isEmpty()) {
            showMessage("Tick some channels first", DIM);
            return;
        }
        int locked = 0, n = 0;
        for (int i : picked) {
            Channel ch = draft.get(i);
            if (ch.fixedFreq) locked++;
            else if (!ch.isEmpty()) n++;
        }
        if (n == 0) {
            showMessage(locked > 0 ? "Those are locked by the radio or already empty" : "Those are already empty", DIM);
            return;
        }
        final int count = n, skip = locked;
        confirm("Clear " + count + " channel" + (count == 1 ? "" : "s") + "?" + (skip > 0 ? " (" + skip + " locked one"
                + (skip == 1 ? " is" : "s are") + " skipped.)" : "") + " Nothing changes on the radio until you write.", () -> {
            for (int i : picked) if (!draft.get(i).fixedFreq && !draft.get(i).isEmpty()) clearSlot(i);
            picked.clear();
            render(false);
            showMessage(count + " channel" + (count == 1 ? "" : "s") + " will be cleared: write to save", HOT);
        });
    }

    private void movePicked() {
        if (picked == null || picked.isEmpty()) {
            showMessage("Tick some channels first", DIM);
            return;
        }
        int k = picked.size();
        askChannel("MOVE SELECTED", "Move the " + k + " ticked channel" + (k == 1 ? "" : "s")
                + " together, starting at which channel? The others shift to make room.", to -> {
            List<Channel> out = SlotMoves.moveBlock(draft, picked, to, ch -> ch.fixedFreq);
            if (out == null) {
                showMessage(to + k > draft.size() ? "Not enough room after CH " + chNo(to)
                        : "That would move a channel the radio has locked", ALERT);
                return;
            }
            draft.clear();
            draft.addAll(out);
            picked.clear();
            for (int j = 0; j < k; j++) picked.add(to + j);   // still ticked, now in their new place
            lastMoved = to;
            renumber();
            showMessage(k + " channel" + (k == 1 ? "" : "s") + " moved to CH " + chNo(to) + "-" + chNo(to + k - 1), HOT);
        });
    }

    private void powerPicked() {
        if (picked == null || picked.isEmpty()) {
            showMessage("Tick some channels first", DIM);
            return;
        }
        Proto.DevInfo d = devInfo;
        boolean med = d == null || d.supportMediumPower;
        String[] p = med ? new String[]{"High", "Medium", "Low"} : new String[]{"High", "Low"};
        menuDialog("POWER FOR SELECTED", "The ticked channels. Nothing changes on the radio until you write.", p, -1, "CANCEL", k -> {
            int n = 0;
            for (int i : picked) {
                Channel ch = draft.get(i);
                if (ch.isEmpty() || ch.fixedTxPower) continue;
                boolean hi = k == 0, md = med && k == 1;
                if (ch.maxPower != hi || ch.medPower != md) n++;
                ch.maxPower = hi;
                ch.medPower = md;
            }
            render(false);
            showMessage(n == 0 ? "They were already " + p[k] : n + " channel" + (n == 1 ? "" : "s") + " set to " + p[k] + ": write to save", HOT);
        });
    }

    private void pickRange() {
        if (picked == null || picked.size() < 2) {
            showMessage("Tick the first and last channel of the range", DIM);
            return;
        }
        int a = picked.first(), b = picked.last();
        for (int i = a; i <= b; i++) if (!draft.get(i).fixedFreq) picked.add(i);
        render(false);
        showMessage("CH " + chNo(a) + "-" + chNo(b) + " ticked (" + picked.size() + ")", HOT);
    }

    private void pickAll() {
        for (int i = 0; i < draft.size(); i++) if (!draft.get(i).fixedFreq) picked.add(i);
        render(false);
        showMessage(picked.size() + " ticked", HOT);
    }

    private void undoSlot(int i) {
        byte[] b = draftBase.get(i);
        draft.set(i, Channel.decode(b, 0, b.length));
        render(false);
    }

    private void writeEdits() {
        if (draft == null || !readyToWrite()) return;
        int n = changedCount();
        if (n == 0) {
            showMessage("Nothing has changed yet", DIM);
            return;
        }
        final List<byte[]> want = new ArrayList<>();
        for (Channel ch : draft) want.add(ch.encode());
        final List<byte[]> base = new ArrayList<>(draftBase);
        final int grp = curGroup();
        confirm("Write " + n + " changed channel" + (n == 1 ? "" : "s") + " to " + (grp >= 0 ? groupLabel(grp) : "the radio")
                + "? The radio is read and backed up first.", () -> worker.execute(() -> {
            try {
                if (!readAll()) return;
                if (!encoderGood()) {
                    showMessage("Encoder check failed on this read. Nothing written.", ALERT);
                    return;
                }
                if (curGroup() != grp) {
                    showMessage("The radio is on a different group now. Nothing written.", ALERT);
                    return;
                }
                // Make sure nobody changed the radio since editing started. Match channels by number
                // (not list position), and re-read any slot that looks different before believing it.
                Map<Integer, byte[]> now = new java.util.HashMap<>();
                for (Channel ch : channelsById()) now.put(ch.id, ch.raw);
                boolean[] alreadyDone = new boolean[base.size()];
                for (int i = 0; i < base.size(); i++) {
                    byte[] got = now.get(i);
                    if (got != null && !Arrays.equals(got, base.get(i)) && Channel.decode(want.get(i), 0, want.get(i).length)
                            .sameSettings(Channel.decode(got, 0, got.length))) {
                        alreadyDone[i] = true;          // an earlier write already put this one in
                        continue;
                    }
                    for (int tries = 0; tries < 2 && (got == null || !Arrays.equals(got, base.get(i))); tries++) {
                        onLog("CH " + chNo(i) + " looked different, reading it again");
                        setBusy("Checking CH " + chNo(i) + " again...");
                        Proto.Msg m = link.request(Proto.readRfCh(i), 3000);
                        if (m != null && m.status() == Proto.OK) got = Channel.decode(m.body, 1, m.body.length - 1).raw;
                    }
                    if (got == null || !Arrays.equals(got, base.get(i))) {
                        Channel was = Channel.decode(base.get(i), 0, base.get(i).length);
                        String wasTxt = was.isEmpty() ? "empty" : was.name() + " " + Channel.mhz(was.rxHz);
                        String nowTxt = "unreadable";
                        if (got != null) {
                            Channel is = Channel.decode(got, 0, got.length);
                            nowTxt = is.isEmpty() ? "empty" : is.name() + " " + Channel.mhz(is.rxHz);
                        }
                        onLog("CH " + chNo(i) + " differs from when editing started\n  then " + Bits.hex(base.get(i))
                                + "\n  now  " + (got == null ? "(no answer)" : Bits.hex(got)));
                        showMessage("CH " + chNo(i) + " on the radio changed since you started editing (was " + wasTxt
                                + ", now " + nowTxt + "). Nothing written. Discard and start again. Details in the log.", ALERT);
                        return;
                    }
                }
                int done = 0;
                for (int i = 0; i < want.size(); i++) {
                    if (Arrays.equals(want.get(i), base.get(i))) continue;
                    done++;
                    if (alreadyDone[i]) continue;
                    setBusy("Writing CH " + chNo(i) + " (" + done + "/" + n + ")...");
                    lastVerifyProblem = "";
                    if (!writeAndVerify(want.get(i))) {
                        // Remember what's on the radio now, so the edits that did go in stop showing as changes
                        // and a retry carries on from here.
                        final List<Channel> nowList = channelsById();
                        handler.post(() -> {
                            if (draftBase != null) for (Channel c2 : nowList)
                                if (c2.id < draftBase.size() && c2.raw != null) draftBase.set(c2.id, c2.raw.clone());
                            render(false);
                        });
                        showMessage("Stopped at CH " + chNo(i) + (lastVerifyProblem.isEmpty() ? "" : " (" + lastVerifyProblem + ")")
                                + ". The ones before it were written. Tap WRITE to try the rest again.", ALERT);
                        return;
                    }
                }
                if (!commitMini()) return;
                handler.post(() -> {
                    draft = null;
                    draftBase = null;
                    lastMoved = -1;
                });
                showMessage("Wrote " + done + " channels", STN);
            } catch (InterruptedException ignored) {
            } finally {
                setBusy(null);
                refresh();
            }
        }));
    }

    // ---------------------------------------------------------------- channel groups

    // ================================================================ ready-made channels and CHIRP import

    private StandardChannels.Group setOpen;              // the set being picked from
    private final Set<String> setOff = new HashSet<>();  // names unticked in it
    private volatile Map<Integer, List<Channel>> groupCache = Collections.emptyMap();   // the radio's groups, once they've all been read
    private List<ChirpCsv.Row> chirp;                    // the CHIRP file being looked at
    private String chirpFile = "", chirpSeen = "";

    /** The group as it will be: the edits so far, or what's in the radio. */
    private List<Channel> groupNow() {
        return draft != null ? draft : channelsById();
    }

    private List<Integer> emptySlots() {
        List<Integer> free = new ArrayList<>();
        for (Channel ch : groupNow()) if (ch.isEmpty() && !ch.fixedFreq) free.add(ch.id);
        return free;
    }

    /** "CH 5" or "G3 CH 5" if the radio already has this channel, else "". */
    private String whereIn(long rx, long tx, boolean rxOnly, int txSub, int rxSub) {
        for (Channel ch : groupNow()) if (Fit.same(ch, rx, tx, rxOnly, txSub, rxSub)) return "CH " + chNo(ch.id);
        int cur = curGroup();
        for (Map.Entry<Integer, List<Channel>> e : groupCache.entrySet()) {
            if (e.getKey() == cur) continue;
            for (Channel ch : e.getValue()) if (Fit.same(ch, rx, tx, rxOnly, txSub, rxSub)) return link != null && link.mini() != null ? "CH " + chNoIn(e.getKey(), ch.id) : "G" + (e.getKey() + 1) + " CH " + (ch.id + 1);
        }
        return "";
    }

    private boolean mediumPower() {
        Proto.DevInfo d = devInfo;
        return d == null || d.supportMediumPower;
    }

    /** Back through the pages to this one. */
    private void backTo(String s) {
        while (!stack.isEmpty() && !screen.equals(s)) screen = stack.pop();
        if (!screen.equals(s)) go(s);
        else render(true);
    }

    /** The group to fill, how much room it has, and the check of the other groups. False if the radio hasn't been read. */
    private boolean groupRows(List<TermView.Row> c) {
        if (channels.isEmpty()) {
            para(c, "Read the radio first, so the app knows what it can tune and which channels are empty.", ALERT);
            c.add(blank());
            c.add(connected() ? button("Read radio", HOT, this::readRadio) : button("Connect radio", HOT, () -> go("radio")));
            return false;
        }
        int g = curGroup(), n = emptySlots().size();
        if (hasGroups()) c.add(button("Group: " + (g >= 0 ? groupLabel(g) : "?") + " (change)", HOT,
                () -> pickGroup("Put the channels in which group? ► = the group the radio is on.")));
        Proto.DevInfo d = devInfo;
        if (d != null && d.regionCount > 1 && g >= 0) {
            c.add(button(groupCache.isEmpty() ? "Look for repeats in all " + d.regionCount + " groups" : "All groups checked (check again)",
                    groupCache.isEmpty() ? SEC0 : DIM, this::checkAllGroups));
        }
        para(c, n + " empty channel" + (n == 1 ? "" : "s") + (hasGroups() ? " in this group" : "") + ".", n > 0 ? STN : ALERT);
        return true;
    }

    /** Reads every group's channels, to find repeats. Goes back to the group it started on. Nothing is written. */
    private void checkAllGroups() {
        if (!connected()) {
            showMessage("Connect the radio first", ALERT);
            return;
        }
        if (busy != null) {
            showMessage("Busy: " + busy, ALERT);
            return;
        }
        final int home = curGroup(), groups = devInfo == null ? 0 : devInfo.regionCount;
        if (home < 0 || groups < 2) return;
        Runnable go = () -> worker.execute(() -> {
            Map<Integer, List<Channel>> all = new java.util.TreeMap<>();
            String err = "";
            try {
                groupCache = Collections.emptyMap();
                for (int g = 0; g < groups && err.isEmpty(); g++) {
                    if (g == home) continue;                                 // already read
                    if (!switchGroupNow(g)) {
                        err = "The radio didn't switch to group " + (g + 1);
                        break;
                    }
                    List<Channel> got = new ArrayList<>();
                    for (int i = 0; i < channelCount(); i++) {
                        setBusy("Group " + (g + 1) + " of " + groups + ": channel " + (i + 1) + "...");
                        Proto.Msg m = link.request(Proto.readRfCh(i), 3000);
                        if (m == null) {
                            err = "The radio stopped answering in group " + (g + 1);
                            break;
                        }
                        if (m.status() == Proto.OK) got.add(Channel.decode(m.body, 1, m.body.length - 1));
                    }
                    all.put(g, got);
                }
                if (!switchGroupNow(home)) {
                    // the channels on screen belong to the first group: don't let them be mistaken for another one's
                    channels.clear();
                    showMessage("The radio didn't go back to " + groupLabel(home) + ". Pick the group again before writing.", ALERT);
                    return;
                }
                if (!err.isEmpty()) {
                    showMessage(err + ". Nothing was changed.", ALERT);
                    return;
                }
                groupCache = all;
                showMessage("Checked all " + groups + " groups. Repeats are unticked.", STN);
            } catch (InterruptedException ignored) {
            } finally {
                setBusy(null);
                refresh();
            }
        });
        String q = "Read all " + groups + " groups to find repeats? The radio switches through them and comes back to "
                + groupLabel(home) + ". Nothing is written.";
        if (draft != null && changedCount() > 0) q += " Your channel edits that aren't written yet are thrown away.";
        confirm(q, go);
    }

    private void buildSets(List<TermView.Row> rows, List<TermView.Img> imgs) {
        pageHeader(rows, imgs, "READY-MADE CHANNELS", "Pick a set, or single channels");
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        if (!groupRows(c)) {
            c.add(blank());
            frame(rows, c);
            return;
        }
        c.add(blank());
        for (StandardChannels.Group g : StandardChannels.all()) {
            int n = 0, have = 0;
            for (StandardChannels.Ch ch : g.channels) {
                if (!Fit.rx(radioBands, ch.rxHz, false)) continue;
                n++;
                if (!whereIn(ch.rxHz, ch.txHz, setRxOnly(ch), setRxOnly(ch) ? 0 : ch.txTone, ch.rxTone).isEmpty()) have++;
            }
            boolean built = g.frsGmrs && devInfo != null && devInfo.gmrs;
            String tag = built ? "built in" : n == 0 ? "can't tune" : have == n ? "all in" : have > 0 ? have + "/" + n + " in" : n + " ch";
            TermView.Row r = new TermView.Row().add(" ► ", HOT).add(pad(g.title, W - 15), n == 0 || built ? DIM : SEC0).add(pad(tag, 12), SUB, false);
            final boolean any = n > 0;
            r.tap = col -> {
                if (built) showMessage("This radio already has the FRS/GMRS channels built in", DIM);
                else if (!any) showMessage("This radio can't tune any of these", ALERT);
                else {
                    setOpen = g;
                    setOff.clear();
                    go("setpick");
                }
            };
            r.pressTok = SEC0;
            c.add(r);
            c.add(blank());
        }
        para(c, "They go in the first empty channels. Nothing changes on the radio until you write.", DIM);
        c.add(blank());
        frame(rows, c);
    }

    /** Receive only by its nature, or because this radio can't transmit there. */
    private boolean setRxOnly(StandardChannels.Ch ch) {
        return ch.rxOnly || !Fit.tx(radioBands, ch.txHz);
    }

    private void buildSetPick(List<TermView.Row> rows, List<TermView.Img> imgs) {
        final StandardChannels.Group g = setOpen;
        pageHeader(rows, imgs, g == null ? "CHANNELS" : g.title.toUpperCase(Locale.US), "Ready-made channels");
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        if (g == null || !groupRows(c)) {
            c.add(blank());
            frame(rows, c);
            return;
        }
        final List<StandardChannels.Ch> pick = new ArrayList<>(), can = new ArrayList<>();
        List<TermView.Row> list = new ArrayList<>();
        int hidden = 0;
        for (StandardChannels.Ch ch : g.channels) {
            if (!Fit.rx(radioBands, ch.rxHz, false)) {
                hidden++;
                continue;
            }
            boolean ro = setRxOnly(ch);
            final String in = whereIn(ch.rxHz, ch.txHz, ro, ro ? 0 : ch.txTone, ch.rxTone);
            boolean on = in.isEmpty() && !setOff.contains(ch.name);
            if (in.isEmpty()) can.add(ch);
            if (on) pick.add(ch);
            TermView.Row r = new TermView.Row().add(on ? "[■] " : in.isEmpty() ? "[ ] " : " =  ", on ? HOT : DIM)
                    .add(pad(ch.name, 11), in.isEmpty() ? HrlTheme.sec(list.size()) : DIM, on).add(Channel.mhz(ch.rxHz) + " ", in.isEmpty() ? SEC0 : DIM, false)
                    .add(fit(!in.isEmpty() ? in : ro ? "RX only" : ch.txHz - ch.rxHz == 5_000_000L ? "+5.000"
                            : ch.txHz != ch.rxHz ? "TX " + Channel.mhz(ch.txHz) : ch.wide ? "" : "narrow", 11), in.isEmpty() ? SUB : STN, false);
            r.tap = col -> {
                if (!in.isEmpty()) showMessage(ch.name + " is already in the radio: " + in, DIM);
                else if (!setOff.remove(ch.name)) setOff.add(ch.name);
                render(false);
            };
            r.pressTok = SEC0;
            list.add(r);
            if (!ch.note.isEmpty()) {
                TermView.Row nr = new TermView.Row().add("    " + fit(ch.note, W - 4), DIM, false);
                nr.tap = r.tap;
                nr.pressTok = SEC0;
                list.add(nr);
            }
        }
        para(c, g.info, DIM);
        int free = emptySlots().size();
        if (pick.size() > free) para(c, pick.size() + " ticked, but only " + free + " fit here. Untick some or change the group.", ALERT);
        c.add(blank());
        c.add(button(pick.isEmpty() ? "Nothing ticked" : "ADD " + pick.size() + " TO EMPTY CHANNELS", pick.isEmpty() || pick.size() > free ? DIM : HOT, () -> addSet(pick)));
        c.add(button("Tick all", SEC0, () -> {
            setOff.clear();
            render(false);
        }));
        c.add(button("Tick none", SEC0, () -> {
            for (StandardChannels.Ch ch : can) setOff.add(ch.name);
            render(false);
        }));
        c.add(blank());
        c.addAll(list);
        c.add(blank());
        para(c, "= is already in the radio, so it's skipped.", DIM);
        if (hidden > 0) para(c, hidden + " not shown: this radio can't tune " + (hidden == 1 ? "it." : "them."), DIM);
        c.add(blank());
        frame(rows, c);
    }

    private boolean room(int want, List<Integer> free) {
        if (busy != null) {
            showMessage("Busy: " + busy, ALERT);
            return false;
        }
        if (want == 0) {
            showMessage("Tick at least one channel", ALERT);
            return false;
        }
        if (free.size() >= want) return true;
        showMessage(want + " ticked, but only " + free.size() + " empty channel" + (free.size() == 1 ? "" : "s")
                + (hasGroups() ? " in this group. Untick some or change the group." : ". Untick some or clear some channels."), ALERT);
        return false;
    }

    private void addSet(List<StandardChannels.Ch> add) {
        List<Integer> free = emptySlots();
        if (!room(add.size(), free) || !openDraft()) return;
        for (int j = 0; j < add.size(); j++) {
            StandardChannels.Ch s = add.get(j);
            Channel ch = draft.get(free.get(j));
            boolean ro = setRxOnly(s);
            ch.programFull(s.name, s.rxHz, ro ? s.rxHz : s.txHz, ro ? 0 : s.txTone, s.rxTone, s.wide, s.power, true, ro, false);
        }
        added(free, add.size());
    }

    private void added(List<Integer> free, int n) {
        lastMoved = free.get(0);
        picked = null;
        backTo("chans");
        showMessage(n + " channel" + (n == 1 ? " goes in CH " + chNo(free.get(0)) : "s go in CH " + chNo(free.get(0)) + "-" + chNo(free.get(n - 1)))
                + " when you write", HOT);
    }

    // ---------------------------------------------------------------- CHIRP

    private void pickChirp() {
        if (channels.isEmpty()) {
            showMessage("Read the radio first, so the app knows what it can tune", ALERT);
            return;
        }
        if (chirp != null) {
            menuDialog("CHIRP CSV", null, new String[]{"Go on with " + fit(chirpFile, 24), "Open another file…"}, -1, "CANCEL", w -> {
                if (w == 0) go("chirp");
                else openChirp();
            });
            return;
        }
        openChirp();
    }

    private void openChirp() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");                       // phones disagree about what type a .csv is
        try {
            startActivityForResult(i, REQ_CHIRP);
        } catch (Exception e) {
            showMessage("This phone has no file picker", ALERT);
        }
    }

    private void loadChirp(Uri uri) {
        if (channels.isEmpty()) {
            showMessage("Read the radio first, then open the file again", ALERT);
            return;
        }
        final List<Proto.Band> bands = radioBands;
        final boolean med = mediumPower();
        new Thread(() -> {
            String err = "", name = "CHIRP file";
            List<ChirpCsv.Row> got = null;
            try {
                try (android.database.Cursor q = getContentResolver().query(uri,
                        new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                    if (q != null && q.moveToFirst() && q.getString(0) != null) name = q.getString(0);
                } catch (Exception ignored) {
                }
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new IOException("can't open it");
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        o.write(buf, 0, n);
                        if (o.size() > ChirpCsv.MAX_BYTES) throw new IOException("it's too big to be a channel list");
                    }
                }
                got = ChirpCsv.read(new String(o.toByteArray(), java.nio.charset.StandardCharsets.UTF_8), bands, med);
            } catch (IllegalArgumentException e) {
                err = e.getMessage();
            } catch (Exception e) {
                err = "Couldn't read the file: " + e.getMessage();
            }
            final String error = err, file = name;
            final List<ChirpCsv.Row> rows = got;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (rows == null) {
                    showMessage(error, ALERT);
                    return;
                }
                chirp = rows;
                chirpFile = file;
                chirpSeen = "";
                if (screen.equals("chirp")) render(true);
                else go("chirp");
            });
        }, "chirp").start();
    }

    private String whereIn(ChirpCsv.Row r) {
        return whereIn(r.rxHz, r.txHz, r.receiveOnly(), r.txSub, r.rxSub);
    }

    private void buildChirp(List<TermView.Row> rows, List<TermView.Img> imgs) {
        final List<ChirpCsv.Row> all = chirp;
        pageHeader(rows, imgs, "CHIRP IMPORT", all == null ? "No file open" : chirpFile);
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        if (all == null || !groupRows(c)) {
            if (all == null) c.add(button("Open a CHIRP CSV", HOT, this::pickChirp));
            c.add(blank());
            frame(rows, c);
            return;
        }
        // repeats start unticked; tick one again to add it anyway
        String seen = curGroup() + "/" + System.identityHashCode(groupCache) + "/" + System.identityHashCode(all);
        if (!seen.equals(chirpSeen)) {
            chirpSeen = seen;
            for (ChirpCsv.Row r : all) if (r.usable() && !whereIn(r).isEmpty()) r.ticked = false;
        }
        int free = emptySlots().size(), good = 0, ticked = 0, repeaters = 0, oob = 0;
        for (ChirpCsv.Row r : all) {
            if (r.usable()) good++;
            if (!r.ticked) continue;
            ticked++;
            if (r.isRepeater()) repeaters++;
            if (r.outsideHam()) oob++;
        }
        int bad = all.size() - good;
        para(c, all.size() + " in the file: " + good + " can go in" + (bad > 0 ? ", " + bad + " can't (listed at the end)." : "."), bad > 0 ? ALERT : SUB);
        if (oob > 0) para(c, "! " + oob + " ticked transmit" + (oob == 1 ? "s" : "") + " outside the ham bands.", ALERT);
        if (ticked > free) para(c, ticked + " ticked, but only " + free + " fit here.", ALERT);
        c.add(blank());
        c.add(button(ticked == 0 ? "Nothing ticked" : "ADD " + ticked + " TO EMPTY CHANNELS", ticked > 0 && ticked <= free ? HOT : DIM, this::addChirp));
        if (ticked > free && free > 0) c.add(button("Tick only the first " + free, HOT, () -> {
            int n = 0;
            for (ChirpCsv.Row r : all) if (r.ticked && ++n > free) r.ticked = false;
            render(false);
        }));
        c.add(button("Tick all", SEC0, () -> tickChirp(true)));
        c.add(button("Tick none", SEC0, () -> tickChirp(false)));
        if (repeaters > 0) c.add(button("Copy " + repeaters + " to My repeaters", SEC0, this::chirpToMine));
        c.add(button("Open another file", SEC0, this::openChirp));
        c.add(blank());
        para(c, "Tap a name to rename it or turn its transmit off.", DIM);
        c.add(blank());
        int i = 0;
        for (ChirpCsv.Row r : all) {
            if (!r.usable()) continue;
            String off = r.receiveOnly() ? "RXONLY" : r.txHz == r.rxHz ? "simplx" : String.format(Locale.US, "%+.3f", (r.txHz - r.rxHz) / 1e6);
            TermView.Row t = new TermView.Row().add(r.ticked ? "[■] " : "[ ] ", r.ticked ? HOT : DIM)
                    .add(pad(r.name.isEmpty() ? "(no name)" : r.name, 11), HrlTheme.sec(i++), r.ticked)
                    .add(Channel.mhz(r.rxHz) + " ", SEC0, false).add(fit(off, 8), SEC0, false);
            t.tap = col -> {
                if (col < 7) {
                    r.ticked = !r.ticked;
                    render(false);
                } else {
                    chirpMenu(r);
                }
            };
            t.pressTok = SEC0;
            c.add(t);
            String tone = tones(r);
            String more = (r.am ? "AM" : r.wide ? "wide" : "narrow") + " · " + (r.receiveOnly() ? "" : "power " + r.power + " · ") + tone + (r.scan ? "" : " · no scan");
            for (String l : wrap(more, W - 4)) {
                TermView.Row m = new TermView.Row().add("    " + l, DIM, false);
                m.tap = t.tap;
                m.pressTok = SEC0;
                c.add(m);
            }
            String in = whereIn(r);
            if (!r.added.isEmpty()) c.add(text("    put in the editor" + (r.added.equals("-") ? "" : " for " + r.added), STN));
            else if (!in.isEmpty()) c.add(text("    already in the radio: " + in, STN));
            if (r.outsideHam()) c.add(text("    ! TX " + Channel.mhz(r.txHz) + ": not a ham band", ALERT));
            for (String n : r.notes) for (String l : wrap(n, W - 4)) c.add(text("    " + l, SUB));
        }
        if (bad > 0) {
            c.add(blank());
            c.add(new TermView.Row().add(" CAN'T GO IN THIS RADIO ", ALERT, true, true).noPress());
            for (ChirpCsv.Row r : all) {
                if (r.usable()) continue;
                c.add(text((r.number.isEmpty() ? "line " + r.line : "#" + r.number) + " " + (r.fileName.isEmpty() ? "(no name)" : r.fileName)
                        + (r.rxHz > 0 ? "  " + Channel.mhz(r.rxHz) : ""), SEC0));
                for (String l : wrap(r.problem, W - 4)) c.add(text("    " + l, ALERT));
            }
        }
        c.add(blank());
        frame(rows, c);
    }

    private static String tones(ChirpCsv.Row r) {
        String t = r.receiveOnly() ? "" : Channel.subAudio(r.txSub), x = Channel.subAudio(r.rxSub);
        if (t.isEmpty() && x.isEmpty()) return "no tone";
        if (x.isEmpty()) return "tone " + t;
        return t.isEmpty() ? "RX tone " + x : t.equals(x) ? "tone sq " + t : "TX " + t + " RX " + x;
    }

    private void tickChirp(boolean on) {
        for (ChirpCsv.Row r : chirp) r.ticked = on && r.usable() && r.added.isEmpty() && whereIn(r).isEmpty();
        render(false);
    }

    private void chirpMenu(ChirpCsv.Row r) {
        String info = "Line " + r.line + " of the file. " + (r.fileName.isEmpty() ? "It has no name there." : "Its name there: " + r.fileName);
        List<String> opts = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        opts.add("Rename…");
        acts.add(() -> textDialog("NAME", "Up to 10 characters, as the radio shows it. Blank for no name.", r.name, false, v -> {
            String n = v.trim();
            if (!n.isEmpty() && !Repeater.validName(n)) {
                showMessage("Use up to 10 plain characters", ALERT);
                return false;
            }
            r.name = n;
            render(false);
            return true;
        }));
        opts.add(r.ticked ? "Leave it out" : "Put it in");
        acts.add(() -> {
            r.ticked = !r.ticked;
            render(false);
        });
        if (!r.rxOnly) {
            opts.add(r.txOffByUser ? "Turn transmit back on" : "Turn transmit off (receive only)");
            acts.add(() -> {
                r.txOffByUser = !r.txOffByUser;
                render(false);
            });
        }
        menuDialog(r.name.isEmpty() ? Channel.mhz(r.rxHz) : r.name + "  " + Channel.mhz(r.rxHz), info, opts.toArray(new String[0]), -1, "BACK",
                w -> acts.get(w).run());
    }

    private void addChirp() {
        final List<ChirpCsv.Row> add = new ArrayList<>();
        List<String> oob = new ArrayList<>();
        for (ChirpCsv.Row r : chirp) {
            if (!r.ticked) continue;
            add.add(r);
            if (r.outsideHam()) oob.add((r.name.isEmpty() ? "" : r.name + " ") + Channel.mhz(r.txHz));
        }
        if (!room(add.size(), emptySlots())) return;
        Runnable go = () -> {
            List<Integer> free = emptySlots();
            if (!room(add.size(), free) || !openDraft()) return;
            for (int j = 0; j < add.size(); j++) {
                ChirpCsv.Row r = add.get(j);
                r.putIn(draft.get(free.get(j)));
                r.added = curGroup() >= 0 ? "G" + (curGroup() + 1) : "-";
                r.ticked = false;
            }
            added(free, add.size());
        };
        if (oob.isEmpty()) {
            go.run();
            return;
        }
        String some = String.join(", ", oob.subList(0, Math.min(6, oob.size()))) + (oob.size() > 6 ? " and " + (oob.size() - 6) + " more" : "");
        confirm(oob.size() + (oob.size() == 1 ? " of these transmits" : " of these transmit") + " outside the ham bands: " + some
                + ". Add them with transmit on?", go);
    }

    private void chirpToMine() {
        int n = 0, had = 0;
        synchronized (Repeaters.mine) {
            for (ChirpCsv.Row r : chirp) {
                if (!r.ticked || !r.isRepeater()) continue;
                boolean there = false;
                for (Repeater m : Repeaters.mine) if (m.outHz == r.rxHz && m.txHz() == r.txHz && m.txTone == r.txSub) there = true;
                if (there) {
                    had++;
                    continue;
                }
                Repeater m = new Repeater();
                m.mine = true;
                m.id = System.currentTimeMillis() + "-" + r.line;
                m.call = r.name.isEmpty() ? Channel.mhz(r.rxHz) : r.name;
                m.mode = "FM";
                m.outHz = r.rxHz;
                m.offHz = r.txHz - r.rxHz;
                m.txTone = r.txSub;
                m.rxTone = r.rxSub;
                m.lat = m.lon = Double.NaN;
                Repeaters.mine.add(m);
                n++;
            }
        }
        if (n > 0) saveMine();
        render(false);
        showMessage(n + " copied to My repeaters" + (had > 0 ? ", " + had + " already there" : "") + ". CHIRP files have no locations: add them there.", STN);
    }

    private void buildGroups(List<TermView.Row> rows, List<TermView.Img> imgs) {
        Proto.DevInfo di = devInfo;
        int n = di != null ? di.regionCount : 0;
        pageHeader(rows, imgs, "CHANNEL GROUPS", n > 0 ? "The radio's " + n + " groups of channels" : "Groups of channels on the radio");
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        if (di != null && di.regionCount == 0) {
            para(c, "This radio doesn't have channel groups: all its channels are in one list.", DIM);
        } else if (!connected() || di == null) {
            para(c, "Connect the radio to see its groups.", DIM);
            c.add(blank());
            c.add(button("Connect radio", HOT, () -> go("radio")));
        } else {
            int cur = curGroup();
            String[] gn = groupNames;
            for (int g = 0; g < n; g++) {
                boolean on = g == cur;
                String name = g < gn.length && gn[g] != null && !gn[g].isEmpty() ? gn[g] : "(no name)";
                TermView.Row r = new TermView.Row().add(on ? "► " : "  ", HOT)
                        .add("GROUP " + (g + 1) + "  ", on ? HOT : SEC0, on)
                        .add(pad(name, 11), name.startsWith("(") ? DIM : HrlTheme.sec(g), !name.startsWith("("))
                        .add(on ? "[ON RADIO]" : "", STN);
                final int gi = g;
                r.tap = col -> groupMenu(gi);
                r.pressTok = SEC0;
                c.add(r);
                if (g < n - 1) c.add(blank());
            }
            c.add(blank());
            if (link != null && link.mini() != null) para(c, "The Mini's 999 channels come in " + n + " parts of up to "
                    + MiniRadio.GROUP + ". Tap one to show and edit those channels. Pushing repeaters and rearranging work on "
                    + "the part that's showing. The radio itself doesn't change: it still has all 999 in one list.", DIM);
            else para(c, "Tap a group to switch the radio to it or rename it. Pushing repeaters and rearranging "
                    + "work on the group the radio is on.", DIM);
            if (cur < 0) para(c, "This radio didn't report which group it's on.", ALERT);
            c.add(blank());
            c.add(button("Read radio again", SEC0, this::readRadio));
        }
        c.add(blank());
        frame(rows, c);
    }

    private void groupMenu(int g) {
        boolean mini = link != null && link.mini() != null;
        String[] opts = mini ? new String[]{"Show these channels"} : new String[]{"Switch radio to this group", "Rename this group"};
        menuDialog("GROUP " + (g + 1) + (groupLabel(g).length() > 3 ? " · " + groupLabel(g).substring(3) : ""),
                g == curGroup() ? "The radio is on this group now." : null, opts, -1, "CANCEL", which -> {
                    if (which == 0) switchGroup(g);
                    else renameGroup(g);
                });
    }

    /** UI thread: switch the radio to group g, then read it. */
    private void switchGroup(int g) {
        if (!connected()) {
            showMessage("Connect the radio first", ALERT);
            return;
        }
        if (busy != null) {
            showMessage("Busy: " + busy, ALERT);
            return;
        }
        if (g == curGroup()) {
            showMessage(link.mini() != null ? "Already showing channels " + MiniRadio.label(g) : "The radio is already on " + groupLabel(g), DIM);
            return;
        }
        Runnable go = () -> worker.execute(() -> {
            try {
                if (switchGroupNow(g)) {
                    readAll();
                    showMessage(link.mini() != null ? "Showing channels " + MiniRadio.label(g) : "Radio is on " + groupLabel(g), STN);
                } else {
                    showMessage("The radio didn't confirm the switch. Check the radio, then Read radio.", ALERT);
                }
            } catch (InterruptedException ignored) {
            } finally {
                setBusy(null);
                refresh();
            }
        });
        if (draft != null && changedCount() > 0) confirm("You have channel edits that aren't written. Switching "
                + (link.mini() != null ? "to other channels" : "groups") + " throws them away. Switch anyway?", go);
        else go.run();
    }

    /** Worker thread. Sends SET_REGION (no reply) and polls the radio's status until it reports group g. */
    private boolean switchGroupNow(int g) throws InterruptedException {
        if (g == curGroup()) return true;
        if (!groupCache.isEmpty() && curGroup() >= 0) {         // what's been written since the groups were checked
            Map<Integer, List<Channel>> all = new java.util.TreeMap<>(groupCache);
            all.put(curGroup(), channelsById());
            groupCache = all;
        }
        handler.post(() -> {
            draft = null;
            draftBase = null;
        });
        setBusy("Switching radio to " + groupLabel(g) + "...");
        if (!link.send(Proto.setRegion(g))) return false;
        for (int t = 0; t < 16; t++) {
            Thread.sleep(400);
            Proto.Msg m = link.request(Proto.getHtStatus(), 2000);
            if (m == null || m.status() != Proto.OK) continue;
            Proto.HtStatus st = Proto.HtStatus.decode(m.body);
            htStatus = st;
            if (!st.extended) {
                onLog("radio status has no group number; can't confirm the switch");
                return false;
            }
            if (st.currentRegion == g) {
                onLog("radio switched to group " + (g + 1));
                Thread.sleep(300);
                return true;
            }
        }
        return false;
    }

    private void renameGroup(int g) {
        if (!connected()) {
            showMessage("Connect the radio first", ALERT);
            return;
        }
        String[] gn = groupNames;
        String cur = g < gn.length && gn[g] != null ? gn[g] : "";
        textDialog("GROUP NAME", "Group " + (g + 1) + ". Up to 10 characters, shown on the radio. Blank = no name.", cur, false, v -> {
            String n = v.trim();
            if (!n.isEmpty() && !Repeater.validName(n)) {
                showMessage(n.length() > 10 ? "Too long: " + n.length() + " characters, the radio holds 10"
                        : "Use plain letters, numbers and symbols", ALERT);
                return false;
            }
            if (busy != null) {
                showMessage("Busy: " + busy, ALERT);
                return false;
            }
            worker.execute(() -> {
                try {
                    setBusy("Naming group " + (g + 1) + "...");
                    Proto.Msg m = link.request(Proto.writeRegionName(g, n), 3000);
                    if (m == null || m.status() != Proto.OK) {
                        showMessage("The radio didn't take the name" + (m != null ? " (" + Proto.statusName(m.status()) + ")" : ""), ALERT);
                        return;
                    }
                    m = link.request(Proto.readRegionName(g), 2000);
                    String got = m != null && m.status() == Proto.OK ? Proto.regionName(m.body) : null;
                    String[] copy = groupNames.clone();
                    if (got != null && g < copy.length) copy[g] = got;
                    groupNames = copy;
                    if (got != null && got.equals(n)) showMessage("Group " + (g + 1) + " is now " + (n.isEmpty() ? "unnamed" : n), STN);
                    else showMessage("Sent the name, but the radio reads back \"" + got + "\"", ALERT);
                } catch (InterruptedException ignored) {
                } finally {
                    setBusy(null);
                    refresh();
                }
            });
            return true;
        });
    }

    // ================================================================ backups

    private static String backupWhen(File f) {
        // PocketRepeater-backup-20261213-153012.json
        String n = f.getName().replace("PocketRepeater-backup-", "").replace(".json", "");
        if (n.length() == 15) return n.substring(4, 6) + "/" + n.substring(6, 8) + " " + n.substring(9, 11) + ":" + n.substring(11, 13);
        return n;
    }

    private void buildRestore(List<TermView.Row> rows, List<TermView.Img> imgs) {
        pageHeader(rows, imgs, "RESTORE A BACKUP", "Put the radio back how it was");
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        para(c, "Every read saves a backup. Restoring writes all of that backup's channels back into the radio's "
                + "current channel group, then reads each one back to check it.", SEC0);
        c.add(blank());
        File[] files = Backup.list(this);
        if (files.length == 0) c.add(text("No backups yet.", DIM));
        int n = 0;
        for (File f : files) {
            if (n++ >= 25) break;
            int group = -1, chs = 0;
            try {
                Backup.Saved s = Backup.load(f);
                group = s.group;
                chs = s.raws.size();
            } catch (Exception ignored) {
            }
            String line = backupWhen(f) + "  ·  " + (group > 0 ? "group " + group : "group ?") + "  ·  " + chs + " ch";
            TermView.Row r = new TermView.Row().add("► ", HOT).add(fit(line, W - 2), SEC0, false);
            r.tap = col -> restore(f);
            r.pressTok = SEC0;
            c.add(r);
        }
        c.add(blank());
        frame(rows, c);
    }

    private void restore(File f) {
        if (!readyToWrite()) return;
        Backup.Saved s;
        try {
            s = Backup.load(f);
        } catch (Exception e) {
            showMessage("Can't read that backup: " + e.getMessage(), ALERT);
            return;
        }
        Proto.HtStatus hs = htStatus;
        int cur = hs != null && hs.currentRegion >= 0 ? hs.currentRegion + 1 : -1;
        // a Mini backup from before the Mini had groups holds channels 1-255: group 1
        int from = s.group > 0 ? s.group : link != null && link.mini() != null ? 1 : -1;
        String warn = from > 0 && cur > 0 && from != cur
                ? "\n\nCareful: this backup is from " + (link != null && link.mini() != null ? "channels " + MiniRadio.label(from - 1)
                + " but the radio's channel list is on " + MiniRadio.label(cur - 1) + ". It will be written into "
                + MiniRadio.label(cur - 1) + "." : "group " + from + " but the radio is on group " + cur
                + ". It will be written into group " + cur + ".") : "";
        final Backup.Saved saved = s;
        confirm("Write " + s.raws.size() + " channels from the " + backupWhen(f) + " backup into the radio?" + warn
                + "\n\nThe radio is read and backed up first.", () -> worker.execute(() -> {
            try {
                if (!readAll()) return;
                int i = 0;
                for (byte[] raw : saved.raws) {
                    i++;
                    setBusy("Restoring channel " + i + " of " + saved.raws.size() + "...");
                    if (!writeAndVerify(raw)) {
                        showMessage("Stopped at channel " + ((raw[0] & 0xFF) + 1) + ". Check the log.", ALERT);
                        return;
                    }
                }
                if (!commitMini()) return;
                readAll();
                showMessage("Restored " + saved.raws.size() + " channels", STN);
            } catch (InterruptedException ignored) {
            } finally {
                setBusy(null);
                refresh();
            }
        }));
    }

    /** Worker thread. Writes one channel record and reads it back. */
    private boolean writeAndVerify(byte[] chBytes) throws InterruptedException {
        int id = chBytes[0] & 0xFF;
        Proto.Msg m = link.request(Proto.encode(Proto.CMD_WRITE_RF_CH, chBytes), 4000);
        if (m == null || m.status() != Proto.OK) {
            onLog("write ch " + chNo(id) + " failed: " + (m == null ? "no reply" : Proto.statusName(m.status())));
            return false;
        }
        m = link.request(Proto.readRfCh(id), 3000);
        if (m == null || m.status() != Proto.OK) {
            onLog("read-back ch " + chNo(id) + " failed");
            return false;
        }
        Channel back = Channel.decode(m.body, 1, m.body.length - 1);
        if (!Arrays.equals(back.raw, chBytes)) {
            Channel sent = Channel.decode(chBytes, 0, chBytes.length);
            onLog("CH " + chNo(id) + " stored a little differently (" + sent.differences(back) + ")\n  sent "
                    + Bits.hex(chBytes) + "\n  read " + Bits.hex(back.raw));
            if (!sent.sameSettings(back)) {
                onLog("VERIFY MISMATCH ch " + chNo(id) + ": " + sent.differences(back));
                lastVerifyProblem = "CH " + chNo(id) + ": " + sent.differences(back);
                return false;
            }
        }
        synchronized (channels) {
            for (int i = 0; i < channels.size(); i++) if (channels.get(i).id == id) channels.set(i, back);
        }
        return true;
    }

    private volatile String lastVerifyProblem = "";

    /**
     * Worker thread. UV-5R Mini type radios only keep changes from a full upload: after a batch of
     * writes, upload it all and check. Other radios: nothing to do.
     */
    private boolean commitMini() throws InterruptedException {
        MiniRadio mr = connected() ? link.mini() : null;
        if (mr == null || !mr.hasStaged()) return true;
        String err;
        synchronized (link) {
            err = mr.commit(this::setBusy);
        }
        if (err != null) {
            onLog("mini upload: " + err);
            mr.discard();
            readAll();
            showMessage("Upload to the radio didn't finish (" + err + "). The radio was read again; check the log.", ALERT);
            return false;
        }
        if (!mr.note.isEmpty()) showMessage(mr.note, STN);
        return true;
    }

    private boolean readyToWrite() {
        if (!connected()) {
            showMessage("Connect the radio first", ALERT);
            return false;
        }
        if (busy != null) {
            showMessage("Busy: " + busy, ALERT);
            return false;
        }
        if (!encoderGood()) {
            showMessage("Writing stays off until the encoder check passes on your radio (see the log)", ALERT);
            return false;
        }
        return true;
    }

    private void exportBackup() {
        File lb = lastBackup;
        if (lb == null || !lb.exists()) {
            showMessage("No backup yet. Read the radio first.", ALERT);
            return;
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, lb.getName());
        startActivityForResult(i, REQ_EXPORT);
    }

    // ================================================================ find: location

    private void buildLocation(List<TermView.Row> rows, List<TermView.Img> imgs) {
        pageHeader(rows, imgs, "SEARCH LOCATION", "Where to look for repeaters");
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        c.add(new TermView.Row().add(pad("NOW", 10), SEC0).add(fit(locLabel(), W - 10), hasLoc() ? HOT : ALERT).noPress());
        if (hasLoc()) {
            c.add(new TermView.Row().add(pad("GRID", 10), SEC0).add(Geo.grid(locLat(), locLon()), SUB).noPress());
            c.add(new TermView.Row().add(pad("LAT/LON", 10), SEC0)
                    .add(String.format(Locale.US, "%.4f, %.4f", locLat(), locLon()), SUB).noPress());
        }
        c.add(blank());
        c.add(button("Use phone GPS", HOT, this::useGps));
        c.add(button("Enter grid square", HOT, () -> textDialog("GRID SQUARE",
                "4 or 6 characters, e.g. DM13 or DM13jc.", "", false, v -> {
                    double[] ll = Geo.gridToLatLon(v);
                    if (ll == null) {
                        showMessage("That isn't a grid square", ALERT);
                        return false;
                    }
                    setLoc(ll[0], ll[1], "Grid " + v.substring(0, 4).toUpperCase(Locale.US) + v.substring(4).toLowerCase(Locale.US));
                    return true;
                })));
        c.add(button("Enter lat/lon", HOT, () -> textDialog("LAT/LON",
                "Decimal degrees, e.g. 33.1434, -117.1661", "", false, v -> {
                    double[] ll = Geo.parseLatLon(v);
                    if (ll == null) {
                        showMessage("Use two numbers, like 33.14, -117.16", ALERT);
                        return false;
                    }
                    setLoc(ll[0], ll[1], String.format(Locale.US, "%.3f, %.3f", ll[0], ll[1]));
                    return true;
                })));
        c.add(button("Near a city or town", HOT, () -> textDialog("CITY",
                "A city or town in the repeater list, e.g. Escondido. Works offline.", "", false, v -> {
                    if (Repeaters.ham.isEmpty() && Repeaters.gmrs.isEmpty()) {
                        showMessage("No repeater list loaded yet", ALERT);
                        return false;
                    }
                    double[] cc = Repeaters.cityCenter(v);
                    if (cc == null) {
                        showMessage("No repeaters listed in \"" + v + "\". Try a nearby town or a grid square.", ALERT);
                        return false;
                    }
                    setLoc(cc[0], cc[1], "Near " + v.trim());
                    return true;
                })));
        c.add(blank());
        frame(rows, c);
    }

    private void setLoc(double lat, double lon, String label) {
        prefs.edit().putString(KEY_LOC_LAT, String.valueOf(lat)).putString(KEY_LOC_LON, String.valueOf(lon))
                .putString(KEY_LOC_LABEL, label).apply();
        refresh();
        showMessage("Location: " + label + " (" + Geo.grid(lat, lon) + ")", HOT);
    }

    private java.util.function.Consumer<Location> gpsThen;
    private boolean gpsQuiet, quietNext;               // looking on its own: no messages
    private long centerUntil;                          // move the map to the fix if it comes by then

    /**
     * Finds the phone. A search location typed in by hand is left alone.
     * center: also move the map there, unless the fix takes so long that you've moved on.
     */
    private void findMe(boolean center) {
        boolean follow = !hasLoc() || locLabel().startsWith("GPS ");
        if (!center) {
            boolean ok = granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION);
            if (!follow || !ok || gpsListener != null) return;
            quietNext = true;
        } else {
            centerUntil = System.currentTimeMillis() + 15_000;
        }
        gps(l -> {
            double la = l.getLatitude(), lo = l.getLongitude();
            if (follow && (!hasLoc() || Geo.km(locLat(), locLon(), la, lo) > .2)) {
                prefs.edit().putString(KEY_LOC_LAT, String.valueOf(la)).putString(KEY_LOC_LON, String.valueOf(lo))
                        .putString(KEY_LOC_LABEL, "GPS " + Geo.grid(la, lo)).apply();
            }
            if (System.currentTimeMillis() < centerUntil && screen.equals("map") && spotFor == null) mapView.center(la, lo, radiusKm());
            centerUntil = 0;
            refresh();
        });
    }

    private void useGps() {
        gps(l -> setLoc(l.getLatitude(), l.getLongitude(), "GPS " + Geo.grid(l.getLatitude(), l.getLongitude())));
    }

    /** One GPS fix, handed to whoever asked. */
    private void gps(java.util.function.Consumer<Location> then) {
        gpsThen = then;
        gpsQuiet = quietNext;
        quietNext = false;
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION) && !granted(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOC);
            return;
        }
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (lm == null) {
            showMessage("No location service on this phone", ALERT);
            return;
        }
        Location best = null;
        for (String p : lm.getProviders(true)) {
            try {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            } catch (Exception ignored) {
            }
        }
        if (best != null && System.currentTimeMillis() - best.getTime() < 10 * 60_000) {
            gotFix(best);
            return;
        }
        String provider = lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ? LocationManager.GPS_PROVIDER
                : lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ? LocationManager.NETWORK_PROVIDER : null;
        if (provider == null) {
            if (!gpsQuiet) showMessage("Location is off. Turn it on, or enter a grid square.", ALERT);
            return;
        }
        stopGps();
        gpsListener = new LocationListener() {
            @Override
            public void onLocationChanged(Location l) {
                stopGps();
                gotFix(l);
            }

            @Override
            public void onStatusChanged(String p, int s, Bundle b) {
            }

            @Override
            public void onProviderEnabled(String p) {
            }

            @Override
            public void onProviderDisabled(String p) {
            }
        };
        // GPS and the phone network both: indoors or in a car, GPS alone can take minutes
        for (String p : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
            try {
                if (lm.isProviderEnabled(p)) lm.requestLocationUpdates(p, 0, 0, gpsListener, Looper.getMainLooper());
            } catch (Exception e) {
                onLog("location from " + p + ": " + e);
            }
        }
        if (!gpsQuiet) showMessage("Getting a GPS fix...", HOT);
        final LocationListener mine = gpsListener;
        handler.postDelayed(() -> {
            if (gpsListener == mine) {
                stopGps();
                if (!gpsQuiet) showMessage("No GPS fix after 45 s. Try outside, or enter a grid square.", ALERT);
            }
        }, 45_000);
    }

    private void gotFix(Location l) {
        java.util.function.Consumer<Location> then = gpsThen;
        gpsThen = null;
        if (then != null) then.accept(l);
    }

    private void stopGps() {
        if (lm != null && gpsListener != null) {
            try {
                lm.removeUpdates(gpsListener);
            } catch (Exception ignored) {
            }
        }
        gpsListener = null;
    }

    // ================================================================ find: bands

    /** FIND > Search: where, what and how far, then GO. Remembers the last settings. */
    private void buildSearch(List<TermView.Row> rows, List<TermView.Img> imgs) {
        pageHeader(rows, imgs, "SEARCH", "Find repeaters near a location");
        int sF = HrlTheme.sec(1);
        boolean g = gmrsMode();
        boolean fm = prefs.getBoolean(KEY_FMONLY, true);
        List<TermView.Row> fr = new ArrayList<>();
        fr.add(item(sF, 1, "Location", SEC0, fit(hasLoc() ? shortLoc() : "SET", 16), hasLoc() ? SUB : ALERT, c -> go("loc")));
        fr.add(item(sF, 2, "Service", SEC0, g ? "GMRS" : "HAM", HOT, c -> {
            prefs.edit().putBoolean(KEY_GMRS, !gmrsMode()).apply();
            render(false);
            showMessage(gmrsMode() ? "Searching GMRS repeaters" : "Searching ham repeaters", HOT);
        }));
        fr.add(item(sF, 3, "Bands", SEC0, g ? "GMRS" : bandsText(), g ? DIM : SUB, c -> {
            if (gmrsMode()) showMessage("GMRS has one band. Switch Service to HAM to pick bands.", DIM);
            else go("bands");
        }));
        fr.add(item(sF, 4, "Radius", SEC0, radiusText(), SUB, c -> {
            prefs.edit().putInt(KEY_RADIUS, (radiusIdx() + 1) % RADII.length).apply();
            render(false);
        }));
        fr.add(item(sF, 5, "FM only", SEC0, fm ? "[ON]" : "[OFF]", fm ? HOT : DIM, c -> {
            prefs.edit().putBoolean(KEY_FMONLY, !prefs.getBoolean(KEY_FMONLY, true)).apply();
            render(false);
        }));
        fr.add(item(sF, 6, "Search", SEC0, "[GO]", HOT, c -> search()));
        section(rows, sF, 'S', "SEARCH", fr);
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        para(c, (g ? String.format(Locale.US, "%,d GMRS repeaters (myGMRS)", Repeaters.gmrs.size())
                : String.format(Locale.US, "%,d ham repeaters (HearHam)", Repeaters.ham.size()))
                + " built in. FM only skips digital-only repeaters.", DIM);
        c.add(blank());
        frame(rows, c);
    }

    private void buildBands(List<TermView.Row> rows, List<TermView.Img> imgs) {
        pageHeader(rows, imgs, "BANDS", "Which ham bands to search");
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        Set<String> on = bands();
        String[] notes = {"144-148 MHz", "222-225 MHz (few handhelds)", "420-450 MHz"};
        for (int i = 0; i < Repeaters.HAM_BANDS.length; i++) {
            final String b = Repeaters.HAM_BANDS[i];
            boolean sel = on.contains(b);
            TermView.Row r = new TermView.Row().add(sel ? "[x] " : "[ ] ", sel ? HOT : SEC0)
                    .add(pad(b, 7), sel ? HOT : SEC0, sel).add(notes[i], SUB, false);
            r.tap = col -> {
                Set<String> s = bands();
                if (!s.remove(b)) s.add(b);
                prefs.edit().putStringSet(KEY_BANDS, s).apply();
                render(false);
            };
            r.pressTok = SEC0;
            c.add(r);
        }
        c.add(blank());
        para(c, "For GMRS repeaters, switch Service to GMRS on the Search page.", DIM);
        c.add(blank());
        frame(rows, c);
    }

    // ================================================================ find: results

    private void search() {
        if (favOnly() && !listsLoading) {
            results = favList();
            go("results");
            return;
        }
        if (!hasLoc()) {
            showMessage("Set a location first", ALERT);
            go("loc");
            return;
        }
        if (listsLoading) {
            showMessage("Repeater lists are still loading", HOT);
            return;
        }
        if (!gmrsMode() && bands().isEmpty()) {
            showMessage("Pick at least one band", ALERT);
            go("bands");
            return;
        }
        results = Repeaters.search(gmrsMode(), bands(), prefs.getBoolean(KEY_FMONLY, true),
                locLat(), locLon(), radiusKm(), MAX_RESULTS);
        go("results");
    }

    private String dist(double kmVal) {
        double v = km() ? kmVal : kmVal / Geo.KM_PER_MI;
        return (v < 10 ? String.format(Locale.US, "%.1f", v) : String.valueOf(Math.round(v))) + (km() ? "km" : "mi");
    }

    /** Two rows per repeater; tapping either marks/unmarks it. */
    private void addRepeaterRows(List<TermView.Row> c, Repeater r, Set<String> marks, int i) {
        boolean on = marks.contains(r.key()), fav = isFav(r);
        TermView.Tap tap = col -> {
            if (col >= COLS - 8) openDetail(r);
            else toggleMark(r);
        };
        TermView.Row a = new TermView.Row().add(on ? "[x] " : "[ ] ", on ? HOT : SEC0).add(fav ? "★ " : "☆ ", fav ? HOT : DIM, fav)
                .add(pad(fit(r.call.isEmpty() ? "?" : r.call, 8), 8) + " ", on ? HOT : HrlTheme.sec(i), true)
                .add(r.freq() + " ", SEC0, false)
                .add(pad(r.offset(), 7), SUB, false)
                .add(fit(r.winlink ? r.mode : r.tone(), W - 33), STN, false);
        a.tap = col -> {                       // the star: favorite; [x]: mark; the rest: mark (row 2's [i]: details)
            if (col >= 6 && col <= 7) toggleFav(r);
            else toggleMark(r);
        };
        a.pressTok = SEC0;
        String where = r.hasLoc() && hasLoc() && !Double.isNaN(r.km) ? dist(r.km) + " " + Geo.compass(r.bearing) : r.mine ? "MINE" : "";
        String extra = !r.fm ? " [" + r.mode + "]" : r.mode.isEmpty() || r.mode.equalsIgnoreCase("FM") ? "" : " [" + r.mode + "]";
        if (!r.accessTag().isEmpty()) extra += " [" + r.accessTag() + "]";
        int fit = fitFor(r);
        String flag = fit == FIT_NO ? "[NOT ON RADIO] " : txOutOfBand(r) ? "[! TX " + String.format(Locale.US, "%.3f", r.txHz() / 1e6) + "] "
                : "";
        TermView.Row b = new TermView.Row().add("    " + pad(where, 10), DIM, false)
                .add(pad(flag + r.place() + extra, W - 18), r.fm && flag.isEmpty() ? SUB : ALERT, !flag.isEmpty()).add(" [i]", SEC0);
        b.tap = tap;
        b.pressTok = SEC0;
        c.add(a);
        c.add(b);
    }

    private void toggleMark(Repeater r) {
        Set<String> m = marks();
        boolean added;
        if (m.remove(r.key())) added = false;
        else {
            m.add(r.key());
            added = true;
        }
        prefs.edit().putStringSet(KEY_MARKS, m).apply();
        render(false);
        showMessage((added ? "Marked " : "Unmarked ") + r.call + "  ·  " + m.size() + " marked", added ? HOT : DIM);
    }

    // ------------------------------------------------ favorites

    static final String KEY_FAVONLY = "favOnly";   // the list and map show only favorites, at any distance
    private int favVersion;

    private boolean favOnly() {
        return prefs.getBoolean(KEY_FAVONLY, false);
    }

    private boolean isFav(Repeater r) {
        return r != null && favs.contains(r.key());
    }

    private void toggleFav(Repeater r) {
        boolean added = !isFav(r);
        if (added) favs.edit().putString(r.key(), Favorites.note(r)).apply();
        else favs.edit().remove(r.key()).apply();
        favVersion++;
        render(false);
        showMessage((added ? "★ Favorite: " : "Not a favorite: ") + r.call + "  ·  " + favs.getAll().size() + " favorites", added ? HOT : DIM);
    }

    private List<Repeater> sameKind(String note) {
        String k = note == null || note.isEmpty() ? "H" : note.substring(0, 1);
        return k.equals("W") ? Repeaters.winlink : k.equals("G") ? Repeaters.gmrs : k.equals("M") ? Repeaters.mine : Repeaters.ham;
    }

    /**
     * After the lists load: finds every favorite again. One whose key changed in an update is saved under its new key,
     * so it stays a favorite. One that's gone from the lists is kept, in case it comes back.
     */
    private void rematchFavs() {
        SharedPreferences.Editor e = null;
        for (Map.Entry<String, ?> x : favs.getAll().entrySet()) {
            String note = String.valueOf(x.getValue());
            Repeater r = Favorites.find(x.getKey(), note, Repeaters::byKey, sameKind(note));
            if (r == null || r.key().equals(x.getKey())) continue;
            if (e == null) e = favs.edit();
            e.remove(x.getKey()).putString(r.key(), Favorites.note(r));
            onLog("favorite " + r.call + " found again under its new listing");
        }
        if (e != null) e.apply();
        favVersion++;
    }

    /** The favorites that are in the lists now, nearest first when there's a location. */
    private List<Repeater> favList() {
        List<Repeater> out = new ArrayList<>();
        for (Map.Entry<String, ?> x : favs.getAll().entrySet()) {
            Repeater r = Repeaters.byKey(x.getKey());
            if (r != null) out.add(r);
        }
        if (hasLoc()) {
            for (Repeater r : out) if (r.hasLoc()) {
                r.km = Geo.km(locLat(), locLon(), r.lat, r.lon);
                r.bearing = Geo.bearing(locLat(), locLon(), r.lat, r.lon);
            } else r.km = Double.NaN;
            Collections.sort(out, (a, b) -> Double.compare(Double.isNaN(a.km) ? 1e9 : a.km, Double.isNaN(b.km) ? 1e9 : b.km));
        } else Collections.sort(out, (a, b) -> a.call.compareToIgnoreCase(b.call));
        return out;
    }

    /** Favorites that aren't in the current lists: their notes. */
    private List<String> favsMissing() {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, ?> x : favs.getAll().entrySet()) {
            if (Repeaters.byKey(x.getKey()) == null) out.add(String.valueOf(x.getValue()));
        }
        return out;
    }

    private void setFavOnly(boolean on) {
        prefs.edit().putBoolean(KEY_FAVONLY, on).apply();
        favVersion++;
        if (screen.equals("results") && !listsLoading) {       // redo the list in place
            if (on) results = favList();
            else if (hasLoc()) results = Repeaters.search(gmrsMode(), bands(), prefs.getBoolean(KEY_FMONLY, true),
                    locLat(), locLon(), radiusKm(), MAX_RESULTS);
        }
        render(false);
        showMessage(on ? "Showing favorites only, at any distance" : "Showing all repeaters", HOT);
    }

    private void markAllFavs() {
        List<Repeater> l = favList();
        if (l.isEmpty()) {
            showMessage("No favorites yet: star some with ☆ first", ALERT);
            return;
        }
        Set<String> m = marks();
        int before = m.size();
        for (Repeater r : l) m.add(r.key());
        prefs.edit().putStringSet(KEY_MARKS, m).apply();
        render(false);
        showMessage((m.size() - before) + " favorites marked  ·  " + m.size() + " marked for pushing", HOT);
    }

    /** FIND > Favorites. */
    private void buildFavs(List<TermView.Row> rows, List<TermView.Img> imgs) {
        List<Repeater> l = favList();
        List<String> gone = favsMissing();
        pageHeader(rows, imgs, "FAVORITES", l.size() + " starred" + (gone.isEmpty() ? "" : " · " + gone.size() + " not in the lists"));
        Set<String> m = marks();
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        boolean fo = favOnly();
        c.add(button("Favorites only: " + (fo ? "ON" : "OFF"), fo ? HOT : SEC0, () -> setFavOnly(!fo)));
        c.add(button("Mark all " + l.size() + " to push", l.isEmpty() ? DIM : HOT, this::markAllFavs));
        c.add(button("View on the map", SEC0, () -> {
            if (!favOnly()) prefs.edit().putBoolean(KEY_FAVONLY, true).apply();
            favVersion++;
            openMap(true);
        }));
        c.add(button("Push marked to radio (" + m.size() + ")", m.isEmpty() ? DIM : HOT, () -> go("push")));
        c.add(blank());
        if (l.isEmpty() && gone.isEmpty()) {
            para(c, "Star a repeater with ☆ in the list, on its details page or on the map. Favorites stay when the lists "
                    + "update, and they're not the same as marks: marking is for the next push to the radio.", DIM);
        } else {
            c.add(new TermView.Row().add("      CALL     MHZ     OFFSET TONE", DIM).noPress());
            c.add(new TermView.Row().add(rep('─', W), FRAME).noPress());
            for (int i = 0; i < l.size(); i++) {
                if (i > 0) c.add(blank());
                addRepeaterRows(c, l.get(i), m, i);
            }
            if (!gone.isEmpty()) {
                c.add(blank());
                para(c, "Not in the current lists (kept in case they come back):", ALERT);
                for (String n : gone) {
                    c.add(new TermView.Row().add("    " + fit(Favorites.call(n) + "  " + Channel.mhz(Favorites.hz(n)), W - 4), DIM, false).noPress());
                }
            }
        }
        c.add(blank());
        para(c, "Favorites only shows just these in REPEATERS and on the map, however far away. Turn it off to search again.", DIM);
        c.add(blank());
        frame(rows, c);
    }

    /** The name this repeater gets on the radio: the user's pick, or the callsign. */
    static final String KEY_NAMING = "naming";   // "call" (default), "auto" (town + band) or "none"

    private String naming() {
        return prefs.getString(KEY_NAMING, "call");
    }

    /** The name a repeater gets on the radio: the user's own name for it, or the one the naming choice makes. */
    private String nameFor(Repeater r) {
        String n = names.getString(r.key(), "");
        return Repeater.validName(n) ? n.trim() : defaultName(r);
    }

    private String defaultName(Repeater r) {
        switch (naming()) {
            case "none":
                return "";
            case "auto": {
                String a = AutoName.name(r.city, r.band());
                return a.isEmpty() ? r.channelName() : a;
            }
            default:
                return r.channelName();
        }
    }

    private void pickNaming() {
        String[] opts = {"Callsign (as listed)", "Auto: town + band (ESCNDDO 2M)", "No name"};
        String[] keys = {"call", "auto", "none"};
        int cur = Arrays.asList(keys).indexOf(naming());
        menuDialog("CHANNEL NAMES", "For repeaters you haven't named yourself. A name you give one (tap it below) always wins.",
                opts, cur, "CANCEL", k -> {
                    prefs.edit().putString(KEY_NAMING, keys[k]).apply();
                    render(false);
                });
    }

    private boolean customName(Repeater r) {
        return Repeater.validName(names.getString(r.key(), ""));
    }

    private void rename(Repeater r) {
        String cur = customName(r) ? nameFor(r) : "";
        textDialog("CHANNEL NAME", r.call + " " + r.freq() + " · " + r.place()
                        + ". Up to 10 characters, shown on the radio. Leave blank to use "
                        + (defaultName(r).isEmpty() ? "no name" : defaultName(r)) + ".",
                cur, false, v -> {
                    String n = v.trim();
                    if (n.isEmpty()) {
                        names.edit().remove(r.key()).apply();
                        render(false);
                        showMessage("Using " + r.channelName(), HOT);
                        return true;
                    }
                    if (n.length() > 10) {
                        showMessage("Too long: " + n.length() + " characters, the radio holds 10", ALERT);
                        return false;
                    }
                    if (!Repeater.validName(n)) {
                        showMessage("Use plain letters, numbers and symbols", ALERT);
                        return false;
                    }
                    names.edit().putString(r.key(), n).apply();
                    render(false);
                    showMessage(r.call + " will show as " + n, HOT);
                    return true;
                });
    }

    private void buildResults(List<TermView.Row> rows, List<TermView.Img> imgs) {
        boolean fo = favOnly();
        pageHeader(rows, imgs, fo ? "FAVORITES ONLY" : gmrsMode() ? "GMRS REPEATERS" : "REPEATERS",
                fo ? results.size() + " favorites, any distance" : results.size() + " within " + radiusText().toLowerCase(Locale.US) + " of " + locLabel());
        Set<String> m = marks();
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        if (fo) c.add(button("★ Favorites only is ON: show all", HOT, () -> setFavOnly(false)));
        c.add(new TermView.Row().add(pad("SEARCH", 10), SEC0).add(fit(bandsText() + "  ·  " + radiusText()
                + (prefs.getBoolean(KEY_FMONLY, true) ? "  ·  FM ONLY" : ""), W - 10), SUB).noPress());
        c.add(new TermView.Row().add(pad("MARKED", 10), SEC0).add(m.size() + " (tap = mark, [i] = info)", m.size() > 0 ? HOT : DIM).noPress());
        c.add(blank());
        if (!results.isEmpty()) {
            final int n = Math.min(10, results.size());
            c.add(button("Mark nearest " + n, HOT, () -> {
                Set<String> s = marks();
                for (int i = 0; i < n; i++) s.add(results.get(i).key());
                prefs.edit().putStringSet(KEY_MARKS, s).apply();
                render(false);
                showMessage(s.size() + " marked", HOT);
            }));
            c.add(button("Unmark all", SEC0, this::clearMarks));
            c.add(button("View on the map", SEC0, () -> {
                setMapShow(gmrsMode() ? "gmrs" : "ham");
                openMap(true);
            }));
            c.add(button("View on the radar", SEC0, () -> go("radar")));
            c.add(button("Push marked to radio (" + m.size() + ")", m.isEmpty() ? DIM : HOT, () -> go("push")));
            c.add(blank());
            c.add(new TermView.Row().add("      CALL     MHZ     OFFSET TONE", DIM).noPress());
            c.add(new TermView.Row().add(rep('─', W), FRAME).noPress());
            for (int i = 0; i < results.size(); i++) {
                if (i > 0) c.add(blank());          // breathing room between repeaters
                addRepeaterRows(c, results.get(i), m, i);
            }
            if (results.size() >= MAX_RESULTS) {
                c.add(blank());
                para(c, "Showing the nearest " + MAX_RESULTS + ". Shrink the radius to see fewer.", DIM);
            }
        } else if (fo) {
            para(c, "No favorites yet. Turn Favorites only off, then star repeaters with ☆ (in the list, details or map).", DIM);
        } else if (Repeaters.ham.isEmpty() && Repeaters.gmrs.isEmpty()) {
            para(c, "No repeater list loaded. Use CONFIG > Update ham list once while you have internet.", ALERT);
        } else if (gmrsMode() && Repeaters.gmrs.isEmpty()) {
            para(c, "No GMRS list loaded. The built-in myGMRS list may be missing: reinstall PocketRepeater.", ALERT);
        } else {
            para(c, "Nothing found. Try a bigger radius, more bands, or turn FM only off.", DIM);
        }
        c.add(blank());
        frame(rows, c);
    }

    // ------------------------------------------------ radar / map

    static final String KEY_RADAR_MAP = "radarMap";   // draw the map under the pins and the radar
    private MapTiles tiles;
    private Bitmap radarBmp;
    private RadarDraw.Result radarRes;
    private List<Repeater> radarReps = new ArrayList<>();
    private String radarSel;
    private volatile boolean radarRedrawPending;

    private MapTiles tiles() {
        if (tiles == null) {
            TileCache store = new TileCache(getCacheDir(), areasDir(), "map", "pbf", 3000, versionName(),
                    new MapSource(getFilesDir(), versionName()), (z, x, y) -> tiles.arrived());
            tiles = new MapTiles(store, theme, () -> {
                // tiles arrive one by one: redraw at most a few times a second
                if (radarRedrawPending) return;
                radarRedrawPending = true;
                handler.postDelayed(() -> {
                    radarRedrawPending = false;
                    if (screen.equals("radar")) render(false);
                    else if (onMap()) mapView.invalidate();
                }, screen.equals("radar") ? 350 : 60);
            });
            // the old version kept OpenStreetMap's own tiles here
            loader.execute(() -> TileCache.delete(new File(getCacheDir(), "osm-tiles")));
        }
        tiles.setTheme(theme);
        return tiles;
    }

    /** FIND > Radar: the repeaters around you by distance and direction, with the map under them when online. */
    private void buildRadar(List<TermView.Row> rows, List<TermView.Img> imgs) {
        boolean g = gmrsMode();
        pageHeader(rows, imgs, "RADAR", hasLoc() ? (g ? "GMRS" : bandsText()) + " within " + radiusText().toLowerCase(Locale.US)
                + " of " + locLabel() : "Repeaters around you");
        if (!hasLoc()) {
            List<TermView.Row> c = new ArrayList<>();
            c.add(blank());
            para(c, "Set a location first: the radar is centred on it.", ALERT);
            c.add(button("Set location", HOT, () -> go("loc")));
            c.add(blank());
            frame(rows, c);
            return;
        }
        radarReps = !g && bands().isEmpty() ? new ArrayList<>()
                : Repeaters.search(g, bands(), prefs.getBoolean(KEY_FMONLY, true), locLat(), locLon(), radiusKm(), MAX_RESULTS);
        // the picture fills the width, square, drawn at the screen's own pixel size so taps line up
        float cw = body.charWidth() > 0 ? body.charWidth() : 10f, lh = body.lineHeight() > 0 ? body.lineHeight() : 20f;
        int hRows = Math.max(12, Math.round(COLS * cw / lh));
        int bw = Math.max(200, Math.round(COLS * cw)), bh = Math.max(200, Math.round(hRows * lh));
        if (radarBmp == null || radarBmp.getWidth() != bw || radarBmp.getHeight() != bh) {
            radarBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        }
        boolean map = prefs.getBoolean(KEY_RADAR_MAP, true);
        Set<String> m = marks();
        radarRes = RadarDraw.draw(radarBmp, theme, bold, locLat(), locLon(), radiusKm(), km(), radarReps, m, radarSel,
                map ? tiles() : null, getResources().getDisplayMetrics().density);
        int top = rows.size();
        imgs.add(new TermView.Img(radarBmp, 0, top, COLS, hRows));
        for (int j = 0; j < hRows; j++) {
            final int rowInImg = j;
            TermView.Row r = new TermView.Row().noPress();
            r.tap = col -> radarTap(col, rowInImg);
            rows.add(r);
        }

        List<TermView.Row> c = new ArrayList<>();
        // range: left half closer, right half farther
        String mid = pad(radiusText(), 8);
        TermView.Row range = new TermView.Row().add(" [ - CLOSER ]  ", HOT).add(mid, SUB).add("  [ FARTHER + ]", HOT);
        range.tap = col -> {
            int i = radiusIdx() + (col < COLS / 2 ? -1 : 1);
            if (i < 0 || i >= RADII.length) {
                showMessage(i < 0 ? "That's the closest range" : "That's the farthest range", DIM);
                return;
            }
            prefs.edit().putInt(KEY_RADIUS, i).apply();
            render(false);
        };
        range.pressTok = SEC0;
        c.add(range);
        int shown = 0;
        if (radarRes != null) for (float x : radarRes.x) if (!Float.isNaN(x)) shown++;
        TermView.Row legend = new TermView.Row().add(" " + pad(shown + " shown", 12), DIM, false);
        if (g) {
            legend.addRgb("● GMRS", RadarDraw.gmrsColor(theme));
        } else {
            legend.add("● 2M ", HOT).add("● 70CM ", STN).add("● 220 ", SUB).add("● OTHER", HrlTheme.SEC1);
        }
        c.add(legend.noPress());
        c.add(button("Full-screen map", HOT, () -> {
            setMapShow(gmrsMode() ? "gmrs" : "ham");
            openMap(true);
        }));
        c.add(button("Map underneath: " + (map ? "ON" : "OFF (radar only)"), map ? HOT : SEC0, () -> {
            prefs.edit().putBoolean(KEY_RADAR_MAP, !prefs.getBoolean(KEY_RADAR_MAP, true)).apply();
            render(false);
        }));
        if (map) {
            String state = radarRes == null ? "" : radarRes.tilesMissing == 0 ? ""
                    : tiles().store.offline() ? (radarRes.tilesShown > 0 ? "Offline: showing the map that's saved"
                    : "Offline: radar only until there's internet") : "Loading the map...";
            if (!state.isEmpty()) c.add(new TermView.Row().add(" " + fit(state, W - 1), DIM, false).noPress());
            credit(c, SUB);
        }
        c.add(blank());

        Repeater sel = null;
        for (Repeater r : radarReps) if (r.key().equals(radarSel)) sel = r;
        if (sel != null) {
            final Repeater r = sel;
            boolean on = m.contains(r.key());
            c.add(new TermView.Row().add(" " + pad(fit(r.call.isEmpty() ? "?" : r.call, 10), 11), HOT)
                    .add(r.freq() + " ", SEC0).add(pad(r.offset(), 8), SUB).add(fit(r.tone(), W - 31), STN).noPress());
            String where = Double.isNaN(r.km) ? "" : dist(r.km) + " " + Geo.compass(r.bearing) + "  ";
            String extra = r.accessTag().isEmpty() ? "" : " [" + r.accessTag() + "]";
            for (String l : wrap(where + r.place() + extra, W - 2)) c.add(new TermView.Row().add(" " + l, SUB, false).noPress());
            c.add(button(on ? "Unmark this repeater" : "Mark this repeater", on ? SEC0 : HOT, () -> toggleMark(r)));
            c.add(button("Details", SEC0, () -> openDetail(r)));
        } else {
            para(c, radarReps.isEmpty() ? "No repeaters in range. Try FARTHER, more bands (Search), or FM only off."
                    : "Tap a blip to see that repeater and mark it. Marked repeaters get a ring.", DIM);
        }
        c.add(button("Push marked to radio (" + m.size() + ")", m.isEmpty() ? DIM : HOT, () -> go("push")));
        c.add(blank());
        frame(rows, c);
    }

    // ================================================================ the full-screen map

    static final String KEY_MAP_SHOW = "mapShow";                       // "ham", "gmrs" or "both"
    static final String KEY_MAP_LAT = "mapLat", KEY_MAP_LON = "mapLon", KEY_MAP_ZOOM = "mapZoom";
    private LinearLayout mapBox;
    private TermView mapTop, mapBottom;
    private RepeaterMapView mapView;
    private boolean mapPlaced;                          // the map has been somewhere: keep it there
    private String mapShown = "";                       // "map" or "tripmap", whichever the view holds now
    private Repeater mapSel;                            // the picked pin
    private String pinsFor = "";                        // what the pins were made from
    private int pinCount;
    private List<Pins.Pin> groupPins = new ArrayList<>();
    private Repeater spotFor;                           // setting this repeater's exact spot on the map

    private static final class Tab {
        final String label;
        final int tok;
        final boolean on;
        final Runnable act;

        Tab(String label, int tok, boolean on, Runnable act) {
            this.label = label;
            this.tok = tok;
            this.on = on;
            this.act = act;
        }
    }

    /** Buttons side by side, with a blank row under them that counts too, so they're easy to hit. */
    private void tabs(List<TermView.Row> rows, Tab... tabs) {
        TermView.Row r = new TermView.Row().add(" ", SEC0);
        final int[] to = new int[tabs.length];
        int at = 1;
        for (int i = 0; i < tabs.length; i++) {
            String s = "[ " + tabs[i].label + " ]";
            r.add(s, tabs[i].tok, true, tabs[i].on);
            at += s.length();
            to[i] = at;
            if (i < tabs.length - 1) {
                r.add(" ", SEC0);
                at++;
            }
        }
        r.noPress();
        r.tap = col -> {
            for (int i = 0; i < to.length; i++) if (col <= to[i]) {
                tabs[i].act.run();
                return;
            }
        };
        TermView.Row under = new TermView.Row().noPress();
        under.tap = r.tap;
        rows.add(r);
        rows.add(under);
    }

    private boolean onMap() {
        return screen.equals("map") || screen.equals("tripmap");
    }

    private String mapShow() {
        return prefs.getString(KEY_MAP_SHOW, gmrsMode() ? "gmrs" : "ham");
    }

    private void setMapShow(String s) {
        prefs.edit().putString(KEY_MAP_SHOW, s).apply();
        render(false);
    }

    private void makeMapView() {
        mapBox = new LinearLayout(this);
        mapBox.setOrientation(LinearLayout.VERTICAL);
        mapTop = new TermView(this, regular, bold);
        mapBottom = new TermView(this, regular, bold);
        mapView = new RepeaterMapView(this, regular, bold, theme, getResources().getDisplayMetrics().density, new RepeaterMapView.Listener() {
            @Override
            public void onPins(Pins.Group g) {
                if (spotFor != null) return;
                if (g.pins.size() > 1) {
                    groupPins = new ArrayList<>(g.pins);
                    go("group");
                } else {
                    mapSel = g.pins.get(0).r;
                    render(false);
                }
            }

            @Override
            public void onNothing() {
                if (mapSel == null) return;
                mapSel = null;
                render(false);
            }
        });
        mapBox.addView(mapTop, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mapBox.addView(mapView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        mapBox.addView(mapBottom, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mapBox.setVisibility(View.GONE);
    }

    /** The map screens: a slim bar, the map, and a panel for the picked pin. */
    private void renderMap() {
        boolean tripMap = screen.equals("tripmap");
        mapView.setLook(theme, prefs.getBoolean(KEY_RADAR_MAP, true) ? tiles() : null, true, km());
        mapView.setMe(hasLoc() ? new double[]{locLat(), locLon()} : null);
        mapView.setCrosshair(spotFor != null && !tripMap);
        if (coverRep != null && !tripMap) mapView.setShade(coverBmp, coverBox, new double[]{coverRep.lat, coverRep.lon, coverKm});
        else mapView.setShade(null, null, null);
        List<TermView.Row> top = new ArrayList<>(), bot = new ArrayList<>();
        if (tripMap) buildTripMap(top, bot);
        else buildMap(top, bot);
        mapView.setSelected(spotFor != null ? spotFor : mapSel);
        mapTop.setTheme(theme, crt);
        mapTop.setContent(top, null);
        mapBottom.setTheme(theme, crt);
        mapBottom.setContent(bot, null);
    }

    private void openMap(boolean atLocation) {
        if (atLocation && hasLoc()) {
            holdMap();
            mapView.center(locLat(), locLon(), radiusKm());
        }
        go("map");
    }

    /** The view is about to show the repeater map at a place of its own choosing. */
    private void holdMap() {
        mapShown = "map";
        mapPlaced = true;
        pinsFor = "";
        mapView.setTrip(null);
    }

    private void placeMap() {
        if (mapPlaced) return;
        mapPlaced = true;
        double la = prefs.getFloat(KEY_MAP_LAT, 999), lo = prefs.getFloat(KEY_MAP_LON, 999), z = prefs.getFloat(KEY_MAP_ZOOM, 0);
        if (la < 90 && z > 0) {
            mapView.place(la, lo, z);
        } else if (hasLoc()) {
            mapView.center(locLat(), locLon(), radiusKm());
        } else {
            mapView.center(39, -97, 2200);
        }
    }

    private void saveMapPlace() {
        if (!mapPlaced || mapShown.equals("tripmap") || mapView.getWidth() == 0) return;
        double[] m = mapView.middle();
        prefs.edit().putFloat(KEY_MAP_LAT, (float) m[0]).putFloat(KEY_MAP_LON, (float) m[1]).putFloat(KEY_MAP_ZOOM, (float) mapView.zoom).apply();
    }

    private void buildMap(List<TermView.Row> top, List<TermView.Row> bot) {
        if (!mapShown.equals("map")) {
            holdMap();
            mapPlaced = false;              // coming from the trip map: back to where this one was
        }
        placeMap();
        makePins();
        if (spotFor != null) {
            top.add(new TermView.Row().add(" ", SEC0).add(" SET THE EXACT SPOT ", HOT, true, true).noPress());
            top.add(new TermView.Row().add(" " + fit(spotFor.call + "  " + spotFor.place(), COLS - 2), SUB, false).noPress());
            bot.add(new TermView.Row().add(" Move the map: put the cross on the spot.", DIM, false).noPress());
            tabs(bot, new Tab("SET IT HERE", HOT, false, () -> {
                double[] m = mapView.middle();
                Repeater r = spotFor;
                spotFor = null;
                setSpot(r, m);
                onBackPressed();
            }), new Tab("CANCEL", DIM, false, this::onBackPressed));
            return;
        }
        String show = mapShow();
        String n = String.format(Locale.US, "%,d", pinCount) + (listsLoading ? " loading" : "");
        top.add(new TermView.Row().add(" ", SEC0).add(" REPEATER MAP ", HOT, true, true)
                .add(pad("", COLS - 16 - n.length()), SEC0).add(n, SUB, false).noPress());
        tabs(top, new Tab("HAM", SEC0, show.equals("ham"), () -> setMapShow("ham")),
                new Tab("GMRS", SEC0, show.equals("gmrs"), () -> setMapShow("gmrs")),
                new Tab("BOTH", SEC0, show.equals("both"), () -> setMapShow("both")),
                new Tab("BAND", SUB, false, () -> go("bands")),
                new Tab("MENU", HOT, false, this::mapMenu));
        if (coverRep != null && (mapSel == null || isCover(mapSel))) {
            coverRows(bot);
        } else if (mapSel != null) {
            pinRows(bot, mapSel);
            boolean on = marks().contains(mapSel.key());
            final Repeater r = mapSel;
            boolean fv = isFav(r);
            tabs(bot, new Tab(on ? "UNMARK" : "MARK", on ? SEC0 : HOT, false, () -> toggleMark(r)),
                    new Tab("DETAILS", HOT, false, () -> openDetail(r)),
                    new Tab("SIGHT", HOT, false, () -> openSight(r)),
                    new Tab(fv ? "★ FAV" : "☆ FAV", fv ? HOT : SEC0, fv, () -> toggleFav(r)));
        } else {
            TermView.Row lg = new TermView.Row().add(" ● 2M ", HOT).add("● 70CM ", STN).add("● 220 ", SUB)
                    .addRgb("◆ GMRS ", RadarDraw.gmrsColor(theme));
            if (mapWinlink() && !Repeaters.winlink.isEmpty()) lg.addRgb("✉ WINLINK", RadarDraw.winlinkColor(theme));
            bot.add(lg.noPress());
            bot.add(new TermView.Row().add(" ○ marked  □ in radio  ┌ same ch  ★ favorite", DIM, false).noPress());
            bot.add(new TermView.Row().add(" " + fit(hintShown = mapHint(), COLS - 2), SUB, false).noPress());
        }
    }

    private String hintShown = "";

    private String mapHint() {
        if (listsLoading) return "Loading the repeater lists...";
        if (favOnly()) return pinCount == 0 ? "Favorites only: none yet. MENU to show all." : "Favorites only, any distance. MENU to show all.";
        if (pinCount == 0) return "No pins: pick a band, or turn FM only off";
        if (prefs.getBoolean(KEY_RADAR_MAP, true)) {
            MapPaint.Count c = mapView.tileCount();
            if (c.missing + c.coarse > 0 && tiles().store.offline()) {
                return c.shown > 0 ? "Offline: showing the map that's saved" : "Offline, no map here. Pins still work.";
            }
        }
        return "Tap a pin. Tap a number to spread it out.";
    }

    /** Three lines about the picked repeater. */
    private void pinRows(List<TermView.Row> c, Repeater r) {
        c.add(new TermView.Row().add(" " + pad(fit(r.call.isEmpty() ? "?" : r.call, 12), 13), HOT).add(r.freq() + " ", SEC0)
                .add(pad(r.offset(), 8), SUB).add(fit(r.winlink ? r.mode : r.tone(), 13), STN).noPress());
        String where = hasLoc() && r.hasLoc() ? dist(Geo.km(locLat(), locLon(), r.lat, r.lon)) + " "
                + Geo.compass(Geo.bearing(locLat(), locLon(), r.lat, r.lon)) + "  " : "";
        c.add(new TermView.Row().add(" " + fit(where + r.place() + (r.accessTag().isEmpty() ? "" : " [" + r.accessTag() + "]"), COLS - 2), SUB, false).noPress());
        String radio = radioText(r);
        String rough = r.where == Repeater.ROUGH && !r.spot ? (r.winlink ? "Winlink access point, rough spot: its grid square"
                : "Rough spot: its town's center") : r.winlink ? "Winlink access point" : "";
        c.add(new TermView.Row().add(" " + fit(!radio.isEmpty() ? radio : rough, COLS - 2), !radio.isEmpty() ? STN : DIM, false).noPress());
    }

    private void mapMenu() {
        boolean map = prefs.getBoolean(KEY_RADAR_MAP, true), fm = prefs.getBoolean(KEY_FMONLY, true);
        int nw = Repeaters.winlink.size();
        menuDialog("MAP", null, new String[]{"Go to my location", "Radar view", "Save this area for offline", "Offline maps",
                "Map underneath: " + (map ? "ON" : "OFF"), "FM only: " + (fm ? "ON" : "OFF"), "Search location",
                nw == 0 ? "Winlink access points: import a list…" : "Winlink access points: " + (mapWinlink() ? "ON" : "OFF") + " (" + nw + ")",
                "Winlink list…", "Favorites only: " + (favOnly() ? "ON" : "OFF")}, -1, "CLOSE", w -> {
            switch (w) {
                case 0:
                    findMe(true);
                    break;
                case 1: go("radar"); break;
                case 2: startSave(false); break;
                case 3: go("areas"); break;
                case 4: prefs.edit().putBoolean(KEY_RADAR_MAP, !map).apply(); render(false); break;
                case 5: prefs.edit().putBoolean(KEY_FMONLY, !fm).apply(); render(false); break;
                case 7:
                    if (Repeaters.winlink.isEmpty()) winlinkMenu();
                    else {
                        prefs.edit().putBoolean(KEY_MAP_WINLINK, !mapWinlink()).apply();
                        render(false);
                    }
                    break;
                case 8: winlinkMenu(); break;
                case 9: setFavOnly(!favOnly()); break;
                default: go("loc");
            }
        });
    }

    // ------------------------------------------------ move to a new phone

    private static volatile String afterRestart;      // a message for after the restore restarts the app
    private boolean moveWithBackups;
    private PhoneMove.Contents moveFile;
    private String moveName = "";
    private boolean moveBackups = true;

    private void moveMenu() {
        menuDialog("MOVE TO A NEW PHONE", "One file with your settings, favorites, My repeaters, custom names, exact spots, "
                        + "antenna heights and trip. Save it here, copy it to the new phone (Drive, email, a cable), and restore "
                        + "it there. Saved maps and terrain aren't in it: save them again on the new phone.",
                new String[]{"Save everything to a file…", "Restore from a file…"}, -1, "CLOSE", w -> {
                    if (w == 0) {
                        int nb = Backup.list(this).length;
                        if (nb == 0) startMoveSave(false);
                        else menuDialog("RADIO BACKUPS", "Put your " + nb + " radio backup" + (nb == 1 ? "" : "s")
                                        + " in the file too? They make it bigger, but the new phone can restore your radio.",
                                new String[]{"Yes, include " + (nb == 1 ? "it" : "all " + nb), "No, leave them out"}, -1, "CANCEL",
                                b -> startMoveSave(b == 0));
                    } else {
                        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        i.setType("*/*");
                        try {
                            startActivityForResult(i, REQ_MOVE_OPEN);
                        } catch (Exception e) {
                            showMessage("This phone has no file picker", ALERT);
                        }
                    }
                });
    }

    private void startMoveSave(boolean backups) {
        moveWithBackups = backups;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "PocketRepeater-settings-" + new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date()) + ".json");
        try {
            startActivityForResult(i, REQ_MOVE_SAVE);
        } catch (Exception e) {
            showMessage("This phone has no file picker", ALERT);
        }
    }

    private void saveMoveFile(Uri uri) {
        final boolean b = moveWithBackups;
        showMessage("Saving...", HOT);
        loader.execute(() -> {
            String msg;
            int tok = STN;
            try {
                String text = PhoneMove.build(this, b, versionName());
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new IOException("can't write there");
                    out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                PhoneMove.Contents c = PhoneMove.read(text);
                msg = "Saved: " + c.favorites + " favorites, " + c.mine + " of My repeaters, " + c.names + " names"
                        + (b ? ", " + c.backups + " backups" : "") + ". Restore it on the new phone.";
            } catch (Exception e) {
                msg = "Couldn't save: " + e.getMessage();
                tok = ALERT;
            }
            final String m = msg;
            final int t = tok;
            runOnUiThread(() -> showMessage(m, t));
        });
    }

    private void openMoveFile(Uri uri) {
        loader.execute(() -> {
            String err = null;
            PhoneMove.Contents c = null;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new IOException("can't open it");
                java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[65536];
                int k;
                while ((k = in.read(buf)) > 0) {
                    b.write(buf, 0, k);
                    if (b.size() > 60_000_000) throw new IOException("the file is too big to be a settings file");
                }
                c = PhoneMove.read(b.toString("UTF-8"));
            } catch (Exception e) {
                err = e.getMessage();
            }
            String name = "";
            try (android.database.Cursor q = getContentResolver().query(uri, null, null, null, null)) {
                if (q != null && q.moveToFirst()) {
                    int ix = q.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                    if (ix >= 0) name = q.getString(ix);
                }
            } catch (Exception ignored) {
            }
            final PhoneMove.Contents got = c;
            final String e = err, n = name == null ? "" : name;
            runOnUiThread(() -> {
                if (got == null) {
                    showMessage("That isn't a PocketRepeater settings file" + (e == null ? "" : ": " + e), ALERT);
                    return;
                }
                moveFile = got;
                moveName = n;
                moveBackups = true;
                go("move");
            });
        });
    }

    /** What's in the picked settings file, before anything changes. */
    private void buildMove(List<TermView.Row> rows, List<TermView.Img> imgs) {
        PhoneMove.Contents c = moveFile;
        pageHeader(rows, imgs, "RESTORE SETTINGS", c == null ? "No file open" : fit(moveName.isEmpty() ? "settings file" : moveName, 40));
        List<TermView.Row> l = new ArrayList<>();
        l.add(blank());
        if (c == null) {
            para(l, "Open a settings file: CONFIG > Move to a new phone > Restore from a file.", DIM);
            l.add(blank());
            frame(rows, l);
            return;
        }
        l.add(new TermView.Row().add(pad("MADE", 10), SEC0).add(fit(c.created + (c.appVersion.isEmpty() ? "" : "  ·  v" + c.appVersion), W - 10), SUB).noPress());
        l.add(blank());
        para(l, "IN THE FILE:", HOT);
        for (String s : c.lines()) l.add(new TermView.Row().add("  · " + fit(s, W - 4), SEC0, false).noPress());
        l.add(blank());
        if (c.backups > 0) {
            l.add(button("Radio backups: " + (moveBackups ? "RESTORE THEM" : "LEAVE THEM OUT"), moveBackups ? HOT : SEC0, () -> {
                moveBackups = !moveBackups;
                render(false);
            }));
            l.add(blank());
        }
        List<String> lose = PhoneMove.wouldReplace(this, c);
        lose.remove("the settings");
        if (!lose.isEmpty()) {
            para(l, "This phone already has " + String.join(", ", lose) + ". You'll be asked before any of it is replaced.", ALERT);
            l.add(blank());
        }
        l.add(button("RESTORE THIS", HOT, this::restoreMove));
        l.add(button("Cancel", SEC0, () -> {
            moveFile = null;
            onBackPressed();
        }));
        l.add(blank());
        para(l, "Saved maps and terrain aren't in the file. After restoring, the app starts again with what you restored.", DIM);
        l.add(blank());
        frame(rows, l);
    }

    private void restoreMove() {
        final PhoneMove.Contents c = moveFile;
        if (c == null) return;
        if (busy != null) {
            showMessage("Busy: " + busy + ". Try again when it's done.", ALERT);
            return;
        }
        List<String> lose = PhoneMove.wouldReplace(this, c);
        lose.remove("the settings");
        if (lose.isEmpty()) {
            confirm("Restore the file's settings over this phone's settings (theme, units, search, marks)?", () -> doRestore(c, true));
            return;
        }
        menuDialog("REPLACE WHAT'S HERE?", "This phone already has " + String.join(", ", lose)
                        + ". Replace them with the file's, or keep them and add only what the phone doesn't have?",
                new String[]{"Replace with the file's", "Keep mine, add what's missing"}, -1, "CANCEL",
                w -> doRestore(c, w == 0));
    }

    private void doRestore(PhoneMove.Contents c, boolean replace) {
        final boolean b = moveBackups;
        showMessage("Restoring...", HOT);
        loader.execute(() -> {
            try {
                String sum = PhoneMove.apply(this, c, replace, b);
                onLog("restored settings file (" + (replace ? "replace" : "add") + "): " + sum);
                afterRestart = "Restored: " + sum;
                runOnUiThread(() -> {
                    moveFile = null;
                    recreate();
                });
            } catch (Exception e) {
                runOnUiThread(() -> showMessage("Restore failed: " + e.getMessage(), ALERT));
            }
        });
    }

    // ------------------------------------------------ Winlink access points

    static final String KEY_MAP_WINLINK = "mapWinlink";   // show the Winlink access points on the map
    private static final String WINLINK_FILE = "winlink.txt";          // a list the user imported
    private static final String WINLINK_GW = "winlink-gateways.json"; // the gateway snapshot, downloaded
    /** Pat's copy of Winlink's gateway status (MIT, la5nta/pat), updated by its maintainers now and then. */
    static final String WINLINK_URL = "https://raw.githubusercontent.com/la5nta/pat/master/internal/cmsapi/gateway_status.json.gz";
    private volatile String winlinkFrom = "";   // "Dec 6 2026 list" etc, for CONFIG and the Winlink menu
    private volatile int winlinkImported;

    private boolean mapWinlink() {
        return prefs.getBoolean(KEY_MAP_WINLINK, true);
    }

    private static String readText(InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int k;
        while ((k = in.read(buf)) > 0) b.write(buf, 0, k);
        return b.toString("UTF-8");
    }

    /**
     * The Winlink access points: the gateway snapshot (the downloaded one when it's newer than the built-in one),
     * plus any list the user imported. Runs on the loader thread.
     */
    private void loadWinlink() {
        WinlinkList.Gateways gw = new WinlinkList.Gateways(new ArrayList<>(), 0);
        try (InputStream in = getAssets().open("winlink.json")) {
            gw = WinlinkList.parseGateways(readText(in));
        } catch (Exception e) {
            onLog("built-in winlink list: " + e);
        }
        File dl = new File(getFilesDir(), WINLINK_GW);
        if (dl.exists()) {
            try (InputStream in = new FileInputStream(dl)) {
                WinlinkList.Gateways d = WinlinkList.parseGateways(readText(in));
                if (d.list.size() >= 100 && d.newest >= gw.newest) gw = d;
            } catch (Exception e) {
                onLog("winlink download: " + e);
            }
        }
        List<Repeater> l = new ArrayList<>(gw.list);
        java.util.Set<String> have = new java.util.HashSet<>();
        for (Repeater r : l) have.add(r.key());
        int added = 0;
        File f = new File(getFilesDir(), WINLINK_FILE);
        if (f.exists()) {
            try (InputStream in = new FileInputStream(f)) {
                for (Repeater r : WinlinkList.parseAny(readText(in))) if (have.add(r.key())) {
                    l.add(r);
                    added++;
                }
            } catch (Exception e) {
                onLog("winlink list: " + e);
            }
        }
        winlinkImported = f.exists() ? added : 0;
        winlinkFrom = gw.newest > 0 ? WinlinkList.day(gw.newest) : "";
        synchronized (Repeaters.winlink) {
            Repeaters.winlink.clear();
            Repeaters.winlink.addAll(l);
        }
        onLog("winlink: " + gw.list.size() + " access points" + (winlinkFrom.isEmpty() ? "" : " (status " + winlinkFrom + ")")
                + (added > 0 ? " + " + added + " imported" : ""));
    }

    /** Downloads Pat's gateway snapshot; keeps it only when it's sound and no older than what the app has. Loader thread. */
    private String downloadWinlink() {
        try {
            File gz = new File(getFilesDir(), WINLINK_GW + ".gz.tmp");
            fetch(WINLINK_URL, gz);
            String text;
            try (InputStream in = new java.util.zip.GZIPInputStream(new FileInputStream(gz))) {
                text = readText(in);
            } finally {
                //noinspection ResultOfMethodCallIgnored
                gz.delete();
            }
            WinlinkList.Gateways d = WinlinkList.parseGateways(text);
            if (d.list.size() < 100) return "Winlink download looked wrong (" + d.list.size() + "). Kept the old list.";
            long now = 0;
            try (InputStream in = getAssets().open("winlink.json")) {
                now = WinlinkList.parseGateways(readText(in)).newest;
            } catch (Exception ignored) {
            }
            if (d.newest < now) return "Winlink: the built-in list is already newer (" + WinlinkList.day(now) + ")";
            try (OutputStream out = new FileOutputStream(new File(getFilesDir(), WINLINK_GW))) {
                out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            return String.format(Locale.US, "Winlink: %,d access points, status %s", d.list.size(), WinlinkList.day(d.newest));
        } catch (Exception e) {
            onLog("winlink download: " + e);
            return "Winlink download failed: " + e.getMessage();
        }
    }

    private void winlinkMenu() {
        int n = Repeaters.winlink.size();
        String info = "Winlink's VHF/UHF packet 1200 access points, from the gateway status list the Pat project keeps "
                + "(Winlink data). " + (winlinkFrom.isEmpty() ? "" : "This list: status of " + winlinkFrom + ". ")
                + "CONFIG > Update ham list also gets the newest one. You can add your own list file too "
                + "(Pat's \"rmslist\", or a CSV with call sign, grid square and frequency). It all stays on the phone.";
        List<String> o = new ArrayList<>();
        o.add("Get the newest list now");
        o.add(winlinkImported > 0 ? "Import a different list file…" : "Add my own list file…");
        if (new File(getFilesDir(), WINLINK_FILE).exists()) o.add("Remove my imported list (" + winlinkImported + ")");
        menuDialog("WINLINK ACCESS POINTS (" + n + ")", info, o.toArray(new String[0]), -1, "CLOSE", w -> {
            if (w == 0) {
                showMessage("Downloading the Winlink list...", HOT);
                loader.execute(() -> {
                    String m = downloadWinlink();
                    loadWinlink();
                    runOnUiThread(() -> {
                        pinsFor = "";
                        render(false);
                        showMessage(m, m.contains("failed") || m.contains("wrong") ? ALERT : STN);
                    });
                });
            } else if (w == 1) openWinlinkFile();
            else confirm("Remove the " + winlinkImported + " access points from your own list? Winlink's list stays.", () -> {
                //noinspection ResultOfMethodCallIgnored
                new File(getFilesDir(), WINLINK_FILE).delete();
                loader.execute(() -> {
                    loadWinlink();
                    runOnUiThread(() -> {
                        pinsFor = "";
                        render(false);
                        showMessage("Your imported list is removed", DIM);
                    });
                });
            });
        });
    }

    private void openWinlinkFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_WINLINK);
        } catch (Exception e) {
            showMessage("This phone has no file picker", ALERT);
        }
    }

    private void importWinlink(Uri uri) {
        new Thread(() -> {
            String msg;
            int tok = HOT;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new java.io.IOException("can't open it");
                java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int k;
                while ((k = in.read(buf)) > 0) {
                    b.write(buf, 0, k);
                    if (b.size() > 4_000_000) throw new java.io.IOException("the file is too big for a channel list");
                }
                String text = b.toString("UTF-8");
                List<Repeater> l = WinlinkList.parseAny(text);
                if (l.isEmpty()) {
                    msg = "No access points found. Each line needs a call sign (like W6ABC-10), a grid square and a frequency.";
                    tok = ALERT;
                } else {
                    try (OutputStream out = new java.io.FileOutputStream(new File(getFilesDir(), WINLINK_FILE))) {
                        out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    }
                    loadWinlink();
                    prefs.edit().putBoolean(KEY_MAP_WINLINK, true).apply();
                    msg = l.size() + " access point" + (l.size() == 1 ? "" : "s") + " read" + (winlinkImported < l.size()
                            ? ", " + winlinkImported + " new to the map (the rest are in Winlink's list)" : " and added to the map");
                }
            } catch (Exception e) {
                msg = "Import failed: " + e.getMessage();
                tok = ALERT;
            }
            final String m = msg;
            final int t = tok;
            runOnUiThread(() -> {
                pinsFor = "";
                render(false);
                showMessage(m, t);
            });
        }).start();
    }

    private List<Channel> radioChannels() {
        List<Channel> l = new ArrayList<>();
        synchronized (channels) {
            for (Channel ch : channels) if (!ch.isEmpty()) l.add(ch);
        }
        return l;
    }

    /** Does the channel's name say it's this repeater? Many repeaters share frequencies and tone, GMRS above all. */
    private boolean named(Channel ch, Repeater r) {
        String n = ch.name().trim();
        if (n.isEmpty()) return false;
        return n.equalsIgnoreCase(nameFor(r).trim()) || n.equalsIgnoreCase(r.channelName().trim())
                || (r.call.length() >= 4 && n.toUpperCase(Locale.US).contains(r.call.toUpperCase(Locale.US)));
    }

    /** "In the radio: channel 12", "Same channel as CH 12 (PALOMAR)", or "". */
    private String radioText(Repeater r) {
        Channel same = null;
        for (Channel ch : radioChannels()) {
            if (TripPlanner.inRadio(Collections.singletonList(ch), r) == null) continue;
            if (named(ch, r)) return "In the radio: channel " + chNo(ch.id);
            if (same == null) same = ch;
        }
        return same == null ? "" : "Same channel as CH " + chNo(same.id) + (same.name().isEmpty() ? "" : " (" + same.name() + ")");
    }

    /** Pins for everything that passes the filters, anywhere: the map isn't tied to the search radius. */
    private void makePins() {
        Set<String> m = marks(), bs = bands();
        String show = mapShow();
        boolean fm = prefs.getBoolean(KEY_FMONLY, true);
        List<Channel> radio = radioChannels();
        StringBuilder sig = new StringBuilder(show).append(new java.util.TreeSet<>(bs)).append(fm).append(m.hashCode()).append(listsLoading)
                .append(Repeaters.ham.size()).append('/').append(Repeaters.gmrs.size()).append('/').append(Repeaters.mine.size())
                .append(spotVersion).append(listVersion).append(naming()).append(mapWinlink()).append(Repeaters.winlink.size())
                .append(favOnly()).append(favVersion);
        for (Channel ch : radio) sig.append(ch.id).append(ch.rxHz).append(ch.txHz).append(ch.txSub).append(ch.name());
        if (sig.toString().equals(pinsFor)) return;
        pinsFor = sig.toString();
        List<Pins.Pin> out = new ArrayList<>();
        boolean fo = favOnly();
        List<Repeater> base;
        if (fo) {
            base = new ArrayList<>();
            for (Repeater r : favList()) if (r.hasLoc() && !r.winlink) base.add(r);
        } else base = Repeaters.filtered(!show.equals("gmrs"), !show.equals("ham"), bs, fm);
        for (Repeater r : base) {
            Pins.Pin p = new Pins.Pin(r);
            p.marked = !m.isEmpty() && m.contains(r.key());
            p.fav = isFav(r);
            for (Channel ch : radio) {
                if (Math.abs(ch.rxHz - r.outHz) >= 500 || TripPlanner.inRadio(Collections.singletonList(ch), r) == null) continue;
                p.sameChannel = true;
                if (named(ch, r)) p.inRadio = true;
            }
            out.add(p);
        }
        if (mapWinlink() || fo) synchronized (Repeaters.winlink) {
            for (Repeater r : Repeaters.winlink) {
                if (fo && !isFav(r)) continue;
                Pins.Pin p = new Pins.Pin(r);
                p.marked = !m.isEmpty() && m.contains(r.key());
                p.fav = isFav(r);
                for (Channel ch : radio) {
                    if (Math.abs(ch.rxHz - r.outHz) >= 500 || Math.abs(ch.txHz - ch.rxHz) >= 500) continue;
                    p.sameChannel = true;
                    if (named(ch, r)) p.inRadio = true;
                }
                out.add(p);
            }
        }
        pinCount = out.size();
        if (mapSel != null) {                       // the lists were loaded again: hold on to the picked one
            Repeater now = null;
            for (Pins.Pin p : out) if (p.r == mapSel || p.r.spotKey().equals(mapSel.spotKey())) now = p.r;
            mapSel = now;
        }
        mapView.setPins(out, new ArrayList<>());
    }

    /** Several repeaters on one spot: pick one from a list. */
    private void buildGroup(List<TermView.Row> rows, List<TermView.Img> imgs) {
        pageHeader(rows, imgs, "ON THIS SPOT", groupPins.size() + " repeaters listed at one point");
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        para(c, "Tap one to pick it on the map.", DIM);
        c.add(blank());
        Set<String> m = marks();
        for (int i = 0; i < groupPins.size(); i++) {
            Pins.Pin p = groupPins.get(i);
            Repeater r = p.r;
            boolean on = m.contains(r.key());
            TermView.Tap t = col -> {
                mapSel = r;
                onBackPressed();
            };
            TermView.Row a = new TermView.Row().add(p.number > 0 ? pad("" + p.number, 4) : on ? "[x] " : " ►  ", on || p.number > 0 ? HOT : SEC0)
                    .add(pad(fit(r.call.isEmpty() ? "?" : r.call, 11), 12), on ? HOT : HrlTheme.sec(i), true)
                    .add(r.freq() + " ", SEC0, false).add(pad(r.offset(), 8), SUB, false).add(fit(r.tone(), W - 32), STN, false);
            TermView.Row b = new TermView.Row().add("    " + fit(r.band() + "  " + r.place(), W - 4), DIM, false);
            a.tap = t;
            b.tap = t;
            a.pressTok = b.pressTok = SEC0;
            c.add(a);
            c.add(b);
            c.add(blank());
        }
        frame(rows, c);
    }

    // ================================================================ one repeater's details

    private Repeater det;
    private SharedPreferences spots, ants;              // exact spots and antenna heights the user set
    private SharedPreferences favs;                     // favorite repeater key -> Favorites.note
    private int spotVersion;
    private volatile int listVersion;

    private void openDetail(Repeater r) {
        det = r;
        go("detail");
    }

    private void detRow(List<TermView.Row> c, String label, String value, int tok) {
        List<String> l = wrap(value, W - 10);
        for (int i = 0; i < l.size(); i++) c.add(new TermView.Row().add(pad(i == 0 ? label : "", 10), SEC0).add(l.get(i), tok, false).noPress());
    }

    private void buildDetail(List<TermView.Row> rows, List<TermView.Img> imgs) {
        Repeater r = det;
        List<TermView.Row> c = new ArrayList<>();
        if (r == null) {
            pageHeader(rows, imgs, "DETAILS", "Nothing picked");
            frame(rows, c);
            return;
        }
        pageHeader(rows, imgs, fit(r.call.isEmpty() ? "REPEATER" : r.call.toUpperCase(Locale.US), 24), r.place());
        c.add(blank());
        detRow(c, "LISTEN", r.freq() + " MHz", HOT);
        detRow(c, "TRANSMIT", String.format(Locale.US, "%.3f MHz (%s)", r.txHz() / 1e6, r.offset()), txOutOfBand(r) ? ALERT : SEC0);
        String rx = Channel.subAudio(r.rxTone);
        detRow(c, "TONE", (r.txTone == 0 ? (r.access.toLowerCase(Locale.US).contains("tone unlisted") ? "not published" : "none") : r.tone())
                + (rx.isEmpty() ? "" : "  (receive " + rx + ")"), STN);
        detRow(c, "BAND", r.band() + (r.mode.isEmpty() ? "" : "  ·  " + r.mode), SEC0);
        if (!r.access.isEmpty()) detRow(c, "ACCESS", r.access, SEC0);
        if (hasLoc() && r.hasLoc()) {
            double b = Geo.bearing(locLat(), locLon(), r.lat, r.lon);
            detRow(c, "FROM YOU", dist(Geo.km(locLat(), locLon(), r.lat, r.lon)) + " " + Geo.compass(b) + String.format(Locale.US, " (%.0f°)", b), SUB);
        }
        if (r.hasLoc()) detRow(c, "SPOT", String.format(Locale.US, "%.4f, %.4f  %s", r.lat, r.lon, Geo.grid(r.lat, r.lon)), SUB);
        if (r.spot) detRow(c, "", "Set by you", HOT);
        else if (r.where == Repeater.ROUGH) detRow(c, "", r.winlink ? "Rough: the middle of its grid square" : "Rough: this is its town's center, not the repeater", ALERT);
        else if (r.where == Repeater.CHECK) detRow(c, "", "Check it: several listings share this exact point, or it's rounded", ALERT);
        detRow(c, "ANTENNA", antText(r), SUB);
        String radio = radioText(r);
        detRow(c, "RADIO", !radio.isEmpty() ? radio : channels.isEmpty() ? "not read yet" : "not in this group", !radio.isEmpty() ? STN : DIM);
        c.add(blank());
        if (!r.notes.isEmpty()) {
            c.add(blank());
            para(c, r.notes, SUB);
        }
        c.add(blank());
        boolean on = marks().contains(r.key());
        c.add(button(on ? "Unmark this repeater" : "Mark this repeater", on ? SEC0 : HOT, () -> toggleMark(r)));
        c.add(button(isFav(r) ? "★ Favorite: tap to unstar" : "☆ Make it a favorite", isFav(r) ? HOT : SEC0, () -> toggleFav(r)));
        if (r.hasLoc()) {
            c.add(button("Check line of sight", HOT, () -> openSight(r)));
            c.add(button("Show coverage", HOT, () -> openCover(r)));
            c.add(button("Show on the map", SEC0, () -> {
                mapSel = r;
                holdMap();
                mapView.center(r.lat, r.lon, 8);
                go("map");
            }));
        }
        if (r.mine) {
            c.add(button("Edit this repeater", SEC0, () -> openForm(r)));
        } else {
            c.add(button("Set its exact spot", r.where == Repeater.GOOD || r.spot ? SEC0 : HOT, () -> spotMenu(r)));
            if (r.spot) c.add(button("Back to the listed spot", SEC0, () -> setSpot(r, null)));
        }
        c.add(blank());
        frame(rows, c);
    }

    private void spotMenu(Repeater r) {
        menuDialog("EXACT SPOT", "Where the antenna really is. Kept on this phone, and used for the map, distances and line of sight.",
                new String[]{"Pick it on the map", "Type lat/lon or a grid", "Use my GPS: I'm there now"}, -1, "CANCEL", w -> {
                    if (w == 0) {
                        spotFor = r;
                        holdMap();
                        mapView.center(r.lat, r.lon, 6);
                        go("map");
                    } else if (w == 1) {
                        askPlace("EXACT SPOT", ll -> setSpot(r, ll));
                    } else {
                        gps(l -> setSpot(r, new double[]{l.getLatitude(), l.getLongitude()}));
                    }
                });
    }

    /** Lat/lon or a 6-character grid square, typed in. */
    private void askPlace(String title, java.util.function.Consumer<double[]> then) {
        textDialog(title, "Decimal degrees, e.g. 33.3558, -116.8628, or a grid square like DM13jc.", "", false, v -> {
            double[] ll = Geo.parseLatLon(v);
            if (ll == null) ll = Geo.gridToLatLon(v);
            if (ll == null) {
                showMessage("Use two numbers like 33.14, -117.16, or a grid square", ALERT);
                return false;
            }
            then.accept(ll);
            return true;
        });
    }

    private void setSpot(Repeater r, double[] ll) {
        SharedPreferences.Editor e = spots.edit();
        if (ll == null) e.remove(r.spotKey());
        else e.putString(r.spotKey(), String.format(Locale.US, "%.6f, %.6f", ll[0], ll[1]));
        e.apply();
        r.spot = ll != null;
        r.lat = ll != null ? ll[0] : r.listLat;
        r.lon = ll != null ? ll[1] : r.listLon;
        if (hasLoc()) {
            r.km = Geo.km(locLat(), locLon(), r.lat, r.lon);
            r.bearing = Geo.bearing(locLat(), locLon(), r.lat, r.lon);
        }
        if (isCover(r)) clearCover();           // it was worked out for the old spot
        spotVersion++;
        showMessage(ll != null ? "Spot saved for " + r.call : "Back to the listed spot", HOT);
        render(false);
    }

    // ================================================================ line of sight

    static final String KEY_ANT_ME = "antMe", KEY_ANT_RPT = "antRpt";   // metres
    static final String KEY_SIGHT_FROM = "sightFrom";                   // "lat,lon|label", or empty for the search location
    private TileCache terrainStore;
    private Terrain terrain;
    private Repeater sightRep;
    private Sight.Result sight;
    private String sightKey = "", sightBusyKey = "", sightError = "";
    private Bitmap sightBmp;

    private double antMe() {
        return prefs.getFloat(KEY_ANT_ME, (float) (5 * 0.3048));
    }

    private double antDefault() {
        return prefs.getFloat(KEY_ANT_RPT, (float) (50 * 0.3048));
    }

    private double antOf(Repeater r) {
        float mine = ants.getFloat(r.key(), -1);
        return mine >= 0 ? mine : !Double.isNaN(r.agl) ? r.agl : antDefault();
    }

    private String height(double m) {
        double v = km() ? m : m / 0.3048;
        return (Math.abs(v - Math.rint(v)) < 0.05 || v >= 20 ? String.format(Locale.US, "%,d", Math.round(v)) : String.format(Locale.US, "%.1f", v)) + (km() ? " m" : " ft");
    }

    private String antText(Repeater r) {
        return height(antOf(r)) + (ants.getFloat(r.key(), -1) >= 0 ? " (set by you)" : !Double.isNaN(r.agl) ? " (from the listing)" : " (a guess: not listed)");
    }

    private void askHeight(String title, String info, double now, java.util.function.DoubleConsumer then) {
        double v = km() ? now : now / 0.3048;
        textDialog(title, info + " In " + (km() ? "meters" : "feet") + " above the ground.",
                Math.abs(v - Math.rint(v)) < 0.05 ? String.valueOf(Math.round(v)) : String.format(Locale.US, "%.1f", v), false, s -> {
                    double x = Repeaters.num(s);
                    if (Double.isNaN(x) || x < 0 || x > (km() ? 700 : 2300)) {
                        showMessage("Use a height like " + (km() ? "2 or 15" : "5 or 50"), ALERT);
                        return false;
                    }
                    then.accept(km() ? x : x * 0.3048);
                    render(false);
                    return true;
                });
    }

    private double[] sightFrom() {
        String s = prefs.getString(KEY_SIGHT_FROM, "");
        int i = s.indexOf('|');
        double[] ll = i > 0 ? Geo.parseLatLon(s.substring(0, i)) : null;
        return ll != null ? ll : hasLoc() ? new double[]{locLat(), locLon()} : null;
    }

    private String sightFromLabel() {
        String s = prefs.getString(KEY_SIGHT_FROM, "");
        int i = s.indexOf('|');
        return i > 0 ? s.substring(i + 1) : hasLoc() ? locLabel() : "not set: tap";
    }

    private void setSightFrom(double[] ll, String label) {
        prefs.edit().putString(KEY_SIGHT_FROM, ll == null ? "" : String.format(Locale.US, "%.6f,%.6f|%s", ll[0], ll[1], label)).apply();
        render(false);
    }

    private void openSight(Repeater r) {
        if (!r.hasLoc()) {
            showMessage("This repeater has no location", ALERT);
            return;
        }
        sightRep = r;
        go("sight");
    }

    private TileCache terrainStore() {
        if (terrainStore == null) {
            terrainStore = new TileCache(getCacheDir(), areasDir(), "terrain", "png", 600, versionName(), MapSource.TERRAIN, (z, x, y) -> { });
            terrain = new Terrain((z, x, y) -> {
                byte[] d = terrainStore.read(z, x, y);
                return d == null ? null : terrainPixels(d);
            });
        }
        return terrainStore;
    }

    /** A terrain tile's 256 x 256 points, or null if the picture is no good. */
    private static int[] terrainPixels(byte[] d) {
        if (d.length == 0) return null;
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        o.inScaled = false;
        Bitmap b = android.graphics.BitmapFactory.decodeByteArray(d, 0, d.length, o);
        if (b == null || b.getWidth() != 256 || b.getHeight() != 256) return null;
        int[] px = new int[65536];
        b.getPixels(px, 0, 256, 0, 0, 256, 256);
        b.recycle();
        return px;
    }

    /** Works the path out in the background: gets any terrain that isn't on the phone, then does the math. */
    private void workOutSight(String key, double[] from, Repeater r, double me, double rpt) {
        sightBusyKey = key;
        sightError = "";
        final double lat = r.lat, lon = r.lon, hz = r.outHz;
        final TileCache store = terrainStore();
        new Thread(() -> {
            String err = "";
            Sight.Result res = null;
            try {
                if (Geo.km(from[0], from[1], lat, lon) > Sight.MAX_KM) throw new IOException("That's over " + dist(Sight.MAX_KM) + ": too far to check.");
                List<Long> need = new ArrayList<>();
                for (long id : Terrain.along(from[0], from[1], lat, lon)) {
                    int[] t = MapMath.tileOf(id);
                    if (store.find(t[0], t[1], t[2]) == null) need.add(id);
                }
                ExecutorService p = Executors.newFixedThreadPool(4);
                List<java.util.concurrent.Future<?>> jobs = new ArrayList<>();
                for (long id : need) jobs.add(p.submit(() -> {
                    int[] t = MapMath.tileOf(id);
                    return store.fetch(t[0], t[1], t[2]);
                }));
                p.shutdown();
                try {
                    for (java.util.concurrent.Future<?> f : jobs) f.get();
                } catch (Exception e) {
                    p.shutdownNow();
                    onLog("terrain: " + e.getMessage());
                    throw new IOException("Needs the ground heights for this path, and they couldn't be downloaded. Check the internet, "
                            + "or save the area with terrain before you go.");
                }
                synchronized (terrain) {
                    res = Sight.check(terrain::height, from[0], from[1], me, lat, lon, rpt, hz);
                }
                if (res.verdict == Sight.NO_DATA) throw new IOException("There are no ground heights for part of this path.");
            } catch (Exception e) {
                err = e.getMessage();
            }
            final String error = err;
            final Sight.Result done = res;
            runOnUiThread(() -> {
                if (!key.equals(sightBusyKey)) return;         // something changed while it worked
                sightBusyKey = "";
                sightKey = key;
                sightError = error == null ? "error" : error;
                sight = sightError.isEmpty() ? done : null;
                if (screen.equals("sight")) render(false);
            });
        }).start();
    }

    private void buildSight(List<TermView.Row> rows, List<TermView.Img> imgs) {
        final Repeater r = sightRep;
        pageHeader(rows, imgs, "LINE OF SIGHT", r == null ? "" : "You to " + r.call + ", " + r.freq() + " MHz");
        if (r == null) return;
        double[] from = sightFrom();
        double me = antMe(), rpt = antOf(r);
        String key = from == null ? "" : String.format(Locale.US, "%.6f,%.6f,%.6f,%.6f,%.2f,%.2f,%d", from[0], from[1], r.lat, r.lon, me, rpt, r.outHz);
        if (from != null && !key.equals(sightKey) && !key.equals(sightBusyKey)) workOutSight(key, from, r, me, rpt);
        boolean ready = from != null && key.equals(sightKey);

        List<TermView.Row> c = new ArrayList<>();
        if (from == null) {
            c.add(new TermView.Row().add(" SET WHERE YOU ARE FIRST", ALERT).noPress());
        } else if (!ready) {
            c.add(new TermView.Row().add(" Checking the ground...", HOT).noPress());
        } else if (sight == null) {
            for (String l : wrap(sightError, COLS - 2)) c.add(new TermView.Row().add(" " + l, ALERT, false).noPress());
        } else {
            sightAnswer(c, r, sight);
        }
        c.add(new TermView.Row().noPress());
        rows.addAll(c);

        if (ready && sight != null) {
            float cw = body.charWidth() > 0 ? body.charWidth() : 10f, lh = body.lineHeight() > 0 ? body.lineHeight() : 20f;
            int hRows = Math.max(10, Math.round(COLS * cw * 0.55f / lh));
            int bw = Math.max(200, Math.round(COLS * cw)), bh = Math.max(110, Math.round(hRows * lh));
            if (sightBmp == null || sightBmp.getWidth() != bw || sightBmp.getHeight() != bh) sightBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            SightDraw.draw(sightBmp, theme, bold, sight, me, rpt, km(), fit(r.call.isEmpty() ? "REPEATER" : r.call, 12));
            imgs.add(new TermView.Img(sightBmp, 0, rows.size(), COLS, hRows));
            for (int i = 0; i < hRows; i++) rows.add(new TermView.Row().noPress());
            rows.add(new TermView.Row().add(" ▲ worst spot   shaded = room it needs", DIM, false).noPress());
            rows.add(new TermView.Row().noPress());
        }

        List<TermView.Row> f = new ArrayList<>();
        f.add(tripField("YOU", sightFromLabel(), from == null ? ALERT : HOT, () -> menuDialog("WHERE YOU ARE", "For line of sight only.",
                new String[]{"Use phone GPS", "Type lat/lon or a grid", "Use my search location"}, -1, "CANCEL", w -> {
                    if (w == 0) gps(l -> setSightFrom(new double[]{l.getLatitude(), l.getLongitude()}, "GPS " + Geo.grid(l.getLatitude(), l.getLongitude())));
                    else if (w == 1) askPlace("WHERE YOU ARE", ll -> setSightFrom(ll, String.format(Locale.US, "%.4f, %.4f", ll[0], ll[1])));
                    else if (hasLoc()) setSightFrom(null, "");
                    else go("loc");
                })));
        heightFields(f, r);
        para(f, "An estimate from the bare ground only. It doesn't count trees or buildings, and the height data can be off by a few meters.", ALERT);
        f.add(blank());
        para(f, "It allows for the earth's curve and for the room a signal needs at this frequency.", DIM);
        terrainCredit(f);
        f.add(blank());
        frame(rows, f);
    }

    /** Both antennas' heights and how good the repeater's location is, for the line of sight and coverage pages. */
    private void heightFields(List<TermView.Row> f, Repeater r) {
        double me = antMe(), rpt = antOf(r);
        f.add(tripField("YOURS", height(me) + " antenna", HOT, () -> askHeight("YOUR ANTENNA", "A handheld is about 5 ft (1.5 m) up.", me,
                v -> prefs.edit().putFloat(KEY_ANT_ME, (float) v).apply())));
        f.add(tripField("THEIRS", antText(r), HOT, () -> menuDialog("REPEATER ANTENNA", "Few listings give a height, so the rest use a default.",
                new String[]{"Set it for " + fit(r.call, 12), "Change the default", "Back to the listing"}, -1, "CANCEL", w -> {
                    if (w == 0) askHeight("ANTENNA OF " + fit(r.call, 12), "How high the antenna is on its tower or building.", rpt,
                            v -> ants.edit().putFloat(r.key(), (float) v).apply());
                    else if (w == 1) askHeight("DEFAULT HEIGHT", "Used for every repeater whose height isn't known.", antDefault(),
                            v -> prefs.edit().putFloat(KEY_ANT_RPT, (float) v).apply());
                    else {
                        ants.edit().remove(r.key()).apply();
                        render(false);
                    }
                })));
        f.add(tripField("SPOT", r.spot ? "exact, set by you" : r.where == Repeater.ROUGH ? "rough: town center. Tap to fix"
                : r.where == Repeater.CHECK ? "check it. Tap to fix" : "from the listing", r.spot || r.where == Repeater.GOOD ? SUB : ALERT, () -> {
            if (r.mine) openForm(r);
            else spotMenu(r);
        }));
        f.add(blank());
    }

    private void terrainCredit(List<TermView.Row> f) {
        TermView.Row credit;
        for (String l : wrap(MapSource.TERRAIN_CREDIT, W)) {
            credit = new TermView.Row().add(l, DIM, false);
            credit.tap = col -> openUrl(MapSource.TERRAIN_URL);
            credit.pressTok = DIM;
            f.add(credit);
        }
    }

    /** The plain answer. */
    private void sightAnswer(List<TermView.Row> c, Repeater r, Sight.Result s) {
        if (!r.spot && r.where != Repeater.GOOD) {
            for (String l : wrap(r.where == Repeater.ROUGH ? "ROUGH LOCATION, DON'T TRUST THIS: it's placed at its town's center. Set its exact spot below."
                    : "CHECK THE SPOT: several listings share this exact point, or it's rounded.", COLS - 2)) {
                c.add(new TermView.Row().add(" " + l, ALERT, true).noPress());
            }
            c.add(new TermView.Row().noPress());
        }
        String head, more;
        int tok;
        String at = s.worst < 0 ? "" : dist(s.dist[s.worst] / 1000);
        if (s.verdict == Sight.CLEAR) {
            head = " CLEAR ";
            tok = STN;
            more = "The ground doesn't block the path to " + r.call + ".";
        } else if (s.verdict == Sight.BORDERLINE) {
            head = " BORDERLINE ";
            tok = HOT;
            more = "The path clears the ground, but only just. The tightest spot is " + at + " from you, with "
                    + height(Math.max(0, s.clearance)) + " to spare. Try higher ground or a higher antenna.";
        } else {
            head = " BLOCKED ";
            tok = ALERT;
            more = "The ground is in the way. The worst spot is " + at + " from you, about " + height(Math.max(0, -s.clearance)) + " too high. "
                    + (s.lossDb <= 12 ? "That's a small bump: signals bend a little, so it may still get through."
                    : "It costs the signal about " + Math.round(s.lossDb) + " dB or more, so don't count on it.");
        }
        c.add(new TermView.Row().add(" ", SEC0).add(head, tok, true, true).add("  " + dist(s.km) + " "
                + Geo.compass(Geo.bearing(sightFrom()[0], sightFrom()[1], r.lat, r.lon)), SUB, false).noPress());
        for (String l : wrap(more, COLS - 2)) c.add(new TermView.Row().add(" " + l, SEC0, false).noPress());
    }

    // ================================================================ coverage

    static final String KEY_COVER = "coverRange";
    private static final int[] COVER_MI = {10, 25, 50, 75}, COVER_KM = {15, 40, 80, 120};
    private Repeater coverPage;                         // on the coverage page
    private Repeater coverRep;                          // on the map, or being worked out for it
    private double coverKm;
    private String coverKey = "", coverError = "", coverHeights = "";
    private Coverage.Result cover;
    private Bitmap coverBmp;
    private double[] coverBox;                          // the picture's place in the world, 0-1: left, top, right, bottom
    private AtomicBoolean coverCancel;                  // the job that's running
    private volatile int coverPct;
    private volatile String coverStep = "";

    private int coverRange() {
        return Math.max(0, Math.min(COVER_MI.length - 1, prefs.getInt(KEY_COVER, 2)));
    }

    private String coverText(int i) {
        return km() ? COVER_KM[i] + " km" : COVER_MI[i] + " mi";
    }

    private boolean isCover(Repeater r) {
        return coverRep != null && r != null && (coverRep == r || coverRep.spotKey().equals(r.spotKey()));
    }

    private void openCover(Repeater r) {
        coverPage = r;
        go("cover");
    }

    private void clearCover() {
        if (coverCancel != null) coverCancel.set(true);
        coverCancel = null;
        coverRep = null;
        cover = null;
        coverBmp = null;
        coverBox = null;
        coverKey = "";
        coverError = "";
    }

    private void buildCover(List<TermView.Row> rows, List<TermView.Img> imgs) {
        final Repeater r = coverPage;
        pageHeader(rows, imgs, "COVERAGE", r == null ? "" : r.call + ", " + r.freq() + " MHz");
        if (r == null) return;
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        para(c, "Shades the area this repeater should reach, from the shape of the ground.", SEC0);
        c.add(blank());
        String rough = roughText(r);
        if (!rough.isEmpty()) {
            para(c, rough, ALERT);
            c.add(blank());
        }
        heightFields(c, r);
        c.add(tripField("OUT TO", coverText(coverRange()), HOT, () -> {
            String[] o = new String[COVER_MI.length];
            for (int i = 0; i < o.length; i++) o[i] = coverText(i);
            menuDialog("HOW FAR OUT", "Further takes longer and uses more terrain.", o, coverRange(), "CANCEL", w -> {
                prefs.edit().putInt(KEY_COVER, w).apply();
                render(false);
            });
        }));
        c.add(blank());
        if (ants.getFloat(r.key(), -1) < 0 && Double.isNaN(r.agl)) {
            para(c, "The repeater's antenna height is a guess. Set it if you know it: it matters a lot.", ALERT);
            c.add(blank());
        }
        c.add(button("SHOW IT ON THE MAP", HOT, () -> startCover(r)));
        c.add(blank());
        para(c, "An estimate from the bare ground only. It doesn't count trees or buildings, or how strong the repeater is.", ALERT);
        c.add(blank());
        para(c, "It uses terrain saved on this phone first. With internet it gets the rest, less detailed for a big area. "
                + "For a single place, line of sight is the better check.", DIM);
        terrainCredit(c);
        c.add(blank());
        frame(rows, c);
    }

    /** What's wrong with the repeater's location, or "". */
    private static String roughText(Repeater r) {
        if (r.spot || r.where == Repeater.GOOD) return "";
        return r.where == Repeater.ROUGH ? "ROUGH LOCATION: it's placed at its town's center, so this may be well off. Set its exact spot below."
                : "CHECK THE SPOT: several listings share this exact point, or it's rounded. This may be off.";
    }

    private void startCover(Repeater r) {
        workCover(r);
        mapSel = r;
        holdMap();
        mapView.center(r.lat, r.lon, coverKm * 1.05);
        go("map");
    }

    /** Starts working the coverage out, unless it's already done or running. */
    private void workCover(Repeater r) {
        final double rpt = antOf(r), me = antMe(), lat = r.lat, lon = r.lon, hz = r.outHz;
        final int range = coverRange();
        final double dist = km() ? COVER_KM[range] : COVER_MI[range] * Geo.KM_PER_MI;
        String key = String.format(Locale.US, "%s,%.6f,%.6f,%.2f,%.2f,%.1f,%d", r.spotKey(), lat, lon, rpt, me, dist, r.outHz);
        boolean have = key.equals(coverKey) && coverError.isEmpty() && (cover != null && cover.missing == 0 || coverCancel != null);
        if (have) return;
        clearCover();
        coverRep = r;
        coverKey = key;
        coverKm = dist;
        coverHeights = antText(r).replace("a guess: not listed", "a guess") + ", yours " + height(me);
        coverPct = 0;
        coverStep = "Getting the ground heights";
        final AtomicBoolean job = new AtomicBoolean();
        coverCancel = job;
        terrainStore();
        final int hot = theme.color(HrlTheme.HOT), stn = theme.color(STN), sub = theme.color(SUB);
        new Thread(() -> workOutCover(job, lat, lon, dist, rpt, me, hz, stn & 0xffffff | 0x70000000, hot & 0xffffff | 0x90000000,
                sub & 0xffffff | 0xa0000000), "coverage").start();
    }

    /** Background thread: gathers the terrain, works out the shading and draws it. */
    private void workOutCover(AtomicBoolean job, double lat, double lon, double dist, double rpt, double me, double hz, int likely, int maybe, int none) {
        String err = "";
        Coverage.Result res = null;
        Bitmap bmp = null;
        double[] box = null;
        try {
            HeightGrid g = new HeightGrid(lat, lon, dist);
            coverTerrain(job, g);
            if (!job.get()) {
                coverStep = "Working out the coverage";
                int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
                res = Coverage.work(g, lat, lon, dist, rpt, me, hz, threads, job, d -> coverProgress(job, 50 + (int) (d * 45)));
            }
            if (res != null) {
                int side = 720;
                int[] px = Coverage.picture(res, g, side, likely, maybe, none);
                bmp = Bitmap.createBitmap(px, side, side, Bitmap.Config.ARGB_8888);
                double[] a = MapMath.world(g.north, g.west, 0), b = MapMath.world(g.south, g.east, 0);
                box = new double[]{a[0] / 256, a[1] / 256, b[0] / 256, b[1] / 256};
            }
        } catch (Throwable e) {                     // running out of memory too: say so instead of closing the app
            onLog("coverage: " + e);
            Throwable why = e.getCause() != null ? e.getCause() : e;
            err = why instanceof OutOfMemoryError ? "This phone ran out of memory. Try a shorter distance."
                    : why instanceof IOException ? why.getMessage() + " Get online, or save this area with terrain first."
                    : "Couldn't work it out. The log has the details.";
        }
        final String error = err;
        final Coverage.Result done = res;
        final Bitmap pic = bmp;
        final double[] where = box;
        runOnUiThread(() -> {
            if (coverCancel != job) return;         // cancelled, or another one was started
            coverCancel = null;
            coverError = error;
            cover = done;
            coverBmp = pic;
            coverBox = where;
            if (screen.equals("map")) render(false);
        });
    }

    private long coverDrawn;

    private void coverProgress(AtomicBoolean job, int pct) {
        coverPct = pct;
        long now = System.currentTimeMillis();
        if (now - coverDrawn < 400) return;
        coverDrawn = now;
        handler.post(() -> {
            if (coverCancel == job && screen.equals("map")) render(false);
        });
    }

    /**
     * Fills the grid: full-detail terrain that's on the phone wins, the rest is downloaded (coarser for a big circle).
     * What can't be had stays empty, and shows as "no terrain".
     */
    private void coverTerrain(AtomicBoolean job, HeightGrid g) throws Exception {
        final TileCache store = terrainStore();
        final int dz = g.downloadZoom();
        final Set<Long> base = g.tiles(dz, 10_000);
        final java.util.concurrent.atomic.AtomicInteger n = new java.util.concurrent.atomic.AtomicInteger(),
                fails = new java.util.concurrent.atomic.AtomicInteger(), got = new java.util.concurrent.atomic.AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(4);
        List<java.util.concurrent.Future<?>> jobs = new ArrayList<>();
        try {
            for (long id : base) jobs.add(pool.submit(() -> {
                if (job.get()) return null;
                int[] t = MapMath.tileOf(id);
                List<int[]> fine = new ArrayList<>();
                boolean covered = false;
                for (int z = dz + 1; z <= Terrain.ZOOM; z++) {
                    List<int[]> in = g.inside(dz, t[1], t[2], z);
                    int have = 0;
                    for (int[] f : in) if (store.find(f[0], f[1], f[2]) != null) {
                        fine.add(f);
                        have++;
                    }
                    covered |= have == in.size();
                }
                if (!covered) {
                    byte[] d = store.read(dz, t[1], t[2]);
                    // no signal: after a few tries with nothing back, don't wait for each of the others
                    if (d == null && !(got.get() == 0 && fails.get() >= 4)) {
                        try {
                            d = store.fetch(dz, t[1], t[2]);
                            got.incrementAndGet();
                        } catch (IOException e) {
                            fails.incrementAndGet();
                        }
                    }
                    int[] px = d == null ? null : terrainPixels(d);
                    if (px != null) {
                        g.paint(dz, t[1], t[2], px);
                    } else {
                        for (int z = dz - 1; z >= HeightGrid.MIN_ZOOM; z--) {       // something coarser beats nothing
                            int up = dz - z;
                            byte[] c = store.read(z, t[1] >> up, t[2] >> up);
                            int[] cp = c == null ? null : terrainPixels(c);
                            if (cp == null) continue;
                            g.paint(z, t[1] >> up, t[2] >> up, cp, dz, t[1], t[2]);
                            break;
                        }
                    }
                }
                for (int[] f : fine) {
                    if (job.get()) return null;
                    byte[] d = store.read(f[0], f[1], f[2]);
                    int[] px = d == null ? null : terrainPixels(d);
                    if (px != null) g.paint(f[0], f[1], f[2], px);
                }
                coverProgress(job, 50 * n.incrementAndGet() / base.size());
                return null;
            }));
            for (java.util.concurrent.Future<?> f : jobs) {
                while (!f.isDone()) {
                    if (job.get()) return;
                    Thread.sleep(50);
                }
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }
        if (fails.get() > 0) onLog("coverage: " + fails.get() + " terrain tiles couldn't be downloaded");
    }

    /** The map's bottom panel while coverage is showing. */
    private void coverRows(List<TermView.Row> c) {
        final Repeater r = coverRep;
        String far = Math.round(km() ? coverKm : coverKm / Geo.KM_PER_MI) + (km() ? " km" : " mi");
        c.add(new TermView.Row().add(" " + fit(r.call.isEmpty() ? "REPEATER" : r.call, 12) + " COVERAGE", HOT).add("  " + r.freq() + "  " + far, SEC0, false).noPress());
        if (coverCancel != null) {
            c.add(new TermView.Row().add(" " + coverStep + "  ", SEC0, false).add(coverPct + "%", HOT).noPress());
            int bw = COLS - 2, fill = coverPct * bw / 100;
            c.add(new TermView.Row().add(" ", DIM).add(rep('█', fill), HOT).add(rep('─', bw - fill), DIM).noPress());
            tabs(c, new Tab("CANCEL", HOT, false, () -> {
                clearCover();
                render(false);
                showMessage("Coverage cancelled", DIM);
            }));
            return;
        }
        if (!coverError.isEmpty()) {
            for (String l : wrap(coverError, COLS - 2)) c.add(new TermView.Row().add(" " + l, ALERT, false).noPress());
        } else if (cover != null) {
            c.add(new TermView.Row().add(" ■ likely ", STN).add(" ▨ maybe ", HOT).add(cover.missing > 0 ? " · no terrain" : "", SUB, false).noPress());
            for (String l : wrap("Antennas: theirs " + coverHeights, COLS - 2)) c.add(new TermView.Row().add(" " + l, SUB, false).noPress());
            if (!r.spot && r.where == Repeater.ROUGH) c.add(new TermView.Row().add(" ! TOWN CENTER ONLY: this may be well off", ALERT).noPress());
            else if (!r.spot && r.where == Repeater.CHECK) c.add(new TermView.Row().add(" ! Check its spot: this may be off", ALERT).noPress());
            if (cover.missing > 0) {
                String much = cover.missing < 0.01 ? "under 1%" : Math.round(cover.missing * 100) + "%";
                for (String l : wrap("! Terrain is missing for " + much + " of it. Get online and try again, or save the area first.", COLS - 2)) {
                    c.add(new TermView.Row().add(" " + l, ALERT, false).noPress());
                }
            }
            c.add(new TermView.Row().add(" Estimate: no trees or buildings counted", DIM, false).noPress());
        }
        boolean again = !coverError.isEmpty() || cover != null && cover.missing > 0;
        Tab change = new Tab("CHANGE", HOT, false, () -> openCover(r)), clear = new Tab("CLEAR", DIM, false, () -> {
            clearCover();
            render(false);
        });
        if (again) tabs(c, new Tab("TRY AGAIN", HOT, false, () -> {
            coverKey = "";
            workCover(r);
            render(false);
        }), change, clear);
        else tabs(c, new Tab("DETAILS", SEC0, false, () -> openDetail(r)), change, clear);
    }

    // ================================================================ maps saved for offline use

    private MapAreas.Area saving;                       // being set up on the Save screen
    private boolean savingTrip;
    private double[] savingBox;
    private volatile MapAreas.Area dlArea;              // downloading now
    private AtomicBoolean areaCancel;
    private long areaDrawn, seenBytes, seenAt;

    private File areasDir() {
        return new File(getFilesDir(), "areas");
    }

    private void startSave(boolean ofTrip) {
        if (dlArea != null) {
            showMessage("Another download is running", ALERT);
            go("areas");
            return;
        }
        savingTrip = ofTrip;
        savingBox = ofTrip ? null : mapView.box();
        double[] m = mapView.middle();
        String near = ofTrip ? trip.from + " to " + trip.to : Repeaters.nearestTown(m[0], m[1]);
        makeSaving(near.isEmpty() ? "Grid " + Geo.grid(m[0], m[1]) : near, MapAreas.ROADS, true);
        go("save");
    }

    private void makeSaving(String name, int zoom, boolean withTerrain) {
        saving = savingTrip ? MapAreas.trip(areasDir(), name, trip.route.coords, zoom, zoom == MapAreas.STREETS ? 5 : 16, withTerrain, 32)
                : MapAreas.box(areasDir(), name, savingBox, zoom, withTerrain);
    }

    /** Who the map is from, in full. Tap for the license. */
    private void credit(List<TermView.Row> c, int tok) {
        for (String l : wrap(MapSource.CREDIT, W)) {
            TermView.Row r = new TermView.Row().add(l, tok, false);
            r.tap = col -> openUrl(MapSource.CREDIT_URL);
            r.pressTok = SEC0;
            c.add(r);
        }
    }

    private static String mb(long bytes) {
        return bytes < 950_000 ? Math.max(bytes > 0 ? 1 : 0, bytes / 1000) + " KB" : bytes < 9_500_000 ? String.format(Locale.US, "%.1f MB", bytes / 1e6)
                : bytes < 2e9 ? String.format(Locale.US, "%,d MB", Math.round(bytes / 1e6)) : String.format(Locale.US, "%.0f GB", bytes / 1e9);
    }

    private void buildSave(List<TermView.Row> rows, List<TermView.Img> imgs) {
        MapAreas.Area a = saving;
        pageHeader(rows, imgs, "SAVE FOR OFFLINE", savingTrip ? "Along your trip" : "The area on the map");
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        if (a == null) {
            para(c, "Open the map first.", DIM);
            frame(rows, c);
            return;
        }
        boolean streets = a.maxZoom == MapAreas.STREETS;
        c.add(tripField("NAME", a.name, HOT, () -> textDialog("NAME", "What to call this saved map.", a.name, false, v -> {
            if (v.isEmpty()) return false;
            a.name = fit(v, 30);
            render(false);
            return true;
        })));
        c.add(tripField("DETAIL", streets ? "STREETS: every road" : "ROADS: main roads and towns", HOT, () -> {
            makeSaving(a.name, streets ? MapAreas.ROADS : MapAreas.STREETS, a.terrain);
            render(false);
        }));
        c.add(tripField("TERRAIN", a.terrain ? "YES, for line of sight" : "NO", a.terrain ? HOT : DIM, () -> {
            makeSaving(a.name, a.maxZoom, !a.terrain);
            render(false);
        }));
        if (savingTrip) c.add(tripField("WIDTH", dist(Math.max(a.mapKm, a.terrain ? a.terrainKm : 0)) + " to each side", SUB, () -> { }));
        c.add(blank());
        long room = getFilesDir().getUsableSpace();
        if (a.tooBig()) {
            para(c, "That's too big to save at this detail. " + (streets ? "Pick ROADS" : savingTrip ? "Try it without terrain" : "Zoom in")
                    + (streets && !savingTrip ? ", or zoom in" : "") + " and try again.", ALERT);
        } else {
            detRow(c, "SIZE", "about " + mb(a.guessBytes()), HOT);
            detRow(c, "TILES", String.format(Locale.US, "%,d map", a.mapTotal) + (a.terrain ? String.format(Locale.US, ", %,d terrain", a.terrainTotal) : ""), SUB);
            int parts = a.guessParts();
            detRow(c, "DOWNLOADS", parts <= 1 ? "1" : "about " + parts + ", you start each one", parts > 1 ? HOT : SUB);
            detRow(c, "FREE", mb(room), a.guessBytes() * 1.3 > room ? ALERT : SUB);
            c.add(blank());
            para(c, "The size is a guess: cities come out bigger, open country smaller." + (parts > 1
                    ? " The map server allows 3,000 tiles and 50 MB per download, so a big area takes several." : ""), DIM);
            c.add(blank());
            c.add(button("Download it", HOT, () -> {
                if (saving.guessBytes() * 1.3 > getFilesDir().getUsableSpace()) {
                    showMessage("Not enough space on the phone", ALERT);
                    return;
                }
                MapAreas.Area go = saving;
                screen = "areas";                   // Back from the list goes to the map, not here
                download(go);
                render(true);
            }));
        }
        c.add(blank());
        frame(rows, c);
    }

    private void download(MapAreas.Area a) {
        if (dlArea != null) {
            showMessage("Another download is running", ALERT);
            return;
        }
        dlArea = a;
        final AtomicBoolean cancel = areaCancel = new AtomicBoolean();
        final TileCache map = tiles().store, ter = terrainStore();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(() -> {
            String res = MapAreas.run(a, map, ter, cancel, () -> {
                long now = System.currentTimeMillis();
                if (now - areaDrawn < 700) return;
                areaDrawn = now;
                handler.post(() -> {
                    if (screen.equals("areas")) render(false);
                });
            });
            map.areasChanged();
            ter.areasChanged();
            onLog("offline map " + a.name + ": " + a.mapDone + "/" + a.mapTotal + " map, " + a.terrainDone + "/" + a.terrainTotal
                    + " terrain, " + mb(a.bytes) + " " + res);
            runOnUiThread(() -> {
                dlArea = null;
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                tiles().reset();
                sightKey = "";
                showMessage(res.isEmpty() ? a.name + " is saved: " + mb(a.bytes) : res.equals("part") ? "This part is done. Tap Continue for the next one."
                        : "Not finished: " + res + ". Tap Continue to carry on.", res.isEmpty() ? STN : HOT);
                if (screen.equals("areas")) render(false);
            });
        }).start();
    }

    private void buildAreas(List<TermView.Row> rows, List<TermView.Img> imgs) {
        List<MapAreas.Area> list = MapAreas.list(areasDir());
        MapAreas.Area now = dlArea;
        long total = 0;
        for (MapAreas.Area a : list) total += now != null && a.dir.equals(now.dir) ? now.bytes : a.bytes;
        pageHeader(rows, imgs, "OFFLINE MAPS", list.isEmpty() ? "Nothing saved yet" : list.size() + " saved, " + mb(total));
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        for (int i = 0; i < list.size(); i++) {
            MapAreas.Area on = list.get(i);
            final MapAreas.Area a = now != null && on.dir.equals(now.dir) ? now : on;
            boolean busyNow = a == now;
            c.add(new TermView.Row().add(pad(a.name, W - 9), HrlTheme.sec(i)).add(String.format(Locale.US, "%9s", mb(a.bytes)), HOT).noPress());
            String what = (a.maxZoom == MapAreas.STREETS ? "streets" : "roads") + (a.terrain ? " + terrain" : "") + (a.box == null ? "  ·  trip" : "");
            c.add(text(what + "  ·  " + (a.complete() ? "complete" : (a.mapDone + a.terrainDone) * 100 / Math.max(1, a.mapTotal + a.terrainTotal) + "%"),
                    a.complete() ? SUB : ALERT));
            if (busyNow) {
                c.add(text("Downloading: " + String.format(Locale.US, "%,d of %,d tiles", a.mapDone + a.terrainDone, a.mapTotal + a.terrainTotal), HOT));
                c.add(button("Stop", ALERT, () -> {
                    if (areaCancel != null) areaCancel.set(true);
                }));
            } else {
                if (!a.complete()) c.add(button("Continue the download", now == null ? HOT : DIM, () -> {
                    download(a);
                    render(false);
                }));
                c.add(button("Show on the map", SEC0, () -> showArea(a)));
                c.add(button("Delete", SEC0, () -> confirm("Delete " + a.name + " and free " + mb(a.bytes) + "?", () -> {
                    TileCache.delete(a.dir);
                    tiles().store.areasChanged();
                    terrainStore().areasChanged();
                    tiles().reset();
                    render(false);
                    showMessage("Deleted " + a.name, DIM);
                })));
            }
            c.add(blank());
        }
        para(c, "To save one: open the Repeater map, put the area on the screen, then MENU > Save this area. For a trip, use SAVE on the trip's map.", DIM);
        c.add(blank());
        c.add(button("Open the repeater map", HOT, () -> openMap(false)));
        if (System.currentTimeMillis() - seenAt > 15_000) {
            seenBytes = tiles().store.cacheBytes() + terrainStore().cacheBytes();
            seenAt = System.currentTimeMillis();
        }
        final long seen = seenBytes;
        c.add(button("Clear viewed places (" + mb(seen) + ")", seen > 0 ? SEC0 : DIM, () -> confirm(
                "Clear the map and terrain kept from places you've looked at? Saved areas stay.", () -> {
                    tiles().store.clearCache();
                    terrainStore().clearCache();
                    seenAt = 0;
                    tiles().reset();
                    render(false);
                })));
        c.add(blank());
        credit(c, DIM);
        c.add(blank());
        frame(rows, c);
    }

    private void showArea(MapAreas.Area a) {
        double[] b = a.box;
        if (b == null) {
            b = new double[]{90, 180, -90, -180};
            for (double[] p : a.route) {
                b[0] = Math.min(b[0], p[0]);
                b[1] = Math.min(b[1], p[1]);
                b[2] = Math.max(b[2], p[0]);
                b[3] = Math.max(b[3], p[1]);
            }
        }
        holdMap();
        mapView.fit(b);
        go("map");
    }

    // ================================================================ the trip on a map

    private TripPlanner.Plan tripShown;

    private void openTripMap() {
        if (trip == null) return;
        mapSel = null;
        tripShown = null;
        go("tripmap");
    }

    /** The plan changed by hand: keep the list, the map and the saved trip in step. */
    private void tripChanged() {
        pinsFor = "";
        saveTrip();
        render(false);
    }

    private void buildTripMap(List<TermView.Row> top, List<TermView.Row> bot) {
        TripPlanner.Plan p = trip;
        if (p == null) {
            top.add(new TermView.Row().add(" Plan a trip first", ALERT).noPress());
            return;
        }
        if (!mapShown.equals("tripmap")) {
            saveMapPlace();
            mapShown = "tripmap";
            pinsFor = "";
        }
        Map<Repeater, TripPlanner.Pick> of = new java.util.IdentityHashMap<>();
        List<Pins.Pin> dim = new ArrayList<>(), num = new ArrayList<>();
        List<TripPlanner.Pick> use = p.using();
        Set<String> m = marks();
        for (List<TripPlanner.Pick> l : Arrays.asList(p.picks, p.near)) {
            for (TripPlanner.Pick k : l) {
                Pins.Pin q = new Pins.Pin(k.r);
                q.pick = k;
                q.inRadio = k.inRadio;
                q.marked = m.contains(k.r.key());
                q.number = use.indexOf(k) + 1;
                q.dim = q.number == 0;
                (q.dim ? dim : num).add(q);
                of.put(k.r, k);
                for (Repeater r : k.alsoReps) {
                    Pins.Pin o = new Pins.Pin(r);
                    o.pick = k;
                    o.dim = true;
                    dim.add(o);
                    of.put(r, k);
                }
            }
        }
        mapView.setPins(dim, num);
        mapView.setTrip(p);
        if (tripShown != p) {
            tripShown = p;
            mapView.fitTrip();
        }
        top.add(new TermView.Row().add(" ", SEC0).add(" TRIP MAP ", HOT, true, true)
                .add(" " + fit(p.from + " → " + p.to, COLS - 13), SUB, false).noPress());
        tabs(top, new Tab("LIST", SEC0, false, () -> {
            if ("trip".equals(stack.peek())) onBackPressed();
            else go("trip");
        }), new Tab("SAVE", SEC0, false, () -> startSave(true)), new Tab("PUSH " + p.keptCount() + " NEW", p.keptCount() > 0 ? HOT : DIM, false, () -> markTrip(true)));

        final TripPlanner.Pick k = mapSel == null ? null : of.get(mapSel);
        if (k == null) {
            double none = 0;
            for (double[] b : TripPlanner.bare(p)) none += b[1] - b[0];
            bot.add(new TermView.Row().add(" " + use.size() + " repeaters", HOT).add("  ·  " + p.inRadioCount() + " in the radio", SUB, false).noPress());
            bot.add(new TermView.Row().add(" " + (none < 0.5 ? "Something in reach the whole way"
                    : "╍╍ no repeater: " + miText(none) + " of " + miText(p.total)), none < 0.5 ? STN : ALERT, false).noPress());
            bot.add(new TermView.Row().add(" Tap a pin to add it or leave it out.", DIM, false).noPress());
            return;
        }
        final Repeater r = mapSel;
        pinRows(bot, r);
        int n = use.indexOf(k) + 1;
        boolean also = r != k.r;
        Tab act;
        if (k.inRadio) act = new Tab("IN RADIO", DIM, false, () -> showMessage("Already in channel " + k.channel, DIM));
        else if (also) act = new Tab("ON CH OF " + (n > 0 ? "#" + n : fit(k.r.call, 8)), DIM, false, () -> showMessage("Same frequencies and tone as " + k.r.call
                + (n > 0 ? ", number " + n + ": one channel covers both" : ""), SUB));
        else if (n > 0) act = new Tab("LEAVE OUT", SEC0, false, () -> {
            TripPlanner.leaveOut(trip, k);
            tripChanged();
            showMessage("Left out " + r.call, DIM);
        });
        else act = new Tab("ADD TO TRIP", HOT, false, () -> addToTrip(k));
        tabs(bot, act, new Tab("DETAILS", HOT, false, () -> openDetail(r)), new Tab("SIGHT", HOT, false, () -> openSight(r)));
    }

    private void addToTrip(TripPlanner.Pick k) {
        TripPlanner.add(trip, k);
        tripChanged();
        int free = freeSlots();
        if (free >= 0 && trip.keptCount() > free) showMessage("Added, but that's " + trip.keptCount() + " new and only " + free + " empty channels", ALERT);
        else showMessage("Added " + k.r.call + " as " + k.name, HOT);
    }

    private File tripFile() {
        return new File(getFilesDir(), "trip.txt");
    }

    private void saveTrip() {
        final TripPlanner.Plan p = trip;
        if (p == null) return;
        try {
            TileCache.writeFile(tripFile(), TripPlanner.write(p).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (IOException e) {
            onLog("trip save: " + e.getMessage());
        }
    }

    private String tripName(Repeater r) {
        String n = names.getString(r.key(), "");
        return Repeater.validName(n) ? n.trim() : null;
    }

    /** The last trip, from before the app closed. Runs once the repeater list is in. */
    private void loadTrip() {
        if (trip != null || !tripFile().exists()) return;
        try {
            List<Repeater> pool = new ArrayList<>(Repeaters.ham);
            synchronized (Repeaters.mine) {
                for (Repeater r : Repeaters.mine) if (r.hasLoc()) pool.add(r);
            }
            TripPlanner.Plan p = TripPlanner.read(new String(TileCache.readFile(tripFile()), java.nio.charset.StandardCharsets.UTF_8), pool, this::tripName);
            if (trip == null) trip = p;
        } catch (Exception e) {
            onLog("saved trip: " + e.getMessage());
        }
    }

    /** A tap on the radar picture: selects the nearest blip, if there's one close to the finger. */
    private void radarTap(int col, int rowInImg) {
        RadarDraw.Result res = radarRes;
        if (res == null) return;
        float cw = body.charWidth(), lh = body.lineHeight();
        float px = (col + 0.5f) * cw, py = (rowInImg + 0.5f) * lh;
        float best = Float.MAX_VALUE;
        int bi = -1;
        for (int i = 0; i < res.x.length && i < radarReps.size(); i++) {
            if (Float.isNaN(res.x[i])) continue;
            float d = (res.x[i] - px) * (res.x[i] - px) + (res.y[i] - py) * (res.y[i] - py);
            if (d < best) {
                best = d;
                bi = i;
            }
        }
        float reach = Math.max(lh * 1.6f, cw * 3f);
        if (bi < 0 || best > reach * reach) {
            if (radarSel != null) {
                radarSel = null;
                render(false);
            }
            return;
        }
        radarSel = radarReps.get(bi).key();
        render(false);
    }

    private void clearMarks() {
        confirm("Unmark every repeater?", () -> {
            prefs.edit().putStringSet(KEY_MARKS, new HashSet<>()).apply();
            render(false);
            showMessage("All unmarked", DIM);
        });
    }

    /** Marked repeaters that are still in the loaded lists, nearest to the search location first. */
    private List<Repeater> markedRepeaters() {
        List<Repeater> out = new ArrayList<>();
        for (String k : marks()) {
            Repeater r = Repeaters.byKey(k);
            if (r == null) continue;
            if (hasLoc() && r.hasLoc()) {
                r.km = Geo.km(locLat(), locLon(), r.lat, r.lon);
                r.bearing = Geo.bearing(locLat(), locLon(), r.lat, r.lon);
            } else {
                r.km = Double.NaN;          // sorts last
            }
            out.add(r);
        }
        List<String> order = tripOrder();
        Collections.sort(out, (a, b) -> {
            int ia = order.indexOf(a.key()), ib = order.indexOf(b.key());
            if (ia < 0) ia = Integer.MAX_VALUE;
            if (ib < 0) ib = Integer.MAX_VALUE;
            return ia != ib ? Integer.compare(ia, ib) : Double.compare(a.km, b.km);
        });
        return out;
    }

    private List<String> tripOrder() {
        String t = prefs.getString(KEY_TRIP_ORDER, "");
        return t.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(t.split("\n")));
    }

    private void buildMarked(List<TermView.Row> rows, List<TermView.Img> imgs) {
        List<Repeater> list = markedRepeaters();
        pageHeader(rows, imgs, "MARKED", list.size() + " repeaters ready to push");
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        if (list.isEmpty()) {
            para(c, "Nothing marked. Search, then tap repeaters to mark the ones you want in the radio.", DIM);
            c.add(blank());
            c.add(button("Search now", HOT, this::search));
        } else {
            c.add(button("Push to radio (" + list.size() + ")", HOT, () -> go("push")));
            c.add(button("Unmark all", SEC0, this::clearMarks));
            c.add(button("Use callsigns for all names", SEC0, () -> confirm("Drop every custom name and use callsigns?", () -> {
                SharedPreferences.Editor e = names.edit();
                for (Repeater r : markedRepeaters()) e.remove(r.key());
                e.apply();
                render(false);
                showMessage("Names reset to callsigns", HOT);
            })));
            c.add(blank());
            para(c, "Tap a repeater to unmark it. Tap its NAME line to rename it for the radio.", DIM);
            c.add(blank());
            Set<String> m = marks();
            for (int i = 0; i < list.size(); i++) {
                Repeater r = list.get(i);
                if (i > 0) c.add(blank());
                addRepeaterRows(c, r, m, i);
                boolean custom = customName(r);
                TermView.Row nr = new TermView.Row().add("    NAME ", DIM, false)
                        .add(pad(nameFor(r), 11), custom ? HOT : SUB, custom)
                        .add("[RENAME]", SEC0);
                nr.tap = col -> rename(r);
                nr.pressTok = SEC0;
                c.add(nr);
            }
        }
        c.add(blank());
        frame(rows, c);
    }

    // ================================================================ push

    private int startChannel() {
        return Math.max(1, Math.min(channelCount(), prefs.getInt(KEY_START, 1)));
    }

    private static String tagText(int st) {
        switch (st) {
            case ST_OK: return "[ OK ]";
            case ST_FAIL: return "[FAIL]";
            default: return "[ -- ]";
        }
    }

    private static int tagTok(int st) {
        return st == ST_OK ? HOT : st == ST_FAIL ? ALERT : DIM;
    }

    private static String dots(String label, int width) {
        StringBuilder sb = new StringBuilder(fit(label, width - 1)).append(' ');
        while (sb.length() < width) sb.append('.');
        return sb.toString();
    }

    private void checkRow(List<TermView.Row> c, String label, String value, int st) {
        c.add(new TermView.Row().add(dots(label, 16) + " " + pad(fit(value, 16), 16), SEC0, false)
                .add(" " + tagText(st), tagTok(st)).noPress());
    }

    /** Channels are always written with transmit on: the radio itself refuses to transmit where it can't. */
    private boolean rxOnlyFor(Repeater r) {
        return false;
    }

    /** Can the connected radio use this repeater? Unknown bands = assume yes. */
    private int fitFor(Repeater r) {
        List<Proto.Band> b = radioBands;
        if (b.isEmpty()) return FIT_OK;
        boolean rx = false, tx = false;
        for (Proto.Band x : b) {
            if (x.cap != 1 && x.has(r.outHz)) rx = true;
            if (x.cap == 2 && x.has(r.txHz())) tx = true;
        }
        return !rx ? FIT_NO : tx ? FIT_OK : FIT_RX_ONLY;
    }

    /** A ham repeater whose transmit frequency lands outside the US amateur bands (usually a bad offset in the listing). */
    static boolean txOutOfBand(Repeater r) {
        if (r.band().equals("GMRS") || r.offHz == 0) return false;
        double t = r.txHz() / 1e6;
        double[][] ham = {{28, 29.7}, {50, 54}, {144, 148}, {219, 225}, {420, 450}, {902, 928}, {1240, 1300}};
        for (double[] h : ham) if (t >= h[0] && t <= h[1]) return false;
        return true;
    }

    /** New channels go in at high power; change one with Edit, or a whole list with "Set power for all". */
    private String newPower() {
        return "H";
    }

    private boolean hasGroups() {
        Proto.DevInfo d = devInfo;
        return d == null || d.regionCount > 0;
    }

    /** The connected radio's own name (as it advertises itself), or "RADIO". */
    private String radioName() {
        MiniRadio mr = connected() ? link.mini() : null;
        if (mr != null) return mr.model.toUpperCase(Locale.US);
        String n = connected() ? link.deviceName : "";
        n = n == null ? "" : n.trim().toUpperCase(Locale.US);
        return n.isEmpty() || n.contains(":") ? "RADIO" : n;
    }

    /** Marked repeaters this radio can tune (receive at least), nearest first. */
    private List<Repeater> usableMarked() {
        List<Repeater> out = new ArrayList<>();
        for (Repeater r : markedRepeaters()) if (fitFor(r) != FIT_NO) out.add(r);
        return out;
    }

    /** Channel numbers (0-based) to fill, starting at start (1-based), skipping channels the radio has locked. */
    private List<Integer> slotsFrom(int start, int want) {
        List<Integer> out = new ArrayList<>();
        for (Channel ch : channelsById()) {
            if (out.size() >= want) break;
            if (ch.id < start - 1 || ch.fixedFreq) continue;
            out.add(ch.id);
        }
        return out;
    }

    private void buildPush(List<TermView.Row> rows, List<TermView.Img> imgs) {
        List<Repeater> all = markedRepeaters();
        List<Repeater> list = usableMarked();
        int cantUse = all.size() - list.size();
        pageHeader(rows, imgs, "PUSH TO RADIO", "Marked repeaters into channels");
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        boolean conn = connected();
        int start = startChannel();
        List<Integer> slots = slotsFrom(start, list.size());
        int fits = Math.min(list.size(), slots.size());
        checkRow(c, "Radio", conn ? radioName() : "not connected", conn ? ST_OK : ST_FAIL);
        checkRow(c, "Channels read", channels.isEmpty() ? "no" : channels.size() + " ch", channels.isEmpty() ? ST_FAIL : ST_OK);
        checkRow(c, "Encoder check", encoderOk < 0 ? "not yet" : encoderOk + "/" + encoderTotal, encoderGood() ? ST_OK : ST_FAIL);
        checkRow(c, "Marked", all.size() + " repeaters", all.isEmpty() ? ST_FAIL : ST_OK);
        if (hasGroups()) checkRow(c, "Channel group", curGroup() >= 0 ? groupLabel(curGroup()) : "unknown", curGroup() >= 0 ? ST_OK : ST_INFO);
        c.add(blank());
        if (!conn) c.add(button("Connect radio", HOT, () -> go("radio")));
        if (hasGroups()) c.add(button("Group: " + (curGroup() >= 0 ? groupLabel(curGroup()) : "?") + " (change)", HOT, () -> pickGroup("Put the repeaters in which group? ► = the group the radio is on.")));
        String nm = naming().equals("auto") ? "AUTO (town + band)" : naming().equals("none") ? "NONE" : "CALLSIGN";
        c.add(button("Names: " + nm + " (change)", HOT, this::pickNaming));
        para(c, "Tap a channel below to give it your own name before writing.", DIM);
        c.add(button("Start at channel " + start + " (view group)", HOT, () -> {
            if (channels.isEmpty()) showMessage("Read the radio first", ALERT);
            else go("pickstart");
        }));
        if (cantUse > 0) {
            c.add(blank());
            para(c, cantUse + " marked repeater" + (cantUse == 1 ? " is" : "s are") + " outside what this radio can tune, "
                    + "so " + (cantUse == 1 ? "it's" : "they're") + " left out (and stay marked).", ALERT);
        }
        c.add(blank());
        List<Channel> current = channelsById();
        boolean anyRxOnly = false, anyOob = false, skippedLocked = false;
        for (int i = 0; i < list.size(); i++) {
            Repeater r = list.get(i);
            if (i >= slots.size()) {
                c.add(text("Won't fit: " + (list.size() - i) + " more (group has " + channelCount() + " ch)", ALERT));
                break;
            }
            int id = slots.get(i);
            if (i > 0 && id != slots.get(i - 1) + 1) skippedLocked = true;
            String was = "";
            for (Channel x : current) if (x.id == id) was = x.isEmpty() ? "empty" : x.name().isEmpty() ? Channel.mhz(x.rxHz) : x.name();
            boolean rxo = rxOnlyFor(r);
            boolean oob = txOutOfBand(r);
            anyRxOnly |= rxo;
            anyOob |= oob;
            if (i > 0) c.add(blank());
            boolean custom = customName(r);
            TermView.Row pr = new TermView.Row().add(String.format(Locale.US, "CH %02d ", chNo(id)), HOT)
                    .add(pad(nameFor(r).isEmpty() ? "(no name)" : nameFor(r), 10) + " ", custom ? HOT : HrlTheme.sec(i), true)
                    .add(r.freq(), SEC0, false).add(rxo ? " RX" : "   ", ALERT, true)
                    .add(" [NAME]", DIM, false);
            pr.tap = col -> rename(r);
            pr.pressTok = SEC0;
            c.add(pr);
            String where = hasLoc() && r.hasLoc() && !Double.isNaN(r.km) ? "  ·  " + dist(r.km) + " " + Geo.compass(r.bearing) : "";
            TermView.Row lr = new TermView.Row().add("      ", DIM)
                    .add(fit(r.place(), W - 6 - where.length()), SUB, false).add(where, DIM, false);
            lr.tap = col -> rename(r);
            lr.pressTok = SEC0;
            c.add(lr);
            if (oob) c.add(new TermView.Row().add("      ! TX " + String.format(Locale.US, "%.3f", r.txHz() / 1e6)
                    + " is outside the ham bands", ALERT, true).noPress());
            if (!was.isEmpty()) c.add(new TermView.Row().add("      was " + fit(was, W - 10), DIM, false).noPress());
        }
        if (anyRxOnly || anyOob || skippedLocked) c.add(blank());
        if (anyRxOnly) para(c, "RX = written receive only (the radio can't transmit there, or CONFIG > GMRS receive only is on).", DIM);
        if (skippedLocked) para(c, "Channels the radio has locked are skipped.", DIM);
        if (anyOob) para(c, "! = the listing's offset puts transmit outside the ham bands. Check the repeater's real input before keying up.", ALERT);
        c.add(blank());
        boolean ready = conn && encoderGood() && !list.isEmpty() && fits > 0;
        c.add(button(ready ? "WRITE " + fits + " CHANNELS" : "Not ready to write", ready ? HOT : DIM, () -> push(list, slots, fits)));
        c.add(blank());
        para(c, "Before writing, the radio is read again and backed up. Each channel is read back to check it. "
                + "Restore puts it all back. Once written, repeaters are unmarked so the next search starts fresh.", DIM);
        c.add(blank());
        frame(rows, c);
    }

    /**
     * The whole group, so you can see what's where before picking the first channel to fill.
     * The channels the marked repeaters would take are highlighted (» = empty, ! = gets replaced).
     */
    private void buildPickStart(List<TermView.Row> rows, List<TermView.Img> imgs) {
        int g = curGroup();
        int n = usableMarked().size();
        int start = startChannel();
        Set<Integer> taking = new HashSet<>(slotsFrom(start, n));
        pageHeader(rows, imgs, "PICK START CHANNEL", (g >= 0 ? groupLabel(g) : "This group") + " · " + n + " to place");
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        List<Channel> list = channelsById();
        int firstEmpty = -1, emptyCount = 0;
        for (Channel ch : list) if (ch.isEmpty() && !ch.fixedFreq) {
            if (firstEmpty < 0) firstEmpty = ch.id;
            emptyCount++;
        }
        para(c, "Tap the channel where the first marked repeater goes. The rest follow in order. "
                + "» = goes into an empty channel, ! = replaces what's there.", DIM);
        c.add(blank());
        if (firstEmpty >= 0) {
            final int fe = firstEmpty;
            c.add(button("First empty channel: CH " + chNo(fe) + " (" + emptyCount + " empty)", HOT, () -> setStart(fe + 1)));
            c.add(blank());
        }
        c.add(new TermView.Row().add("   CH NAME       RX MHZ   OFFSET", DIM).noPress());
        c.add(new TermView.Row().add(rep('─', W), FRAME).noPress());
        int replaced = 0;
        for (Channel ch : list) {
            int num = ch.id + 1, shown = chNo(ch.id);
            boolean inRange = taking.contains(ch.id);
            if (inRange && !ch.isEmpty()) replaced++;
            if (ch.fixedFreq) {
                TermView.Row lk = new TermView.Row().add("   ", DIM).add(String.format(Locale.US, "%02d ", shown), DIM)
                        .add(pad(ch.name().isEmpty() ? Channel.mhz(ch.rxHz) : ch.name(), 10) + " (locked)", DIM, false);
                lk.tap = col -> showMessage("CH " + shown + " is locked by the radio and gets skipped", DIM);
                lk.pressTok = DIM;
                c.add(lk);
                continue;
            }
            String mark = !inRange ? "   " : ch.isEmpty() ? " » " : " ! ";
            TermView.Row r = new TermView.Row().add(mark, ch.isEmpty() ? STN : ALERT, true)
                    .add(String.format(Locale.US, "%02d ", shown), inRange ? HOT : SEC0, inRange);
            if (ch.isEmpty()) {
                r.add("(empty)", inRange ? STN : DIM, false);
            } else {
                String off = ch.txDisable ? "RXONLY" : ch.offset().equals("simplex") ? "simplx" : ch.offset();
                r.add(pad(ch.name().isEmpty() ? "-" : ch.name(), 10) + " ", inRange ? ALERT : HrlTheme.sec(ch.id), true)
                        .add(String.format(Locale.US, "%-8s %s", fit(Channel.mhz(ch.rxHz), 8), fit(off, 6)), SEC0, false);
            }
            r.tap = col -> setStart(num);
            r.pressTok = SEC0;
            c.add(r);
        }
        c.add(blank());
        if (n > 0) {
            int fits = Math.min(n, taking.size());
            String sum = "Starting at CH " + chNo(start - 1) + ": " + fits + " of " + n + " fit"
                    + (replaced > 0 ? ", " + replaced + " channel" + (replaced == 1 ? "" : "s") + " replaced" : ", all into empty channels") + ".";
            para(c, sum, replaced > 0 ? ALERT : STN);
            c.add(blank());
        }
        c.add(button("Use CH " + chNo(start - 1) + " and go back", HOT, this::onBackPressed));
        c.add(blank());
        frame(rows, c);
    }

    private void setStart(int ch) {
        prefs.edit().putInt(KEY_START, ch).apply();
        render(false);
        showMessage("Start at CH " + chNo(ch - 1) + ". Tap another channel to change it, or BACK when done.", HOT);
    }

    private void pickGroup(String info) {
        Proto.DevInfo di = devInfo;
        if (!connected() || di == null) {
            showMessage("Connect the radio first", ALERT);
            return;
        }
        String[] items = new String[di.regionCount];
        for (int g = 0; g < items.length; g++) items[g] = "Group " + (g + 1)
                + (groupLabel(g).length() > 3 ? "  " + groupLabel(g).substring(3) : "");
        boolean mini = link.mini() != null;
        if (mini) for (int g = 0; g < items.length; g++) items[g] = "Channels " + MiniRadio.label(g);
        menuDialog(mini ? "PICK CHANNELS" : "PICK A GROUP", info, items, curGroup(), "CANCEL", which -> {
            if (which == curGroup()) return;
            if (mini) switchGroup(which);
            else confirm("Switch the radio to " + groupLabel(which) + "? It reads that group so you can see what gets replaced.",
                    () -> switchGroup(which));
        });
    }

    private void push(List<Repeater> list, List<Integer> slots, int n) {
        if (!readyToWrite()) return;
        if (n <= 0 || list.isEmpty()) {
            showMessage("Nothing to write", ALERT);
            return;
        }
        final String power = newPower();
        final boolean tsql = false;
        final List<Integer> ids = new ArrayList<>(slots.subList(0, n));
        int oob = 0;
        for (int i = 0; i < n; i++) if (txOutOfBand(list.get(i))) oob++;
        String range = "CH " + chNo(ids.get(0)) + (n > 1 ? "-" + chNo(ids.get(n - 1)) : "");
        confirm("Write " + n + " repeater" + (n == 1 ? "" : "s") + " into " + range
                        + (curGroup() >= 0 ? " of " + groupLabel(curGroup()) : "") + "? Those channels are overwritten."
                        + (oob > 0 ? "\n\n" + oob + " of them transmit outside the ham bands (marked !)." : ""),
                () -> worker.execute(() -> {
                    final int grp = curGroup();
                    try {
                        if (!readAll()) return;
                        if (!encoderGood()) {
                            showMessage("Encoder check failed on this read. Nothing written.", ALERT);
                            return;
                        }
                        if (curGroup() != grp) {
                            showMessage("The radio is on a different group now. Nothing written.", ALERT);
                            return;
                        }
                        File before = lastBackup;
                        final Set<String> written = new HashSet<>();
                        for (int i = 0; i < n; i++) {
                            Repeater r = list.get(i);
                            int id = ids.get(i);
                            Channel base = null;
                            synchronized (channels) {
                                for (Channel x : channels) if (x.id == id) base = x.copy();
                            }
                            if (base == null) {
                                showMessage("Channel " + chNo(id) + " wasn't read; stopped.", ALERT);
                                return;
                            }
                            if (base.fixedFreq) continue;          // locked by the radio
                            String nm = nameFor(r);
                            base.program(r, nm, power, tsql, rxOnlyFor(r));
                            setBusy("Writing CH " + chNo(id) + " " + nm + " (" + (i + 1) + "/" + n + ")...");
                            if (!writeAndVerify(base.encode())) {
                                unmark(written);
                                showMessage("Stopped at channel " + chNo(id) + (lastVerifyProblem.isEmpty() ? "" : " (" + lastVerifyProblem + ")")
                                        + ". The ones before it were written and unmarked. Check the log.", ALERT);
                                return;
                            }
                            written.add(r.key());
                        }
                        if (!commitMini()) return;
                        unmark(written);
                        int left = list.size() - n;
                        showMessage("Wrote " + written.size() + " channels and unmarked them" + (left > 0 ? " · " + left + " didn't fit, still marked" : "")
                                + ". Backup from before: " + (before != null ? backupWhen(before) : "?"), STN);
                    } catch (InterruptedException ignored) {
                    } finally {
                        setBusy(null);
                        refresh();
                    }
                }));
    }

    /** Takes repeaters off the marked list once they're in the radio, so the next search starts fresh. */
    private void unmark(Set<String> keys) {
        if (keys.isEmpty()) return;
        handler.post(() -> {
            Set<String> m = marks();
            m.removeAll(keys);
            SharedPreferences.Editor e = prefs.edit().putStringSet(KEY_MARKS, m);
            if (m.isEmpty()) e.remove(KEY_TRIP_ORDER);
            e.apply();
            render(false);
        });
    }

    // ================================================================ trip planner

    private boolean tripOnline() {
        return prefs.getBoolean(KEY_TRIP_ROADS, true);
    }

    private int tripReach() {
        return prefs.getInt(KEY_TRIP_REACH, 20);
    }

    private int tripMax() {
        return prefs.getInt(KEY_TRIP_MAX, 20);
    }

    private static int nextIn(int[] list, int cur) {
        for (int i = 0; i < list.length; i++) if (list[i] == cur) return list[(i + 1) % list.length];
        return list[0];
    }

    private String miText(double mi) {
        return dist(mi * Geo.KM_PER_MI);
    }

    private TermView.Row tripField(String label, String value, int tok, Runnable tap) {
        TermView.Row r = new TermView.Row().add(pad(label, 8), SEC0).add(fit(value, W - 8), tok, false);
        r.tap = col -> tap.run();
        r.pressTok = SEC0;
        return r;
    }

    private void editTripStop(String key, String title, String info) {
        textDialog(title, info, prefs.getString(key, ""), false, v -> {
            prefs.edit().putString(key, v.trim()).apply();
            render(false);
            return true;
        });
    }

    private void buildTrip(List<TermView.Row> rows, List<TermView.Img> imgs) {
        pageHeader(rows, imgs, "TRIP PLANNER", "Repeaters along a drive");
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        String from = prefs.getString(KEY_TRIP_FROM, ""), via = prefs.getString(KEY_TRIP_VIA, ""), to = prefs.getString(KEY_TRIP_TO, "");
        c.add(tripField("FROM", from.isEmpty() ? (hasLoc() ? "here: " + locLabel() : "set a location or type one") : from,
                from.isEmpty() && !hasLoc() ? ALERT : HOT,
                () -> editTripStop(KEY_TRIP_FROM, "FROM", "A town, grid square or lat/lon. Blank starts at your search location.")));
        c.add(tripField("VIA", via.isEmpty() ? "(none)" : via, via.isEmpty() ? DIM : HOT,
                () -> editTripStop(KEY_TRIP_VIA, "VIA", "A stop on the way (optional). Blank for none.")));
        c.add(tripField("TO", to.isEmpty() ? "tap to set" : to, to.isEmpty() ? ALERT : HOT,
                () -> editTripStop(KEY_TRIP_TO, "TO", "Where you're driving: a town, grid square or lat/lon.")));
        c.add(blank());
        c.add(tripField("BANDS", tripBands().isEmpty() ? "none: pick 2M, 220 or 70CM" : bandsText(), tripBands().isEmpty() ? ALERT : SUB,
                () -> go("bands")));
        c.add(tripField("REACH", miText(tripReach()) + " on 2M", SUB, () -> {
            prefs.edit().putInt(KEY_TRIP_REACH, nextIn(TRIP_REACH, tripReach())).apply();
            render(false);
        }));
        int free = freeSlots();
        c.add(tripField("ADD", "at most " + tripMax() + " new" + (free >= 0 ? " (" + free + " empty ch)" : ""), SUB, () -> {
            prefs.edit().putInt(KEY_TRIP_MAX, nextIn(TRIP_MAX, tripMax())).apply();
            render(false);
        }));
        c.add(tripField("ROADS", tripOnline() ? "ONLINE: real roads, needs internet" : "STRAIGHT: offline, straight lines",
                tripOnline() ? HOT : SUB, () -> {
                    prefs.edit().putBoolean(KEY_TRIP_ROADS, !tripOnline()).apply();
                    render(false);
                }));
        c.add(blank());
        c.add(button(tripBusy ? "Planning..." : "Plan the trip", tripBusy ? DIM : HOT, this::planTrip));
        if (channels.isEmpty()) para(c, "Tip: read the radio first so the plan counts what's already in it.", DIM);

        TripPlanner.Plan p = trip;
        if (p != null && !tripBusy) {
            c.add(blank());
            c.add(new TermView.Row().add(fit("─── " + p.from + " → " + p.to + " ", W), HOT, true).noPress());
            TripPlanner.Route rt = p.route;
            int mins = (int) Math.round(rt.minutes);
            c.add(text(miText(p.total) + "  ·  " + (mins >= 60 ? mins / 60 + "h " + mins % 60 + "m" : mins + " min")
                    + (rt.straight ? "  ·  straight lines" : ""), SUB));
            if (!rt.straight && !rt.via.isEmpty()) c.add(text("via " + String.join(", ", rt.via), SUB));
            if (!rt.straight) c.add(text("Route: OSRM · map data © OpenStreetMap contributors", DIM));
            c.add(text(p.inRadioCount() + " already in the radio  ·  " + p.keptCount() + " new"
                    + (p.newCount() >= p.cap ? " (limit)" : ""), p.newCount() > 0 ? STN : SUB));
            for (Map.Entry<String, Integer> e : p.skipped.entrySet()) c.add(text("skipped " + e.getValue() + " " + e.getKey(), DIM));
            int shown = 0;
            for (TripPlanner.Gap g : p.gaps) {
                if (g.b - g.a < 4 || shown >= 6) continue;
                shown++;
                c.add(text("! " + g.band + (g.none ? " nothing listed " : " not covered ") + "mile " + Math.round(g.a) + "-" + Math.round(g.b), ALERT));
            }
            c.add(blank());
            if (p.picks.isEmpty()) {
                para(c, "No repeaters found along this route on " + bandsText() + ". Try a longer reach or other bands.", DIM);
            } else {
                c.add(button("Show it on the map", HOT, this::openTripMap));
                para(c, "In driving order. Tap a new one to leave it out or put it back, [i] for details.", DIM);
                for (TripPlanner.Pick pk : p.picks) addTripRows(c, pk);
                c.add(blank());
                int k = p.keptCount();
                c.add(button("Mark " + k + " new and push", k > 0 ? HOT : DIM, () -> markTrip(true)));
                c.add(button("Mark " + k + " new only", k > 0 ? SEC0 : DIM, () -> markTrip(false)));
                para(c, "Coverage is a guess from distance, not terrain.", DIM);
            }
        }
        c.add(blank());
        frame(rows, c);
    }

    private void addTripRows(List<TermView.Row> c, TripPlanner.Pick pk) {
        Repeater r = pk.r;
        boolean on = pk.inRadio || pk.keep;
        int tok = pk.inRadio ? SUB : pk.keep ? HOT : DIM;
        String mark = pk.inRadio ? "[=]" : pk.keep ? "[+]" : "[ ]";
        TermView.Row a = new TermView.Row().add(mark + " ", tok).add(pad(String.valueOf(Math.round(pk.at)), 4), SEC0)
                .add(pad(pk.name, 11), tok, on).add(fit(r.freq() + " " + r.offset(), W - 19), on ? SEC0 : DIM, false);
        String where = (pk.inRadio ? "IN RADIO CH " + pk.channel + " · " : "") + r.call + " " + r.place()
                + " · " + miText(pk.dmin) + " off" + (pk.also.isEmpty() ? "" : " +" + pk.also.size());
        TermView.Row b = new TermView.Row().add("        ", SUB).add(pad(where, W - 12), on ? SUB : DIM, false).add(" [i]", SEC0);
        TermView.Tap t = col -> {
            if (col >= COLS - 8) {
                openDetail(r);
                return;
            }
            if (pk.inRadio) {
                showMessage(r.call + " is already in channel " + pk.channel, DIM);
                return;
            }
            if (pk.keep) TripPlanner.leaveOut(trip, pk);
            else TripPlanner.add(trip, pk);
            tripChanged();
        };
        a.tap = t;
        b.tap = t;
        a.pressTok = SEC0;
        b.pressTok = SEC0;
        c.add(a);
        c.add(b);
    }

    /** Ham bands the planner covers (GMRS isn't planned). */
    private Set<String> tripBands() {
        Set<String> s = new HashSet<>();
        for (String b : bands()) if (TripPlanner.bandScale(b) > 0) s.add(b);
        return s;
    }

    /** Empty, unlocked channels in what was read; -1 if the radio hasn't been read. */
    private int freeSlots() {
        if (channels.isEmpty()) return -1;
        int n = 0;
        synchronized (channels) {
            for (Channel ch : channels) if (ch.isEmpty() && !ch.fixedFreq) n++;
        }
        return n;
    }

    /** A town, grid square or lat/lon -> {lat, lon}. Online: OpenStreetMap first, then the repeater list. */
    private double[] findPlace(String q, boolean online) throws Exception {
        String t = q.trim();
        double[] ll = Geo.gridToLatLon(t);
        if (ll != null) return ll;
        ll = Geo.parseLatLon(t);
        if (ll != null) return ll;
        if (online) {
            try {
                ll = TripNet.geocode(t);
                if (ll != null) return ll;
            } catch (Exception e) {
                onLog("trip geocode " + t + ": " + e.getMessage());
            }
        }
        String town = t.contains(",") ? t.substring(0, t.indexOf(',')) : t;
        ll = Repeaters.cityCenter(town);
        if (ll != null) return ll;
        throw new Exception("couldn't find \"" + t + "\"" + (online ? "" : " in the repeater list (try ROADS ONLINE or a grid square)"));
    }

    private void planTrip() {
        if (tripBusy) return;
        String from = prefs.getString(KEY_TRIP_FROM, ""), via = prefs.getString(KEY_TRIP_VIA, ""), to = prefs.getString(KEY_TRIP_TO, "");
        if (to.isEmpty()) {
            showMessage("Set where you're going (TO)", ALERT);
            return;
        }
        if (from.isEmpty() && !hasLoc()) {
            showMessage("Set FROM, or a search location", ALERT);
            return;
        }
        Set<String> bs = tripBands();
        if (bs.isEmpty()) {
            showMessage("Pick a ham band (2M, 220 or 70CM) in Bands", ALERT);
            return;
        }
        if (Repeaters.ham.isEmpty() && Repeaters.mine.isEmpty()) {
            showMessage("No repeater list loaded yet", ALERT);
            return;
        }
        final boolean online = tripOnline();
        final double hereLat = locLat(), hereLon = locLon();
        final String hereLabel = locLabel();
        final int reach = tripReach();
        final int free = freeSlots();
        final int max = free >= 0 ? Math.min(tripMax(), free) : tripMax();
        final List<Channel> radio = new ArrayList<>();
        synchronized (channels) {
            radio.addAll(channels);
        }
        tripBusy = true;
        showMessage("Planning " + (from.isEmpty() ? "here" : from) + " → " + to + "...", HOT);
        render(false);
        new Thread(() -> {
            String err = null;
            TripPlanner.Plan p = null;
            try {
                List<double[]> stops = new ArrayList<>();
                stops.add(from.isEmpty() ? new double[]{hereLat, hereLon} : findPlace(from, online));
                if (!via.isEmpty()) stops.add(findPlace(via, online));
                stops.add(findPlace(to, online));
                TripPlanner.Route rt = null;
                if (online) {
                    try {
                        rt = TripNet.route(stops);
                    } catch (Exception e) {
                        onLog("trip route: " + e.getMessage() + " (using straight lines)");
                        showMessage("No road route (" + e.getMessage() + "). Using straight lines.", ALERT);
                    }
                }
                if (rt == null) rt = TripPlanner.straight(stops);
                List<Repeater> pool = new ArrayList<>();
                for (Repeater r : Repeaters.ham) if (fitFor(r) != FIT_NO) pool.add(r);
                synchronized (Repeaters.mine) {
                    for (Repeater r : Repeaters.mine) if (r.hasLoc() && fitFor(r) != FIT_NO) pool.add(r);
                }
                p = TripPlanner.plan(rt, pool, radio, bs, reach, Math.max(0, max), 2, 10, this::tripName);
                p.stops = stops;
                p.from = from.isEmpty() ? hereLabel : from;
                p.to = to;
                p.via = via;
                onLog(String.format(Locale.US, "trip %s -> %s: %.0f mi, %d in radio, %d new, %d gaps", p.from, p.to, p.total,
                        p.inRadioCount(), p.newCount(), p.gaps.size()));
            } catch (Exception e) {
                err = e.getMessage();
                onLog("trip: " + e);
            }
            final TripPlanner.Plan done = p;
            final String fail = err;
            runOnUiThread(() -> {
                tripBusy = false;
                if (done != null) {
                    trip = done;
                    saveTrip();
                }
                if (fail != null) showMessage("Trip: " + fail, ALERT);
                else showMessage(done.newCount() + " new repeaters along " + miText(done.total), STN);
                render(false);
            });
        }).start();
    }

    /** Marks the kept new repeaters, names them, and remembers the driving order for the push. */
    private void markTrip(boolean thenPush) {
        TripPlanner.Plan p = trip;
        if (p == null || p.keptCount() == 0) {
            showMessage("Nothing new to mark", DIM);
            return;
        }
        Set<String> m = marks();
        List<String> order = new ArrayList<>();
        SharedPreferences.Editor ne = names.edit();
        for (TripPlanner.Pick pk : p.picks) {
            if (pk.inRadio || !pk.keep) continue;
            String k = pk.r.key();
            m.add(k);
            order.add(k);
            if (!Repeater.validName(names.getString(k, ""))) ne.putString(k, pk.name);
        }
        ne.apply();
        prefs.edit().putStringSet(KEY_MARKS, m).putString(KEY_TRIP_ORDER, String.join("\n", order)).apply();
        showMessage("Marked " + order.size() + " trip repeaters, in driving order", HOT);
        if (thenPush) go("push");
        else render(false);
    }

    // ================================================================ my repeaters

    private File mineFile() {
        return new File(getFilesDir(), "my_repeaters.json");
    }

    private void loadMine() {
        List<Repeater> out = new ArrayList<>();
        File f = mineFile();
        if (f.exists()) {
            try (InputStream in = new FileInputStream(f)) {
                org.json.JSONArray arr = new org.json.JSONArray(Repeaters.readAll(in));
                for (int i = 0; i < arr.length(); i++) {
                    org.json.JSONObject o = arr.getJSONObject(i);
                    Repeater r = new Repeater();
                    r.mine = true;
                    r.id = o.optString("id", String.valueOf(i));
                    r.call = o.optString("call", "");
                    r.city = o.optString("city", "");
                    r.mode = "FM";
                    r.outHz = o.optLong("out_hz", 0);
                    r.offHz = o.optLong("off_hz", 0);
                    r.txTone = o.optInt("tx_tone", 0);
                    r.rxTone = o.optInt("rx_tone", 0);
                    r.lat = o.has("lat") ? o.optDouble("lat", Double.NaN) : Double.NaN;
                    r.lon = o.has("lon") ? o.optDouble("lon", Double.NaN) : Double.NaN;
                    if (r.outHz > 0) out.add(r);
                }
            } catch (Exception e) {
                onLog("my repeaters: " + e);
            }
        }
        synchronized (Repeaters.mine) {
            Repeaters.mine.clear();
            Repeaters.mine.addAll(out);
        }
        importMine();
    }

    /**
     * Moving to a new install: a my_repeaters.json copied into the app's import folder
     * (Android/data/com.bubsgarage.pocketrepeater/files/import/) is merged in once, then deleted.
     */
    private void importMine() {
        File in = new File(getExternalFilesDir("import"), "my_repeaters.json");
        if (!in.exists()) return;
        int added = 0;
        try (InputStream is = new FileInputStream(in)) {
            org.json.JSONArray arr = new org.json.JSONArray(Repeaters.readAll(is));
            synchronized (Repeaters.mine) {
                Set<String> ids = new HashSet<>();
                for (Repeater r : Repeaters.mine) ids.add(r.id);
                for (int i = 0; i < arr.length(); i++) {
                    org.json.JSONObject o = arr.getJSONObject(i);
                    String id = o.optString("id", "imp" + i);
                    if (ids.contains(id)) continue;
                    Repeater r = new Repeater();
                    r.mine = true;
                    r.id = id;
                    r.call = o.optString("call", "");
                    r.city = o.optString("city", "");
                    r.mode = "FM";
                    r.outHz = o.optLong("out_hz", 0);
                    r.offHz = o.optLong("off_hz", 0);
                    r.txTone = o.optInt("tx_tone", 0);
                    r.rxTone = o.optInt("rx_tone", 0);
                    r.lat = o.has("lat") ? o.optDouble("lat", Double.NaN) : Double.NaN;
                    r.lon = o.has("lon") ? o.optDouble("lon", Double.NaN) : Double.NaN;
                    if (r.outHz > 0) {
                        Repeaters.mine.add(r);
                        added++;
                    }
                }
            }
            saveMine();
            //noinspection ResultOfMethodCallIgnored
            in.delete();
            onLog("imported " + added + " of My repeaters");
            if (added > 0) showMessage("Imported " + added + " of My repeaters", STN);
        } catch (Exception e) {
            onLog("import my repeaters: " + e);
        }
    }

    private void saveMine() {
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            synchronized (Repeaters.mine) {
                for (Repeater r : Repeaters.mine) {
                    org.json.JSONObject o = new org.json.JSONObject();
                    o.put("id", r.id);
                    o.put("call", r.call);
                    o.put("city", r.city);
                    o.put("out_hz", r.outHz);
                    o.put("off_hz", r.offHz);
                    o.put("tx_tone", r.txTone);
                    o.put("rx_tone", r.rxTone);
                    if (r.hasLoc()) {
                        o.put("lat", r.lat);
                        o.put("lon", r.lon);
                    }
                    arr.put(o);
                }
            }
            try (OutputStream out = new FileOutputStream(mineFile())) {
                out.write(arr.toString(1).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            showMessage("Couldn't save: " + e.getMessage(), ALERT);
        }
    }

    private void buildMine(List<TermView.Row> rows, List<TermView.Img> imgs) {
        List<Repeater> list;
        synchronized (Repeaters.mine) {
            list = new ArrayList<>(Repeaters.mine);
        }
        pageHeader(rows, imgs, "MY REPEATERS", list.size() + " typed in, saved on this phone");
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        c.add(button("Add a repeater", HOT, () -> openForm(null)));
        c.add(blank());
        if (list.isEmpty()) {
            para(c, "Add repeaters that aren't in HearHam's lists, or your own. With a location they show up in searches too.", DIM);
        } else {
            para(c, "Tap a repeater to mark it for pushing. Tap EDIT to change or delete it.", DIM);
            c.add(blank());
            Set<String> m = marks();
            for (int i = 0; i < list.size(); i++) {
                Repeater r = list.get(i);
                if (hasLoc() && r.hasLoc()) {
                    r.km = Geo.km(locLat(), locLon(), r.lat, r.lon);
                    r.bearing = Geo.bearing(locLat(), locLon(), r.lat, r.lon);
                } else {
                    r.km = Double.NaN;
                }
                if (i > 0) c.add(blank());
                addRepeaterRows(c, r, m, i);
                TermView.Row e = new TermView.Row().add("    " + pad(r.band() + (r.hasLoc() ? "" : " · no location"), 26), DIM, false)
                        .add("[EDIT]", SEC0, true);
                e.tap = col -> openForm(r);
                e.pressTok = SEC0;
                c.add(e);
            }
        }
        c.add(blank());
        frame(rows, c);
    }

    /** Opens the add/edit form on a copy, so Cancel leaves the saved one alone. */
    private void openForm(Repeater r) {
        openForm(r, -1);
    }

    /** slot >= 0: after saving, the new repeater also goes into that channel of the editor. */
    private void openForm(Repeater r, int slot) {
        formSlot = slot;
        Repeater f = new Repeater();
        f.mine = true;
        f.mode = "FM";
        f.lat = Double.NaN;
        f.lon = Double.NaN;
        if (r != null) {
            f.id = r.id;
            f.call = r.call;
            f.city = r.city;
            f.outHz = r.outHz;
            f.offHz = r.offHz;
            f.txTone = r.txTone;
            f.rxTone = r.rxTone;
            f.lat = r.lat;
            f.lon = r.lon;
        }
        form = f;
        formOffsetSet = r != null;
        go("editrep");
    }

    private TermView.Row formRow(String label, String value, int tok, Runnable action) {
        TermView.Row r = new TermView.Row().add(dots(label, 13) + " ", SEC0, false).add(fit(value, W - 14), tok, true);
        r.tap = col -> action.run();
        r.pressTok = SEC0;
        return r;
    }

    private void buildRepeaterForm(List<TermView.Row> rows, List<TermView.Img> imgs) {
        Repeater f = form;
        if (f == null) {
            buildMine(rows, imgs);
            return;
        }
        boolean existing = !f.id.isEmpty();
        pageHeader(rows, imgs, existing ? "EDIT REPEATER" : "ADD REPEATER",
                formSlot >= 0 ? "Saved to My repeaters + CH " + chNo(formSlot) : "Tap a line to fill it in");
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        c.add(formRow("Call / name", f.call.isEmpty() ? "tap to set" : f.call, f.call.isEmpty() ? DIM : HOT, () ->
                textDialog("CALL / NAME", "The repeater's callsign or a name. The first 10 characters go on the radio.", f.call, false, v -> {
                    f.call = v.trim().toUpperCase(Locale.US);
                    render(false);
                    return true;
                })));
        c.add(formRow("Output MHz", f.outHz > 0 ? f.freq() + "  (" + f.band() + ")" : "tap to set", f.outHz > 0 ? HOT : ALERT, () ->
                textDialog("OUTPUT FREQUENCY", "What the radio listens on, in MHz, e.g. 146.730 or 462.650.",
                        f.outHz > 0 ? f.freq() : "", false, v -> {
                            long hz = Repeaters.freqHz(v);
                            if (hz < 1_000_000) {
                                showMessage("Enter a frequency in MHz, like 146.730", ALERT);
                                return false;
                            }
                            f.outHz = hz;
                            if (!formOffsetSet) f.offHz = Repeaters.standardOffset(hz);
                            render(false);
                            return true;
                        })));
        String offText = f.outHz > 0 ? f.offset() + "  (TX " + String.format(Locale.US, "%.3f", f.txHz() / 1e6) + ")" : f.offset();
        c.add(formRow("Offset", offText, HOT, () ->
                textDialog("OFFSET", "In MHz: -0.6, +0.6, +5, -5, or 0 for simplex.",
                        f.offHz == 0 ? "0" : String.format(Locale.US, "%+.3f", f.offHz / 1e6), false, v -> {
                            long off = Repeaters.offsetHz(v.trim().isEmpty() ? "0" : v);
                            if (off == Long.MIN_VALUE || off == Long.MAX_VALUE || off == Long.MAX_VALUE - 1) {
                                showMessage("Enter the offset in MHz, like -0.6 or +5", ALERT);
                                return false;
                            }
                            f.offHz = off;
                            formOffsetSet = true;
                            render(false);
                            return true;
                        })));
        c.add(formRow("Tone (TX)", f.txTone == 0 ? "none" : f.tone(), f.txTone == 0 ? DIM : HOT, () -> toneDialog("TX TONE",
                "The tone the repeater needs to open: CTCSS like 100.0, or DCS like D023. Blank = none.", f.txTone, t -> f.txTone = t)));
        c.add(formRow("Tone (RX)", f.rxTone == 0 ? "none" : Channel.subAudio(f.rxTone), f.rxTone == 0 ? DIM : HOT, () -> toneDialog("RX TONE",
                "Only used when CONFIG > Tone squelch is on. Blank = same as the TX tone.", f.rxTone, t -> f.rxTone = t)));
        c.add(formRow("Town", f.city.isEmpty() ? "optional" : f.city, f.city.isEmpty() ? DIM : HOT, () ->
                textDialog("TOWN", "Where the repeater is (optional).", f.city, false, v -> {
                    f.city = v.trim();
                    render(false);
                    return true;
                })));
        c.add(formRow("Location", f.hasLoc() ? Geo.grid(f.lat, f.lon) + String.format(Locale.US, " %.3f,%.3f", f.lat, f.lon) : "none (optional)",
                f.hasLoc() ? HOT : DIM, this::formLocation));
        c.add(blank());
        para(c, "With a location it shows up in searches, sorted by distance. Without one it still lists under My repeaters, ready to mark.", DIM);
        c.add(blank());
        c.add(button("SAVE", HOT, this::saveForm));
        if (existing) c.add(button("Delete this repeater", ALERT, () -> confirm("Delete " + (f.call.isEmpty() ? "this repeater" : f.call) + "?", () -> {
            synchronized (Repeaters.mine) {
                Repeaters.mine.removeIf(x -> x.id.equals(f.id));
            }
            saveMine();
            Set<String> m = marks();
            m.remove(f.key());
            prefs.edit().putStringSet(KEY_MARKS, m).apply();
            form = null;
            onBackPressed();
            showMessage("Deleted", DIM);
        })));
        c.add(button("Cancel", DIM, () -> {
            form = null;
            formSlot = -1;
            onBackPressed();
        }));
        c.add(blank());
        frame(rows, c);
    }

    private void toneDialog(String title, String info, int cur, java.util.function.IntConsumer set) {
        textDialog(title, info, cur == 0 ? "" : Channel.subAudio(cur), false, v -> {
            String t = v.trim();
            if (t.isEmpty() || t.equalsIgnoreCase("none")) {
                set.accept(0);
                render(false);
                return true;
            }
            int code = Repeaters.toneCode(t);
            if (code == 0) {
                showMessage("Use a CTCSS tone like 100.0 or a DCS code like D023", ALERT);
                return false;
            }
            set.accept(code);
            render(false);
            return true;
        });
    }

    private void formLocation() {
        Repeater f = form;
        if (f == null) return;
        String[] opts = hasLoc()
                ? new String[]{"Use my search location (" + Geo.grid(locLat(), locLon()) + ")", "Enter grid square", "Enter lat/lon", "No location"}
                : new String[]{"Enter grid square", "Enter lat/lon", "No location"};
        int shift = hasLoc() ? 0 : 1;
        menuDialog("REPEATER LOCATION", "Where the repeater's antenna is. A grid square is close enough.", opts, -1, "CANCEL", which -> {
            switch (which + shift) {
                case 0:
                    f.lat = locLat();
                    f.lon = locLon();
                    render(false);
                    break;
                case 1:
                    textDialog("GRID SQUARE", "4 or 6 characters, e.g. DM13 or DM13jc.", "", false, v -> {
                        double[] ll = Geo.gridToLatLon(v);
                        if (ll == null) {
                            showMessage("That isn't a grid square", ALERT);
                            return false;
                        }
                        f.lat = ll[0];
                        f.lon = ll[1];
                        render(false);
                        return true;
                    });
                    break;
                case 2:
                    textDialog("LAT/LON", "Decimal degrees, e.g. 33.1434, -117.1661", "", false, v -> {
                        double[] ll = Geo.parseLatLon(v);
                        if (ll == null) {
                            showMessage("Use two numbers, like 33.14, -117.16", ALERT);
                            return false;
                        }
                        f.lat = ll[0];
                        f.lon = ll[1];
                        render(false);
                        return true;
                    });
                    break;
                default:
                    f.lat = Double.NaN;
                    f.lon = Double.NaN;
                    render(false);
            }
        });
    }

    private void saveForm() {
        Repeater f = form;
        if (f == null) return;
        if (f.outHz <= 0) {
            showMessage("Set the output frequency first", ALERT);
            return;
        }
        if (f.call.isEmpty()) f.call = "MY RPTR";
        boolean isNew = f.id.isEmpty();
        if (isNew) f.id = String.valueOf(System.currentTimeMillis());
        synchronized (Repeaters.mine) {
            Repeaters.mine.removeIf(x -> x.id.equals(f.id));
            Repeaters.mine.add(f);
        }
        saveMine();
        int slot = formSlot;
        formSlot = -1;
        boolean intoSlot = slot >= 0 && draft != null && slot < draft.size();
        if (isNew && !intoSlot) {      // new ones start marked, ready to push
            Set<String> m = marks();
            m.add(f.key());
            prefs.edit().putStringSet(KEY_MARKS, m).apply();
        }
        form = null;
        onBackPressed();
        if (intoSlot) placeRepeater(slot, f);
        else showMessage("Saved " + f.call + (isNew ? " · marked for pushing" : ""), STN);
    }

    // ================================================================ lists

    private void loadLists() {
        listsLoading = true;
        loader.execute(() -> {
            try {
                File f = new File(getFilesDir(), "hearham.json");
                if (f.exists()) {
                    try (InputStream in = new FileInputStream(f)) {
                        Repeaters.loadHam(in, "downloaded " + new SimpleDateFormat("MMM d yyyy", Locale.US).format(new Date(f.lastModified())));
                    }
                } else {
                    try (InputStream in = getAssets().open("hearham.json")) {
                        Repeaters.loadHam(in, "built in");
                    } catch (Exception e) {
                        onLog("no built-in ham list");
                    }
                }
                Repeaters.clearGmrs();
                // GMRS: only the built-in myGMRS list (it updates with the app). Old HearHam GMRS downloads are removed.
                File gdir = new File(getFilesDir(), "gmrs");
                File[] old = gdir.listFiles();
                if (old != null) for (File gf : old) //noinspection ResultOfMethodCallIgnored
                    gf.delete();
                //noinspection ResultOfMethodCallIgnored
                gdir.delete();
                try (InputStream in = getAssets().open("gmrs/mygmrs.csv")) {
                    Repeaters.addGmrsCsv(in, "myGMRS");
                } catch (Exception e) {
                    onLog("gmrs list: " + e);
                }
                loadWinlink();
                Repeaters.applySpots(spots.getAll());
                rematchFavs();
                loadTrip();
                onLog("lists: " + Repeaters.ham.size() + " ham (" + Repeaters.hamSkipped + " skipped), "
                        + Repeaters.gmrs.size() + " GMRS (" + Repeaters.gmrsSkipped + " skipped)");
            } catch (Exception e) {
                onLog("list load error: " + e);
            } finally {
                listsLoading = false;
                listVersion++;
                refresh();
            }
        });
    }

    private void downloadLists() {
        if (listsLoading) {
            showMessage("Lists are busy loading", HOT);
            return;
        }
        listsLoading = true;
        showMessage("Downloading the ham list from HearHam...", HOT);
        refresh();
        loader.execute(() -> {
            String result;
            try {
                File tmp = new File(getFilesDir(), "hearham.json.tmp");
                fetch(HAM_URL, tmp);
                int before = Repeaters.ham.size();
                try (InputStream in = new FileInputStream(tmp)) {
                    Repeaters.loadHam(in, "check");
                }
                if (Repeaters.ham.size() < 100) {
                    //noinspection ResultOfMethodCallIgnored
                    tmp.delete();
                    result = "Download looked wrong (" + Repeaters.ham.size() + " repeaters). Kept the old list.";
                    onLog(result + " Fields: " + Repeaters.hamFields);
                } else {
                    File dst = new File(getFilesDir(), "hearham.json");
                    //noinspection ResultOfMethodCallIgnored
                    tmp.renameTo(dst);
                    result = String.format(Locale.US, "Ham list: %,d repeaters (was %,d)", Repeaters.ham.size(), before);
                }
            } catch (Exception e) {
                result = "Download failed: " + e.getMessage();
                onLog(result);
            }
            String wl = downloadWinlink();
            listsLoading = false;
            showMessage(result + " · " + wl, result.startsWith("Download") || wl.contains("failed") ? ALERT : STN);
            loadLists();
        });
    }

    private static void fetch(String url, File out) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
        c.setRequestProperty("User-Agent", "PocketRepeater (Hamer Radio Labs)");
        c.setInstanceFollowRedirects(true);
        int code = c.getResponseCode();
        if (code != 200) throw new Exception("HTTP " + code);
        try (InputStream in = c.getInputStream(); OutputStream o = new FileOutputStream(out)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        } finally {
            c.disconnect();
        }
    }

    // ================================================================ log

    private void buildLog(List<TermView.Row> rows, List<TermView.Img> imgs) {
        pageHeader(rows, imgs, "LOG", "Radio traffic and errors");
        List<TermView.Row> c = new ArrayList<>();
        c.add(blank());
        c.add(button("Copy log", HOT, () -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            synchronized (log) {
                cm.setPrimaryClip(ClipData.newPlainText("PocketRepeater log", log.toString()));
            }
            showMessage("Log copied", HOT);
        }));
        c.add(button("Clear log", SEC0, () -> {
            synchronized (log) {
                log.setLength(0);
            }
            render(false);
        }));
        c.add(blank());
        String[] lines;
        synchronized (log) {
            lines = log.toString().split("\n");
        }
        int from = Math.max(0, lines.length - 300);
        for (int i = from; i < lines.length; i++) {
            if (lines[i].isEmpty()) continue;
            boolean bad = lines[i].contains("MISMATCH") || lines[i].contains("error") || lines[i].contains("fail");
            for (String w : wrap(lines[i], W)) c.add(text(w, bad ? ALERT : lines[i].contains(" TX ") ? SUB : DIM));
        }
        c.add(blank());
        frame(rows, c);
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            showMessage(url, HOT);
        }
    }

    // ================================================================ updates

    /** Newest version on GitHub if it's newer than this one, else "". */
    private String updateVersion() {
        String v = prefs.getString(KEY_UPD_VER, "");
        return !v.isEmpty() && UpdateCheck.isNewer(v, versionName()) ? v : "";
    }

    /** Asks GitHub in the background. Manual checks report every result; daily ones stay quiet unless there's news. */
    private void checkForUpdates(boolean manual) {
        if (updChecking) return;
        updChecking = true;
        if (manual) { showMessage("Checking GitHub for updates…", HOT); render(false); }
        final String ua = "PocketRepeater/" + versionName() + " (Android)";
        new Thread(() -> {
            UpdateCheck.Release r = null;
            String err = null;
            try {
                r = UpdateCheck.fetchLatest(REPO, ua);
            } catch (Exception e) {
                err = e.getMessage() == null ? "no internet?" : e.getMessage();
            }
            final UpdateCheck.Release rel = r;
            final String error = err;
            runOnUiThread(() -> {
                updChecking = false;
                if (isFinishing() || isDestroyed()) return;
                if (rel != null) {
                    boolean wasNew = !updateVersion().equals(rel.version) || updateVersion().isEmpty();
                    prefs.edit().putLong(KEY_UPD_LAST, System.currentTimeMillis())
                            .putString(KEY_UPD_VER, rel.version).putString(KEY_UPD_APK, rel.apkUrl)
                            .putString(KEY_UPD_PAGE, rel.page).putString(KEY_UPD_NOTES, rel.notes).apply();
                    if (!updateVersion().isEmpty()) {
                        if (manual || wasNew) showMessage("PocketRepeater v" + rel.version + " is out: CONFIG 9", ALERT);
                        if (manual && !screen.equals("update")) { go("update"); return; }
                    } else if (manual) {
                        showMessage("You're up to date (v" + versionName() + ")", HOT);
                    }
                } else if (manual) {
                    showMessage("Couldn't check: " + error, ALERT);
                }
                if (!booting) render(false);
            });
        }, "update-check").start();
    }

    /** Download / progress / install rows for the update page. */
    private void addDownloadRows(List<TermView.Row> c, String v, String apk) {
        boolean same = v.equals(dlVer);
        if (dlState == DL_RUNNING && same) {
            int pct = dlTotal > 0 ? (int) Math.min(100, dlDone * 100 / dlTotal) : -1;
            c.add(new TermView.Row().add("Downloading v" + v + "  ", SEC0)
                    .add(pct >= 0 ? pct + "%" : UpdateDownload.size(dlDone), HOT, true).noPress());
            int bw = W - 2, fill = pct >= 0 ? pct * bw / 100 : 0;
            c.add(new TermView.Row().add(rep('█', fill), HOT).add(rep('─', bw - fill), DIM).noPress());
            if (dlTotal > 0) c.add(new TermView.Row()
                    .add(UpdateDownload.size(dlDone) + " of " + UpdateDownload.size(dlTotal), SUB).noPress());
            c.add(new TermView.Row().noPress());
            c.add(button("Cancel download", DIM, () -> {
                if (dlCancel != null) dlCancel.set(true);
            }));
        } else if (dlState == DL_READY && same) {
            c.add(button("Install v" + v, HOT, this::installUpdate));
        } else {
            boolean failed = dlState == DL_FAILED && same;
            if (failed) {
                addWrapped(c, "Download failed: " + dlError, "! ", ALERT, ALERT, true);
                c.add(new TermView.Row().noPress());
            }
            c.add(button((failed ? "Try again: " : "") + "Download & install v" + v, HOT,
                    () -> startUpdateDownload(v, apk)));
            if (failed) c.add(button("Download in the browser instead", SEC0, () -> {
                showMessage("When it's downloaded, open it and tap Update", HOT);
                openUrl(prefs.getString(KEY_UPD_APK, apk));
            }));
        }
    }

    private void clearUpdateFiles() {
        File[] old = UpdateProvider.dir(this).listFiles();
        if (old != null) for (File f : old) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    /** Downloads the update APK into the app's own storage, then opens Android's installer. */
    private void startUpdateDownload(String ver, String url) {
        if (dlState == DL_RUNNING) return;
        clearUpdateFiles();
        File dir = UpdateProvider.dir(this);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        final File dest = new File(dir, "PocketRepeater-" + ver + ".apk");
        final AtomicBoolean cancel = new AtomicBoolean(false);
        dlVer = ver;
        dlDone = 0;
        dlTotal = -1;
        dlError = "";
        dlFile = dest;
        dlCancel = cancel;
        dlState = DL_RUNNING;
        showMessage("Downloading PocketRepeater v" + ver + "…", HOT);
        render(false);
        final String ua = "PocketRepeater/" + versionName() + " (Android)";
        new Thread(() -> {
            String err = null;
            try {
                // Ask GitHub again first: the saved link goes stale if the release's file is renamed.
                String link = url;
                try {
                    UpdateCheck.Release r = UpdateCheck.fetchLatest(REPO, ua);
                    if (r.version.equals(ver) && !r.apkUrl.isEmpty()) {
                        link = r.apkUrl;
                        final String fresh = link;
                        runOnUiThread(() -> prefs.edit().putString(KEY_UPD_APK, fresh).apply());
                    }
                } catch (IOException ignored) {
                    // carry on with the saved link
                }
                UpdateDownload.download(link, dest, ua, (done, total) -> runOnUiThread(() -> {
                    if (dlCancel != cancel) return;
                    dlDone = done;
                    dlTotal = total;
                    long now = System.currentTimeMillis();
                    if (screen.equals("update") && now - dlLastDraw > 250) {
                        dlLastDraw = now;
                        render(false);
                    }
                }), cancel);
                err = checkApk(dest);
            } catch (IOException e) {
                err = e.getMessage() == null ? "no internet?" : e.getMessage();
            }
            final String error = err;
            runOnUiThread(() -> {
                if (dlCancel != cancel) return;
                if (cancel.get()) {
                    dlState = DL_IDLE;
                    //noinspection ResultOfMethodCallIgnored
                    dest.delete();
                    showMessage("Download cancelled", DIM);
                } else if (error != null) {
                    dlState = DL_FAILED;
                    dlError = error;
                    //noinspection ResultOfMethodCallIgnored
                    dest.delete();
                    showMessage("Update download failed", ALERT);
                } else {
                    dlState = DL_READY;
                    installUpdate();
                }
                if (!isFinishing() && !booting) render(false);
            });
        }, "update-download").start();
    }

    /** Makes sure the download really is a newer PocketRepeater before offering it. Returns a problem, or null. */
    private String checkApk(File f) {
        PackageInfo pi = getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
        if (pi == null) return "the file isn't a working app";
        if (!getPackageName().equals(pi.packageName)) return "the file isn't PocketRepeater";
        String v = pi.versionName == null ? "" : pi.versionName;
        if (!UpdateCheck.isNewer(v, versionName())) return "the file (v" + v + ") isn't newer than this one";
        return null;
    }

    /** Hands the downloaded APK to Android's installer, asking for install permission first if needed. */
    private void installUpdate() {
        if (dlFile == null || !dlFile.exists()) {
            dlState = DL_IDLE;
            showMessage("The download is gone. Download it again.", ALERT);
            render(false);
            return;
        }
        if (!getPackageManager().canRequestPackageInstalls()) {
            installPending = true;
            showMessage("Turn on Allow from this source, then come back", ALERT);
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                showMessage("Allow PocketRepeater to install apps in Android Settings", ALERT);
            }
            return;
        }
        installPending = false;
        try {
            Uri uri = UpdateProvider.uriFor(this, dlFile);
            Intent i = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, UpdateProvider.MIME)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            showMessage("Tap Update to install v" + dlVer, HOT);
            startActivity(i);
        } catch (Exception e) {
            dlState = DL_FAILED;
            dlError = "couldn't open Android's installer";
            render(false);
        }
    }

    private void buildUpdate(List<TermView.Row> rows, List<TermView.Img> imgs) {
        String v = updateVersion();
        pageHeader(rows, imgs, "UPDATE", v.isEmpty() ? "You have the newest version"
                : "v" + v + " is out · you have v" + versionName());
        List<TermView.Row> c = new ArrayList<>();
        c.add(new TermView.Row().noPress());
        if (v.isEmpty()) {
            c.add(new TermView.Row().add("PocketRepeater v" + versionName() + " is the latest release.", SEC0).noPress());
            c.add(new TermView.Row().noPress());
            c.add(button("Check again", HOT, () -> checkForUpdates(true)));
        } else {
            final String apk = prefs.getString(KEY_UPD_APK, ""), page = prefs.getString(KEY_UPD_PAGE, "");
            if (!apk.isEmpty()) addDownloadRows(c, v, apk);
            c.add(button("Release page on GitHub", SEC0, () -> openUrl(page.isEmpty()
                    ? "https://github.com/" + REPO + "/releases/latest" : page)));
            final String ver = v;
            c.add(button("Not now", DIM, () -> {
                prefs.edit().putString(KEY_UPD_SKIP, ver).apply();
                onBackPressed();
            }));
            c.add(new TermView.Row().noPress());
            addWrapped(c, "Your settings, marks, backups and repeaters stay put: the new version installs over this one.",
                    "· ", HOT, SUB, false);
            addWrapped(c, "The first time, Android asks you to allow PocketRepeater to install apps. Turn on "
                    + "Allow from this source, then come back.", "· ", HOT, SUB, false);
            String notes = prefs.getString(KEY_UPD_NOTES, "");
            if (!notes.isEmpty()) {
                c.add(new TermView.Row().noPress());
                c.add(new TermView.Row().add("WHAT'S NEW", HOT, true).noPress());
                for (String l : notes.split("\n")) {
                    l = l.replace("**", "").replace("`", "").trim();
                    if (l.isEmpty()) continue;
                    if (l.startsWith("#")) c.add(new TermView.Row().add(fit(l.replaceAll("^#+\\s*", ""), W), SUB, true).noPress());
                    else if (l.startsWith("- ") || l.startsWith("* ")) addWrapped(c, l.substring(2), "· ", HOT, SEC0, false);
                    else for (String w : wrap(l, W)) c.add(new TermView.Row().add(w, SEC0).noPress());
                }
            }
        }
        c.add(new TermView.Row().noPress());
        for (TermView.Row r : c) if (r.tap == null) r.noPress();
        frame(rows, c);
    }

    // ---------------------------------------------------------------- dialogs

    interface TextResult {
        /** Return false to keep the dialog open. */
        boolean onSave(String value);
    }

    /** HRL-style text dialog (same look as PocketPacket's). */
    private void textDialog(String title, String info, String initial, boolean multiline, TextResult result) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(Color.BLACK);
        int p = dp(8);
        box.setPadding(p, p, p, p);

        TermView top = new TermView(this, regular, bold);
        List<TermView.Row> tr = new ArrayList<>();
        tr.add(new TermView.Row().add("╭─ " + title + " " + rep('─', Math.max(0, COLS - title.length() - 5)) + "╮", SEC0));
        for (String w : wrap(info, COLS - 4)) {
            tr.add(new TermView.Row().add("│ ", SEC0).add(pad(w, COLS - 4), SEC0, false).add(" │", SEC0));
        }
        tr.add(new TermView.Row().add("╰" + rep('─', COLS - 2) + "╯", SEC0));
        top.setTheme(theme, false);
        top.setContent(tr, null);
        box.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        final EditText edit = new EditText(this);
        edit.setTypeface(bold);
        edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, multiline ? 15 : 20);
        edit.setTextColor(theme.color(HOT));
        edit.setHintTextColor(theme.color(DIM));
        int type = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;   // no autocorrect on callsigns and grids
        if (multiline) type |= InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        edit.setInputType(type);
        if (multiline) {
            edit.setMinLines(6);
            edit.setMaxLines(12);
            edit.setGravity(android.view.Gravity.TOP);
        } else {
            edit.setSingleLine(true);
        }
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.BLACK);
        bg.setStroke(dp(2), theme.color(SEC0));
        edit.setBackground(bg);
        edit.setPadding(dp(12), dp(10), dp(12), dp(10));
        edit.setText(initial);
        edit.setSelection(edit.getText().length());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(4), dp(10), dp(4), dp(10));
        box.addView(edit, lp);

        TermView buttons = new TermView(this, regular, bold);
        List<TermView.Row> br = new ArrayList<>();
        TermView.Row save = new TermView.Row().add(" ► ", HOT).add("[ SAVE ]", HOT);
        save.tap = c -> {
            String v = edit.getText().toString();
            if (!multiline) v = v.trim();
            if (result.onSave(v)) d.dismiss();
        };
        TermView.Row clear = new TermView.Row().add(" ► ", HOT).add("[ CLEAR ]", SEC0);
        clear.tap = c -> edit.setText("");
        TermView.Row cancel = new TermView.Row().add(" ► ", HOT).add("[ CANCEL ]", DIM);
        cancel.tap = c -> d.dismiss();
        br.add(save);
        br.add(clear);
        br.add(cancel);
        buttons.setTheme(theme, false);
        buttons.setContent(br, null);
        box.addView(buttons, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        d.show();
        edit.requestFocus();
    }

    /** Yes/no question in the HRL style. */
    private void confirm(String q, Runnable yes) {
        menuDialog("CONFIRM", q, new String[]{"YES"}, -1, "NO", which -> yes.run());
    }

    /**
     * HRL-style pick list: a rounded box drawn on the 44-column grid, one tappable row per option,
     * and a cancel row. {@code current} gets a ► marker (-1 for none).
     */
    private void menuDialog(String title, String info, String[] options, int current, String cancelLabel,
                            java.util.function.IntConsumer pick) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setCanceledOnTouchOutside(true);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(Color.BLACK);
        int p = dp(8);
        box.setPadding(p, p, p, p);

        int inner = COLS - 4;
        String t = fit(title, COLS - 6);
        List<TermView.Row> rows = new ArrayList<>();
        rows.add(new TermView.Row().add("╭─ ", SEC0).add(t, HOT, true)
                .add(" " + rep('─', Math.max(0, COLS - t.length() - 5)) + "╮", SEC0).noPress());
        if (info != null && !info.isEmpty()) {
            rows.add(boxRow(new TermView.Row()));
            for (String w : wrap(info, inner)) rows.add(boxRow(new TermView.Row().add(w, SUB, false)));
        }
        rows.add(boxRow(new TermView.Row()));
        for (int i = 0; i < options.length; i++) {
            final int which = i;
            boolean cur = i == current;
            TermView.Row r = boxRow(new TermView.Row().add(cur ? "► " : "  ", HOT)
                    .add("[ " + fit(options[i], inner - 6) + " ]", cur ? HOT : HrlTheme.sec(i), true));
            r.tap = col -> {
                d.dismiss();
                pick.accept(which);
            };
            r.pressFrom = 1;
            r.pressTo = COLS - 1;
            r.pressTok = SEC0;
            rows.add(r);
            rows.add(boxRow(new TermView.Row()));
        }
        TermView.Row cancel = boxRow(new TermView.Row().add("  ", DIM).add("[ " + cancelLabel + " ]", DIM, true));
        cancel.tap = col -> d.dismiss();
        cancel.pressFrom = 1;
        cancel.pressTo = COLS - 1;
        cancel.pressTok = DIM;
        rows.add(cancel);
        rows.add(boxRow(new TermView.Row()));
        rows.add(new TermView.Row().add("╰" + rep('─', COLS - 2) + "╯", SEC0).noPress());

        TermView tv = new TermView(this, regular, bold);
        tv.setTheme(theme, crt);
        tv.setContent(rows, null);
        box.addView(tv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    /** Puts content between the box's side lines: "│ content      │". */
    private static TermView.Row boxRow(TermView.Row content) {
        TermView.Row r = new TermView.Row().add("│ ", SEC0);
        r.spans.addAll(content.spans);
        r.add(spaces(Math.max(0, COLS - 3 - content.length())), SEC0).add("│", SEC0);
        r.noPress();
        return r;
    }

    // ---------------------------------------------------------------- help pages

    private static String[] helpPage(String id) {
        switch (id) {
            case "trip":
                return new String[]{
                        "# TRIP PLANNER",
                        "Picks the repeaters you'll most likely reach along a drive, from Go Bag Command's planner.",
                        "",
                        "1. FROM, VIA, TO: a town, a grid square or lat/lon. Leave FROM blank to start at your search location.",
                        "2. Bands come from FIND > Bands. REACH is how far a 2 m repeater carries; 70 cm and 220 count a bit less.",
                        "3. Plan. It covers each stretch of road with two repeaters where it can, counts what's already in the radio, and adds the fewest new ones.",
                        "4. Tap a new repeater to leave it out. Then Mark and push: they go in driving order, with names like PALOMAR 2M.",
                        "",
                        "- ROADS ONLINE follows the real roads (OpenStreetMap / OSRM) and finds towns anywhere. It needs internet while planning only.",
                        "- ROADS STRAIGHT works offline: straight lines between your stops, and towns from the repeater list.",
                        "- MAP: Show it on the map draws the route with A (start), + (stop) and B (end). Your repeaters are numbered in driving order; others near the road are dim.",
                        "- Tap a pin on that map to add it to the trip or leave it out. The list and the map always match.",
                        "- A dashed stretch in the alert color has no repeater in your plan reaching it.",
                        "- SAVE on the trip's map keeps the map and terrain along the route for use with no signal. The trip itself is kept when the app closes.",
                        "- Read the radio first, so it knows what's already in the group and doesn't add those twice.",
                        "- Gaps list stretches with nothing listed, and stretches the plan couldn't cover within the limit.",
                        "",
                        "! Coverage is a guess from straight-line distance, not terrain. Mountains block more than this knows.",
                };
            case "maps":
                return new String[]{
                        "# MAPS & LINE OF SIGHT",
                        "FIND > Repeater map shows every repeater that passes your band and FM only filters. The search radius doesn't matter here.",
                        "",
                        "- MOVE: drag, pinch, double-tap, or use + and -. The third button goes back to your location.",
                        "- HAM, GMRS, BOTH pick what to show. A number is a group: tap it to spread it out, or to get a list if they share one spot.",
                        "- SHAPES: a dot is a ham repeater, a diamond is a GMRS repeater, an envelope is a Winlink access point. A gold star: a favorite.",
                        "- PINS: the color is the band (Winlink has its own color). A ring means marked. A white square means it's in the radio. Square corners mean a channel in the radio has the same frequencies and tone, but another name.",
                        "- A hollow pin is only placed at its town's center. All myGMRS repeaters are.",
                        "- Tap a pin for its details, to mark it, or to check line of sight.",
                        "",
                        "# WINLINK ACCESS POINTS",
                        "The envelopes are Winlink's VHF/UHF packet 1200 gateways (RMS), the ones a handheld and PocketPacket can use.",
                        "- They come from the Winlink gateway status list that the Pat project keeps on GitHub. One comes with the app; "
                                + "CONFIG > Update ham list, or MENU > Winlink list > Get the newest list, downloads a newer one when there is one.",
                        "- MENU > Winlink list shows the date of the list. Gateways come and go, so a listed one may be off the air.",
                        "- DETAILS shows its grid square, hours, when it last reported in, and the sysop's comment.",
                        "- Mark one and push it like a repeater: it goes in as a simplex channel named with its call sign, ready for PocketPacket.",
                        "- Your own list: MENU > Winlink list > Add my own list file (Pat's rmslist, or a CSV with call sign, grid and frequency). It adds to Winlink's.",
                        "- MENU > Winlink access points turns them on and off.",
                        "",
                        "# FAVORITES",
                        "- ★ on a pin is a favorite. Tap a pin, then ☆ FAV, to star it. In a list, tap the ☆ beside the call sign; on DETAILS, Make it a favorite.",
                        "- MENU > Favorites only shows just your favorites on the map and in REPEATERS, however far away. FIND > Favorites lists them all.",
                        "- Favorites aren't marks. FIND > Favorites > Mark all marks them in one go, ready to push.",
                        "- They stay when the lists update. If a listing changes (a town renamed, say), the app finds it again by call sign and frequency.",
                        "",
                        "# LINE OF SIGHT",
                        "Shows whether the ground blocks the path between you and a repeater.",
                        "- CLEAR: nothing in the way. BORDERLINE: it clears the ground, but only just. BLOCKED: a hill is in the way.",
                        "- YOU is your search location, the phone's GPS, or a place you type. YOURS is your antenna's height: about 5 ft for a handheld.",
                        "- THEIRS is the repeater's antenna. Few listings give it, so it's usually a guess of 50 ft. Change it for one repeater or for all.",
                        "- SPOT: if a location is rough, set the exact spot. Without it the answer can be badly wrong.",
                        "- It allows for the earth's curve, and for the room a signal needs at that frequency.",
                        "! It's an estimate from the bare ground. Trees and buildings aren't counted, and the height data has errors.",
                        "",
                        "# COVERAGE",
                        "Shades the area a repeater should reach: tap a pin, DETAILS, then Show coverage.",
                        "- LIKELY (solid): the ground leaves a clear path. MAYBE (stripes): the path is tight, or only a small rise is in the way. No shading: a hill or the earth's curve blocks it. Dots: no terrain for that part.",
                        "- It uses the repeater's antenna height, yours, the frequency and the earth's curve. If the height is a guess, it says so.",
                        "- GMRS repeaters are only placed at their town's center. Set the exact spot first, or the shading may be well off.",
                        "- Behind several hills it's stricter than line of sight, which looks at the worst one only.",
                        "- With no signal it uses the terrain saved on the phone, and says how much is missing.",
                        "! It's an estimate. It doesn't count trees or buildings, and it doesn't know how strong the repeater is.",
                        "",
                        "# WITH NO INTERNET",
                        "Pins, trips and distances always work. For the map and the ground heights, save them first:",
                        "1. Put the area on the screen, then MENU > Save this area. For a trip, use SAVE on its map.",
                        "2. ROADS has main roads and towns and stays small. STREETS has every road. TERRAIN is for line of sight and coverage.",
                        "3. Check the size and download. Keep the app open while it runs.",
                        "- A big area takes several downloads: the free map server allows 3,000 tiles and 50 MB in each, and you start each one.",
                        "- CONFIG > Offline maps shows what's saved, how much space it uses, and deletes it.",
                        "- Places you've looked at also stay on the phone for a while.",
                        "",
                        "Map: OpenFreeMap, © OpenMapTiles, data from OpenStreetMap. " + MapSource.TERRAIN_CREDIT + ".",
                };
            case "sats":
                return new String[]{
                        "# FM SATELLITES",
                        "RADIO > Channels > Add ready-made channels > FM satellites & ISS. From AMSAT's FM Satellite Frequency "
                                + "Summary of " + StandardChannels.SAT_LIST_DATE + " (amsat.org). Satellites AMSAT lists as failing, unreliable "
                                + "or without a schedule are left out. Check status.amsat.org before a pass: satellites change.",
                        "",
                        "- A pass lasts about 10 minutes. Use a pass app (Heavens-Above, AmsatDroid, Look4Sat) to know when and where to look.",
                        "- Each satellite has 5 channels: SO50 1 to SO50 5. They receive on 70 cm a little off the listed frequency, "
                                + "because the satellite is moving: higher while it comes toward you, lower as it goes away (Doppler).",
                        "1. Start on 1 when it rises.",
                        "2. Step to the next channel when the voices get scratchy or drop out: about 2 as it climbs, 3 near the top of the pass, "
                                + "4 as it goes down, 5 as it sets.",
                        "3. Only step forward. A high pass moves through them faster; a low one may only need 2 to 4.",
                        "- AO-91 is the other way round: it receives you on 70 cm, so its channels change what you transmit. Step the same way. "
                                + "AMSAT lists it for daylight passes only (its battery).",
                        "- SO-50: key up on SO50 ARM for 2 seconds (74.4 tone) to turn it on, then use SO50 1-5 with 67.0.",
                        "- ISS VOICE is receive only: school contacts and SSTV events.",
                        "- Tones are in the channels. 2 m transmit doesn't need steps: the shift there is small.",
                        "- Listen first. Keep it short: call sign and grid square. Don't call over others.",
                        "- A handheld works with a small beam (an Arrow-type yagi) better than its own antenna. Point it, and turn it to get the signal back.",
                        "- Your radio can't listen while it transmits, so you won't hear yourself. Earphones help.",
                        "",
                        "# RADIOS",
                        "- UV-Pro and the ham UV-5R Mini store a different receive and transmit band in one channel, so these work as they are.",
                        "- The GMRS UV-5G Mini can only transmit on GMRS: the set goes in receive only there, so you can listen but not talk.",
                        "! Transmitting to satellites needs a ham license (Technician or higher).",
                };
            case "about":
                return new String[]{
                        "# ABOUT",
                        "PocketRepeater · Hamer Radio Labs, from Bub's Garage.",
                        "",
                        "- Bluetooth protocol documented by Kyle Husmann's benlink and Ylian Saint-Hilaire's HTCommander (both Apache-2.0).",
                        "- Ham repeater data from HearHam.com, which offers its list free for apps. GMRS repeater data from myGMRS.com, used with permission. Fix listings at the source.",
                        "- Maps: OpenFreeMap © OpenMapTiles, data from OpenStreetMap contributors (ODbL). Place names and routes: Nominatim and OSRM.",
                        "- " + MapSource.TERRAIN_CREDIT + ". Served as AWS Terrain Tiles.",
                        "- Ready-made channels checked against the FCC (47 CFR 95), the National Weather Service, the U.S. Coast Guard Navigation Center and ARRL's band plan. FM satellites from AMSAT's frequency summary.",
                        "- Winlink access points: Winlink gateway status data, from the copy the Pat project (la5nta/pat, MIT) keeps on GitHub.",
                        "- CHIRP files are read from CHIRP's published description of their columns (chirpmyradio.com). No CHIRP code is included.",
                        "- Line of sight and coverage use published radio math: ITU-R P.530 and P.526.",
                        "- Not affiliated with BTECH, Benshi, Vero, Radioddity or CHIRP.",
                        "",
                        "! Use at your own risk. Keep a backup: the app makes one every time it reads the radio.",
                };
            default:
                return new String[]{
                        "# HOW IT WORKS",
                        "1. CONNECT: RADIO > Connect radio. Close the BTECH app first. The app reads every channel in the radio's current group and saves a backup.",
                        "2. LOCATION: FIND > Search > Location. Phone GPS, a grid square, lat/lon, or a town from the list.",
                        "3. SEARCH: FIND > Search. Pick HAM or GMRS, the bands and a radius, then GO. Nearest first, with distance and direction.",
                        "- MAP: FIND > Repeater map. See the Maps help page.",
                        "- RADAR: FIND > Radar shows the repeaters around you by distance and direction, colored by band. "
                                + "Tap a blip to see it and mark it; CLOSER and FARTHER change the range.",
                        "- DETAILS: tap [i] on any repeater in a list for everything about it, line of sight, and setting its exact spot.",
                        "4. MARK: tap repeaters to mark them [x]. Marks are kept until you unmark them.",
                        "5. NAME: on the Marked or Push screen, tap a repeater's name to rename it (up to 10 characters). Blank uses the callsign.",
                        "6. PUSH: Push marked to radio. Pick the first channel; they fill in order, nearest first.",
                        "",
                        "- BACKUPS: RADIO > Create a backup saves the whole radio any time, and can copy it to a file. Restore a backup puts it back.",
                        "- Before writing, the radio is read again and backed up. Every channel is read back to check it.",
                        "- Writing stays off until the encoder check passes: the app must rebuild every channel it read byte for byte.",
                        "- Repeaters the radio can't tune are marked [NOT ON RADIO] and left out. Channels the radio has locked (like a GMRS radio's built-in channels) are skipped.",
                        "- GROUPS: RADIO > Channel groups switches the radio between its 6 groups and names them (10 characters). Pick the group before pushing.",
                        "- REARRANGE: RADIO > Channels > Rearrange. Tap ▲ ▼ to move a channel, or its name to move it further, swap, rename or clear it. Then write: only changed channels are written.",
                        "- NAMES: on the Push page, Names picks callsign, AUTO (town + band, like ESCNDDO 2M or SMARCOS 70) or no name. A name you type for a repeater always wins.",
                        "- READY-MADE: RADIO > Channels > Add ready-made channels has NOAA weather, ham calling, MURS, marine, FRS/GMRS and FM satellites. Take a whole set or tick single channels. They go in the first empty slots of the group you pick; ones already in the radio are skipped.",
                        "- Weather is receive only. Marine goes in with transmit on at low power (except 15 and the Coast Guard and government channels); the marine operator channels 20, 24-28 and 84-86 transmit on the ship side. MURS goes in with transmit on at high power; the FCC's MURS limit is 2 watts, so set Low with Edit to stay under it.",
                        "- CHIRP: RADIO > Channels > Import a CHIRP CSV shows every channel in the file before anything is written. Tap a name to rename it or turn its transmit off. What the radio can't use is listed at the end, with the reason.",
                        "- In a CHIRP import, ! means it would transmit outside the ham bands. Power goes to the nearest of high, medium or low, and long names are shortened to 10 characters.",
                        "- REPEATS: Look for repeats in all groups reads the other groups too, then comes back. Without it, only the group you're on is checked.",
                        "- SELECT: RADIO > Channels > Rearrange / edit > Select channels ticks several at once, then clears, moves or sets the power of them together. Select range ticks everything between the first and last ticked.",
                        "- EDIT: tap a channel's name, then Edit, to change its name, frequencies, tones, tone squelch, power, bandwidth or scan. "
                                + "New channels go in at high power with tone squelch off; RADIO > Channels > Set power for all switches a whole group.",
                        "- The repeater lists are stored in the phone. CONFIG > Update ham list downloads HearHam's latest now and then, and Winlink's gateway list.",
                        "- FAVORITES: star repeaters with ☆ (in a list, on DETAILS or on the map). FIND > Favorites lists them, marks them all, and turns Favorites only on.",
                        "- NEW PHONE: CONFIG > Move to a new phone saves your settings, favorites, My repeaters, names, spots, antenna heights and trip to one file. "
                                + "On the new phone, Restore from a file shows what's in it and asks before replacing anything. Maps and terrain aren't in it.",
                        "",
                        "# GMRS",
                        "GMRS needs an FCC license (no test). The GMRS list comes from myGMRS.com and updates with the app. "
                                + "Each repeater is placed at its town's centre, so distances are approximate.",
                        "- ASK: permission required. MEMBERS / PAID: members only. REACT / TRAVELERS: for those groups.",
                        "- TONE?: the tone isn't published. Contact the owner, then add it with Edit.",
                        "- GMRS repeaters listen 5 MHz above where they transmit (+5 MHz).",
                };
        }
    }

    private void buildHelp(List<TermView.Row> rows, List<TermView.Img> imgs, String id) {
        String[] page = helpPage(id);
        pageHeader(rows, imgs, page[0].substring(2), "PocketRepeater help");
        frame(rows, helpRows(Arrays.copyOfRange(page, 1, page.length)));
    }

    private List<TermView.Row> helpRows(String[] lines) {
        List<TermView.Row> out = new ArrayList<>();
        out.add(new TermView.Row());
        for (String l : lines) {
            if (l.isEmpty()) {
                out.add(new TermView.Row());
            } else if (l.startsWith("# ")) {
                String t = " " + l.substring(2) + " ";
                out.add(new TermView.Row().add(spaces(Math.max(0, (W - t.length()) / 2)), SEC0)
                        .add(t, HOT, true, true));
                out.add(new TermView.Row());
            } else if (l.startsWith("- ")) {
                addWrapped(out, l.substring(2), "· ", HOT, SEC0, false);
            } else if (l.startsWith("> ")) {
                addWrapped(out, l.substring(2), "► ", HOT, HOT, true);
            } else if (l.startsWith("! ")) {
                addWrapped(out, l.substring(2), "! ", ALERT, ALERT, true);
            } else if (l.length() > 2 && Character.isDigit(l.charAt(0)) && l.indexOf(". ") > 0
                    && l.indexOf(". ") <= 2) {
                int dot = l.indexOf(". ");
                addWrapped(out, l.substring(dot + 2), l.substring(0, dot + 1) + " ", HOT, SEC0, false);
            } else {
                for (String w : wrap(l, W)) out.add(new TermView.Row().add(w, SEC0, false));
            }
        }
        out.add(new TermView.Row());
        for (TermView.Row r : out) if (r.tap == null) r.noPress();
        return out;
    }

    private void addWrapped(List<TermView.Row> out, String text, String prefix, int prefixTok, int textTok,
                            boolean bold) {
        List<String> lines = wrap(text, W - prefix.length());
        for (int i = 0; i < lines.size(); i++) {
            TermView.Row r = new TermView.Row();
            if (i == 0) r.add(prefix, prefixTok, true);
            else r.add(spaces(prefix.length()), prefixTok);
            r.add(lines.get(i), textTok, bold);
            out.add(r);
        }
    }

    // ---------------------------------------------------------------- theme picker

    private void buildThemes(List<TermView.Row> rows, List<TermView.Img> imgs) {
        pageHeader(rows, imgs, "COLOR THEME", "Pick a look. Default: hot pink");
        List<TermView.Row> c = new ArrayList<>();
        c.add(new TermView.Row());
        for (final HrlTheme t : HrlTheme.ALL) {
            boolean cur = t.name.equals(theme.name);
            TermView.Row r = new TermView.Row().add(cur ? "[x] " : "[ ] ", cur ? HOT : SEC0)
                    .addRgb("█", t.color(LOGO0)).addRgb("█", t.color(LOGO2)).addRgb("█", t.color(LOGO4))
                    .add(" " + t.name.toUpperCase(Locale.US), cur ? HOT : SEC0, cur);
            r.tap = col -> setTheme(t);
            r.pressTok = SEC0;
            c.add(r);
            TermView.Row n = new TermView.Row().add("        " + t.note, SUB, false);
            n.tap = col -> setTheme(t);
            n.pressTok = SEC0;
            c.add(n);
        }
        c.add(new TermView.Row());
        frame(rows, c);
    }

    private void setTheme(HrlTheme t) {
        theme = t;
        clearCover();                           // its picture has the old theme's colours
        prefs.edit().putString(KEY_THEME, t.name).apply();
        render(false);
        showMessage("Theme: " + t.name, HOT);
    }

    private void toggleCrt() {
        crt = !crt;
        prefs.edit().putBoolean(KEY_CRT, crt).apply();
        render(false);
    }

    // ================================================================ boot: splash + BIOS check

    private void startBoot() {
        booting = true;
        bootPhase = 0;
        List<TermView.Row> rows = new ArrayList<>();
        for (int i = 0; i < 24; i++) rows.add(skipRow());
        List<TermView.Img> imgs = new ArrayList<>();
        splashImg = new TermView.Img(Logos.logo(theme), 1, 5, COLS - 2, 13);
        splashImg.reveal = 0f;
        imgs.add(splashImg);
        body.setTheme(theme, crt);
        body.setContent(rows, imgs);
        renderFooter();
        typed = 0;
        handler.postDelayed(bootTick, 70);
    }

    /** BIOS lines are built when the logo finishes, so the repeater list has had time to load. */
    private void buildBios() {
        biosText.clear();
        biosTag.clear();
        biosTagTok.clear();
        addBios("  POCKETREPEATER BIOS v" + versionName(), null, 0);   // 44 columns: keep each line short
        addBios("  (c) Bub's Garage · Hamer Radio Labs", null, 0);
        addBios("", null, 0);
        BluetoothAdapter a = adapter();
        boolean btOn = a != null && a.isEnabled();
        bios("Bluetooth", a == null ? "none" : btOn ? "on" : "off", btOn ? ST_OK : ST_FAIL);
        if (Build.VERSION.SDK_INT >= 31) {
            boolean near = granted(Manifest.permission.BLUETOOTH_CONNECT);
            bios("Nearby devices", near ? "allowed" : "ask on connect", near ? ST_OK : ST_INFO);
        }
        boolean loc = granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION);
        bios("Location", loc ? "allowed" : "ask for GPS", loc ? ST_OK : ST_INFO);
        bios("Ham repeaters", listsLoading ? "loading" : String.format(Locale.US, "%,d", Repeaters.ham.size()),
                listsLoading ? ST_INFO : Repeaters.ham.isEmpty() ? ST_FAIL : ST_OK);
        bios("GMRS repeaters", listsLoading ? "loading" : String.format(Locale.US, "%,d", Repeaters.gmrs.size()),
                listsLoading ? ST_INFO : Repeaters.gmrs.isEmpty() ? ST_INFO : ST_OK);
        bios("Search location", hasLoc() ? Geo.grid(locLat(), locLon()) : "not set", hasLoc() ? ST_OK : ST_INFO);
        bios("Backups", String.valueOf(Backup.list(this).length), ST_INFO);
        addBios("", null, 0);
        addBios("  Loading PocketRepeater...", null, 0);
    }

    private void bios(String label, String value, int st) {
        addBios("  " + dots(label, 17) + " " + pad(fit(value, 16), 16), tagText(st), tagTok(st));
    }

    private void addBios(String text, String tag, int tok) {
        biosText.add(text);
        biosTag.add(tag);
        biosTagTok.add(tok);
    }

    private TermView.Row skipRow() {
        TermView.Row r = new TermView.Row();
        r.tap = col -> finishBoot();
        r.noPress();
        return r;
    }

    private final Runnable bootTick = new Runnable() {
        @Override
        public void run() {
            if (!booting) return;
            switch (bootPhase) {
                case 0: // logo wipes in, one row at a time
                    splashImg.reveal = Math.min(1f, splashImg.reveal + 1f / 13f);
                    body.invalidate();
                    if (splashImg.reveal < 1f) {
                        handler.postDelayed(this, 70);
                    } else {
                        bootPhase = 1;
                        handler.postDelayed(this, 1000);
                    }
                    break;
                case 1: // BIOS text types in
                    if (typed == 0) buildBios();
                    typed += 8;
                    int total = 0;
                    for (String t : biosText) total += t.length();
                    drawBios();
                    if (typed < total + 8) {
                        handler.postDelayed(this, 25);
                    } else {
                        bootPhase = 2;
                        handler.postDelayed(this, 900);
                    }
                    break;
                default:
                    finishBoot();
                    break;
            }
        }
    };

    private void drawBios() {
        List<TermView.Row> rows = new ArrayList<>();
        rows.add(skipRow());
        int left = typed;
        for (int i = 0; i < biosText.size(); i++) {
            String t = biosText.get(i);
            TermView.Row r = skipRow();
            if (left <= 0) {
                rows.add(r);
                continue;
            }
            int n = Math.min(t.length(), left);
            r.add(t.substring(0, n), SEC0);
            left -= t.length();
            if (left >= 0 && biosTag.get(i) != null) r.add(biosTag.get(i), biosTagTok.get(i));
            rows.add(r);
        }
        while (rows.size() < 24) rows.add(skipRow());
        body.setContent(rows, null);
    }

    private void finishBoot() {
        if (!booting) return;
        booting = false;
        handler.removeCallbacks(bootTick);
        screen = "main";
        stack.clear();
        render(true);
    }

    // ================================================================ permissions + results

    private boolean granted(String perm) {
        return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        boolean all = results.length > 0;
        for (int r : results) if (r != PackageManager.PERMISSION_GRANTED) all = false;
        if (requestCode == REQ_BT) {
            if (all) findRadio();
            else showMessage("Bluetooth permission is needed to talk to the radio", ALERT);
        } else if (requestCode == REQ_LOC) {
            if (granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION)) {
                if (gpsThen != null) gps(gpsThen);
                else useGps();
            }
            else showMessage("Location not allowed. Enter a grid square instead.", ALERT);
        }
        render(false);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_BT_ON && res == RESULT_OK) {
            findRadio();
            return;
        }
        if (req == REQ_CHIRP) {
            if (res == RESULT_OK && data != null && data.getData() != null) loadChirp(data.getData());
            return;
        }
        if (req == REQ_WINLINK) {
            if (res == RESULT_OK && data != null && data.getData() != null) importWinlink(data.getData());
            return;
        }
        if (req == REQ_MOVE_SAVE) {
            if (res == RESULT_OK && data != null && data.getData() != null) saveMoveFile(data.getData());
            return;
        }
        if (req == REQ_MOVE_OPEN) {
            if (res == RESULT_OK && data != null && data.getData() != null) openMoveFile(data.getData());
            return;
        }
        if (req != REQ_EXPORT || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        File lb = lastBackup;
        try (FileInputStream in = new FileInputStream(lb);
             OutputStream out = getContentResolver().openOutputStream(uri)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            showMessage("Backup exported", STN);
        } catch (Exception e) {
            showMessage("Export failed: " + e.getMessage(), ALERT);
        }
    }

    // ================================================================ helpers

    private String versionName() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v == null ? "?" : v;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private static String utcClock() {
        SimpleDateFormat f = new SimpleDateFormat("'UTC' HH:mm:ss  EEE MMM dd", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date()).toUpperCase(Locale.US);
    }

    private static String localClock() {
        return new SimpleDateFormat("h:mm a z", Locale.US).format(new Date());
    }

    private static String spaces(int n) {
        return rep(' ', n);
    }

    private static String rep(char c, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(c);
        return sb.toString();
    }

    private static String fit(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, Math.max(0, n));
    }

    private static String pad(String s, int n) {
        StringBuilder sb = new StringBuilder(fit(s, n));
        while (sb.length() < n) sb.append(' ');
        return sb.toString();
    }

    private static TermView.Row indent(int n) {
        return new TermView.Row().add(spaces(n), SEC0);
    }

    private static TermView.Row center(String text, int tok, boolean bold) {
        String t = fit(text, COLS);
        return new TermView.Row().add(spaces(Math.max(0, (COLS - t.length()) / 2)), tok).add(t, tok, bold);
    }

    private static TermView.Row label(String name) {
        return new TermView.Row().add(pad(name, 10), SEC0);
    }

    /** Rounded STATUS-style panel without a section letter. */
    private static void panel(List<TermView.Row> rows, String title, int sec, List<TermView.Row> content) {
        rows.add(new TermView.Row().add("╭─ " + title + " " + rep('─', COLS - title.length() - 5) + "╮", sec));
        for (TermView.Row c : content) {
            TermView.Row r = new TermView.Row().add("│ ", sec);
            r.spans.addAll(c.spans);
            r.add(spaces(Math.max(0, COLS - 3 - c.length())), sec).add("│", sec);
            r.noPress();
            rows.add(r);
        }
        rows.add(new TermView.Row().add("╰" + rep('─', COLS - 2) + "╯", sec));
    }

    /** Rounded menu section: ╭─ [R] RADIO ───╮ with item rows. */
    private static void section(List<TermView.Row> rows, int sec, char letter, String title,
                                List<TermView.Row> items) {
        String head = "╭─ [" + letter + "] " + title + " ";
        rows.add(new TermView.Row().add("╭─ [", sec).add(String.valueOf(letter), HOT)
                .add("] " + title + " " + rep('─', COLS - head.length() - 1) + "╮", sec));
        rows.addAll(items);
        rows.add(new TermView.Row().add("╰" + rep('─', COLS - 2) + "╯", sec));
    }

    /** "│   [n] Name ........ TAG │" — tag right-aligned, whole row inverse while pressed. */
    private static TermView.Row item(int sec, int n, String name, int nameTok, String tag, int tagTok,
                                     TermView.Tap tap) {
        int inner = COLS - 2;
        String right = (tag == null || tag.isEmpty()) ? " " : " " + tag + " ";
        String nm = "] " + name;
        int used = 4 + 1 + nm.length() + right.length();
        TermView.Row r = new TermView.Row().add("│", sec)
                .add("   [", nameTok, false)
                .add(n < 10 ? String.valueOf(n) : String.valueOf((char) ('A' + n - 10)), HOT)
                .add(nm + spaces(Math.max(0, inner - used)), nameTok, false)
                .add(right, tagTok)
                .add("│", sec);
        r.tap = tap;
        r.pressFrom = 1;
        r.pressTo = COLS - 1;
        r.pressTok = sec;
        return r;
    }

    static List<String> wrap(String text, int width) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (word.isEmpty()) continue;
            while (word.length() > width) {           // hard-break very long words
                if (line.length() > 0) {
                    out.add(line.toString());
                    line.setLength(0);
                }
                out.add(word.substring(0, width));
                word = word.substring(width);
            }
            if (line.length() == 0) line.append(word);
            else if (line.length() + 1 + word.length() <= width) line.append(' ').append(word);
            else {
                out.add(line.toString());
                line.setLength(0);
                line.append(word);
            }
        }
        if (line.length() > 0 || out.isEmpty()) out.add(line.toString());
        return out;
    }
}
