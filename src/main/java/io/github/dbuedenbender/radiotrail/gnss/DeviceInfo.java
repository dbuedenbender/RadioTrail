package io.github.dbuedenbender.radiotrail.gnss;

import io.github.dbuedenbender.radiotrail.i18n.Text;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Hardware and driver information of a device from the Windows Device Manager.
 *
 * @param gnss       true for the GNSS module, false for the associated cellular modem
 * @param properties translation key of the label -> value, in display order
 */
public record DeviceInfo(String name, boolean gnss, Map<String, Text> properties) {

    public DeviceInfo {
        properties = Collections.unmodifiableMap(new LinkedHashMap<>(properties));
    }

    public Text category() {
        return Text.of(gnss ? "dev.cat.gnss" : "dev.cat.modem");
    }
}
