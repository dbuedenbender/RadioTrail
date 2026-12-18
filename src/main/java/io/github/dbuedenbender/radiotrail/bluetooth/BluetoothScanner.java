package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.support.Diagnostics;
import io.github.dbuedenbender.radiotrail.winrt.ComPtr;
import io.github.dbuedenbender.radiotrail.winrt.WinRt;

import com.sun.jna.Callback;
import com.sun.jna.CallbackReference;
import com.sun.jna.CallbackThreadInitializer;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.COM.IUnknown;
import com.sun.jna.platform.win32.Guid.GUID;
import com.sun.jna.platform.win32.Guid.IID;
import com.sun.jna.ptr.LongByReference;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.concurrent.ConcurrentHashMap;

/**
 * BLE scan via Windows.Devices.Bluetooth.Advertisement.BluetoothLEAdvertisementWatcher (WinRT) using JNA, without .NET.
 * The adapter and paired classic devices are provided by {@link ClassicBluetooth}.
 * IIDs and vtable order match the Windows metadata (Windows.Devices.winmd).
 * The constructor, {@link #snapshot} and {@link #close} must run on the same thread;
 * the advertisements arrive on Windows thread pool threads.
 */
public final class BluetoothScanner implements BleSource {

    public interface InvokeFn extends Callback {
        int invoke(Pointer self, Pointer sender, Pointer args);
    }

    public interface QueryInterfaceFn extends Callback {
        int invoke(Pointer self, Pointer riid, Pointer ppv);
    }

    public interface RefCountFn extends Callback {
        int invoke(Pointer self);
    }

    private static final String CLASS_WATCHER = "Windows.Devices.Bluetooth.Advertisement.BluetoothLEAdvertisementWatcher";

    private static final IID IID_IWatcher = new IID("{A6AC336F-F3D3-4297-8D6C-C81EA6623F40}");
    private static final IID IID_IReceivedEventArgs2 = new IID("{12D9C87B-0399-5F0E-A348-53B02B6B162E}");
    /** TypedEventHandler&lt;BluetoothLEAdvertisementWatcher, BluetoothLEAdvertisementReceivedEventArgs&gt; */
    private static final IID IID_ReceivedHandler = new IID("{90EB4ECA-D465-5EA0-A61C-033C8C5ECEF2}");
    private static final IID IID_IAgileObject = new IID("{94EA2B94-E9CC-49E0-C0FF-EE64CA8F5B90}");

    // IInspectable occupies vtable slots 0-5
    private static final int WATCHER_STATUS = 10;
    private static final int WATCHER_PUT_SCANNING_MODE = 12;
    private static final int WATCHER_START = 17;
    private static final int WATCHER_STOP = 18;
    private static final int WATCHER_ADD_RECEIVED = 19;
    private static final int WATCHER_REMOVE_RECEIVED = 20;
    private static final int ARGS_RSSI = 6;
    private static final int ARGS_ADDRESS = 7;
    private static final int ARGS_ADVERTISEMENT = 10;
    private static final int ARGS2_ADDRESS_TYPE = 6;
    private static final int ARGS2_TX_POWER = 7;
    private static final int ARGS2_IS_CONNECTABLE = 9;
    private static final int ADVERTISEMENT_DATA_SECTIONS = 12;
    private static final int SECTION_DATA_TYPE = 6;
    private static final int SECTION_DATA = 8;

    private static final int SCANNING_MODE_ACTIVE = 1;
    private static final int STATUS_STARTED = 1;
    private static final int STATUS_ABORTED = 4;
    private static final int ADDRESS_PUBLIC = 0;
    private static final int ADDRESS_RANDOM = 1;
    private static final int S_OK = 0;
    private static final int E_NOINTERFACE = 0x80004002;

    /** Weight of a new RSSI value in the smoothing. */
    private static final double RSSI_SMOOTHING = 0.3;
    /** Windows reports this level when it has none for the packet. */
    static final int RSSI_UNKNOWN = -127;

    private final ComPtr watcher;
    private final boolean uninitialize;
    private final long receivedToken;
    private final Map<Long, Entry> entries = new ConcurrentHashMap<>();
    private final Listener listener;
    private final Memory handlerObject;
    private final Memory handlerVtbl;
    // Strong references so that the GC does not collect the native callbacks
    private final QueryInterfaceFn queryInterfaceFn;
    private final RefCountFn addRefFn;
    private final RefCountFn releaseFn;
    private final InvokeFn invokeFn;

