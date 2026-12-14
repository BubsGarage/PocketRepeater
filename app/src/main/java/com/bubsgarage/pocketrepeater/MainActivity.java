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
import android.content.pm.PackageManager;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

@SuppressLint("MissingPermission")
public class MainActivity extends Activity implements RadioLink.Listener {
    private static final String VERSION = "0.1.1";
    private static final int REQ_PERMS = 1, REQ_EXPORT = 2, REQ_BT_ON = 3;
    private static final Pattern RADIO_NAME = Pattern.compile("(?i).*(UV-?PRO|UV-?50|GMRS-?PRO|GMRS-?50|VR-?N7|GA-?5|BTECH|BENSHI).*");

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private HrlTheme theme;
    private Typeface mono, monoBold;
    private SharedPreferences prefs;

    private RadioLink link;
    private BluetoothLeScanner scanner;
    private boolean scanning;
    private final Map<String, ScanResult> found = new LinkedHashMap<>();

    private TextView status, info, logView, themeBtn, logBtn;
    private LinearLayout devicesBox, channelsBox, connectedBar;
    private final StringBuilder log = new StringBuilder();
    private boolean showLog;

    private Proto.DevInfo devInfo;
    private Proto.HtStatus htStatus;
    private final List<Channel> channels = new ArrayList<>();
    private File lastBackup;

    // ---------------------------------------------------------------- setup

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("pocketrepeater", MODE_PRIVATE);
        theme = HrlTheme.byName(prefs.getString(HrlTheme.KEY_THEME, HrlTheme.DEFAULT));
        mono = loadFont("dejavu_sans_mono", Typeface.MONOSPACE);
        monoBold = loadFont("dejavu_sans_mono_bold", Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        link = new RadioLink(this, this);
        buildUi();
        File[] old = Backup.list(this);
        if (old.length > 0) lastBackup = old[0];
        setStatus("Not connected. Close the BTECH app, turn on the radio's Bluetooth, then FIND RADIO.", HrlTheme.SUB);
    }

    @Override
    protected void onDestroy() {
        stopScan();
        link.close();
        worker.shutdownNow();
        super.onDestroy();
    }

    private Typeface loadFont(String name, Typeface fallback) {
        try {
            int id = getResources().getIdentifier(name, "font", getPackageName());
            if (id != 0) return getResources().getFont(id);
        } catch (Exception ignored) {
        }
        return fallback;
    }

    private int c(int token) {
        return theme.color(token);
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private TextView text(String s, int token, float sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(c(token));
        t.setTextSize(sp);
        t.setTypeface(bold ? monoBold : mono);
        return t;
    }

    private TextView button(String label, View.OnClickListener l) {
        TextView t = text(label, HrlTheme.HOT, 15, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), dp(12), dp(10), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF000000);
        bg.setStroke(dp(2), c(HrlTheme.FRAME));
        t.setBackground(bg);
        t.setOnClickListener(l);
        return t;
    }

