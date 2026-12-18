package io.github.dbuedenbender.radiotrail.location;

import io.github.dbuedenbender.radiotrail.i18n.I18n;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import com.sun.jna.Callback;
import com.sun.jna.CallbackReference;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.COM.COMUtils;
import com.sun.jna.platform.win32.COM.IUnknown;
import io.github.dbuedenbender.radiotrail.winrt.ComPtr;
import com.sun.jna.platform.win32.Guid.CLSID;
import com.sun.jna.platform.win32.Guid.GUID;
import com.sun.jna.platform.win32.Guid.IID;
import com.sun.jna.platform.win32.Guid.REFIID;
import com.sun.jna.platform.win32.Ole32;
import com.sun.jna.platform.win32.WTypes;
import com.sun.jna.platform.win32.WinNT.HRESULT;
import com.sun.jna.ptr.DoubleByReference;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * Access to the Win32 Location API (locationapi.h) via JNA.
 * All methods must be called on the same thread that created the object.
 */
public final class WinLocation implements LocationProvider {

    private static final CLSID CLSID_Location = new CLSID("{E5B8E079-EE6D-4E33-A438-C87F2E959254}");
    private static final IID IID_ILocation = new IID("{AB2ECE69-56D9-4F28-B525-DE1B0EE44237}");
    private static final IID IID_ILatLongReport = new IID("{7FED806D-0EF8-4F07-80AC-36A0BEAE3134}");
    private static final IID IID_ILocationEvents = new IID("{CAE02BBF-798B-4508-A207-35A7906DC73D}");

    // ILocation vtable (IUnknown 0-2)
    private static final int LOC_REGISTER_FOR_REPORT = 3;
    private static final int LOC_UNREGISTER_FOR_REPORT = 4;
    private static final int LOC_GET_REPORT = 5;
    private static final int LOC_GET_REPORT_STATUS = 6;
    private static final int LOC_SET_DESIRED_ACCURACY = 10;
    private static final int LOC_REQUEST_PERMISSIONS = 11;
    // ILatLongReport vtable (IUnknown 0-2, ILocationReport 3-5)
    private static final int LL_GET_LATITUDE = 6;
    private static final int LL_GET_LONGITUDE = 7;
    private static final int LL_GET_ERROR_RADIUS = 8;
    private static final int LL_GET_ALTITUDE = 9;
    private static final int LL_GET_ALTITUDE_ERROR = 10;
    // ILocationReport vtable
    private static final int REPORT_GET_TIMESTAMP = 4;


    private static final int LOCATION_DESIRED_ACCURACY_HIGH = 1;
    private static final int S_OK = 0;
    private static final int E_NOINTERFACE = 0x80004002;

    public static final int REPORT_NOT_SUPPORTED = 0;
    public static final int REPORT_ERROR = 1;
    public static final int REPORT_ACCESS_DENIED = 2;
    public static final int REPORT_INITIALIZING = 3;
    public static final int REPORT_RUNNING = 4;


    // --- ILocationEvents callback object (manual vtable) ---

    public interface QueryInterfaceFn extends Callback {
        int invoke(Pointer self, Pointer riid, Pointer ppv);
    }

    public interface RefCountFn extends Callback {
        int invoke(Pointer self);
    }

    public interface OnLocationChangedFn extends Callback {
        int invoke(Pointer self, Pointer reportType, Pointer locationReport);
    }

    public interface OnStatusChangedFn extends Callback {
        int invoke(Pointer self, Pointer reportType, int newStatus);
    }

    private final ComPtr location;
    private final Memory eventsObject;
    private final Memory eventsVtbl;
    // Strong references so that the GC does not collect the native callbacks
    private final QueryInterfaceFn qiFn;
    private final RefCountFn addRefFn;
    private final RefCountFn releaseFn;
    private final OnLocationChangedFn locationChangedFn;
    private final OnStatusChangedFn statusChangedFn;

    private final boolean registered;
    private volatile Fix latestFix;
    private volatile int reportStatus = REPORT_INITIALIZING;
    private volatile int lastHResult;

