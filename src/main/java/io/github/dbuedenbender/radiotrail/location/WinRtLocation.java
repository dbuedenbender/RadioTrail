package io.github.dbuedenbender.radiotrail.location;

import io.github.dbuedenbender.radiotrail.i18n.Text;

import io.github.dbuedenbender.radiotrail.winrt.ComPtr;
import io.github.dbuedenbender.radiotrail.winrt.WinRt;
import com.sun.jna.Memory;
import com.sun.jna.platform.win32.COM.COMUtils;
import com.sun.jna.platform.win32.Guid.IID;
import com.sun.jna.platform.win32.Guid.REFIID;
import com.sun.jna.platform.win32.WinNT.HRESULT;
import com.sun.jna.ptr.DoubleByReference;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.LongByReference;
import com.sun.jna.ptr.PointerByReference;
import java.time.Instant;

/**
 * Access to Windows.Devices.Geolocation (WinRT) directly via JNA, without .NET.
 * IIDs and vtable order match the Windows metadata (Windows.Devices.winmd).
 * All methods must be called on the same thread that created the object.
 */
public final class WinRtLocation implements LocationProvider {

    private static final String CLASS_GEOLOCATOR = "Windows.Devices.Geolocation.Geolocator";

    private static final IID IID_IGeolocator = new IID("{A9C3BF62-4524-4989-8AA9-DE019D2E551F}");
    private static final IID IID_IGeocoordinateWithPoint = new IID("{FEEA0525-D22C-4D46-B527-0B96066FC7DB}");
    private static final IID IID_IGeocoordinateWithPositionData = new IID("{95E634BE-DBD6-40AC-B8F2-A65C0340D9A6}");
    private static final IID IID_IGeocoordinateSatelliteData2 = new IID("{761C8CFD-A19D-5A51-80F5-71676115483E}");
    private static final IID IID_IGeoshape = new IID("{C99CA2AF-C729-43C1-8FAB-D6DEC914DF7E}");

    // IInspectable occupies vtable slots 0-5
    private static final int GEOLOCATOR_SET_DESIRED_ACCURACY = 7;
    private static final int GEOLOCATOR_LOCATION_STATUS = 12;
    private static final int GEOLOCATOR_GET_GEOPOSITION_ASYNC_AGE_TIMEOUT = 14;
    private static final int GEOPOSITION_COORDINATE = 6;
    private static final int COORD_LATITUDE = 6;
    private static final int COORD_LONGITUDE = 7;
    private static final int COORD_ALTITUDE = 8;
    private static final int COORD_ACCURACY = 9;
    private static final int COORD_ALTITUDE_ACCURACY = 10;
    private static final int COORD_HEADING = 11;
    private static final int COORD_SPEED = 12;
    private static final int COORD_TIMESTAMP = 13;
    private static final int COORD_POINT = 6;
    private static final int GEOPOINT_POSITION = 6;
    private static final int GEOSHAPE_ALTITUDE_REFERENCE = 8;
    private static final int POSITION_DATA_SOURCE = 6;
    private static final int POSITION_DATA_SATELLITE_DATA = 7;
    private static final int SATELLITE_PDOP = 6;
    private static final int SATELLITE_HDOP = 7;
    private static final int SATELLITE_VDOP = 8;
    private static final int SATELLITE2_GDOP = 6;
    private static final int SATELLITE2_TDOP = 7;

    private static final long TICKS_PER_SECOND = 10_000_000L;
    private static final long MAX_AGE_TICKS = 1 * TICKS_PER_SECOND;
    private static final long TIMEOUT_TICKS = 10 * TICKS_PER_SECOND;

    private static final int STATUS_DISABLED = 3;
    private static final int STATUS_NOT_AVAILABLE = 5;
    private static final int E_ACCESSDENIED = 0x80070005;

    private final ComPtr geolocator;
    private final boolean uninitialize;
    private volatile int lastError;

    public WinRtLocation() {
        uninitialize = WinRt.initialize();
        try {
            geolocator = WinRt.activate(CLASS_GEOLOCATOR, IID_IGeolocator);
        } catch (RuntimeException | LinkageError e) {
            if (uninitialize) {
                WinRt.uninitialize();
            }
            throw e;
        }
        geolocator.call(GEOLOCATOR_SET_DESIRED_ACCURACY, 1); // PositionAccuracy.High
    }