    private LinearLayout row(View... views) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < views.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.leftMargin = dp(8);
            r.addView(views[i], lp);
        }
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = dp(8);
        r.setLayoutParams(rp);
        return r;
    }

    private View rule() {
        View v = new View(this);
        v.setBackgroundColor(c(HrlTheme.FRAME));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(2));
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(8);
        v.setLayoutParams(lp);
        return v;
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF000000);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(18), dp(14), dp(40));
        scroll.addView(root);

        // header: stripes + title
        LinearLayout stripes = new LinearLayout(this);
        stripes.setOrientation(LinearLayout.VERTICAL);
        for (int t : new int[]{HrlTheme.LOGO1, HrlTheme.LOGO2, HrlTheme.LOGO3}) {
            View s = new View(this);
            s.setBackgroundColor(c(t));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(5));
            lp.bottomMargin = dp(3);
            stripes.addView(s, lp);
        }
        root.addView(stripes);
        TextView title = text("POCKETREPEATER", HrlTheme.LOGO0, 28, true);
        float w = title.getPaint().measureText("POCKETREPEATER");
        title.getPaint().setShader(new LinearGradient(0, 0, w, 0,
                new int[]{c(HrlTheme.LOGO0), c(HrlTheme.LOGO1), c(HrlTheme.LOGO2), c(HrlTheme.LOGO3), c(HrlTheme.LOGO4)},
                null, Shader.TileMode.CLAMP));
        root.addView(title);
        root.addView(text("HAMER RADIO LABS  ·  v" + VERSION + "  ·  UV-PRO PROGRAMMER", HrlTheme.SUB, 12, false));
        root.addView(rule());

        status = text("", HrlTheme.SUB, 14, false);
        root.addView(status);

        root.addView(row(button("FIND RADIO", v -> findRadio()), button("DISCONNECT", v -> disconnect())));

        devicesBox = new LinearLayout(this);
        devicesBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(devicesBox);

        connectedBar = new LinearLayout(this);
        connectedBar.setOrientation(LinearLayout.VERTICAL);
        connectedBar.addView(row(button("READ RADIO", v -> readRadio()), button("EXPORT BACKUP", v -> exportBackup())));
        connectedBar.addView(row(button("PROBE CHANNEL IDS (read only)", v -> probe())));
        connectedBar.setVisibility(View.GONE);
        root.addView(connectedBar);

        root.addView(rule());
        info = text("", HrlTheme.SUB, 13, false);
        root.addView(info);

        channelsBox = new LinearLayout(this);
        channelsBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(channelsBox);

        root.addView(rule());
        logBtn = button("SHOW LOG", v -> toggleLog());
        themeBtn = button("THEME: " + theme.name.toUpperCase(Locale.US), v -> pickTheme());
        root.addView(row(logBtn, button("COPY LOG", v -> copyLog())));
        root.addView(row(themeBtn));
        logView = text("", HrlTheme.DIM, 11, false);
        logView.setTextIsSelectable(true);
        logView.setVisibility(View.GONE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        root.addView(logView, lp);

        setContentView(scroll);
        getWindow().setStatusBarColor(0xFF000000);
        getWindow().setNavigationBarColor(0xFF000000);
    }

    private void setStatus(String s, int token) {
        ui.post(() -> {
            status.setText(s);
            status.setTextColor(c(token));
        });
    }

    // ---------------------------------------------------------------- log

    @Override
    public void onLog(String line) {
        String ts = new java.text.SimpleDateFormat("HH:mm:ss", Locale.US).format(new java.util.Date());
        synchronized (log) {
            log.append(ts).append("  ").append(line).append('\n');
            if (log.length() > 60000) log.delete(0, log.length() - 50000);
        }
        if (showLog) ui.post(this::refreshLog);
    }

    @Override
    public void onDisconnected() {
        setStatus("Radio disconnected.", HrlTheme.ALERT);
        ui.post(() -> connectedBar.setVisibility(View.GONE));
    }

    private void refreshLog() {
        synchronized (log) {
            logView.setText(log.toString());
        }
    }

    private void toggleLog() {
        showLog = !showLog;
        logView.setVisibility(showLog ? View.VISIBLE : View.GONE);
        logBtn.setText(showLog ? "HIDE LOG" : "SHOW LOG");
        if (showLog) refreshLog();
    }

    private void copyLog() {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        synchronized (log) {
            cm.setPrimaryClip(ClipData.newPlainText("PocketRepeater log", log.toString()));
        }
        setStatus("Log copied.", HrlTheme.SUB);
    }

    /** Theme picker: every HRL theme drawn in its own colours, same as the other HRL apps. */
    private void pickTheme() {
        Dialog d = new Dialog(this, android.R.style.Theme_Material_NoActionBar);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF000000);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(14), dp(18), dp(14), dp(24));
        sv.addView(list);
        list.addView(text("PICK A THEME", HrlTheme.LOGO0, 22, true));
        list.addView(rule());
        for (HrlTheme t : HrlTheme.ALL) {
            boolean cur = t == theme;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(dp(12), dp(10), dp(12), dp(10));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFF000000);
            bg.setStroke(dp(2), t.color(cur ? HrlTheme.HOT : HrlTheme.FRAME));
            item.setBackground(bg);
            LinearLayout bar = new LinearLayout(this);
            for (int k = HrlTheme.LOGO0; k <= HrlTheme.LOGO4; k++) {
                View sw = new View(this);
                sw.setBackgroundColor(t.color(k));
                bar.addView(sw, new LinearLayout.LayoutParams(0, dp(6), 1));
            }
            item.addView(bar);
            TextView name = new TextView(this);
            name.setText((cur ? "► " : "") + t.name.toUpperCase(Locale.US));
            name.setTextColor(t.color(HrlTheme.HOT));
            name.setTypeface(monoBold);
            name.setTextSize(16);
            name.setPadding(0, dp(6), 0, 0);
            item.addView(name);
            TextView note = new TextView(this);
            note.setText(t.note);
            note.setTextColor(t.color(HrlTheme.SUB));
            note.setTypeface(mono);
            note.setTextSize(12);
            item.addView(note);
            item.setOnClickListener(v -> {
                d.dismiss();
                applyTheme(t);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(8);
            list.addView(item, lp);
        }
        d.setContentView(sv);
        d.show();
    }

    private void applyTheme(HrlTheme t) {
        theme = t;
        prefs.edit().putString(HrlTheme.KEY_THEME, theme.name).apply();
        // rebuild the screen in the new colours, keep what was read
        CharSequence st = status.getText();
        boolean conn = connectedBar.getVisibility() == View.VISIBLE;
        buildUi();
        status.setText(st);
        connectedBar.setVisibility(conn ? View.VISIBLE : View.GONE);
        showLog = !showLog;
        toggleLog();
        showChannels();
    }

    // ---------------------------------------------------------------- permissions + scan

    private boolean havePerms() {
        String[] need = Build.VERSION.SDK_INT >= 31
                ? new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT}
                : new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
        List<String> missing = new ArrayList<>();
        for (String p : need) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) missing.add(p);
        if (missing.isEmpty()) return true;
        requestPermissions(missing.toArray(new String[0]), REQ_PERMS);
        return false;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (code != REQ_PERMS) return;
        for (int r : results) {
            if (r != PackageManager.PERMISSION_GRANTED) {
                setStatus("Bluetooth permission is needed to talk to the radio.", HrlTheme.ALERT);
                return;
            }
        }
        findRadio();
    }

    private BluetoothAdapter adapter() {
        BluetoothManager bm = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        return bm != null ? bm.getAdapter() : null;
    }

    private void findRadio() {
        if (!havePerms()) return;
        BluetoothAdapter a = adapter();
        if (a == null) {
            setStatus("This phone has no Bluetooth.", HrlTheme.ALERT);
            return;
        }
        if (!a.isEnabled()) {
            startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQ_BT_ON);
            return;
        }
        scanner = a.getBluetoothLeScanner();
        if (scanner == null) {
            setStatus("Bluetooth LE scanner not available.", HrlTheme.ALERT);
            return;
        }
        stopScan();
        found.clear();
        devicesBox.removeAllViews();
        scanning = true;
        scanner.startScan(null, new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCb);
        setStatus("Looking for radios (8 s)... tap yours when it shows up.", HrlTheme.HOT);
        ui.postDelayed(() -> {
            if (scanning) {
                stopScan();
                setStatus(found.isEmpty() ? "No Bluetooth devices found. Is the radio's Bluetooth on?"
                        : "Scan done. Tap your radio.", found.isEmpty() ? HrlTheme.ALERT : HrlTheme.SUB);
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
            BluetoothDevice d = r.getDevice();
            String name = d.getName();
            if (name == null && r.getScanRecord() != null) name = r.getScanRecord().getDeviceName();
            if (name == null && !isRadio(r)) return;
            boolean isNew = !found.containsKey(d.getAddress());
            found.put(d.getAddress(), r);
            if (isNew) ui.post(MainActivity.this::showDevices);
        }
    };

    private static boolean isRadio(ScanResult r) {
        String name = r.getDevice().getName();
        if (name == null && r.getScanRecord() != null) name = r.getScanRecord().getDeviceName();
        if (name != null && RADIO_NAME.matcher(name).matches()) return true;
        if (r.getScanRecord() != null && r.getScanRecord().getServiceUuids() != null) {
            for (ParcelUuid u : r.getScanRecord().getServiceUuids()) {
                if (u.getUuid().equals(RadioLink.SERVICE)) return true;
            }
        }
        return false;
    }

    private void showDevices() {
        devicesBox.removeAllViews();
        List<ScanResult> list = new ArrayList<>(found.values());
        list.sort((x, y) -> {
            int rx = isRadio(x) ? 0 : 1, ry = isRadio(y) ? 0 : 1;
            if (rx != ry) return rx - ry;
            return y.getRssi() - x.getRssi();
        });
        for (ScanResult r : list) {
            BluetoothDevice d = r.getDevice();
            String name = d.getName();
            if (name == null && r.getScanRecord() != null) name = r.getScanRecord().getDeviceName();
            boolean radio = isRadio(r);
            TextView t = button((radio ? "► " : "  ") + (name != null ? name : "(no name)")
                    + "\n  " + d.getAddress() + "  " + r.getRssi() + " dBm", v -> connect(d));
            t.setGravity(Gravity.START);
            t.setTextColor(c(radio ? HrlTheme.HOT : HrlTheme.DIM));
            t.setTypeface(radio ? monoBold : mono);
            t.setTextSize(13);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(6);
            devicesBox.addView(t, lp);
        }
    }

    // ---------------------------------------------------------------- radio actions

    private void connect(BluetoothDevice d) {
        stopScan();
        devicesBox.removeAllViews();
        setStatus("Connecting to " + (d.getName() != null ? d.getName() : d.getAddress()) + "...", HrlTheme.HOT);
        worker.execute(() -> {
            try {
                if (link.connect(d, 15000)) {
                    setStatus("Connected to " + link.deviceName + ". Tap READ RADIO.", HrlTheme.STN);
                    ui.post(() -> connectedBar.setVisibility(View.VISIBLE));
                    readRadioNow();
                } else {
                    setStatus("Couldn't connect: " + link.failReason()
                            + ". Make sure the BTECH app is closed and try again.", HrlTheme.ALERT);
                }
            } catch (InterruptedException ignored) {
            }
        });
    }

    private void disconnect() {
        stopScan();
        link.close();
        connectedBar.setVisibility(View.GONE);
        setStatus("Disconnected.", HrlTheme.SUB);
    }

    private void readRadio() {
        if (!link.isReady()) {
            setStatus("Not connected.", HrlTheme.ALERT);
            return;
        }
        worker.execute(this::readRadioNow);
    }

    /** Runs on the worker thread. Reads device info, status and every channel, then saves a backup. */
    private void readRadioNow() {
        try {
            setStatus("Reading radio info...", HrlTheme.HOT);
            Proto.Msg m = link.request(Proto.getDevInfo(), 3000);
            if (m == null || m.status() != Proto.OK) {
                setStatus("Radio didn't answer the info request" + (m != null ? " (" + Proto.statusName(m.status()) + ")" : "") + ".", HrlTheme.ALERT);
                return;
            }
            devInfo = Proto.DevInfo.decode(m.body);
            onLog("device: " + devInfo.toString().replace('\n', ' '));

            htStatus = null;
            m = link.request(Proto.getHtStatus(), 3000);
            if (m != null && m.status() == Proto.OK) {
                htStatus = Proto.HtStatus.decode(m.body);
                onLog("status: group " + (htStatus.currentRegion + 1) + " channel " + (htStatus.currentChannel + 1));
            }

            int count = devInfo.channelCount > 0 ? devInfo.channelCount : 30;
            List<Channel> got = new ArrayList<>();
            int encoderOk = 0;
            for (int i = 0; i < count; i++) {
                setStatus("Reading channel " + (i + 1) + " of " + count + "...", HrlTheme.HOT);
                m = link.request(Proto.readRfCh(i), 3000);
                if (m == null) {
                    setStatus("Radio stopped answering at channel " + (i + 1) + ". Nothing was changed on the radio.", HrlTheme.ALERT);
                    return;
                }
                if (m.status() != Proto.OK) {
                    onLog("channel " + (i + 1) + ": " + Proto.statusName(m.status()));
                    continue;
                }
                Channel ch = Channel.decode(m.body, 1, m.body.length - 1);
                if (Arrays.equals(ch.encode(), ch.raw)) encoderOk++;
                else onLog("ENCODER MISMATCH ch " + (i + 1) + "\n  radio " + Bits.hex(ch.raw) + "\n  ours  " + Bits.hex(ch.encode()));
                got.add(ch);
            }
            String json = Backup.build(VERSION, link.deviceName, devInfo, htStatus, got);
            lastBackup = Backup.save(this, json);
            int ok = encoderOk;
            ui.post(() -> {
                channels.clear();
                channels.addAll(got);
                showChannels();
                status.setText("Read " + got.size() + " channels. Backup saved:\n" + lastBackup.getName()
                        + "\nEncoder check: " + ok + "/" + got.size() + (ok == got.size() ? " match ✓" : " (see log)"));
                status.setTextColor(c(ok == got.size() ? HrlTheme.STN : HrlTheme.ALERT));
            });
        } catch (InterruptedException ignored) {
        } catch (Exception e) {
            onLog("error: " + e);
            setStatus("Error while reading: " + e.getMessage(), HrlTheme.ALERT);
        }
    }

    /** Read-only test: how many channel IDs does the radio answer beyond the reported count? */
    private void probe() {
        if (!link.isReady() || devInfo == null) {
            setStatus("Read the radio first.", HrlTheme.ALERT);
            return;
        }
        worker.execute(() -> {
            try {
                int start = devInfo.channelCount;
                int last = start - 1;
                for (int i = start; i < 256; i++) {
                    setStatus("Probing channel ID " + i + "...", HrlTheme.HOT);
                    Proto.Msg m = link.request(Proto.readRfCh(i), 2000);
                    if (m == null || m.status() != Proto.OK) {
                        onLog("probe: id " + i + " -> " + (m == null ? "no reply" : Proto.statusName(m.status())));
                        break;
                    }
                    Channel ch = Channel.decode(m.body, 1, m.body.length - 1);
                    onLog("probe: id " + i + " -> " + (ch.isEmpty() ? "(empty)" : Channel.mhz(ch.rxHz) + " " + ch.name()));
                    last = i;
                }
                int extra = last - start + 1;
                setStatus("Probe done: radio reports " + start + " channels; IDs 0-" + last + " answer"
                        + (extra > 0 ? " (" + extra + " more than reported)." : ".") + " Nothing was written.", HrlTheme.STN);
            } catch (InterruptedException ignored) {
            }
        });
    }

    // ---------------------------------------------------------------- channel list

    private void showChannels() {
        channelsBox.removeAllViews();
        if (devInfo != null) {
            String g = htStatus != null && htStatus.currentRegion >= 0
                    ? "Channel group " + (htStatus.currentRegion + 1) + " of " + devInfo.regionCount
                    : devInfo.regionCount + " channel groups";
            info.setText(link.deviceName + "  ·  fw " + devInfo.softVersion() + "\n" + g
                    + "  ·  " + devInfo.channelCount + " channels per read");
        }
        if (channels.isEmpty()) return;
        channelsBox.addView(text(String.format(Locale.US, "%-3s %-10s %-9s %-8s %s", "CH", "NAME", "RX MHz", "OFFSET", "TONE  BW PWR"),
                HrlTheme.DIM, 11, true));
        int i = 0;
        for (Channel ch : channels) {
            String line;
            if (ch.isEmpty()) {
                line = String.format(Locale.US, "%-3d %s", ch.id + 1, "(empty)");
            } else {
                String mod = ch.rxMod != 0 ? " " + Channel.MODS[ch.rxMod & 3] : "";
                line = String.format(Locale.US, "%-3d %-10s %-9s %-8s %s %s %s%s%s",
                        ch.id + 1, ch.name(), Channel.mhz(ch.rxHz), ch.offset(),
                        ch.toneSummary().isEmpty() ? "-" : ch.toneSummary(),
                        ch.wide ? "W" : "N", ch.power(), mod, ch.scan ? "" : " noscan");
            }
            TextView t = text(line, ch.isEmpty() ? HrlTheme.DIM : HrlTheme.sec(i++), 11, false);
            t.setPadding(0, dp(3), 0, dp(3));
            channelsBox.addView(t);
        }
    }

    // ---------------------------------------------------------------- export

    private void exportBackup() {
        if (lastBackup == null || !lastBackup.exists()) {
            setStatus("No backup yet. Tap READ RADIO first.", HrlTheme.ALERT);
            return;
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, lastBackup.getName());
        startActivityForResult(i, REQ_EXPORT);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_BT_ON && res == RESULT_OK) {
            findRadio();
            return;
        }
        if (req != REQ_EXPORT || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try (FileInputStream in = new FileInputStream(lastBackup);
             OutputStream out = getContentResolver().openOutputStream(uri)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            setStatus("Backup exported.", HrlTheme.STN);
        } catch (Exception e) {
            setStatus("Export failed: " + e.getMessage(), HrlTheme.ALERT);
        }
    }

}
