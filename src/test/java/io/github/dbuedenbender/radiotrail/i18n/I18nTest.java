package io.github.dbuedenbender.radiotrail.i18n;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class I18nTest {

    private static final String BUNDLE = "io.github.dbuedenbender.radiotrail.i18n.messages";
    private static final Path SOURCES = Path.of("src", "main");
    /** Keys that are assembled in code (prefix + value). */
    private static final Set<String> DYNAMIC_PREFIXES =
            Set.of("source.", "altref.", "dir.", "winrt.status.", "dev.problem.", "help.");

    private final Locale original = I18n.locale();

    @AfterEach
    void restore() {
        I18n.use(original);
    }

    private static ResourceBundle bundle(Locale locale) {
        return ResourceBundle.getBundle(BUNDLE, locale);
    }

    @Test
    void translatesWithArguments() {
        I18n.use(Locale.ENGLISH);
        assertEquals("Waiting for position … (WinRT)", I18n.t("svc.waiting", "WinRT"));
        I18n.use(Locale.GERMAN);
        assertEquals("Warte auf Position … (WinRT)", I18n.t("svc.waiting", "WinRT"));
    }

    @Test
    void startsInGermanOnlyOnGermanSystems() {
        assertEquals(Locale.GERMAN, I18n.languageFor(Locale.GERMANY));
        assertEquals(Locale.GERMAN, I18n.languageFor(Locale.forLanguageTag("de-AT")));
        assertEquals(Locale.GERMAN, I18n.languageFor(Locale.forLanguageTag("de-CH")));
        assertEquals(Locale.ENGLISH, I18n.languageFor(Locale.US));
        assertEquals(Locale.ENGLISH, I18n.languageFor(Locale.FRANCE));
        assertEquals(Locale.ENGLISH, I18n.languageFor(Locale.forLanguageTag("pl-PL")));
        assertEquals(Locale.ENGLISH, I18n.languageFor(Locale.ROOT));
    }

    @Test
    void missingKeysAreVisible() {
        assertEquals("!does.not.exist!", I18n.t("does.not.exist"));
        assertNull(I18n.opt("does.not.exist"));
    }

    @Test
    void languageAlsoSwitchesNumberFormat() {
        I18n.use(Locale.GERMAN);
        assertEquals("1,5", String.format("%.1f", 1.5));
        I18n.use(Locale.ENGLISH);
        assertEquals("1.5", String.format("%.1f", 1.5));
    }

    @Test
    void germanAndEnglishContainTheSameKeys() {
        Set<String> de = new TreeSet<>(bundle(Locale.GERMAN).keySet());
        Set<String> en = new TreeSet<>(bundle(Locale.ENGLISH).keySet());
        assertEquals(en, de);
        assertTrue(en.size() > 300, "number of texts: " + en.size());
    }

    @Test
    void noTextIsEmpty() {
        for (Locale locale : I18n.SUPPORTED) {
            ResourceBundle b = bundle(locale);
            for (String key : b.keySet()) {
                assertFalse(b.getString(key).isBlank(), locale + ": " + key);
            }
        }
    }

    @Test
    void placeholdersMatchBetweenLanguages() {
        Pattern placeholder = Pattern.compile("\\{(\\d+)\\}");
        ResourceBundle de = bundle(Locale.GERMAN);
        ResourceBundle en = bundle(Locale.ENGLISH);
        for (String key : en.keySet()) {
            if (key.startsWith("fmt.date")) {
                continue;
            }
            assertEquals(placeholders(placeholder, en.getString(key)), placeholders(placeholder, de.getString(key)), key);
            for (ResourceBundle b : new ResourceBundle[] {de, en}) {
                try {
                    new MessageFormat(b.getString(key)).format(new Object[] {"a", "b", "c", "d", "e", "f", "g"});
                } catch (IllegalArgumentException e) {
                    fail("Invalid MessageFormat in " + key + ": " + e.getMessage());
                }
            }
        }
    }

    private static Set<String> placeholders(Pattern pattern, String text) {
        Set<String> result = new TreeSet<>();
        Matcher m = pattern.matcher(text);
        while (m.find()) {
            result.add(m.group(1));
        }
        return result;
    }

    @Test
    void dateTimePatternsAreValid() {
        for (Locale locale : I18n.SUPPORTED) {
            ResourceBundle b = bundle(locale);
            for (String key : new String[] {"fmt.date", "fmt.dateTime", "fmt.dateTimeShort", "fmt.dateTimeZone"}) {
                DateTimeFormatter.ofPattern(b.getString(key), locale);
            }
        }
    }

    @Test
    void helpHasSectionsWithText() {
        ResourceBundle b = bundle(Locale.GERMAN);
        int sections = 0;
        while (b.containsKey("help." + (sections + 1) + ".title")) {
            sections++;
            assertTrue(b.containsKey("help." + sections + ".text"));
        }
        assertTrue(sections >= 5, "help sections: " + sections);
    }

    @Test
    void everyKeyUsedInFxmlExists() throws IOException {
        Set<String> keys = bundle(Locale.ENGLISH).keySet();
        Pattern usage = Pattern.compile("\"%([\\w.]+)\"");
        assertUsedKeysExist(".fxml", usage, keys);
    }

    @Test
    void everyKeyUsedInJavaExists() throws IOException {
        Set<String> keys = bundle(Locale.ENGLISH).keySet();
        Pattern usage = Pattern.compile(
                "(?:I18n\\.(?:t|opt)\\(|Text\\.(?:of|keyOr)\\(|keyValueRow\\([^,]+,\\s*|column\\(|Ui\\.tip\\([^,]+,\\s*|\\.put\\((?:p,\\s*)?)\"([a-z][\\w.]*)\"");
        assertUsedKeysExist(".java", usage, keys);
    }

    private static void assertUsedKeysExist(String extension, Pattern usage, Set<String> keys) throws IOException {
        Set<String> missing = new TreeSet<>();
        int found = 0;
        try (Stream<Path> files = Files.walk(SOURCES)) {
            for (Path file : files.filter(f -> f.toString().endsWith(extension)).toList()) {
                Matcher m = usage.matcher(Files.readString(file, StandardCharsets.UTF_8));
                while (m.find()) {
                    String key = m.group(1);
                    found++;
                    boolean dynamic = DYNAMIC_PREFIXES.stream().anyMatch(key::equals);
                    if (!dynamic && !keys.contains(key)) {
                        missing.add(file.getFileName() + ": " + key);
                    }
                }
            }
        }
        assertTrue(found > 20, "too few occurrences (" + found + ") in " + extension);
        assertTrue(missing.isEmpty(), "missing texts: " + missing);
    }
}