    @Override
    public Fix read() throws InterruptedException {
        PointerByReference pOperation = new PointerByReference();
        HRESULT hr = geolocator.call(GEOLOCATOR_GET_GEOPOSITION_ASYNC_AGE_TIMEOUT, MAX_AGE_TICKS, TIMEOUT_TICKS, pOperation);
        if (COMUtils.FAILED(hr)) {
            lastError = hr.intValue();
            return null;
        }
        ComPtr operation = new ComPtr(pOperation.getValue());
        try {
            IntByReference error = new IntByReference();
            ComPtr position = WinRt.awaitResult(operation, (TIMEOUT_TICKS / TICKS_PER_SECOND + 2) * 1000, error);
            lastError = error.getValue();
            if (position == null) {
                return null;
            }
            try {
                return readPosition(position);
            } finally {
                position.Release();
            }
        } finally {
            operation.Release();
        }
    }

    private static Fix readPosition(ComPtr position) {
        PointerByReference pCoordinate = new PointerByReference();
        COMUtils.checkRC(position.call(GEOPOSITION_COORDINATE, pCoordinate));
        ComPtr coord = new ComPtr(pCoordinate.getValue());
        try {
            DoubleByReference lat = new DoubleByReference();
            DoubleByReference lon = new DoubleByReference();
            DoubleByReference accuracy = new DoubleByReference();
            LongByReference timestamp = new LongByReference();
            COMUtils.checkRC(coord.call(COORD_LATITUDE, lat));
            COMUtils.checkRC(coord.call(COORD_LONGITUDE, lon));
            COMUtils.checkRC(coord.call(COORD_ACCURACY, accuracy));
            Instant time = COMUtils.SUCCEEDED(coord.call(COORD_TIMESTAMP, timestamp))
                    ? WinTime.fromFileTime(timestamp.getValue()) : null;

            double altitude = Double.NaN;
            AltitudeReference altitudeReference;
            double[] point = readPoint(coord);
            if (point != null && point[3] > 0) {
                altitude = point[2];
                altitudeReference = AltitudeReference.fromWinRt((int) point[3]);
            } else {
                // without a reference system WinRT reports 0 (e.g. for Wi-Fi positioning) instead of "no altitude"
                double legacy = readReferenceDouble(coord, COORD_ALTITUDE);
                altitude = legacy == 0.0 ? Double.NaN : legacy;
                altitudeReference = AltitudeReference.UNSPECIFIED;
            }

            PositionSource source = null;
            double pdop = Double.NaN;
            double hdop = Double.NaN;
            double vdop = Double.NaN;
            double gdop = Double.NaN;
            double tdop = Double.NaN;
            PointerByReference pData = new PointerByReference();
            if (COMUtils.SUCCEEDED(coord.QueryInterface(new REFIID(IID_IGeocoordinateWithPositionData), pData))) {
                ComPtr data = new ComPtr(pData.getValue());
                try {
                    IntByReference src = new IntByReference(-1);
                    if (COMUtils.SUCCEEDED(data.call(POSITION_DATA_SOURCE, src))) {
                        source = PositionSource.fromWinRt(src.getValue());
                    }
                    PointerByReference pSat = new PointerByReference();
                    if (COMUtils.SUCCEEDED(data.call(POSITION_DATA_SATELLITE_DATA, pSat)) && pSat.getValue() != null) {
                        ComPtr sat = new ComPtr(pSat.getValue());
                        try {
                            pdop = readReferenceDouble(sat, SATELLITE_PDOP);
                            hdop = readReferenceDouble(sat, SATELLITE_HDOP);
                            vdop = readReferenceDouble(sat, SATELLITE_VDOP);
                            PointerByReference pSat2 = new PointerByReference();
                            if (COMUtils.SUCCEEDED(sat.QueryInterface(new REFIID(IID_IGeocoordinateSatelliteData2), pSat2))) {
                                ComPtr sat2 = new ComPtr(pSat2.getValue());
                                try {
                                    gdop = readReferenceDouble(sat2, SATELLITE2_GDOP);
                                    tdop = readReferenceDouble(sat2, SATELLITE2_TDOP);
                                } finally {
                                    sat2.Release();
                                }
                            }
                        } finally {
                            sat.Release();
                        }
                    }
                } finally {
                    data.Release();
                }
            }

            double altitudeAccuracy = readReferenceDouble(coord, COORD_ALTITUDE_ACCURACY);
            return new Fix(lat.getValue(), lon.getValue(), accuracy.getValue(),
                    altitude, altitudeAccuracy > 0 ? altitudeAccuracy : Double.NaN, time,
                    altitudeReference,
                    readReferenceDouble(coord, COORD_SPEED),
                    readReferenceDouble(coord, COORD_HEADING),
                    source, pdop, hdop, vdop, gdop, tdop);
        } finally {
            coord.Release();
        }
    }

