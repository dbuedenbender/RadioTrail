package io.github.dbuedenbender.radiotrail.bluetooth;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinNT.HANDLE;
import com.sun.jna.ptr.PointerByReference;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Classic Bluetooth via BluetoothApis.dll (bluetoothapis.h): own adapter as well as paired,
 * remembered and connected devices. Structures in x64 layout. Windows does not list pure BLE devices here.
 */
final class ClassicBluetooth {

    interface BluetoothApis extends Library {
        BluetoothApis INSTANCE = Native.load("BluetoothApis", BluetoothApis.class);

        Pointer BluetoothFindFirstRadio(Pointer params, PointerByReference radio);

        boolean BluetoothFindRadioClose(Pointer find);

        int BluetoothGetRadioInfo(Pointer radio, Pointer info);

        Pointer BluetoothFindFirstDevice(Pointer params, Pointer info);

        boolean BluetoothFindNextDevice(Pointer find, Pointer info);

        boolean BluetoothFindDeviceClose(Pointer find);
    }

    // BLUETOOTH_RADIO_INFO (520 bytes)
    private static final int RADIO_INFO_SIZE = 520;
    private static final int RADIO_ADDRESS = 8;
    private static final int RADIO_NAME = 16;
    private static final int RADIO_MANUFACTURER = 518;
    // BLUETOOTH_DEVICE_SEARCH_PARAMS (40 bytes)
    private static final int SEARCH_PARAMS_SIZE = 40;
    // BLUETOOTH_DEVICE_INFO (560 bytes)
    private static final int DEVICE_INFO_SIZE = 560;
    private static final int DEVICE_ADDRESS = 8;
    private static final int DEVICE_CLASS = 16;
    private static final int DEVICE_CONNECTED = 20;
    private static final int DEVICE_AUTHENTICATED = 28;
    private static final int DEVICE_LAST_SEEN = 32;
    private static final int DEVICE_LAST_USED = 48;
    private static final int DEVICE_NAME = 64;

    private ClassicBluetooth() {
    }

    /** First Bluetooth adapter, null if none is present or switched on. */
    static BluetoothAdapter adapter() {
        Memory params = new Memory(4);
        params.setInt(0, 4);
        PointerByReference radio = new PointerByReference();
        Pointer find = BluetoothApis.INSTANCE.BluetoothFindFirstRadio(params, radio);
        if (find == null) {
            return null;
        }
        try {
            Memory info = new Memory(RADIO_INFO_SIZE);
            info.clear();
            info.setInt(0, RADIO_INFO_SIZE);
            if (BluetoothApis.INSTANCE.BluetoothGetRadioInfo(radio.getValue(), info) != 0) {
                return null;
            }
            return new BluetoothAdapter(info.getWideString(RADIO_NAME), BluetoothScanner.mac(info.getLong(RADIO_ADDRESS)),
                    Advertisement.company(info.getShort(RADIO_MANUFACTURER) & 0xFFFF));
        } finally {
            Kernel32.INSTANCE.CloseHandle(new HANDLE(radio.getValue()));
            BluetoothApis.INSTANCE.BluetoothFindRadioClose(find);
        }
    }

    /** Paired, remembered and connected classic devices; without inquiry, hence without waiting time. */
    static List<PairedDevice> paired() {
        Memory params = new Memory(SEARCH_PARAMS_SIZE);
        params.clear();
        params.setInt(0, SEARCH_PARAMS_SIZE);
        params.setInt(4, 1);  // fReturnAuthenticated
        params.setInt(8, 1);  // fReturnRemembered
        params.setInt(16, 1); // fReturnConnected
        Memory info = new Memory(DEVICE_INFO_SIZE);
        info.clear();
        info.setInt(0, DEVICE_INFO_SIZE);
        Pointer find = BluetoothApis.INSTANCE.BluetoothFindFirstDevice(params, info);
        if (find == null) {
            return List.of();
        }
        List<PairedDevice> result = new ArrayList<>();
        try {
            do {
                result.add(new PairedDevice(
                        info.getWideString(DEVICE_NAME),
                        BluetoothScanner.mac(info.getLong(DEVICE_ADDRESS)),
                        deviceClass(info.getInt(DEVICE_CLASS)),
                        info.getInt(DEVICE_CONNECTED) != 0,
                        info.getInt(DEVICE_AUTHENTICATED) != 0,
                        systemTime(info, DEVICE_LAST_SEEN),
                        systemTime(info, DEVICE_LAST_USED)));
                info.clear();
                info.setInt(0, DEVICE_INFO_SIZE);
            } while (BluetoothApis.INSTANCE.BluetoothFindNextDevice(find, info));
        } finally {
            BluetoothApis.INSTANCE.BluetoothFindDeviceClose(find);
        }
        return List.copyOf(result);
    }

    /** Major class from the Class of Device (bits 8-12). */
    static Text deviceClass(int cod) {
        return switch ((cod >> 8) & 0x1F) {
            case 1 -> Text.of("bt.class.computer");
            case 2 -> Text.of("bt.class.phone");
            case 3 -> Text.of("bt.class.network");
            case 4 -> Text.of("bt.class.audio");
            case 5 -> Text.of("bt.class.peripheral");
            case 6 -> Text.of("bt.class.imaging");
            case 7 -> Text.of("bt.class.wearable");
            case 8 -> Text.of("bt.class.toy");
            case 9 -> Text.of("bt.class.health");
            default -> Text.of("common.unknown");
        };
    }

    /** SYSTEMTIME in UTC; year 0 means "never". */
    private static Instant systemTime(Pointer p, long offset) {
        int year = p.getShort(offset) & 0xFFFF;
        if (year < 1601) {
            return null;
        }
        try {
            return ZonedDateTime.of(year, p.getShort(offset + 2), p.getShort(offset + 6), p.getShort(offset + 8),
                    p.getShort(offset + 10), p.getShort(offset + 12), p.getShort(offset + 14) * 1_000_000,
                    ZoneOffset.UTC).toInstant();
        } catch (DateTimeException e) {
            return null;
        }
    }
}
