package io.github.dbuedenbender.radiotrail.wifi;

import io.github.dbuedenbender.radiotrail.i18n.I18n;

import io.github.dbuedenbender.radiotrail.support.Diagnostics;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Manufacturer of a network device from its MAC address. Uses the bundled IEEE assignments ({@code oui.txt}: one
 * manufacturer per line, followed by a tab and its prefixes of 6, 7 or 9 hex digits), never the network.
 */
final class MacVendors {

    private static final int[] PREFIX_LENGTHS = {9, 7, 6};

    private MacVendors() {
    }

    /** Loaded on first use. */
    private static final class Table {
        static final Map<String, String> VENDORS = load();

        private static Map<String, String> load() {
            Map<String, String> vendors = new HashMap<>();
            try (InputStream in = MacVendors.class.getResourceAsStream("oui.txt")) {
                if (in == null) {
                    throw new IOException("oui.txt is missing");
                }
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                    int tab = line.indexOf('\t');
                    String name = line.substring(0, tab);
                    for (String prefix : line.substring(tab + 1).split(" ")) {
                        vendors.put(prefix, name);
                    }
                }
            } catch (IOException e) {
                Diagnostics.error("Manufacturer list not available", e);
            }
            return vendors;
        }
    }

    /**
     * Manufacturer, null if unknown. Virtual access points usually derive their address from the hardware address by
     * setting the "locally administered" bit, so that bit is ignored; the result is then an assumption.
     */
    static String of(String mac) {
        String hex = mac.replace(":", "").toUpperCase(Locale.ROOT);
        if (hex.length() != 12) {
            return null;
        }
        String global = I18n.format("%02X", Integer.parseInt(hex.substring(0, 2), 16) & ~0x02) + hex.substring(2);
        for (int length : PREFIX_LENGTHS) {
            String vendor = Table.VENDORS.get(global.substring(0, length));
            if (vendor != null) {
                return vendor;
            }
        }
        return null;
    }
}