    public BluetoothScanner(Listener listener) {
        this.listener = listener;
        Diagnostics.log("BLE: activating advertisement watcher");
        uninitialize = WinRt.initialize();
        try {
            watcher = WinRt.activate(CLASS_WATCHER, IID_IWatcher);
        } catch (RuntimeException | LinkageError e) {
            if (uninitialize) {
                WinRt.uninitialize();
            }
            throw e;
        }
        Diagnostics.log("BLE: advertisement watcher activated");

        int ps = Native.POINTER_SIZE;
        handlerVtbl = new Memory(4L * ps);
        handlerObject = new Memory(ps);
        handlerObject.setPointer(0, handlerVtbl);
        queryInterfaceFn = (self, riid, ppv) -> {
            String iid = new GUID(riid).toGuidString();
            if (iid.equalsIgnoreCase(IUnknown.IID_IUNKNOWN.toGuidString())
                    || iid.equalsIgnoreCase(IID_IAgileObject.toGuidString())
                    || iid.equalsIgnoreCase(IID_ReceivedHandler.toGuidString())) {
                ppv.setPointer(0, handlerObject);
                return S_OK;
            }
            ppv.setPointer(0, Pointer.NULL);
            return E_NOINTERFACE;
        };
        addRefFn = self -> 1;
        releaseFn = self -> 1;
        // Errors in the callback must not propagate into the native code
        invokeFn = (self, sender, args) -> {
            try {
                received(new ComPtr(args));
            } catch (RuntimeException ignored) {
                // Errors in the callback must not propagate into the native code
            }
            return S_OK;
        };
        // Keep thread pool threads attached instead of attaching them to the JVM again for every advertisement
        Native.setCallbackThreadInitializer(invokeFn, new CallbackThreadInitializer(true, false, "ble-advertisement"));
        handlerVtbl.setPointer(0, CallbackReference.getFunctionPointer(queryInterfaceFn));
        handlerVtbl.setPointer(ps, CallbackReference.getFunctionPointer(addRefFn));
        handlerVtbl.setPointer(2L * ps, CallbackReference.getFunctionPointer(releaseFn));
        handlerVtbl.setPointer(3L * ps, CallbackReference.getFunctionPointer(invokeFn));

        watcher.call(WATCHER_PUT_SCANNING_MODE, SCANNING_MODE_ACTIVE);
        LongByReference token = new LongByReference();
        int hr = watcher.call(WATCHER_ADD_RECEIVED, handlerObject, token).intValue();
        if (hr < 0) {
            watcher.Release();
            if (uninitialize) {
                WinRt.uninitialize();
            }
            throw new IllegalStateException(String.format("add_Received (0x%08X)", hr));
        }
        receivedToken = token.getValue();
        Diagnostics.log("BLE: starting advertisement watcher");
        watcher.call(WATCHER_START);
        Diagnostics.log("BLE: advertisement watcher started");
    }

    /**
     * @param maxAge devices not heard from for this long drop out of the list
     */
    @Override
    public BluetoothSnapshot snapshot(Duration maxAge) {
        Instant now = Instant.now();
        BluetoothAdapter adapter = ClassicBluetooth.adapter();
        Integer status = WinRt.int32(watcher, WATCHER_STATUS);
        if (status == null || status != STATUS_STARTED) {
            // restart, e.g. after the radio module has been switched back on
            watcher.call(WATCHER_START);
            status = WinRt.int32(watcher, WATCHER_STATUS);
        }
        Text error = null;
        if (adapter == null) {
            error = Text.of("ble.err.noAdapter");
        } else if (status != null && status == STATUS_ABORTED) {
            error = Text.of("ble.err.aborted");
        }
        Instant oldest = now.minus(maxAge);
        entries.values().removeIf(e -> e.lastSeen().isBefore(oldest));
        List<BleDevice> devices = new ArrayList<>(entries.size());
        for (Entry e : entries.values()) {
            BleDevice device = e.toDevice();
            if (device != null) {
                devices.add(device);
            }
        }
        boolean scanning = status != null && status == STATUS_STARTED;
        return new BluetoothSnapshot(now, adapter, scanning, List.copyOf(devices), ClassicBluetooth.paired(), error);
    }

    @Override
    public void clear() {
        entries.clear();
    }

