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
 * BLE link to a Benshi-protocol radio. One request at a time: send a command, wait for its reply.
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

    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic writeChar;
    private volatile boolean ready;
    private volatile String failReason;
    private CountDownLatch readyLatch;
    private volatile CountDownLatch writeLatch;
    private final LinkedBlockingQueue<Proto.Msg> inbox = new LinkedBlockingQueue<>();
    String deviceName = "";

    RadioLink(Context ctx, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.listener = listener;
    }

    boolean isReady() {
        return ready;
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
        gatt = dev.connectGatt(ctx, false, callback, BluetoothDevice.TRANSPORT_LE);
        if (gatt == null) {
            failReason = "connectGatt failed";
            return false;
        }
        readyLatch.await(timeoutMs, TimeUnit.MILLISECONDS);
        if (!ready) close();
        return ready;
    }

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
     * Blocking. Sends a message and waits for the reply to that command.
     * Returns null on timeout. Tries twice.
     */
    synchronized Proto.Msg request(byte[] msg, long timeoutMs) throws InterruptedException {
        Proto.Msg sent = Proto.decode(msg);
        for (int attempt = 0; attempt < 2; attempt++) {
            if (!ready) return null;
            inbox.clear();
            if (!write(msg)) {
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
        return ready && write(msg);
    }

    private boolean write(byte[] data) throws InterruptedException {
        BluetoothGatt g = gatt;
        BluetoothGattCharacteristic ch = writeChar;
        if (g == null || ch == null) return false;
        boolean withResponse = (ch.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0;
        int type = withResponse ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
        log("TX " + Bits.hex(data));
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

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                log("connected, asking for larger packets");
                if (!g.requestMtu(247)) g.discoverServices();
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                boolean wasReady = ready;
                ready = false;
                failReason = "disconnected (status " + status + ")";
                log("disconnected (status " + status + ")");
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
            g.discoverServices();
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            BluetoothGattService svc = g.getService(SERVICE);
            if (svc == null) {
                failReason = "this device doesn't have the radio service (is it a UV-Pro / VR-N76 type radio?)";
                log(failReason);
                readyLatch.countDown();
                return;
            }
            writeChar = svc.getCharacteristic(WRITE);
            BluetoothGattCharacteristic ind = svc.getCharacteristic(INDICATE);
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
        if (!INDICATE.equals(c.getUuid()) || value == null) return;
        log("RX " + Bits.hex(value));
        Proto.Msg m = Proto.decode(value);
        if (m != null) inbox.offer(m);
    }
}
