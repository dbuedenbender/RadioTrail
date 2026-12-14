package io.github.dbuedenbender.radiotrail.location;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class EnumMappingTest {

    private final Locale original = I18n.locale();

    @AfterEach
    void restoreLocale() {
        I18n.use(original);
    }

    @ParameterizedTest
    @CsvSource({"0, CELLULAR", "1, SATELLITE", "2, WIFI", "3, IP_ADDRESS", "4, UNKNOWN", "5, DEFAULT", "6, OBFUSCATED"})
    void positionSourceMatchesWinRtValues(int value, PositionSource expected) {
        assertEquals(expected, PositionSource.fromWinRt(value));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 7, 99})
    void unknownPositionSourceIsNull(int value) {
        assertNull(PositionSource.fromWinRt(value));
    }

    @ParameterizedTest
    @CsvSource({"0, UNSPECIFIED", "1, TERRAIN", "2, ELLIPSOID", "3, GEOID", "4, SURFACE", "-1, UNSPECIFIED", "5, UNSPECIFIED"})
    void altitudeReferenceMatchesWinRtValues(int value, AltitudeReference expected) {
        assertEquals(expected, AltitudeReference.fromWinRt(value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"de", "en"})
    void everyEnumValueHasALabel(String language) {
        I18n.use(Locale.forLanguageTag(language));
        for (PositionSource source : PositionSource.values()) {
            assertFalse(I18n.t(source.label()).startsWith("!"), source.name());
        }
        for (AltitudeReference reference : AltitudeReference.values()) {
            assertFalse(I18n.t(reference.label()).startsWith("!"), reference.name());
        }
    }
}