    public WinLocation() {
        COMUtils.checkRC(Ole32.INSTANCE.CoInitializeEx(null, Ole32.COINIT_MULTITHREADED));
        PointerByReference pp = new PointerByReference();
        try {
            COMUtils.checkRC(Ole32.INSTANCE.CoCreateInstance(
                    CLSID_Location, null, WTypes.CLSCTX_INPROC_SERVER, IID_ILocation, pp));
        } catch (RuntimeException | LinkageError e) {
            Ole32.INSTANCE.CoUninitialize();
            throw e;
        }
        location = new ComPtr(pp.getValue());

        location.call(LOC_SET_DESIRED_ACCURACY, new REFIID(IID_ILatLongReport), LOCATION_DESIRED_ACCURACY_HIGH);

        Memory reportTypes = new Memory(16);
        IID_ILatLongReport.write(); // Windows memory layout; toByteArray() uses text order
        reportTypes.write(0, IID_ILatLongReport.getPointer().getByteArray(0, 16), 0, 16);
        location.call(LOC_REQUEST_PERMISSIONS, Pointer.NULL, reportTypes, 1, 1);

        int ps = Native.POINTER_SIZE;
        eventsVtbl = new Memory(5L * ps);
        eventsObject = new Memory(ps);
        eventsObject.setPointer(0, eventsVtbl);

        qiFn = (self, riid, ppv) -> {
            String iid = new GUID(riid).toGuidString();
            if (iid.equalsIgnoreCase(IUnknown.IID_IUNKNOWN.toGuidString())
                    || iid.equalsIgnoreCase(IID_ILocationEvents.toGuidString())) {
                ppv.setPointer(0, eventsObject);
                return S_OK;
            }
            ppv.setPointer(0, Pointer.NULL);
            return E_NOINTERFACE;
        };
        addRefFn = self -> 1;
        releaseFn = self -> 1;
        locationChangedFn = (self, reportType, report) -> {
            try {
                Fix fix = readLatLong(report);
                if (fix != null) {
                    latestFix = fix;
                }
            } catch (RuntimeException ignored) {
                // errors in the callback must not propagate into native code
            }
            return S_OK;
        };
        statusChangedFn = (self, reportType, newStatus) -> {
            reportStatus = newStatus;
            return S_OK;
        };

        eventsVtbl.setPointer(0L * ps, CallbackReference.getFunctionPointer(qiFn));
        eventsVtbl.setPointer(1L * ps, CallbackReference.getFunctionPointer(addRefFn));
        eventsVtbl.setPointer(2L * ps, CallbackReference.getFunctionPointer(releaseFn));
        eventsVtbl.setPointer(3L * ps, CallbackReference.getFunctionPointer(locationChangedFn));
        eventsVtbl.setPointer(4L * ps, CallbackReference.getFunctionPointer(statusChangedFn));

        HRESULT hr = location.call(LOC_REGISTER_FOR_REPORT, eventsObject, new REFIID(IID_ILatLongReport), 1000);
        lastHResult = hr.intValue();
        registered = COMUtils.SUCCEEDED(hr);
    }

    /** @return last known position or null while no fix is available yet */
    public Fix read() {
        IntByReference status = new IntByReference();
        if (COMUtils.SUCCEEDED(location.call(LOC_GET_REPORT_STATUS, new REFIID(IID_ILatLongReport), status))) {
            reportStatus = status.getValue();
        }

        PointerByReference pr = new PointerByReference();
        HRESULT hr = location.call(LOC_GET_REPORT, new REFIID(IID_ILatLongReport), pr);
        lastHResult = hr.intValue();
        if (COMUtils.SUCCEEDED(hr) && pr.getValue() != null) {
            ComPtr report = new ComPtr(pr.getValue());
            try {
                Fix fix = readLatLong(pr.getValue());
                if (fix != null) {
                    latestFix = fix;
                }
            } finally {
                report.Release();
            }
        }
        return latestFix;
    }

