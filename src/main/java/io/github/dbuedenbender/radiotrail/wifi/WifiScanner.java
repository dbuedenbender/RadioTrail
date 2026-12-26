package io.github.dbuedenbender.radiotrail.wifi;

import io.github.dbuedenbender.radiotrail.i18n.I18n;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/**
 * Reads Wi-Fi information via the Native Wifi API (wlanapi.dll) using JNA.
 * The structures are read directly via offsets (x64 layout from wlanapi.h / windot11.h),
 * the Information Elements of the beacons are parsed by this code itself.
 * All calls from the same thread.
 */
public final class WifiScanner implements WifiSource {

    public interface WlanApi extends Library {
        WlanApi INSTANCE = Native.load("wlanapi", WlanApi.class);

        int WlanOpenHandle(int clientVersion, Pointer reserved, IntByReference negotiatedVersion, PointerByReference clientHandle);

        int WlanCloseHandle(Pointer clientHandle, Pointer reserved);

        int WlanEnumInterfaces(Pointer clientHandle, Pointer reserved, PointerByReference interfaceList);

        int WlanScan(Pointer clientHandle, Pointer interfaceGuid, Pointer dot11Ssid, Pointer ieData, Pointer reserved);

        int WlanGetNetworkBssList(Pointer clientHandle, Pointer interfaceGuid, Pointer dot11Ssid, int bssType,
                boolean securityEnabled, Pointer reserved, PointerByReference bssList);

        int WlanQueryInterface(Pointer clientHandle, Pointer interfaceGuid, int opCode, Pointer reserved,
                IntByReference dataSize, PointerByReference data, IntByReference opcodeValueType);

        void WlanFreeMemory(Pointer memory);
    }

    private static final int CLIENT_VERSION = 2;
    private static final int ERROR_ACCESS_DENIED = 5;
    private static final int DOT11_BSS_TYPE_ANY = 3;
    private static final int OPCODE_CURRENT_CONNECTION = 7;
    private static final int OPCODE_CHANNEL_NUMBER = 8;
    private static final int OPCODE_RSSI = 0x10000102;

    // WLAN_INTERFACE_INFO: GUID (16), WCHAR[256], WLAN_INTERFACE_STATE
    private static final int INTERFACE_INFO_SIZE = 532;
    private static final int INTERFACE_DESCRIPTION = 16;
    private static final int INTERFACE_STATE = 528;
    private static final int STATE_CONNECTED = 1;

    // WLAN_BSS_ENTRY (360 bytes)
    private static final int BSS_ENTRY_SIZE = 360;
    private static final int BSS_SSID = 0;
    private static final int BSS_BSSID = 40;
    private static final int BSS_PHY_TYPE = 52;
    private static final int BSS_RSSI = 56;
    private static final int BSS_LINK_QUALITY = 60;
    private static final int BSS_BEACON_PERIOD = 66;
    private static final int BSS_HOST_TIMESTAMP = 80;
    private static final int BSS_CAPABILITY = 88;
    private static final int BSS_CENTER_FREQUENCY_KHZ = 92;
    private static final int BSS_IE_OFFSET = 352;
    private static final int BSS_IE_SIZE = 356;

    // WLAN_CONNECTION_ATTRIBUTES
    private static final int CONN_STATE = 0;
    private static final int CONN_PROFILE = 8;
    private static final int CONN_SSID = 520;
    private static final int CONN_BSSID = 560;
    private static final int CONN_PHY_TYPE = 568;
    private static final int CONN_SIGNAL_QUALITY = 576;
    private static final int CONN_RX_RATE = 580;
    private static final int CONN_TX_RATE = 584;
    private static final int CONN_SECURITY_ENABLED = 588;
    private static final int CONN_AUTH = 596;
    private static final int CONN_CIPHER = 600;


    /** 1970-01-01 in milliseconds since 1601-01-01. */
    private static final long FILETIME_EPOCH_MS = 11_644_473_600_000L;
    private static final Duration CLOCK_TOLERANCE = Duration.ofSeconds(1);
    private static final Duration OLDEST_ENTRY = Duration.ofDays(1);

    private final Pointer handle;

    public WifiScanner() {
        IntByReference negotiated = new IntByReference();
        PointerByReference clientHandle = new PointerByReference();
        int rc = WlanApi.INSTANCE.WlanOpenHandle(CLIENT_VERSION, null, negotiated, clientHandle);
        if (rc != 0) {
            throw new IllegalStateException("WlanOpenHandle: " + rc);
        }
        handle = clientHandle.getValue();
    }

