package com.bubsgarage.pocketrepeater;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Build;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * BLE link to the radio. One request at a time: send a command, wait for its reply.
 * Benshi-protocol radios (UV-Pro, VR-N76...) are spoken to directly. Radios that only offer a serial-over-BLE
 * service (the Baofeng UV-5R Mini family) go through MiniRadio, which answers the same requests.
 * All blocking calls must run off the UI thread.
 */
@SuppressLint("MissingPermission")
final class RadioLink {
    static final UUID SERVICE = UUID.fromString("00001100-d102-11e1-9b23-00025b00a5a5");
    static final UUID WRITE = UUID.fromString("00001101-d102-11e1-9b23-00025b00a5a5");
    static final UUID INDICATE = UUID.fromString("00001102-d102-11e1-9b23-00025b00a5a5");
    static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    interface Listener {
        void onLog(String line);

        void onDisconnected();
    }

    private final Context ctx;
    private final Listener listener;

    private volatile BluetoothGatt gatt;
    private volatile String address = "";
    private BluetoothGattCharacteristic writeChar;
    private volatile boolean ready;
    private volatile String failReason;
    private CountDownLatch readyLatch;
    private volatile CountDownLatch writeLatch;
    private final LinkedBlockingQueue<Proto.Msg> inbox = new LinkedBlockingQueue<>();
    String deviceName = "";

    /** Serial-over-BLE services (notify, write), the ones ble-serial knows. */
    private static final String[][] SERIAL = {
            {"0000ffe1-0000-1000-8000-00805f9b34fb", "0000ffe1-0000-1000-8000-00805f9b34fb"},
            {"0000ffe1-0000-1000-8000-00805f9b34fb", "0000ffe2-0000-1000-8000-00805f9b34fb"},
            {"0000fff1-0000-1000-8000-00805f9b34fb", "0000fff2-0000-1000-8000-00805f9b34fb"},
            {"6e400003-b5a3-f393-e0a9-e50e24dcca9e", "6e400002-b5a3-f393-e0a9-e50e24dcca9e"},
            {"0000ff01-0000-1000-8000-00805f9b34fb", "0000ff02-0000-1000-8000-00805f9b34fb"},
    };
    private volatile MiniRadio mini;
    private volatile BluetoothGattCharacteristic notifyChar;
    private volatile int mtu = 23;
    private final java.io.ByteArrayOutputStream stream = new java.io.ByteArrayOutputStream();

    /** True when the radio is a UV-5R Mini type (clone protocol). */
    boolean isMini() {
        return mini != null;
    }

    MiniRadio mini() {
        return mini;
    }

    /**
     * How commands are framed. -1 = standard BLE (group16 cmd16 body, what the UV-Pro uses).
     * 0-5 = the "compact" BLE layouts some UV-Pro firmware uses, as found by HTCommander (Apache-2.0):
     * 0 FF01 cmd16be · 1 FF01 group8 cmd8 · 2 FF01 cmd8 · 3 FF01 cmd16le · 4 FF01 group8 cmd16be · 5 FF01 group8 cmd16le
     */
    private volatile int framing = -1;
    private volatile boolean compactHint;
    private volatile boolean standardSeen;       // a standard reply came in while a compact layout was being tried
    private static final String[] FRAMING_NAMES = {"cmd16-be", "group+cmd8", "cmd8", "cmd16-le", "group+cmd16-be", "group+cmd16-le"};

    String framingName() {
        return framing < 0 ? "standard" : "compact " + FRAMING_NAMES[framing];
    }

    RadioLink(Context ctx, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.listener = listener;
    }

    boolean isReady() {
        return ready;
    }

    /** Connected, or trying to be. */
    boolean holding() {
        return gatt != null;
    }

    String address() {
        return address;
    }

    /** Another HRL app wants the radio: close, and wake up a connect() that's still waiting. */
    void giveUp() {
        failReason = "another app took the radio";
        close();
        CountDownLatch l = readyLatch;
        if (l != null) l.countDown();
        synchronized (stream) {
            stream.notifyAll();
        }
    }

    String failReason() {
        return failReason;
    }

