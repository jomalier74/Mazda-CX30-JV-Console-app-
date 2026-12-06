package com.jv.cx30console;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Talks to a Bluetooth Low Energy OBD-II adapter (ELM327 type, e.g. Vgate iCar Pro BLE).
 * Everything runs on the main thread; results go into CarData.
 * Read-only: it never sends commands that clear codes or change the car.
 */
@SuppressLint("MissingPermission")
public class ObdManager {

    public interface ScanListener {
        void onDevices(List<BluetoothDevice> devices, List<String> names);
    }

    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final String[] INIT = {"ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATAT1", "ATSP0", "0100"};

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic writeChar, notifyChar;
    private String address;
    private boolean wanted;

    private final StringBuilder buf = new StringBuilder();
    private final ArrayDeque<String> queue = new ArrayDeque<>();
    private String pending;
    private int timeouts;
    private int cycle;
    private boolean ready;
    private final Map<String, Integer> fails = new HashMap<>();
    private final Set<String> unsupported = new HashSet<>();

    private final Runnable timeoutRun = () -> onResponse(null);

    public ObdManager(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    private BluetoothAdapter adapter() {
        BluetoothManager bm = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
        return bm == null ? null : bm.getAdapter();
    }

    public boolean bluetoothOn() {
        BluetoothAdapter a = adapter();
        return a != null && a.isEnabled();
    }

    // ---------- scanning ----------

    private ScanCallback scanCb;

    public void scan(ScanListener listener) {
        BluetoothAdapter a = adapter();
        if (a == null || !a.isEnabled()) {
            listener.onDevices(new ArrayList<>(), new ArrayList<>());
            return;
        }
        BluetoothLeScanner sc = a.getBluetoothLeScanner();
        if (sc == null) {
            listener.onDevices(new ArrayList<>(), new ArrayList<>());
            return;
        }
        final Map<String, BluetoothDevice> found = new HashMap<>();
        final Map<String, String> names = new HashMap<>();
        scanCb = new ScanCallback() {
            @Override
            public void onScanResult(int callbackType, ScanResult result) {
                BluetoothDevice d = result.getDevice();
                String n = result.getScanRecord() != null ? result.getScanRecord().getDeviceName() : null;
                if (n == null) {
                    try {
                        n = d.getName();
                    } catch (Exception ignored) {
                    }
                }
                if (n == null || n.trim().isEmpty()) return;
                found.put(d.getAddress(), d);
                names.put(d.getAddress(), n);
            }
        };
        try {
            sc.startScan(scanCb);
        } catch (Exception e) {
            listener.onDevices(new ArrayList<>(), new ArrayList<>());
            return;
        }
        main.postDelayed(() -> {
            try {
                sc.stopScan(scanCb);
            } catch (Exception ignored) {
            }
            List<BluetoothDevice> likely = new ArrayList<>(), other = new ArrayList<>();
            for (BluetoothDevice d : found.values()) {
                String n = names.get(d.getAddress()).toLowerCase(Locale.US);
                if (n.contains("obd") || n.contains("vlink") || n.contains("icar") || n.contains("vgate")
                        || n.contains("elm") || n.contains("v-link") || n.contains("carly")) likely.add(d);
                else other.add(d);
            }
            likely.addAll(other);
            List<String> labels = new ArrayList<>();
            for (BluetoothDevice d : likely) labels.add(names.get(d.getAddress()) + "  ·  " + d.getAddress());
            listener.onDevices(likely, labels);
        }, 6000);
    }

    // ---------- connection ----------

    public void connect(String addr) {
        address = addr;
        wanted = true;
        doConnect();
    }

    private void doConnect() {
        if (!wanted || address == null) return;
        BluetoothAdapter a = adapter();
        if (a == null || !a.isEnabled()) {
            setState("Bluetooth is off");
            main.postDelayed(this::doConnect, 8000);
            return;
        }
        closeGatt();
        setState("Connecting to car…");
        try {
            BluetoothDevice d = a.getRemoteDevice(address);
            gatt = d.connectGatt(ctx, false, cb, BluetoothDevice.TRANSPORT_LE);
        } catch (Exception e) {
            setState("Can't reach the adapter");
            main.postDelayed(this::doConnect, 8000);
        }
    }

    public void disconnect() {
        wanted = false;
        main.removeCallbacksAndMessages(null);
        closeGatt();
        CarData.reset();
        setState("GPS only");
    }

    public boolean isWanted() {
        return wanted;
    }

    private void closeGatt() {
        ready = false;
        queue.clear();
        pending = null;
        main.removeCallbacks(timeoutRun);
        if (gatt != null) {
            try {
                gatt.disconnect();
                gatt.close();
            } catch (Exception ignored) {
            }
            gatt = null;
        }
        writeChar = notifyChar = null;
    }

    private void setState(String s) {
        CarData.state = s;
        CarData.changed();
    }

    private final BluetoothGattCallback cb = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            main.post(() -> {
                if (g != gatt) return;
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    setState("Adapter found…");
                    try {
                        g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH);
                        g.discoverServices();
                    } catch (Exception ignored) {
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    CarData.reset();
                    closeGatt();
                    if (wanted) {
                        setState("Reconnecting…");
                        main.postDelayed(ObdManager.this::doConnect, 5000);
                    } else {
                        setState("GPS only");
                    }
                }
            });
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            main.post(() -> {
                if (g != gatt) return;
                if (!pickCharacteristics(g)) {
                    setState("This adapter isn't supported");
                    return;
                }
                enableNotify(g);
            });
        }

        @Override
        public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
            main.postDelayed(ObdManager.this::startInit, 300);
        }

        @Override
        @SuppressWarnings("deprecation")
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            byte[] v = c.getValue();
            if (v != null) received(v);
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
            if (value != null) received(value);
        }
    };

    private boolean pickCharacteristics(BluetoothGatt g) {
        BluetoothGattCharacteristic bestW = null, bestN = null;
        for (BluetoothGattService s : g.getServices()) {
            String su = s.getUuid().toString().toLowerCase(Locale.US);
            if (su.startsWith("00001800") || su.startsWith("00001801") || su.startsWith("0000180a")) continue;
            BluetoothGattCharacteristic w = null, n = null;
            for (BluetoothGattCharacteristic c : s.getCharacteristics()) {
                int p = c.getProperties();
                if (n == null && (p & (BluetoothGattCharacteristic.PROPERTY_NOTIFY | BluetoothGattCharacteristic.PROPERTY_INDICATE)) != 0) n = c;
                if (w == null && (p & (BluetoothGattCharacteristic.PROPERTY_WRITE | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0) w = c;
            }
            if (w != null && n != null) {
                boolean known = su.startsWith("e7810a71") || su.startsWith("0000fff0") || su.startsWith("0000ffe0");
                if (bestW == null || known) {
                    bestW = w;
                    bestN = n;
                }
                if (known) break;
            }
        }
        writeChar = bestW;
        notifyChar = bestN;
        return writeChar != null && notifyChar != null;
    }

    @SuppressWarnings("deprecation")
    private void enableNotify(BluetoothGatt g) {
        try {
            g.setCharacteristicNotification(notifyChar, true);
            BluetoothGattDescriptor d = notifyChar.getDescriptor(CCCD);
            if (d == null) {
                main.postDelayed(this::startInit, 300);
                return;
            }
            byte[] val = (notifyChar.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                    ? BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE : BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
            boolean ok;
            if (Build.VERSION.SDK_INT >= 33) {
                ok = g.writeDescriptor(d, val) == 0;
            } else {
                d.setValue(val);
                ok = g.writeDescriptor(d);
            }
            if (!ok) main.postDelayed(this::startInit, 500);
        } catch (Exception e) {
            main.postDelayed(this::startInit, 500);
        }
    }

    // ---------- talking ELM327 ----------

    private void startInit() {
        if (gatt == null || ready) return;
        queue.clear();
        pending = null;
        buf.setLength(0);
        for (String c : INIT) queue.add(c);
        setState("Talking to car…");
        sendNext();
    }

    private void received(byte[] v) {
        final String s = new String(v, StandardCharsets.US_ASCII);
        main.post(() -> {
            buf.append(s);
            int i = buf.indexOf(">");
            if (i >= 0) {
                String resp = buf.substring(0, i);
                buf.delete(0, i + 1);
                onResponse(resp);
            }
        });
    }

    @SuppressWarnings("deprecation")
    private void send(String cmd) {
        if (gatt == null || writeChar == null) return;
        pending = cmd;
        byte[] bytes = (cmd + "\r").getBytes(StandardCharsets.US_ASCII);
        int type = (writeChar.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                gatt.writeCharacteristic(writeChar, bytes, type);
            } else {
                writeChar.setWriteType(type);
                writeChar.setValue(bytes);
                gatt.writeCharacteristic(writeChar);
            }
        } catch (Exception ignored) {
        }
        main.removeCallbacks(timeoutRun);
        long wait = cmd.equals("ATZ") ? 4000 : cmd.equals("0100") ? 9000 : cmd.equals("03") ? 5000 : 2500;
        main.postDelayed(timeoutRun, wait);
    }

    private void sendNext() {
        if (gatt == null) return;
        if (queue.isEmpty()) {
            if (!ready) return;
            cycle++;
            addIfSupported("010D");
            addIfSupported("010C");
            if (cycle % 5 == 1) {
                addIfSupported("0105");
                addIfSupported("012F");
                addIfSupported("0104");
                addIfSupported("010F");
                queue.add("ATRV");
            }
            if (cycle % 200 == 0) queue.add("03");
            main.postDelayed(this::sendNextNow, 80);
            return;
        }
        sendNow(queue.poll());
    }

    private void sendNextNow() {
        if (gatt == null || queue.isEmpty()) return;
        sendNow(queue.poll());
    }

    private void sendNow(String cmd) {
        if (cmd != null) send(cmd);
    }

    private void addIfSupported(String pid) {
        if (!unsupported.contains(pid)) queue.add(pid);
    }

    /** Asks the car for its check-engine codes again (read only). */
    public void readCodes() {
        if (ready) queue.addFirst("03");
    }

    private void onResponse(String resp) {
        main.removeCallbacks(timeoutRun);
        String cmd = pending;
        pending = null;
        if (cmd == null) {
            sendNext();
            return;
        }
        if (resp == null) {
            timeouts++;
            if (timeouts >= 5 && wanted) {
                timeouts = 0;
                setState("Car not answering, reconnecting…");
                CarData.reset();
                closeGatt();
                main.postDelayed(this::doConnect, 3000);
                return;
            }
        } else {
            timeouts = 0;
        }
        handle(cmd, resp == null ? "" : resp.replace('\r', '\n'));
        sendNext();
    }

    private void handle(String cmd, String r) {
        if (cmd.equals("0100")) {
            if (ObdParse.pidBytes(r, "00", 4) != null) {
                ready = true;
                CarData.connected = true;
                setState("Car connected");
                queue.add("03");
            } else {
                setState("Turn the car on (ignition)");
                main.postDelayed(() -> {
                    if (gatt != null && !ready) {
                        queue.add("0100");
                        sendNext();
                    }
                }, 5000);
            }
            return;
        }
        if (cmd.startsWith("AT")) {
            if (cmd.equals("ATRV")) {
                float v = ObdParse.volts(r);
                if (v > 0) {
                    CarData.volts = v;
                    CarData.changed();
                }
            }
            return;
        }
        if (cmd.equals("03")) {
            if (!ObdParse.isError(r) || r.toUpperCase(Locale.US).contains("NO DATA")) {
                CarData.codes = DtcInfo.parseMode03(r);
                CarData.changed();
            }
            return;
        }
        String pid = cmd.substring(2);
        int[] b = ObdParse.pidBytes(r, pid, pid.equals("0C") ? 2 : 1);
        if (b == null) {
            int f = fails.containsKey(pid) ? fails.get(pid) + 1 : 1;
            fails.put(pid, f);
            if (f >= 3 && ObdParse.isError(r)) unsupported.add(cmd);
            return;
        }
        fails.remove(pid);
        switch (pid) {
            case "0D":
                CarData.speedKmh = b[0];
                CarData.speedTime = System.currentTimeMillis();
                break;
            case "0C":
                CarData.rpm = (b[0] * 256 + b[1]) / 4;
                break;
            case "05":
                CarData.coolantC = b[0] - 40;
                break;
            case "0F":
                CarData.intakeC = b[0] - 40;
                break;
            case "2F":
                CarData.fuelPct = Math.round(b[0] * 100f / 255f);
                break;
            case "04":
                CarData.loadPct = Math.round(b[0] * 100f / 255f);
                break;
            default:
                break;
        }
        CarData.changed();
    }
}