    /** @return {lat, lon, alt, altitudeReferenceSystem} or null */
    private static double[] readPoint(ComPtr coord) {
        PointerByReference pWithPoint = new PointerByReference();
        if (COMUtils.FAILED(coord.QueryInterface(new REFIID(IID_IGeocoordinateWithPoint), pWithPoint))) {
            return null;
        }
        ComPtr withPoint = new ComPtr(pWithPoint.getValue());
        try {
            PointerByReference pPoint = new PointerByReference();
            if (COMUtils.FAILED(withPoint.call(COORD_POINT, pPoint)) || pPoint.getValue() == null) {
                return null;
            }
            ComPtr point = new ComPtr(pPoint.getValue());
            try {
                Memory basic = new Memory(24); // BasicGeoposition {double lat, lon, alt}
                if (COMUtils.FAILED(point.call(GEOPOINT_POSITION, basic))) {
                    return null;
                }
                int reference = 0;
                PointerByReference pShape = new PointerByReference();
                if (COMUtils.SUCCEEDED(point.QueryInterface(new REFIID(IID_IGeoshape), pShape))) {
                    ComPtr shape = new ComPtr(pShape.getValue());
                    try {
                        IntByReference ref = new IntByReference();
                        if (COMUtils.SUCCEEDED(shape.call(GEOSHAPE_ALTITUDE_REFERENCE, ref))
                                && ref.getValue() >= 0 && ref.getValue() < AltitudeReference.values().length) {
                            reference = ref.getValue();
                        }
                    } finally {
                        shape.Release();
                    }
                }
                return new double[] {basic.getDouble(0), basic.getDouble(8), basic.getDouble(16), reference};
            } finally {
                point.Release();
            }
        } finally {
            withPoint.Release();
        }
    }

    /** Reads an IReference&lt;double&gt; property; a null reference or an error yields NaN. */
    private static double readReferenceDouble(ComPtr owner, int index) {
        Double value = WinRt.refDouble(owner, index);
        return value == null ? Double.NaN : value;
    }

    @Override
    public Text statusText() {
        if (lastError == E_ACCESSDENIED) {
            return Text.of("loc.accessDenied");
        }
        if (lastError == WinRt.ERROR_TIMEOUT) {
            return Text.of("winrt.timeout");
        }
        int status = locationStatus();
        Text text = status >= 0 && status <= STATUS_NOT_AVAILABLE
                ? Text.of("winrt.status." + status) : Text.of("winrt.status.other", Integer.toString(status));
        return lastError != 0 ? Text.of("winrt.statusHr", text, String.format("0x%08X", lastError)) : text;
    }

    @Override
    public boolean hasError() {
        int status = locationStatus();
        return lastError == E_ACCESSDENIED || status == STATUS_DISABLED || status == STATUS_NOT_AVAILABLE;
    }

    private int locationStatus() {
        IntByReference status = new IntByReference(-1);
        geolocator.call(GEOLOCATOR_LOCATION_STATUS, status);
        return status.getValue();
    }

    @Override
    public String name() {
        return "WinRT Geolocator";
    }

    @Override
    public void close() {
        geolocator.Release();
        if (uninitialize) {
            WinRt.uninitialize();
        }
    }
}
