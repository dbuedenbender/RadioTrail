package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.i18n.Text;
import io.github.dbuedenbender.radiotrail.service.SignalPoint;
import io.github.dbuedenbender.radiotrail.wifi.AccessPoint;
import io.github.dbuedenbender.radiotrail.wifi.SecurityLevel;
import io.github.dbuedenbender.radiotrail.wifi.WifiConnection;
import io.github.dbuedenbender.radiotrail.wifi.WifiContact;
import io.github.dbuedenbender.radiotrail.wifi.WifiSample;
import io.github.dbuedenbender.radiotrail.wifi.WifiSnapshot;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Rates the user's own Wi-Fi connection: an overall verdict and findings, the most important first. */
public final class WifiCheck {

    /** What there is to show; everything except CONNECTED has a single finding that says what to do. */
    public enum State { WAITING, CONNECTED, NOT_CONNECTED, NO_ADAPTER, ACCESS_DENIED, ERROR }

    /** Most important first. */
    public enum Level { PROBLEM, NOTICE, GOOD }

    /** Most important first within the same level. */
    public enum Topic { STATE, SECURITY, OPEN_TWIN, SIGNAL, STRONGER, BAND, STABILITY, CHANNEL, RATE }

    /** @param tip what the user can do; null if nothing */
    public record Finding(Topic topic, Level level, Text title, Text explanation, Text tip) {
    }

    /**
     * @param network  name of the network, null without a connection
     * @param level    the worst level of the findings
     * @param rssi     signal of the last minute in dBm, null without a connection
     * @param unrated  what could not be rated because values are missing
     */
    public record Result(State state, Text network, Level level, Text verdict, Integer rssi,
            List<Finding> findings, List<Text> unrated) {

        public Result {
            findings = List.copyOf(findings);
            unrated = List.copyOf(unrated);
        }
    }

    /** Long enough to even out single values, short enough to follow a walk through the flat. */
    static final Duration SIGNAL_WINDOW = Duration.ofMinutes(1);
    static final Duration STABILITY_WINDOW = Duration.ofMinutes(5);
    /** About one minute of values; fewer say nothing about stability. */
    static final int MIN_STABILITY_SAMPLES = 12;
    /** Range without the highest and lowest tenth. At rest a signal varies by about 5 dB; 15 dB is a factor of 30. */
    static final int UNSTABLE_DB = 15;
    /** A factor of ten in power; less is within the variation between two scans. */
    static final int CLEARLY_STRONGER_DB = 10;
    private static final int ACCESS_POINT_POINTS = 3;
    /** Little is left for further devices. */
    static final int OVERLOADED_PERCENT = 75;
    /** One or two strong neighbours are normal almost everywhere. */
    static final int CROWDED_NEIGHBOURS = 3;
    /** Every device from Wi-Fi 4 on reaches this at -70 dBm even with one antenna and the narrowest channel (MCS 4). */
    static final double LOW_RATE_MBPS = 39;

    private WifiCheck() {
    }

    /**
     * @param snapshot null before the first scan
     * @param contacts access points of the last hour
     * @param history  oldest first
     */
    public static Result check(WifiSnapshot snapshot, List<WifiContact> contacts, List<WifiSample> history,
            Instant now) {
        if (snapshot == null) {
            return state(State.WAITING, Level.GOOD, Text.of("wifi.check.waiting"),
                    Text.of("wifi.check.waiting.text"), null);
        }
        if (snapshot.error() != null) {
            return switch (snapshot.error().key()) {
                case "wifi.err.accessDenied" -> state(State.ACCESS_DENIED, Level.PROBLEM,
                        Text.of("wifi.check.denied"), Text.of("wifi.check.denied.text"),
                        Text.of("wifi.check.denied.tip"));
                case "wifi.err.noAdapter" -> noAdapter();
                case null, default -> state(State.ERROR, Level.PROBLEM, Text.of("wifi.check.error"),
                        Text.of("wifi.check.error.text", snapshot.error()), Text.of("wifi.check.error.tip"));
            };
        }
        WifiConnection connection = snapshot.connection();
        if (connection == null) {
            return snapshot.adapter() == null ? noAdapter() : state(State.NOT_CONNECTED, Level.NOTICE,
                    Text.of("wifi.check.off"), Text.of("wifi.check.off.text"), Text.of("wifi.check.off.tip"));
        }
        return connected(connection, contacts, history, now);
    }

    private static Result noAdapter() {
        return state(State.NO_ADAPTER, Level.PROBLEM, Text.of("wifi.check.noAdapter"),
                Text.of("wifi.check.noAdapter.text"), Text.of("wifi.check.noAdapter.tip"));
    }

