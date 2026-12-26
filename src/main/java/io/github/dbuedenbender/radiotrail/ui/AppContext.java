package io.github.dbuedenbender.radiotrail.ui;

import io.github.dbuedenbender.radiotrail.admin.SessionStore;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothSample;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothService;
import io.github.dbuedenbender.radiotrail.bluetooth.BluetoothSnapshot;
import io.github.dbuedenbender.radiotrail.cellular.CellularService;
import io.github.dbuedenbender.radiotrail.cellular.CellularSnapshot;
import io.github.dbuedenbender.radiotrail.events.EventMonitor;
import io.github.dbuedenbender.radiotrail.gnss.GnssService;
import io.github.dbuedenbender.radiotrail.gnss.GnssSnapshot;
import io.github.dbuedenbender.radiotrail.map.MapService;
import io.github.dbuedenbender.radiotrail.time.SntpServer;
import io.github.dbuedenbender.radiotrail.track.TrackRecorder;
import io.github.dbuedenbender.radiotrail.ui.model.BluetoothViewModel;
import io.github.dbuedenbender.radiotrail.ui.model.EventModel;
import io.github.dbuedenbender.radiotrail.ui.model.PositionModel;
import io.github.dbuedenbender.radiotrail.ui.model.RecorderModel;
import io.github.dbuedenbender.radiotrail.ui.model.RecordingModel;
import io.github.dbuedenbender.radiotrail.ui.model.ServiceModel;
import io.github.dbuedenbender.radiotrail.ui.model.WifiViewModel;
import io.github.dbuedenbender.radiotrail.wifi.WifiSample;
import io.github.dbuedenbender.radiotrail.wifi.WifiService;
import io.github.dbuedenbender.radiotrail.wifi.WifiSnapshot;

/**
 * Everything the UI needs from the services. {@link io.github.dbuedenbender.radiotrail.App} creates it once;
 * the controllers receive it through the {@link ControllerFactory}.
 */
public record AppContext(
        PositionModel position,
        ServiceModel<WifiSnapshot, WifiSample, WifiService> wifi,
        ServiceModel<BluetoothSnapshot, BluetoothSample, BluetoothService> bluetooth,
        ServiceModel<CellularSnapshot, CellularService.Sample, CellularService> cellular,
        ServiceModel<GnssSnapshot, GnssService.Sample, GnssService> gnss,
        MapService maps,
        SessionStore sessions,
        SntpServer timeServer,
        TrackRecorder recorder,
        EventMonitor events,
        RecordingModel recordings,
        RecorderModel recorderModel,
        EventModel eventModel,
        BluetoothViewModel bluetoothView,
        WifiViewModel wifiView) {
}