    private void received(ComPtr args) {
        Integer rssi = WinRt.int16(args, ARGS_RSSI);
        Long address = WinRt.int64(args, ARGS_ADDRESS);
        if (rssi == null || address == null) {
            return;
        }
        Advertisement ad = readAdvertisement(args);
        int addressType = -1;
        Integer txPower = null;
        Boolean connectable = null;
        ComPtr args2 = WinRt.query(args, IID_IReceivedEventArgs2);
        if (args2 != null) {
            try {
                Integer type = WinRt.int32(args2, ARGS2_ADDRESS_TYPE);
                addressType = type == null ? -1 : type;
                txPower = WinRt.refShort(args2, ARGS2_TX_POWER);
                connectable = WinRt.bool(args2, ARGS2_IS_CONNECTABLE);
            } finally {
                args2.Release();
            }
        }
        if (txPower != null && ad.txPower == null) {
            ad.txPower = txPower;
        }
        entries.computeIfAbsent(address, Entry::new).update(rssi, ad, addressType, connectable);
        if (measured(rssi)) {
            listener.received(address, rssi);
        }
    }

    /** Rebuilds the AD structures of the packet from the DataSections. */
    private static Advertisement readAdvertisement(ComPtr args) {
        Advertisement ad = new Advertisement();
        ComPtr advertisement = WinRt.object(args, ARGS_ADVERTISEMENT);
        if (advertisement == null) {
            return ad;
        }
        try {
            WinRt.forEach(advertisement, ADVERTISEMENT_DATA_SECTIONS, section -> {
                Integer type = WinRt.uint8(section, SECTION_DATA_TYPE);
                byte[] data = WinRt.bytes(section, SECTION_DATA);
                if (type != null && data != null) {
                    ad.add(type, data);
                }
            });
        } finally {
            advertisement.Release();
        }
        return ad;
    }

    /** 48-bit address as XX:XX:XX:XX:XX:XX. */
    static String mac(long address) {
        StringJoiner joiner = new StringJoiner(":");
        for (int shift = 40; shift >= 0; shift -= 8) {
            joiner.add(String.format("%02X", (address >> shift) & 0xFF));
        }
        return joiner.toString();
    }

    /** Address type; for random addresses the top two bits determine the subtype. */
    static Text addressType(int type, long address) {
        if (address == 0) {
            return Text.of("ble.addr.anonymous");
        }
        if (type == ADDRESS_PUBLIC) {
            return Text.of("ble.addr.public");
        }
        if (type < 0) {
            return Text.of("common.unknown");
        }
        return switch ((int) (address >> 46) & 0x03) {
            case 0x03 -> Text.of("ble.addr.static");
            case 0x01 -> Text.of("ble.addr.private");
            default -> Text.of("ble.addr.random");
        };
    }

    @Override
    public void close() {
        Diagnostics.log("BLE: stopping advertisement watcher");
        watcher.call(WATCHER_REMOVE_RECEIVED, receivedToken);
        watcher.call(WATCHER_STOP);
        watcher.Release();
        if (uninitialize) {
            WinRt.uninitialize();
        }
        Diagnostics.log("BLE: advertisement watcher stopped");
    }

    /** A real level, not the placeholder {@link #RSSI_UNKNOWN}. */
    static boolean measured(int rssi) {
        return rssi > RSSI_UNKNOWN;
    }

    /** Collected data of a device; updated from several thread pool threads. */
    private static final class Entry {
        private final long address;
        private final Advertisement data = new Advertisement();
        private final Instant firstSeen = Instant.now();
        private Instant lastSeen = firstSeen;
        private double rssi = Double.NaN;
        private int count;
        private int addressType = -1;
        private boolean connectable;

        Entry(long address) {
            this.address = address;
        }

        synchronized void update(int newRssi, Advertisement ad, int type, Boolean isConnectable) {
            if (measured(newRssi)) {
                rssi = Double.isNaN(rssi) ? newRssi : rssi + RSSI_SMOOTHING * (newRssi - rssi);
            }
            data.merge(ad);
            count++;
            lastSeen = Instant.now();
            if (type >= 0) {
                addressType = type;
            }
            if (isConnectable != null && isConnectable) {
                connectable = true; // scan responses never report themselves as connectable
            }
        }

        synchronized Instant lastSeen() {
            return lastSeen;
        }

        /** @return null as long as no advertisement with a measured level has been recorded yet */
        synchronized BleDevice toDevice() {
            if (count == 0 || Double.isNaN(rssi)) {
                return null;
            }
            return new BleDevice(mac(address), address, addressType == ADDRESS_RANDOM,
                    addressType(addressType, address), data.name, data.kind(), data.beacon(), data.manufacturer(),
                    (int) Math.round(rssi), data.txPower, Advertisement.estimateDistance(rssi, data.powerAt1m()),
                    connectable, data.services(), Collections.unmodifiableMap(Readings.of(data)), count, firstSeen,
                    lastSeen);
        }
    }
}