    private static Fix readLatLong(Pointer locationReport) {
        if (locationReport == null) {
            return null;
        }
        PointerByReference pll = new PointerByReference();
        HRESULT hr = new ComPtr(locationReport).QueryInterface(new REFIID(IID_ILatLongReport), pll);
        if (COMUtils.FAILED(hr) || pll.getValue() == null) {
            return null;
        }
        ComPtr ll = new ComPtr(pll.getValue());
        try {
            DoubleByReference lat = new DoubleByReference();
            DoubleByReference lon = new DoubleByReference();
            DoubleByReference err = new DoubleByReference();
            if (COMUtils.FAILED(ll.call(LL_GET_LATITUDE, lat))
                    || COMUtils.FAILED(ll.call(LL_GET_LONGITUDE, lon))
                    || COMUtils.FAILED(ll.call(LL_GET_ERROR_RADIUS, err))) {
                return null;
            }
            return new Fix(lat.getValue(), lon.getValue(), err.getValue(),
                    optional(ll, LL_GET_ALTITUDE), positiveOrNaN(optional(ll, LL_GET_ALTITUDE_ERROR)), timestamp(ll));
        } finally {
            ll.Release();
        }
    }

    /** The location service reports 0 when the accuracy is unknown. */
    private static double positiveOrNaN(double value) {
        return value > 0 ? value : Double.NaN;
    }

    /** ILocationReport::GetTimestamp returns a SYSTEMTIME in UTC. */
    private static Instant timestamp(ComPtr report) {
        Memory st = new Memory(16);
        if (COMUtils.FAILED(report.call(REPORT_GET_TIMESTAMP, st))) {
            return null;
        }
        try {
            return LocalDateTime.of(st.getShort(0), st.getShort(2), st.getShort(6),
                    st.getShort(8), st.getShort(10), st.getShort(12), st.getShort(14) * 1_000_000)
                    .toInstant(ZoneOffset.UTC);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Optional fields (altitude) return ERROR_NO_DATA if the sensor does not support them. */
    private static double optional(ComPtr report, int index) {
        DoubleByReference value = new DoubleByReference();
        return COMUtils.SUCCEEDED(report.call(index, value)) ? value.getValue() : Double.NaN;
    }

    /** HRESULT of the last GetReport or RegisterForReport call. */
    public int lastHResult() {
        return lastHResult;
    }

    /** LOCATION_REPORT_STATUS (REPORT_* constants). */
    public int reportStatus() {
        return reportStatus;
    }

    public boolean isRegistered() {
        return registered;
    }

    @Override
    public String name() {
        return "Win32 Location API";
    }

    @Override
    public Text statusText() {
        if (!registered) {
            return Text.of("loc.registerFailed", hex(lastHResult));
        }
        switch (reportStatus) {
            case REPORT_ACCESS_DENIED:
                return Text.of("loc.accessDenied");
            case REPORT_NOT_SUPPORTED:
                return Text.of("loc.noProvider");
            case REPORT_ERROR:
                return Text.of("loc.providerError");
            case REPORT_INITIALIZING:
                return Text.of("loc.initializing");
            default:
                break;
        }
        switch (lastHResult) {
            case 0x800700E8:
                return Text.of("loc.noData");
            case 0x80070005:
                return Text.of("loc.accessDenied");
            default:
                return Text.of("loc.noPosition", Integer.toString(reportStatus), hex(lastHResult));
        }
    }

    @Override
    public boolean hasError() {
        return !registered || reportStatus == REPORT_ACCESS_DENIED || reportStatus == REPORT_ERROR
                || lastHResult == 0x80070005;
    }

    private static String hex(int value) {
        return I18n.format("0x%08X", value);
    }

    @Override
    public void close() {
        if (registered) {
            location.call(LOC_UNREGISTER_FOR_REPORT, new REFIID(IID_ILatLongReport));
        }
        location.Release();
        Ole32.INSTANCE.CoUninitialize();
    }
}