    private static Result state(State state, Level level, Text title, Text explanation, Text tip) {
        return new Result(state, null, level, title, null,
                List.of(new Finding(Topic.STATE, level, title, explanation, tip)), List.of());
    }

    private static Result connected(WifiConnection connection, List<WifiContact> contacts, List<WifiSample> history,
            Instant now) {
        List<WifiContact> visible = contacts.stream().filter(WifiContact::visible).toList();
        WifiContact own = own(connection, visible).orElse(null);
        int rssi = signal(connection, own, history, now);
        List<Finding> findings = new ArrayList<>();
        List<Text> unrated = new ArrayList<>();
        findings.add(rateSignal(rssi));
        rateSecurity(connection, own, findings, unrated);
        if (visible.stream().anyMatch(c -> WifiPresenter.openWithOwnName(c.accessPoint(), connection))) {
            findings.add(new Finding(Topic.OPEN_TWIN, Level.NOTICE, Text.of("wifi.check.openTwin"),
                    Text.of("wifi.check.openTwin.text"), Text.of("wifi.check.openTwin.tip")));
        }
        rateAlternatives(connection, own, visible, rssi, findings, unrated);
        rateStability(connection, history, now, findings, unrated);
        rateChannel(connection, own, visible, findings, unrated);
        rateSpeed(connection, rssi, findings, unrated);
        findings.sort(Comparator.comparing(Finding::level).thenComparing(Finding::topic));
        Level worst = findings.getFirst().level();
        Text verdict = Text.of(switch (worst) {
            case PROBLEM -> "wifi.check.verdict.problem";
            case NOTICE -> "wifi.check.verdict.notice";
            case GOOD -> rssi >= WifiPresenter.VERY_STRONG_SIGNAL_DBM ? "wifi.check.verdict.veryGood"
                    : "wifi.check.verdict.good";
        });
        Text name = connection.ssid().isEmpty() ? Text.of("wifi.hidden") : Text.literal(connection.ssid());
        return new Result(State.CONNECTED, name, worst, verdict, rssi, findings, unrated);
    }

    /** The access point in use. Contacts keep the connected flag of their last scan, so only the address counts. */
    private static Optional<WifiContact> own(WifiConnection connection, List<WifiContact> visible) {
        return visible.stream().filter(c -> c.accessPoint().bssid().equalsIgnoreCase(connection.bssid())).findFirst();
    }

    // ---- signal

    private static int signal(WifiConnection connection, WifiContact own, List<WifiSample> history, Instant now) {
        List<Integer> recent = recent(connection, history, now, SIGNAL_WINDOW);
        if (!recent.isEmpty()) {
            return median(recent);
        }
        if (connection.rssi() != null) {
            return connection.rssi();
        }
        // Windows defines the quality in percent as linear between -100 and -50 dBm
        return own != null ? median(own) : -100 + connection.signalQuality() / 2;
    }

    /** Values of the access point in use within the window, sorted; an interruption (NaN) or a change ends it. */
    private static List<Integer> recent(WifiConnection connection, List<WifiSample> history, Instant now,
            Duration window) {
        Instant oldest = now.minus(window);
        List<Integer> values = new ArrayList<>();
        for (WifiSample sample : history.reversed()) {
            if (Double.isNaN(sample.rssi()) || sample.time().isBefore(oldest)
                    || !connection.bssid().equalsIgnoreCase(sample.bssid())) {
                break;
            }
            values.add((int) Math.round(sample.rssi()));
        }
        values.sort(null);
        return values;
    }

    private static int median(List<Integer> sorted) {
        return sorted.get(sorted.size() / 2);
    }

    private static int median(WifiContact contact) {
        List<Integer> latest = SignalPoint.latest(contact.signal(), ACCESS_POINT_POINTS).stream()
                .map(SignalPoint::rssi).sorted().toList();
        return latest.isEmpty() ? contact.accessPoint().rssi() : median(latest);
    }

    private static Finding rateSignal(int rssi) {
        if (rssi >= WifiPresenter.STRONG_SIGNAL_DBM) {
            return good(Topic.SIGNAL, Text.of("wifi.check.signal.good"), Text.of("wifi.check.signal.good.text"));
        }
        return rssi >= WifiPresenter.WEAK_SIGNAL_DBM
                ? new Finding(Topic.SIGNAL, Level.NOTICE, Text.of("wifi.check.signal.weak"),
                        Text.of("wifi.check.signal.weak.text"), Text.of("wifi.check.signal.tip"))
                : new Finding(Topic.SIGNAL, Level.PROBLEM, Text.of("wifi.check.signal.bad"),
                        Text.of("wifi.check.signal.bad.text"), Text.of("wifi.check.signal.tip"));
    }