    /**
     * @param triggerScan additionally triggers a new scan; its results only
     *                    appear in the BSS list after a few seconds
     */
    @Override
    public WifiSnapshot scan(boolean triggerScan) {
        Instant now = Instant.now();
        PointerByReference pInterfaces = new PointerByReference();
        int rc = WlanApi.INSTANCE.WlanEnumInterfaces(handle, null, pInterfaces);
        if (rc != 0) {
            return WifiSnapshot.error(Text.of("wifi.err.call", "WlanEnumInterfaces", Integer.toString(rc)));
        }
        Pointer interfaces = pInterfaces.getValue();
        try {
            int count = interfaces.getInt(0);
            if (count == 0) {
                return WifiSnapshot.error(Text.of("wifi.err.noAdapter"));
            }
            int chosen = 0;
            for (int i = 0; i < count; i++) {
                if (interfaces.getInt(8L + (long) i * INTERFACE_INFO_SIZE + INTERFACE_STATE) == STATE_CONNECTED) {
                    chosen = i;
                    break;
                }
            }
            Pointer guid = interfaces.share(8L + (long) chosen * INTERFACE_INFO_SIZE);
            String adapter = guid.getWideString(INTERFACE_DESCRIPTION);
            if (triggerScan) {
                WlanApi.INSTANCE.WlanScan(handle, guid, null, null, null);
            }
            WifiConnection connection = queryConnection(guid, adapter);

            PointerByReference pBss = new PointerByReference();
            rc = WlanApi.INSTANCE.WlanGetNetworkBssList(handle, guid, null, DOT11_BSS_TYPE_ANY, false, null, pBss);
            if (rc == ERROR_ACCESS_DENIED) {
                return new WifiSnapshot(now, adapter, connection, List.of(),
                        Text.of("wifi.err.accessDenied"));
            }
            if (rc != 0) {
                return new WifiSnapshot(now, adapter, connection, List.of(),
                        Text.of("wifi.err.call", "WlanGetNetworkBssList", Integer.toString(rc)));
            }
            Pointer bss = pBss.getValue();
            try {
                int n = bss.getInt(4);
                String connectedBssid = connection == null ? null : connection.bssid();
                List<AccessPoint> accessPoints = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    accessPoints.add(parseEntry(bss.share(8L + (long) i * BSS_ENTRY_SIZE), connectedBssid, now));
                }
                return new WifiSnapshot(now, adapter, connection, List.copyOf(accessPoints), null);
            } finally {
                WlanApi.INSTANCE.WlanFreeMemory(bss);
            }
        } finally {
            WlanApi.INSTANCE.WlanFreeMemory(interfaces);
        }
    }

    private WifiConnection queryConnection(Pointer guid, String adapter) {
        Pointer data = query(guid, OPCODE_CURRENT_CONNECTION);
        if (data == null) {
            return null;
        }
        try {
            if (data.getInt(CONN_STATE) != STATE_CONNECTED) {
                return null;
            }
            boolean secured = data.getInt(CONN_SECURITY_ENABLED) != 0;
            Text security = secured
                    ? Text.join(" / ", authName(data.getInt(CONN_AUTH)), cipherName(data.getInt(CONN_CIPHER)))
                    : Text.of("wifi.sec.open");
            return new WifiConnection(
                    adapter,
                    data.getWideString(CONN_PROFILE),
                    ssid(data, CONN_SSID),
                    mac(data.getByteArray(CONN_BSSID, 6)),
                    WifiMath.phyName(data.getInt(CONN_PHY_TYPE)),
                    data.getInt(CONN_SIGNAL_QUALITY),
                    queryInt(guid, OPCODE_RSSI),
                    (data.getInt(CONN_RX_RATE) & 0xFFFFFFFFL) / 1000.0,
                    (data.getInt(CONN_TX_RATE) & 0xFFFFFFFFL) / 1000.0,
                    queryInt(guid, OPCODE_CHANNEL_NUMBER),
                    security);
        } finally {
            WlanApi.INSTANCE.WlanFreeMemory(data);
        }
    }

    private Pointer query(Pointer guid, int opcode) {
        IntByReference size = new IntByReference();
        IntByReference type = new IntByReference();
        PointerByReference data = new PointerByReference();
        int rc = WlanApi.INSTANCE.WlanQueryInterface(handle, guid, opcode, null, size, data, type);
        return rc == 0 ? data.getValue() : null;
    }

    private Integer queryInt(Pointer guid, int opcode) {
        Pointer data = query(guid, opcode);
        if (data == null) {
            return null;
        }
        try {
            return data.getInt(0);
        } finally {
            WlanApi.INSTANCE.WlanFreeMemory(data);
        }
    }

    private static AccessPoint parseEntry(Pointer e, String connectedBssid, Instant now) {
        String ssid = ssid(e, BSS_SSID);
        byte[] macBytes = e.getByteArray(BSS_BSSID, 6);
        String bssid = mac(macBytes);
        int rssi = e.getInt(BSS_RSSI);
        int frequencyMHz = e.getInt(BSS_CENTER_FREQUENCY_KHZ) / 1000;
        int capability = e.getShort(BSS_CAPABILITY) & 0xFFFF;
        int ieOffset = e.getInt(BSS_IE_OFFSET);
        int ieSize = e.getInt(BSS_IE_SIZE);
        InfoElements ie = InfoElements.parse(ieSize > 0 ? e.getByteArray(ieOffset, ieSize) : new byte[0]);
        String band = WifiMath.band(frequencyMHz);
        return new AccessPoint(
                ssid,
                bssid,
                rssi,
                e.getInt(BSS_LINK_QUALITY),
                frequencyMHz,
                WifiMath.channel(frequencyMHz),
                band,
                ie.channelWidthMHz(),
                ie.standard(band, e.getInt(BSS_PHY_TYPE)),
                ie.security((capability & 0x10) != 0),
                ie.stations,
                ie.utilizationPercent(),
                ie.country,
                ie.roaming(),
                ie.ftmResponder,
                bssid.equalsIgnoreCase(connectedBssid),
                (macBytes[0] & 0x02) != 0,
                (int) Math.round((e.getShort(BSS_BEACON_PERIOD) & 0xFFFF) * 1.024),
                WifiMath.roundedDistance(rssi, frequencyMHz),
                MacVendors.of(bssid),
                ie.accessPointName(),
                received(e.getLong(BSS_HOST_TIMESTAMP), now));
    }

    /**
     * Windows drops entries after about two minutes. Everything else is not a time of reception but a driver that does
     * not report it.
     *
     * @param fileTime 100 ns since 1601
     * @return null if unknown
     */
    static Instant received(long fileTime, Instant now) {
        Instant time = Instant.ofEpochMilli(fileTime / 10_000 - FILETIME_EPOCH_MS);
        return time.isAfter(now.plus(CLOCK_TOLERANCE)) || time.isBefore(now.minus(OLDEST_ENTRY)) ? null
                : time.isAfter(now) ? now : time;
    }

    private static String ssid(Pointer p, long offset) {
        int length = Math.max(0, Math.min(32, p.getInt(offset)));
        byte[] bytes = p.getByteArray(offset + 4, length);
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException ex) {
            return new String(bytes, StandardCharsets.ISO_8859_1);
        }
    }

    private static String mac(byte[] b) {
        StringJoiner joiner = new StringJoiner(":");
        for (byte x : b) {
            joiner.add(I18n.format("%02X", x & 0xFF));
        }
        return joiner.toString();
    }

    private static Text authName(int auth) {
        return switch (auth) {
            case 1 -> Text.of("wifi.sec.open");
            case 2 -> Text.literal("Shared Key");
            case 3 -> Text.literal("WPA-Enterprise");
            case 4 -> Text.literal("WPA-Personal");
            case 6 -> Text.literal("WPA2-Enterprise");
            case 7 -> Text.literal("WPA2-Personal");
            case 8 -> Text.literal("WPA3-Enterprise 192-bit");
            case 9 -> Text.literal("WPA3-Personal");
            case 10 -> Text.literal("OWE");
            case 11 -> Text.literal("WPA3-Enterprise");
            default -> Text.literal("Auth " + auth);
        };
    }

    private static Text cipherName(int cipher) {
        return switch (cipher) {
            case 0 -> Text.of("wifi.cipher.none");
            case 1 -> Text.literal("WEP-40");
            case 2 -> Text.literal("TKIP");
            case 4 -> Text.literal("CCMP (AES)");
            case 5 -> Text.literal("WEP-104");
            case 8 -> Text.literal("GCMP");
            case 9 -> Text.literal("GCMP-256");
            case 10 -> Text.literal("CCMP-256");
            case 0x101 -> Text.literal("WEP");
            default -> Text.literal("Cipher " + cipher);
        };
    }

    @Override
    public void close() {
        WlanApi.INSTANCE.WlanCloseHandle(handle, null);
    }

}
