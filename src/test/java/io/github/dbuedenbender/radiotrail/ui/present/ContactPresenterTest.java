package io.github.dbuedenbender.radiotrail.ui.present;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dbuedenbender.radiotrail.bluetooth.BleContact;
import io.github.dbuedenbender.radiotrail.bluetooth.BleDevice;
import io.github.dbuedenbender.radiotrail.bluetooth.ContactEvent;
import io.github.dbuedenbender.radiotrail.bluetooth.ContactIdentity;
import io.github.dbuedenbender.radiotrail.bluetooth.SignalPoint;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.ui.model.BluetoothViewModel;
import io.github.dbuedenbender.radiotrail.ui.present.ContactPresenter.Filter;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ContactPresenterTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    private static BleDevice device(String name, int rssi, double distance) {
        return new BleDevice("5A:00:00:00:00:01", 1, true, Text.literal("-"), name, null, false, "Apple", rssi, null,
                distance, true, null, Map.of(), 1, NOW, NOW);
    }

    private static BleContact contact(int number, String customName, boolean watched, boolean fresh, boolean visible,
            int rssi) {
        return new BleContact(number, ContactIdentity.SESSION, false, customName, watched, fresh, visible,
                device(null, rssi, 3), NOW.minusSeconds(60), NOW, List.of("5A:00:00:00:00:01"),
                List.of(new SignalPoint(NOW.minusSeconds(31), -90), new SignalPoint(NOW, rssi)));
    }

    private static List<Integer> numbers(List<BleContact> contacts) {
        return contacts.stream().map(BleContact::number).toList();
    }

    @Test
    void listShowsFollowedFirstThenTheNearest() {
        List<BleContact> all = List.of(contact(1, null, false, false, true, -80), contact(2, "Keys", false, true, true, -50),
                contact(3, null, true, false, false, -90), contact(4, null, false, false, false, -40),
                contact(5, null, true, false, true, -95));
        assertEquals(List.of(5, 2, 1, 3), numbers(ContactPresenter.select(all, Filter.ALL, "")));
        assertEquals(List.of(2), numbers(ContactPresenter.select(all, Filter.FRESH, null)));
        assertEquals(List.of(5, 3), numbers(ContactPresenter.select(all, Filter.WATCHED, "")));
        assertEquals(List.of(2), numbers(ContactPresenter.select(all, Filter.ALL, " KEY ")));
        assertEquals(I18n.t("ble.type.maker", "Apple") + " #1", ContactPresenter.label(all.get(0)));
        assertEquals("Keys", ContactPresenter.label(all.get(1)));
    }

    @Test
    void radarShowsVisibleDevicesInsideTheDisc() {
        List<RadarLayout.Blip> blips = RadarLayout.layout(List.of(contact(1, null, true, false, true, -60),
                contact(2, null, false, false, true, -60), contact(3, null, false, false, false, -60)), NOW);
        assertEquals(List.of(2, 1), blips.stream().map(RadarLayout.Blip::number).toList(), "followed device on top");
        for (RadarLayout.Blip b : blips) {
            assertEquals(RadarLayout.radius(3), Math.hypot(b.x(), b.y()), 1e-9);
        }
        assertTrue(Double.isNaN(blips.get(0).tailX()));
        assertFalse(Double.isNaN(blips.get(1).tailX()), "followed device has a tail");
        assertEquals(1, RadarLayout.radius(1000), 1e-9);
        assertTrue(RadarLayout.radius(0.01) > 0);
        assertTrue(RadarLayout.radius(1) < RadarLayout.radius(3));
    }

    @Test
    void colourStaysWithTheDevice() {
        SeriesColors colors = new SeriesColors();
        List<BleContact> many = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            many.add(contact(i, null, false, false, true, -40 - i));
        }
        colors.update(many);
        assertEquals(SeriesColors.GREY, colors.color(9));
        String color = colors.color(2);
        assertNotEquals(SeriesColors.GREY, color);
        colors.update(many.subList(1, 10));
        assertEquals(color, colors.color(2));
        assertNotEquals(SeriesColors.GREY, colors.color(9), "takes over the colour that became free");
    }

    private static ContactEvent event(long sequence, boolean newDevice, Instant time) {
        return new ContactEvent(sequence, time, ContactEvent.Type.APPEARED, newDevice, (int) sequence, null,
                ContactIdentity.SESSION, null, device(null, -60, 1), Double.NaN, Double.NaN, null);
    }

    @Test
    void noticesAreOffAtTheStartAndSkipWhatWasBefore() {
        BluetoothViewModel view = new BluetoothViewModel();
        List<ContactEvent> events = new ArrayList<>(List.of(event(1, true, NOW)));
        assertEquals(List.of(), view.notices(events, NOW));

        view.setNoticesEnabled(true, events);
        assertEquals(List.of(), view.notices(events, NOW));
        events.add(event(2, false, NOW));
        events.add(event(3, true, NOW));
        events.add(event(4, true, NOW));
        assertEquals(List.of(4L, 3L), view.notices(events, NOW).stream().map(ContactEvent::sequence).toList());
        view.dismiss(events.get(3));
        assertEquals(List.of(3L), view.notices(events, NOW).stream().map(ContactEvent::sequence).toList());
        assertEquals(List.of(), view.notices(events, NOW.plusSeconds(60)));
    }
}