    /** Blocking. Returns true once the radio is ready for commands. */
    boolean connect(BluetoothDevice dev, long timeoutMs) throws InterruptedException {
        close();
        ready = false;
        failReason = "timed out";
        readyLatch = new CountDownLatch(1);
        deviceName = dev.getName() != null ? dev.getName() : dev.getAddress();
        log("connecting to " + deviceName + " (" + dev.getAddress() + ")");
        address = dev.getAddress();
        gatt = dev.connectGatt(ctx, false, callback, BluetoothDevice.TRANSPORT_LE);
        if (gatt == null) {
            failReason = "connectGatt failed";
            return false;
        }
        framing = -1;
        descRetried = false;
        compactHint = false;
        standardSeen = false;
        mini = null;
        notifyChar = null;
        mtu = 23;
        readyLatch.await(timeoutMs, TimeUnit.MILLISECONDS);
        // a radio that asks for pairing on connect (Open-UV5R-Mini) holds the link while the passkey is typed: wait for it
        long pairEnd = System.currentTimeMillis() + 90000;
        while (!ready && gatt != null && readyLatch.getCount() > 0 && bonding(dev) && System.currentTimeMillis() < pairEnd) {
            if (failReason.equals("timed out")) log("pairing in progress, waiting for the code to be typed");
            failReason = "pairing didn't finish";
            readyLatch.await(1000, TimeUnit.MILLISECONDS);
        }
        if (!ready) {
            close();
            return false;
        }
        if (notifyChar != null) {
            mini = new MiniRadio(port, deviceName);
            if (!mini.unlock()) {
                failReason = "the radio didn't answer. On the radio, turn on MENU > Wireless CPS, then connect again";
                close();
                return false;
            }
            return true;
        }
        if (!negotiate()) {
            failReason = "the radio didn't answer in any known command format";
            close();
            return false;
        }
        return true;
    }

    private static boolean bonding(BluetoothDevice dev) {
        try {
            return dev.getBondState() == BluetoothDevice.BOND_BONDING;
        } catch (SecurityException e) {
            return false;
        }
    }

    private static boolean bonded(BluetoothDevice dev) {
        try {
            return dev.getBondState() == BluetoothDevice.BOND_BONDED;
        } catch (SecurityException e) {
            return false;
        }
    }

    static final String PAIR_HELP = "the radio wants a paired phone. On the radio open MENU > BLUETOOTH > BT CHIRP and press 5 "
            + "(it shows PAIRING ON), connect again, and type the 6-digit KEY the radio shows into the phone's pairing prompt";

    static final String REPAIR_HELP = "the radio turned this phone away, so its saved pairing is probably no good. In Android's "
            + "Bluetooth settings, Forget the radio. Then choose Pairing in the radio's menu and connect here again";

    private volatile boolean descRetried;