    private static void rateStability(WifiConnection connection, List<WifiSample> history, Instant now,
            List<Finding> findings, List<Text> unrated) {
        List<Integer> values = recent(connection, history, now, STABILITY_WINDOW);
        if (values.size() < MIN_STABILITY_SAMPLES) {
            unrated.add(Text.of(connection.rssi() == null ? "wifi.check.unrated.stability.never"
                    : "wifi.check.unrated.stability"));
            return;
        }
        int cut = values.size() / 10;
        int range = values.get(values.size() - 1 - cut) - values.get(cut);
        findings.add(range < UNSTABLE_DB
                ? good(Topic.STABILITY, Text.of("wifi.check.stable"), Text.of("wifi.check.stable.text"))
                : new Finding(Topic.STABILITY, Level.NOTICE, Text.of("wifi.check.unstable"),
                        Text.of("wifi.check.unstable.text", Integer.toString(range)),
                        Text.of("wifi.check.unstable.tip")));
    }

    // ---- security

    private static void rateSecurity(WifiConnection connection, WifiContact own, List<Finding> findings,
            List<Text> unrated) {
        SecurityLevel level;
        if (own != null) {
            level = SecurityLevel.of(own.accessPoint().security());
        } else if (SecurityLevel.of(connection.security()) == SecurityLevel.OPEN) {
            level = SecurityLevel.OPEN;
        } else {
            unrated.add(Text.of("wifi.check.unrated.security"));
            return;
        }
        findings.add(switch (level) {
            case OPEN -> new Finding(Topic.SECURITY, Level.PROBLEM, Text.of("wifi.check.open"),
                    Text.of("wifi.check.open.text"), Text.of("wifi.check.open.tip"));
            case OUTDATED -> new Finding(Topic.SECURITY, Level.PROBLEM, Text.of("wifi.check.outdated"),
                    Text.of("wifi.check.outdated.text"), Text.of("wifi.check.outdated.tip"));
            case SECURE -> good(Topic.SECURITY, Text.of("wifi.check.secure"), Text.of("wifi.check.secure.text"));
        });
    }

    // ---- other access points of the same network

    private static void rateAlternatives(WifiConnection connection, WifiContact own, List<WifiContact> visible,
            int rssi, List<Finding> findings, List<Text> unrated) {
        if (own == null) {
            unrated.add(Text.of("wifi.check.unrated.alternatives"));
            return;
        }
        boolean slowBand = isSlowBand(own.accessPoint());
        SecurityLevel security = SecurityLevel.of(own.accessPoint().security());
        List<WifiContact> others = visible.stream()
                .filter(c -> WifiPresenter.status(c.accessPoint(), connection) == WifiPresenter.Status.OWN_NETWORK)
                // never advise to switch to a weaker encryption
                .filter(c -> SecurityLevel.of(c.accessPoint().security()).compareTo(security) >= 0)
                // 2.4 GHz is stronger than 5 GHz at the same place, but nearly always slower
                .filter(c -> slowBand || !isSlowBand(c.accessPoint()))
                .sorted(Comparator.comparingInt((WifiContact c) -> -median(c))).toList();
        int ownRssi = median(own);
        WifiContact best = others.isEmpty() ? null : others.getFirst();
        // with a very good signal, an even stronger one brings nothing
        boolean stronger = best != null && Math.min(rssi, ownRssi) < WifiPresenter.VERY_STRONG_SIGNAL_DBM
                && median(best) - ownRssi >= CLEARLY_STRONGER_DB;
        if (stronger) {
            findings.add(new Finding(Topic.STRONGER, Level.NOTICE, Text.of("wifi.check.stronger"),
                    Text.of("wifi.check.stronger.text", Integer.toString(median(best) - ownRssi),
                            band(best.accessPoint()), Integer.toString(best.accessPoint().channel())),
                    Text.of("wifi.check.stronger.tip")));
        }
        if (!slowBand) {
            findings.add(good(Topic.BAND, Text.of("wifi.check.band.good"),
                    Text.of("wifi.check.band.good.text", band(own.accessPoint()))));
            return;
        }
        // one tip to switch over is enough
        boolean covered = stronger && !isSlowBand(best.accessPoint());
        others.stream().filter(c -> !isSlowBand(c.accessPoint())
                        && median(c) >= WifiPresenter.STRONG_SIGNAL_DBM).findFirst()
                .filter(c -> !covered)
                .ifPresent(c -> findings.add(new Finding(Topic.BAND, Level.NOTICE, Text.of("wifi.check.band.slow"),
                        Text.of("wifi.check.band.slow.text", band(c.accessPoint())),
                        Text.of("wifi.check.band.slow.tip"))));
    }

    private static boolean isSlowBand(AccessPoint ap) {
        return ap.band().startsWith("2");
    }

