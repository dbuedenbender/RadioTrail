package io.github.dbuedenbender.radiotrail.gnss;

import io.github.dbuedenbender.radiotrail.location.WinTime;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.platform.win32.Advapi32Util;
import com.sun.jna.platform.win32.WinNT.HANDLE;
import com.sun.jna.platform.win32.WinReg;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Direct access to the GNSS driver via the Windows GNSS interface (gnssdriver.h, IOCTL_GNSS_*).
 * Structures and constants according to Windows SDK 10.0.16299 (x64 layout). The driver only allows access to
 * SYSTEM and administrators; without admin rights {@link #open} fails with {@link AccessDeniedException}.
 * All calls from one thread.
 */
final class GnssDriver implements AutoCloseable {

    interface Kernel32 extends StdCallLibrary {
        Kernel32 INSTANCE = Native.load("kernel32", Kernel32.class, W32APIOptions.DEFAULT_OPTIONS);

        HANDLE CreateFileW(WString name, int access, int share, Pointer security, int creation, int flags,
                HANDLE template);

        boolean DeviceIoControl(HANDLE device, int code, Pointer in, int inSize, Pointer out, int outSize,
                IntByReference returned, Pointer overlapped);

        boolean GetOverlappedResult(HANDLE file, Pointer overlapped, IntByReference transferred, boolean wait);

        boolean CancelIoEx(HANDLE file, Pointer overlapped);

        HANDLE CreateEventW(Pointer security, boolean manualReset, boolean initialState, WString name);

        boolean ResetEvent(HANDLE event);

        int WaitForSingleObject(HANDLE handle, int millis);

        boolean CloseHandle(HANDLE handle);
    }

    static final class AccessDeniedException extends Exception {
        private static final long serialVersionUID = 1L;

        AccessDeniedException() {
            super("access denied");
        }
    }

    /** GUID_DEVINTERFACE_GNSS */
    private static final String INTERFACE_KEY =
            "SYSTEM\\CurrentControlSet\\Control\\DeviceClasses\\{3336e5e4-018a-4669-84c5-bd05f3bd368b}";

    // CTL_CODE(FILE_DEVICE_UNKNOWN, n, METHOD_BUFFERED, FILE_ANY_ACCESS)
    static final int IOCTL_START_FIXSESSION = 0x0022_0040;
    static final int IOCTL_STOP_FIXSESSION = 0x0022_0048;
    static final int IOCTL_GET_FIXDATA = 0x0022_004C;

    static final int SESSION_SINGLE_SHOT = 1;
    static final int SESSION_CONTINUOUS = 3;
    static final int FIXDETAIL_ALL = 0x1 | 0x2 | 0x4;
    static final int EVENT_FIX_AVAILABLE = 1;
    private static final int VERSION = 1;

    static final int FIXSESSION_PARAM_SIZE = 588;  // 64 + Union 268 + Unused 256
    private static final int UNION_OFFSET = 64;
    private static final int STOPFIXSESSION_PARAM_SIZE = 524;
    /** GNSS_EVENT: 16-byte header + Unused 512, followed by the data (GNSS_FIXDATA). */
    static final int EVENT_DATA_OFFSET = 528;
    /** Generous: sizeof(GNSS_EVENT) depends on the largest union member. */
    static final int EVENT_BUFFER_SIZE = 16 * 1024;

    private static final int GENERIC_READ = 0x8000_0000;
    private static final int GENERIC_WRITE = 0x4000_0000;
    private static final int FILE_SHARE_READ_WRITE = 0x3;
    private static final int OPEN_EXISTING = 3;
    private static final int FILE_FLAG_OVERLAPPED = 0x4000_0000;
    private static final int ERROR_ACCESS_DENIED = 5;
    private static final int ERROR_IO_PENDING = 997;
    private static final int WAIT_OBJECT_0 = 0;
    static final int ERROR_TIMEOUT = 1460;
    /** No IOCTL waits longer than this for the driver; after that it is cancelled. */
    static final int IOCTL_TIMEOUT_MS = 5_000;
    private static final int CANCEL_TIMEOUT_MS = 1_000;
    /**
     * Memory of requests that the driver did not complete even after cancellation. It could still
     * write into it, so it is never freed (rare driver bug, a few bytes).
     */
    private static final List<Object> ABANDONED = Collections.synchronizedList(new ArrayList<>());
    private static final int OVERLAPPED_SIZE = 32;
    private static final int OVERLAPPED_EVENT = 24;

    private final HANDLE device;
    private final HANDLE fixEvent;
    private final Memory fixOverlapped = new Memory(OVERLAPPED_SIZE);
    private final Memory fixInput = new Memory(4);
    private final Memory fixOutput = new Memory(EVENT_BUFFER_SIZE);
    private volatile boolean fixPending;
    private volatile int sessionId;
    private volatile int sessionType;

    private GnssDriver(HANDLE device) {
        this.device = device;
        this.fixEvent = createEvent();
    }

    private static HANDLE createEvent() {
        HANDLE event = Kernel32.INSTANCE.CreateEventW(null, true, false, null);
        if (event == null) {
            throw new IllegalStateException("CreateEvent: " + Native.getLastError());
        }
        return event;
    }

    /** Path of the first active GNSS device interface, null if there is none. */
    static String findDevice() {
        try {
            for (String key : Advapi32Util.registryGetKeys(WinReg.HKEY_LOCAL_MACHINE, INTERFACE_KEY)) {
                String control = INTERFACE_KEY + "\\" + key + "\\#\\Control";
                boolean linked = !Advapi32Util.registryValueExists(WinReg.HKEY_LOCAL_MACHINE, control, "Linked")
                        || Advapi32Util.registryGetIntValue(WinReg.HKEY_LOCAL_MACHINE, control, "Linked") == 1;
                if (linked && key.startsWith("##?#")) {
                    return "\\\\?\\" + key.substring(4);
                }
            }
        } catch (RuntimeException e) {
            // key missing: no GNSS driver following the Windows model
        }
        return null;
    }

    static GnssDriver open(String path) throws AccessDeniedException {
        HANDLE h = Kernel32.INSTANCE.CreateFileW(new WString(path), GENERIC_READ | GENERIC_WRITE, FILE_SHARE_READ_WRITE,
                null, OPEN_EXISTING, FILE_FLAG_OVERLAPPED, null);
        if (h == null || Pointer.nativeValue(h.getPointer()) == -1) {
            int error = Native.getLastError();
            if (error == ERROR_ACCESS_DENIED) {
                throw new AccessDeniedException();
            }
            throw new IllegalStateException("CreateFile: " + error);
        }
        try {
            return new GnssDriver(h);
        } catch (RuntimeException e) {
            Kernel32.INSTANCE.CloseHandle(h);
            throw e;
        }
    }

    /**
     * Starts a dedicated fix session with satellite data.
     *
     * @return 0 on success, otherwise a Windows error code
     */
    int startSession(int id, int type) {
        Memory p = new Memory(FIXSESSION_PARAM_SIZE);
        p.clear();
        p.setInt(0, FIXSESSION_PARAM_SIZE);
        p.setInt(4, VERSION);
        p.setInt(8, id);
        p.setInt(12, type);
        p.setInt(16, 0);   // HorizontalAccuracy: no requirement
        p.setInt(20, 95);  // HorizontalConfidence
        p.setInt(60, FIXDETAIL_ALL);
        p.setInt(UNION_OFFSET, 12);
        p.setInt(UNION_OFFSET + 4, VERSION);
        p.setInt(UNION_OFFSET + 8, type == SESSION_CONTINUOUS ? 1 : 60); // interval 1 s or response time 60 s
        int result = ioctl(IOCTL_START_FIXSESSION, p, FIXSESSION_PARAM_SIZE);
        if (result == 0) {
            sessionId = id;
            sessionType = type;
        }
        return result;
    }

    int sessionType() {
        return sessionType;
    }

    void stopSession() {
        cancelPending();
        if (sessionId == 0) {
            return;
        }
        Memory p = new Memory(STOPFIXSESSION_PARAM_SIZE);
        p.clear();
        p.setInt(0, STOPFIXSESSION_PARAM_SIZE);
        p.setInt(4, VERSION);
        p.setInt(8, sessionId);
        ioctl(IOCTL_STOP_FIXSESSION, p, STOPFIXSESSION_PARAM_SIZE);
        sessionId = 0;
    }

    /**
     * Waits for the next fix data of our own session. A pending request persists across calls.
     *
     * @return raw data of the GNSS_EVENT or null on timeout
     */
    byte[] nextEvent(int timeoutMillis) {
        if (!fixPending) {
            fixOverlapped.clear();
            Kernel32.INSTANCE.ResetEvent(fixEvent);
            fixOverlapped.setPointer(OVERLAPPED_EVENT, fixEvent.getPointer());
            fixInput.setInt(0, sessionId);
            fixOutput.clear();
            boolean done = Kernel32.INSTANCE.DeviceIoControl(device, IOCTL_GET_FIXDATA, fixInput, 4, fixOutput,
                    EVENT_BUFFER_SIZE, null, fixOverlapped);
            if (!done) {
                int error = Native.getLastError();
                if (error != ERROR_IO_PENDING) {
                    throw new IllegalStateException("IOCTL_GNSS_GET_FIXDATA: " + error);
                }
            }
            fixPending = true;
        }
        if (Kernel32.INSTANCE.WaitForSingleObject(fixEvent, timeoutMillis) != WAIT_OBJECT_0) {
            return null;
        }
        fixPending = false;
        IntByReference transferred = new IntByReference();
        if (!Kernel32.INSTANCE.GetOverlappedResult(device, fixOverlapped, transferred, false)) {
            throw new IllegalStateException("IOCTL_GNSS_GET_FIXDATA: " + Native.getLastError());
        }
        return fixOutput.getByteArray(0, Math.max(transferred.getValue(), EVENT_DATA_OFFSET + 2208));
    }

    private void cancelPending() {
        if (fixPending) {
            if (!cancel(fixEvent, fixOverlapped)) {
                ABANDONED.add(fixInput);
                ABANDONED.add(fixOutput);
            }
            fixPending = false;
        }
    }

    /**
     * Cancels a pending request and waits a limited time for it to finish.
     *
     * @return false if the driver did not complete it; its OVERLAPPED is then retained
     */
    private boolean cancel(HANDLE event, Memory overlapped) {
        Kernel32.INSTANCE.CancelIoEx(device, overlapped);
        if (Kernel32.INSTANCE.WaitForSingleObject(event, CANCEL_TIMEOUT_MS) != WAIT_OBJECT_0) {
            ABANDONED.add(overlapped);
            return false;
        }
        Kernel32.INSTANCE.GetOverlappedResult(device, overlapped, new IntByReference(), false);
        return true;
    }

    /** Synchronous IOCTL via a dedicated OVERLAPPED (the handle is opened for asynchronous I/O). */
    private int ioctl(int code, Memory input, int inputSize) {
        HANDLE event = createEvent();
        Memory overlapped = new Memory(OVERLAPPED_SIZE);
        overlapped.clear();
        overlapped.setPointer(OVERLAPPED_EVENT, event.getPointer());
        try {
            boolean done = Kernel32.INSTANCE.DeviceIoControl(device, code, input, inputSize, null, 0, null, overlapped);
            if (!done) {
                int error = Native.getLastError();
                if (error != ERROR_IO_PENDING) {
                    return error;
                }
                if (Kernel32.INSTANCE.WaitForSingleObject(event, IOCTL_TIMEOUT_MS) != WAIT_OBJECT_0) {
                    if (!cancel(event, overlapped)) {
                        // the kernel holds on to the event itself, so the handle may be closed; the buffer may not
                        ABANDONED.add(input);
                    }
                    return ERROR_TIMEOUT;
                }
                IntByReference transferred = new IntByReference();
                if (!Kernel32.INSTANCE.GetOverlappedResult(device, overlapped, transferred, false)) {
                    return Native.getLastError();
                }
            }
            return 0;
        } finally {
            Kernel32.INSTANCE.CloseHandle(event);
        }
    }

    @Override
    public void close() {
        stopSession();
        Kernel32.INSTANCE.CloseHandle(fixEvent);
        Kernel32.INSTANCE.CloseHandle(device);
    }

    /** Parses a GNSS_EVENT with GNSS_FIXDATA; null if it is not a fix event. */
    static ParsedFix parse(byte[] event) {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(event).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        if (event.length < EVENT_DATA_OFFSET + 32 || b.getInt(8) != EVENT_FIX_AVAILABLE) {
            return null;
        }
        int f = EVENT_DATA_OFFSET;
        boolean isFinal = b.getInt(f + 20) != 0;
        int status = b.getInt(f + 24);
        int details = b.getInt(f + 28);
        int basic = f + 32;
        int accuracy = align8(basic + plausibleSize(b, basic, 48));
        int satellite = align8(accuracy + plausibleSize(b, accuracy, 64));

        double lat = Double.NaN;
        double lon = Double.NaN;
        double altitude = Double.NaN;
        double speed = Double.NaN;
        double heading = Double.NaN;
        if ((details & 0x1) != 0 && status >= 0) {
            lat = b.getDouble(basic + 8);
            lon = b.getDouble(basic + 16);
            altitude = angle(b.getDouble(basic + 24), -1_000, 100_000);
            speed = angle(b.getDouble(basic + 32), 0, 10_000);
            heading = angle(b.getDouble(basic + 40), 0, 360);
        }
        double accuracyMeters = Double.NaN;
        double pdop = Double.NaN;
        double hdop = Double.NaN;
        double vdop = Double.NaN;
        double errorMajor = Double.NaN;
        double errorMinor = Double.NaN;
        double errorAngle = Double.NaN;
        if ((details & 0x2) != 0 && accuracy + 64 <= event.length) {
            accuracyMeters = meters(b.getInt(accuracy + 8));
            errorMajor = meters(b.getInt(accuracy + 12));
            errorMinor = meters(b.getInt(accuracy + 16));
            if (!Double.isNaN(errorMajor) && !Double.isNaN(errorMinor)) {
                errorAngle = angle(b.getInt(accuracy + 20) & 0xFFFF_FFFFL, 0, 360);
            }
            pdop = dop(b.getFloat(accuracy + 52));
            hdop = dop(b.getFloat(accuracy + 56));
            vdop = dop(b.getFloat(accuracy + 60));
        }
        List<Satellite> satellites = new ArrayList<>();
        if ((details & 0x4) != 0 && satellite + 16 <= event.length) {
            int count = Math.min(Math.max(b.getInt(satellite + 8), 0), 64);
            for (int i = 0; i < count; i++) {
                int s = satellite + 16 + i * 32;
                if (s + 32 > event.length) {
                    break;
                }
                int id = b.getInt(s);
                satellites.add(new Satellite(id, Satellite.constellationOf(id), b.getInt(s + 4) != 0,
                        angle(b.getDouble(s + 8), 0, 90), angle(b.getDouble(s + 16), 0, 360),
                        Math.max(0, finite(b.getDouble(s + 24)))));
            }
        }
        return new ParsedFix(isFinal, status, lat, lon, accuracyMeters, pdop, hdop, vdop,
                new FixDetails(fixTime(b.getLong(f + 12)), altitude, speed, heading, errorMajor, errorMinor, errorAngle),
                satellites);
    }

    record ParsedFix(boolean isFinal, int status, double latitude, double longitude, double accuracyMeters,
            double pdop, double hdop, double vdop, FixDetails details, List<Satellite> satellites) {
    }

    /** FixTimeStamp (FILETIME, UTC, per SDK from the satellite measurement); values before 2020 count as not reported. */
    private static Instant fixTime(long fileTime) {
        Instant time = fileTime <= 0 ? null : WinTime.fromFileTime(fileTime);
        return time == null || time.isBefore(EARLIEST_FIX_TIME) ? null : time;
    }

    private static final Instant EARLIEST_FIX_TIME = Instant.parse("2020-01-01T00:00:00Z");

    /** ULONG in meters; 0 and 0xFFFFFFFF count as not reported. */
    private static double meters(int raw) {
        long value = raw & 0xFFFF_FFFFL;
        return value == 0 || value == 0xFFFF_FFFFL ? Double.NaN : value;
    }

    /** Size from the Size field of the substructure if plausible; otherwise the size according to the SDK. */
    private static int plausibleSize(java.nio.ByteBuffer b, int offset, int expected) {
        int size = offset + 4 <= b.limit() ? b.getInt(offset) : 0;
        return size >= 16 && size <= 4096 ? size : expected;
    }

    private static int align8(int offset) {
        return (offset + 7) & ~7;
    }

    private static double dop(float value) {
        return value > 0 && value < 100 ? value : Double.NaN;
    }

    private static double angle(double value, double min, double max) {
        return Double.isFinite(value) && value >= min && value <= max ? value : Double.NaN;
    }

    private static double finite(double value) {
        return Double.isFinite(value) ? value : 0;
    }
}