    void close() {
        ready = false;
        BluetoothGatt g = gatt;
        gatt = null;
        writeChar = null;
        if (g != null) {
            try {
                g.disconnect();
            } catch (Exception ignored) {
            }
            try {
                g.close();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Finds a command format the radio answers. Standard first (every radio tested so far);
     * the compact layouts only if the radio stays silent or sends the compact tell-tale FF 01 80 02 01.
     */
    private boolean negotiate() throws InterruptedException {
        // A first-time pairing: the radio stays quiet until the prompt is answered, so don't take that for a "no".
        BluetoothGatt g = gatt;
        long pairEnd = System.currentTimeMillis() + 60000;
        while (ready && g != null && bonding(g.getDevice()) && System.currentTimeMillis() < pairEnd) Thread.sleep(300);
        Proto.Msg m = request(Proto.getDevInfo(), 2500);
        if (m != null && !compactHint) return true;
        log(compactHint ? "radio answered in the compact BLE format; trying its layouts"
                : "no answer to the standard format; trying the compact BLE layouts");
        for (int v = 0; v < FRAMING_NAMES.length; v++) {
            framing = v;
            log("trying compact layout " + FRAMING_NAMES[v]);
            m = request(Proto.getDevInfo(), 2000);
            if (standardSeen) {
                // a late answer to the standard format: that's the one this radio speaks
                framing = -1;
                compactHint = false;
                log("the radio answers the standard format after all");
                m = request(Proto.getDevInfo(), 4000);
                return m != null;
            }
            if (m != null && m.status() == Proto.OK) {
                log("using compact layout " + FRAMING_NAMES[v]);
                return true;
            }
        }
        framing = -1;
        return false;
    }

    /** Standard message bytes -> the bytes to send in the current framing. */
    private byte[] frame(byte[] msg) {
        if (framing < 0) return msg;
        Proto.Msg m = Proto.decode(msg);
        int group = m.group & 0xFF, cmd = m.command;
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        o.write(0xFF);
        o.write(0x01);
        switch (framing) {
            case 1: o.write(group); o.write(cmd & 0xFF); break;
            case 2: o.write(cmd & 0xFF); break;
            case 3: o.write(cmd & 0xFF); o.write((cmd >> 8) & 0xFF); break;
            case 4: o.write(group); o.write((cmd >> 8) & 0xFF); o.write(cmd & 0xFF); break;
            case 5: o.write(group); o.write(cmd & 0xFF); o.write((cmd >> 8) & 0xFF); break;
            default: o.write((cmd >> 8) & 0xFF); o.write(cmd & 0xFF); break;
        }
        o.write(m.body, 0, m.body.length);
        return o.toByteArray();
    }

    /**
     * Blocking. Sends a message and waits for the reply to that command.
     * Returns null on timeout. Tries twice.
     */
    synchronized Proto.Msg request(byte[] msg, long timeoutMs) throws InterruptedException {
        Proto.Msg sent = Proto.decode(msg);
        MiniRadio mr = mini;
        if (mr != null) return ready ? mr.handle(sent) : null;
        for (int attempt = 0; attempt < 2; attempt++) {
            if (!ready) return null;
            inbox.clear();
            if (!write(frame(msg))) {
                log("write failed");
                Thread.sleep(150);
                continue;
            }
            long end = System.currentTimeMillis() + timeoutMs;
            while (true) {
                long left = end - System.currentTimeMillis();
                if (left <= 0) break;
                Proto.Msg m = inbox.poll(left, TimeUnit.MILLISECONDS);
                if (m == null) break;
                if (m.reply && m.command == sent.command) return m;
            }
            log("no reply to command " + sent.command + (attempt == 0 ? ", retrying" : ""));
        }
        return null;
    }

    /** Blocking. Sends a message that gets no reply (e.g. switching channel group). */
    synchronized boolean send(byte[] msg) throws InterruptedException {
        MiniRadio mr = mini;
        if (mr != null) {
            if (ready) mr.handle(Proto.decode(msg));
            return ready;
        }
        return ready && write(frame(msg));
    }

    private boolean write(byte[] data) throws InterruptedException {
        BluetoothGatt g = gatt;
        BluetoothGattCharacteristic ch = writeChar;
        if (g == null || ch == null) return false;
        boolean withResponse = (ch.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0;
        int type = withResponse ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
        if (notifyChar == null) log("TX " + Bits.hex(data));
        for (int tries = 0; tries < 10; tries++) {
            writeLatch = new CountDownLatch(1);
            boolean started;
            if (Build.VERSION.SDK_INT >= 33) {
                started = g.writeCharacteristic(ch, data, type) == 0; // BluetoothStatusCodes.SUCCESS
            } else {
                ch.setWriteType(type);
                ch.setValue(data);
                started = g.writeCharacteristic(ch);
            }
            if (started) {
                writeLatch.await(2000, TimeUnit.MILLISECONDS);
                return true;
            }
            Thread.sleep(50); // stack busy, try again
        }
        return false;
    }

    private void log(String s) {
        listener.onLog(s);
    }

    /** The serial link MiniRadio talks through: writes split to the packet size, notifications collected as a stream. */
    private final MiniRadio.Port port = new MiniRadio.Port() {
        @Override
        public void write(byte[] b) throws InterruptedException {
            int chunk = Math.max(20, mtu - 3);
            for (int off = 0; off < b.length; off += chunk) {
                byte[] part = java.util.Arrays.copyOfRange(b, off, Math.min(b.length, off + chunk));
                if (!RadioLink.this.write(part)) {
                    log("serial write failed");
                    return;
                }
            }
        }

        @Override
        public byte[] read(int n, long timeoutMs) throws InterruptedException {
            long end = System.currentTimeMillis() + timeoutMs;
            synchronized (stream) {
                while (stream.size() < n) {
                    long left = end - System.currentTimeMillis();
                    if (left <= 0 || !ready) return null;
                    stream.wait(left);
                }
                byte[] all = stream.toByteArray();
                stream.reset();
                stream.write(all, n, all.length - n);
                return java.util.Arrays.copyOf(all, n);
            }
        }

        @Override
        public void clearInput() {
            synchronized (stream) {
                stream.reset();
            }
        }

        @Override
        public void log(String s) {
            RadioLink.this.log(s);
        }
    };

    /** Lists every service and characteristic (for the log), then picks a serial pair. */
    private boolean findSerial(BluetoothGatt g) {
        for (BluetoothGattService svc : g.getServices()) {
            StringBuilder sb = new StringBuilder("service " + svc.getUuid());
            for (BluetoothGattCharacteristic c : svc.getCharacteristics()) {
                int p = c.getProperties();
                sb.append("\n  ").append(c.getUuid()).append(' ')
                        .append((p & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 ? "N" : "")
                        .append((p & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0 ? "I" : "")
                        .append((p & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ? "W" : "")
                        .append((p & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0 ? "w" : "")
                        .append((p & BluetoothGattCharacteristic.PROPERTY_READ) != 0 ? "R" : "");
            }
            log(sb.toString());
        }
        for (String[] pair : SERIAL) {
            for (BluetoothGattService svc : g.getServices()) {
                BluetoothGattCharacteristic n = svc.getCharacteristic(UUID.fromString(pair[0]));
                BluetoothGattCharacteristic w = svc.getCharacteristic(UUID.fromString(pair[1]));
                if (n != null && w != null && canNotify(n) && canWrite(w)) {
                    notifyChar = n;
                    writeChar = w;
                    log("serial link: notify " + n.getUuid() + ", write " + w.getUuid());
                    return true;
                }
            }
        }
        // last try: a vendor service with one notify and one write characteristic
        for (BluetoothGattService svc : g.getServices()) {
            String u = svc.getUuid().toString();
            if (u.startsWith("00001") && u.endsWith("-0000-1000-8000-00805f9b34fb")) continue; // standard services
            BluetoothGattCharacteristic n = null, w = null;
            for (BluetoothGattCharacteristic c : svc.getCharacteristics()) {
                if (n == null && canNotify(c)) n = c;
                if (w == null && canWrite(c)) w = c;
            }
            if (n != null && w != null) {
                notifyChar = n;
                writeChar = w;
                log("serial link (guessed): notify " + n.getUuid() + ", write " + w.getUuid());
                return true;
            }
        }
        return false;
    }

    private static boolean canNotify(BluetoothGattCharacteristic c) {
        return (c.getProperties() & (BluetoothGattCharacteristic.PROPERTY_NOTIFY | BluetoothGattCharacteristic.PROPERTY_INDICATE)) != 0;
    }

    private static boolean canWrite(BluetoothGattCharacteristic c) {
        return (c.getProperties() & (BluetoothGattCharacteristic.PROPERTY_WRITE | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0;
    }

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                log("connected, asking for larger packets");
                if (!g.requestMtu(247)) g.discoverServices();
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                boolean wasReady = ready;
                ready = false;
                synchronized (stream) {
                    stream.notifyAll();
                }
                failReason = "disconnected (status " + status + ")";
                log("disconnected (status " + status + ")");
                // Open-UV5R-Mini asks to pair as soon as a phone connects; outside its pairing mode it refuses, and
                // Android drops the link (usually status 22, sometimes 5, 19 or 61). Say what to do instead of a number.
                if (!wasReady && notifyChar != null && !bonded(g.getDevice())
                        && (status == 22 || status == 5 || status == 19 || status == 61 || status == 137)) {
                    failReason = PAIR_HELP;
                    log("the radio closed the link before pairing finished");
                } else if (!wasReady && status == 19 && bonded(g.getDevice())) {
                    failReason = REPAIR_HELP;
                }
                if (readyLatch != null) readyLatch.countDown();
                try {
                    g.close();
                } catch (Exception ignored) {
                }
                if (g == gatt) gatt = null;
                if (wasReady) listener.onDisconnected();
            }
        }

        @Override
        public void onMtuChanged(BluetoothGatt g, int mtu, int status) {
            log("MTU " + mtu);
            if (status == BluetoothGatt.GATT_SUCCESS) RadioLink.this.mtu = mtu;
            g.discoverServices();
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            BluetoothGattService svc = g.getService(SERVICE);
            BluetoothGattCharacteristic ind;
            if (svc == null) {
                if (!findSerial(g)) {
                    failReason = "this device isn't a radio PocketRepeater knows (no radio or serial service)";
                    log(failReason);
                    readyLatch.countDown();
                    return;
                }
                ind = notifyChar;
            } else {
                writeChar = svc.getCharacteristic(WRITE);
                ind = svc.getCharacteristic(INDICATE);
            }
            if (writeChar == null || ind == null) {
                failReason = "radio service is missing its characteristics";
                log(failReason);
                readyLatch.countDown();
                return;
            }
            g.setCharacteristicNotification(ind, true);
            BluetoothGattDescriptor d = ind.getDescriptor(CCCD);
            if (d == null) {
                ready = true;
                log("ready (no CCCD)");
                readyLatch.countDown();
                return;
            }
            byte[] val = (ind.getProperties() & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
                    ? BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                    : BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE;
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeDescriptor(d, val);
            } else {
                d.setValue(val);
                g.writeDescriptor(d);
            }
        }

        @Override
        public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                ready = true;
                log("ready");
            } else if (status == 5 || status == 8 || status == 15 || status == 137) {
                // the radio only talks to a paired phone (Open-UV5R-Mini's default): start Android's pairing
                boolean asked = false;
                try {
                    asked = g.getDevice().getBondState() == android.bluetooth.BluetoothDevice.BOND_NONE && g.getDevice().createBond();
                } catch (SecurityException e) {
                    log("pairing: " + e.getMessage());
                }
                failReason = PAIR_HELP + (asked ? "" : " (or pair it in Android's Bluetooth settings)");
                log("needs pairing (status " + status + ")" + (asked ? "; pairing prompt started" : ""));
                if (!descRetried && (asked || bonding(g.getDevice()))) {
                    // the code is being typed: once paired, turn the replies on again on the same link
                    descRetried = true;
                    final BluetoothDevice dev = g.getDevice();
                    new Thread(() -> {
                        long end = System.currentTimeMillis() + 90000;
                        try {
                            while (bonding(dev) && System.currentTimeMillis() < end && gatt == g) Thread.sleep(300);
                            if (bonded(dev) && gatt == g) {
                                log("paired; turning on radio replies again");
                                byte[] val = d.getCharacteristic() != null
                                        && (d.getCharacteristic().getProperties() & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
                                        ? BluetoothGattDescriptor.ENABLE_INDICATION_VALUE : BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE;
                                if (Build.VERSION.SDK_INT >= 33) {
                                    g.writeDescriptor(d, val);
                                } else {
                                    d.setValue(val);
                                    g.writeDescriptor(d);
                                }
                                return;
                            }
                        } catch (Exception e) {
                            log("pairing: " + e.getMessage());
                        }
                        readyLatch.countDown();
                    }).start();
                    return;
                }
            } else {
                failReason = "couldn't turn on radio replies (status " + status + ")";
                log(failReason);
            }
            readyLatch.countDown();
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
            if (status != BluetoothGatt.GATT_SUCCESS) log("write status " + status);
            CountDownLatch l = writeLatch;
            if (l != null) l.countDown();
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
            received(c, value);
        }

        @Override
        @SuppressWarnings("deprecation")
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            if (Build.VERSION.SDK_INT >= 33) return; // the 3-arg version handles it
            received(c, c.getValue());
        }
    };

    private void received(BluetoothGattCharacteristic c, byte[] value) {
        if (value == null) return;
        BluetoothGattCharacteristic nc = notifyChar;
        if (nc != null) {
            if (!nc.getUuid().equals(c.getUuid())) return;
            synchronized (stream) {
                stream.write(value, 0, value.length);
                stream.notifyAll();
            }
            return;
        }
        if (!INDICATE.equals(c.getUuid())) return;
        log("RX " + Bits.hex(value));
        Proto.Msg m = compactDecode(value);
        if (m == null) {
            m = Proto.decode(value);
            if (m != null && framing >= 0 && m.reply && m.command == Proto.CMD_GET_DEV_INFO) standardSeen = true;
        }
        if (m != null) inbox.offer(m);
    }

    /**
     * Compact replies look like FF 01 hi lo status payload: the reply bit is in hi, and hi is either
     * the high byte of the command or the group. Turned into a normal message. A status-only "no"
     * (5 bytes) is dropped so negotiation moves on to the next layout.
     */
    private Proto.Msg compactDecode(byte[] v) {
        if (v.length < 5 || (v[0] & 0xFF) != 0xFF || v[1] != 0x01) return null;
        int hi = v[2] & 0xFF, lo = v[3] & 0xFF;
        if ((hi & 0x80) == 0) return null;
        if (framing < 0) {
            if (hi == 0x80 && lo == 0x02 && v[4] == 1) compactHint = true;   // the tell-tale
            return new Proto.Msg(Proto.GROUP_BASIC, true, -1, new byte[]{v[4]});
        }
        if (v.length == 5 && v[4] != 0) return new Proto.Msg(Proto.GROUP_BASIC, true, -1, new byte[]{v[4]});
        int cmd = (hi & 0x7F) == Proto.GROUP_BASIC ? lo : (((hi & 0x7F) << 8) | lo);
        byte[] body = new byte[v.length - 4];
        System.arraycopy(v, 4, body, 0, body.length);
        return new Proto.Msg(Proto.GROUP_BASIC, true, cmd, body);
    }
}