    private static Text band(AccessPoint ap) {
        return isSlowBand(ap) ? Text.of("wifi.check.band24") : Text.literal(ap.band().replace(' ', '\u00a0'));
    }

    // ---- channel

    private static void rateChannel(WifiConnection connection, WifiContact own, List<WifiContact> visible,
            List<Finding> findings, List<Text> unrated) {
        if (own == null || ChannelGrid.Band.of(own.accessPoint().frequencyMHz()) == null) {
            unrated.add(Text.of("wifi.check.unrated.channel"));
            return;
        }
        // the same judgement as on the channel tab
        WifiChannels.Advice advice = WifiChannels.advice(WifiChannels.humps(visible, connection),
                ChannelGrid.Band.of(own.accessPoint().frequencyMHz()));
        boolean better = advice.kind() == WifiChannels.Kind.CHANGE;
        Text tip = Text.of(better ? "wifi.check.channel.tip" : "wifi.check.channel.tip.keep");
        Integer utilization = own.accessPoint().utilizationPercent();
        if (utilization != null) {
            String percent = Integer.toString(utilization);
            findings.add(utilization < WifiChannels.BUSY_PERCENT
                    ? good(Topic.CHANNEL, Text.of("wifi.check.channel.free"),
                            Text.of("wifi.check.channel.free.text", percent))
                    : new Finding(Topic.CHANNEL, utilization < OVERLOADED_PERCENT ? Level.NOTICE : Level.PROBLEM,
                            Text.of(utilization < OVERLOADED_PERCENT ? "wifi.check.channel.busy"
                                    : "wifi.check.channel.full"),
                            Text.of("wifi.check.channel.busy.text", percent), tip));
            return;
        }
        int neighbours = advice.current().strong();
        findings.add(neighbours < CROWDED_NEIGHBOURS
                ? new Finding(Topic.CHANNEL, Level.GOOD, Text.of("wifi.check.channel.few"),
                        Text.of("wifi.check.channel.few.text", Integer.toString(neighbours)), better ? tip : null)
                : new Finding(Topic.CHANNEL, Level.NOTICE, Text.of("wifi.check.channel.crowded"),
                        Text.of("wifi.check.channel.crowded.text", Integer.toString(neighbours)), tip));
    }

    // ---- data rate

    private static void rateSpeed(WifiConnection connection, int rssi, List<Finding> findings, List<Text> unrated) {
        // the direction without traffic often stays at a low rate
        double rate = Math.max(connection.rxMbps(), connection.txMbps());
        Text value = Text.literal(I18n.format("%.0f", rate));
        if (rate <= 0) {
            unrated.add(Text.of("wifi.check.unrated.rate"));
        } else if (rate >= LOW_RATE_MBPS) {
            findings.add(good(Topic.RATE, Text.of("wifi.check.rate.good"),
                    Text.of("wifi.check.rate.good.text", value)));
        } else if (rssi >= WifiPresenter.STRONG_SIGNAL_DBM) {
            findings.add(new Finding(Topic.RATE, Level.NOTICE, Text.of("wifi.check.rate.low"),
                    Text.of("wifi.check.rate.low.text", value), Text.of("wifi.check.rate.low.tip")));
        }
    }

    private static Finding good(Topic topic, Text title, Text explanation) {
        return new Finding(topic, Level.GOOD, title, explanation, null);
    }

    // ---- details

    /** Technical values of the connection as rows (translation key, value). */
    public static List<Map.Entry<String, String>> details(WifiConnection c, List<WifiContact> contacts) {
        List<Map.Entry<String, String>> rows = new ArrayList<>();
        String device = own(c, contacts).map(own -> WifiPresenter.device(own.accessPoint())).orElse("");
        if (!c.profile().equals(c.ssid())) {
            rows.add(Map.entry("wifi.conn.ssid", I18n.t("wifi.conn.profile", c.ssid(), c.profile())));
        }
        rows.add(Map.entry("wifi.conn.bssid", c.bssid()));
        rows.add(Map.entry("wifi.conn.device", device.isEmpty() ? I18n.t("common.unknown") : device));
        rows.add(Map.entry("wifi.conn.standard", c.channel() == null ? I18n.t(c.standard())
                : I18n.t("wifi.conn.channel", c.standard(), Integer.toString(c.channel()))));
        rows.add(Map.entry("wifi.conn.signal",
                (c.rssi() != null ? c.rssi() + " dBm  ·  " : "") + c.signalQuality() + " %"));
        rows.add(Map.entry("wifi.conn.rate",
                I18n.t("wifi.conn.rateValue", I18n.format("%.0f", c.rxMbps()), I18n.format("%.0f", c.txMbps()))));
        rows.add(Map.entry("wifi.conn.security", I18n.t(c.security())));
        return rows;
    }
}
