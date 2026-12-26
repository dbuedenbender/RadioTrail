package io.github.dbuedenbender.radiotrail.ui.present;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.service.SignalPoint;
import io.github.dbuedenbender.radiotrail.ui.present.ChannelGrid.Axis;
import io.github.dbuedenbender.radiotrail.ui.present.ChannelGrid.Band;
import io.github.dbuedenbender.radiotrail.ui.present.ChannelGrid.Extent;
import io.github.dbuedenbender.radiotrail.ui.present.ChannelGrid.Range;
import io.github.dbuedenbender.radiotrail.ui.present.WifiPresenter.Status;
import io.github.dbuedenbender.radiotrail.wifi.AccessPoint;
import io.github.dbuedenbender.radiotrail.wifi.WifiConnection;
import io.github.dbuedenbender.radiotrail.wifi.WifiContact;
import io.github.dbuedenbender.radiotrail.wifi.WifiSnapshot;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Who uses which channel, and which one the user's router should use. */
public final class WifiChannels {

    /**
     * An access point on the frequency axis.
     *
     * @param dbm        mean of the latest scans, so that the advice does not change with every scan
     * @param sameRouter not the user's network, but probably sent by the same router, e.g. its guest network
     */
    public record Hump(int number, AccessPoint accessPoint, String label, Band band, int dbm, Extent extent,
            Status status, boolean sameRouter) {

        boolean foreign() {
            return status == Status.OTHER && !sameRouter;
        }
    }

    public enum Kind {
        /** No access point in the band. */
        EMPTY,
        /** The user's channel is fine, or no other one is clearly better. */
        KEEP,
        CHANGE,
        /** The user has no network in the band. */
        CHOOSE
    }

    /**
     * A channel that can be set in the router.
     *
     * @param radarCheck the router has to listen for radar before it may use the channel
     * @param load       power of the other access points in the channel in mW
     * @param foreign    number of access points of others that use at least a part of it
     * @param strong     number of those with a strong signal
     * @param strongest  signal of the strongest of them in dBm
     * @param own        another access point of the user's network uses a part of it
     */
    public record Choice(int channel, Range range, boolean radarCheck, double load, int foreign, int strong,
            int strongest, boolean own) {
    }

    /**
     * @param best      null if EMPTY
     * @param current   channel of the user's network in the band, null without one
     * @param noWaiting best channel without radar check if {@code best} has one and this one helps too, otherwise null
     * @param quieter   channels with radar check are quieter, but not enough to be the better choice
     * @param wide24    the user's network uses 40 MHz in the 2.4 GHz band
     * @param load      load in percent reported by the user's access point, null if unknown
     */
    public record Advice(Band band, Kind kind, Choice best, Choice current, Choice noWaiting, boolean quieter,
            boolean wide24, Integer load) {

        /** The access point itself reports that a lot is going on, whoever causes it. */
        public boolean busy() {
            return load != null && load >= BUSY_PERCENT;
        }

        /** Channel to highlight, null if there is nothing to change. */
        public Range recommended() {
            return kind == Kind.CHANGE || kind == Kind.CHOOSE ? best.range() : null;
        }
    }

    private static final int MEAN_POINTS = 6;
    /** Below this sum of the other networks, routers hardly wait for them: -82 dBm in mW. */
    private static final double QUIET = Math.pow(10, -8.2);
    /** Less than 6 dB difference is lost in the fluctuation of the signals. */
    private static final double CLEARLY = 4;
    private static final int DEFAULT_WIDTH = 80;
    /** From this load on, waiting times become noticeable. */
    static final int BUSY_PERCENT = 50;
    /** Countries where home routers may use the channels from 149. */
    private static final Set<String> UPPER_5 = Set.of("US", "CA", "AU", "NZ", "TW", "KR", "SG", "CN");
    /** Countries with the whole 6 GHz band; elsewhere only the part up to channel 93 is certain. */
    private static final Set<String> UPPER_6 = Set.of("US", "CA", "KR");
    /** Reserved for weather radar in some countries: channels 120 to 128. */
    private static final Range WEATHER = new Range(5590, 5650);
    private static final Set<String> WITHOUT_WEATHER = Set.of("CA", "AU");
    private static final Range MIDDLE_5 = new Range(5470, 5725);
    private static final Set<String> WITHOUT_MIDDLE_5 = Set.of("CN");

    private WifiChannels() {
    }

    /** Visible access points of all bands, the strongest first. */
    public static List<Hump> humps(List<WifiContact> contacts, WifiConnection connection) {
        List<WifiContact> visible = contacts.stream()
                .filter(c -> c.visible() && Band.of(c.accessPoint().frequencyMHz()) != null).toList();
        Set<String> ownRouters = visible.stream().map(WifiContact::accessPoint)
                .filter(ap -> WifiPresenter.status(ap, connection) != Status.OTHER).map(WifiChannels::router)
                .collect(Collectors.toSet());
        return visible.stream().map(c -> {
            AccessPoint ap = c.accessPoint();
            Status status = WifiPresenter.status(ap, connection);
            return new Hump(c.number(), ap, WifiPresenter.label(ap), Band.of(ap.frequencyMHz()), signal(c),
                    ChannelGrid.extent(ap.frequencyMHz(), ap.channelWidthMHz()), status,
                    status == Status.OTHER && ownRouters.contains(router(ap)));
        }).sorted(Comparator.comparingInt(Hump::dbm).reversed().thenComparing(Hump::number)).toList();
    }

    /** Networks of one router share the channel and the address, except for its first and last part. */
    private static String router(AccessPoint ap) {
        String address = ap.bssid();
        return ap.frequencyMHz() + (address.length() == 17 ? address.substring(3, 14) : address);
    }

    private static int signal(WifiContact c) {
        return (int) Math.round(SignalPoint.latest(c.signal(), MEAN_POINTS).stream().mapToInt(SignalPoint::rssi)
                .average().orElse(c.accessPoint().rssi()));
    }

    /** Band of the connection, otherwise the one with most access points. */
    public static Band defaultBand(List<Hump> humps) {
        return humps.stream().filter(h -> h.status() == Status.CONNECTED).map(Hump::band).findFirst()
                .orElseGet(() -> Stream.of(Band.values())
                        .max(Comparator.comparingLong((Band b) -> count(humps, b))
                                .thenComparing(Comparator.reverseOrder()))
                        .orElseThrow());
    }

    public static long count(List<Hump> humps, Band band) {
        return humps.stream().filter(h -> h.band() == band).count();
    }

    public static Axis axis(List<Hump> humps, Advice advice) {
        List<Range> used = new ArrayList<>(humps.stream().filter(h -> h.band() == advice.band())
                .map(h -> h.extent().possible()).toList());
        if (advice.recommended() != null) {
            used.add(advice.recommended());
        }
        return ChannelGrid.axis(advice.band(), used);
    }

    public static Advice advice(List<Hump> all, Band band) {
        List<Hump> humps = all.stream().filter(h -> h.band() == band).toList();
        if (humps.isEmpty()) {
            return new Advice(band, Kind.EMPTY, null, null, null, false, false, null);
        }
        Hump mine = humps.stream().filter(h -> h.status() != Status.OTHER)
                .min(Comparator.comparing(Hump::status)).orElse(null);
        List<Hump> foreign = humps.stream().filter(Hump::foreign).toList();
        // the user's own second access point also needs its channel for itself
        List<Hump> others = mine == null ? foreign : humps.stream()
                .filter(h -> !router(h.accessPoint()).equals(router(mine.accessPoint()))).toList();
        List<Choice> choices = candidates(band, width(band, mine), country(humps, mine)).stream()
                .map(c -> rate(c.channel(), c.range(), others)).toList();
        Choice free = quietest(choices.stream().filter(c -> !c.radarCheck()).toList());
        Choice checked = quietest(choices.stream().filter(Choice::radarCheck).toList());
        boolean checkedHelps = checked != null && (free == null || free.load() > QUIET);
        Choice best = checkedHelps && (free == null || clearlyBetter(checked, free)) ? checked : free;
        if (mine == null) {
            return new Advice(band, Kind.CHOOSE, best, null, best == free ? null : free,
                    best == free && checked != null && checked.load() < free.load(), false, null);
        }
        int frequency = mine.accessPoint().frequencyMHz();
        // in the 2.4 GHz band, all channels are compared at 20 MHz
        Choice current = rate(mine.accessPoint().channel(),
                band == Band.GHZ_24 ? Range.around(frequency) : mine.extent().certain(), others);
        if (checkedHelps && !clearlyBetter(best, current) && clearlyBetter(checked, current)) {
            best = checked;
        }
        boolean same = band == Band.GHZ_24 ? best.channel() == current.channel() : best.range().contains(frequency);
        Integer load = mine.accessPoint().utilizationPercent();
        // the load reported by the access point is measured, the comparison of the signals only an estimate
        boolean keep = load != null && load < BUSY_PERCENT || same || current.load() <= QUIET
                || !clearlyBetter(best, current);
        boolean freeHelps = free != null && best != free && clearlyBetter(free, current);
        return new Advice(band, keep ? Kind.KEEP : Kind.CHANGE, best, current, freeHelps && !keep ? free : null, false,
                band == Band.GHZ_24 && mine.extent().widthMHz() == 40, load);
    }

    private static boolean clearlyBetter(Choice a, Choice b) {
        return a.load() * CLEARLY < b.load();
    }

    private static Choice quietest(List<Choice> choices) {
        return choices.stream().min(Comparator.comparingDouble(Choice::load)).orElse(null);
    }

    /** Channels are compared at the width of the user's network. */
    private static int width(Band band, Hump mine) {
        if (band == Band.GHZ_24) {
            return 20;
        }
        return mine == null ? DEFAULT_WIDTH : Math.min(mine.extent().widthMHz(), band == Band.GHZ_5 ? 160 : 320);
    }

    private static String country(List<Hump> humps, Hump mine) {
        if (mine != null && mine.accessPoint().country() != null) {
            return mine.accessPoint().country();
        }
        return humps.stream().map(h -> h.accessPoint().country()).filter(Objects::nonNull)
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting())).entrySet().stream()
                .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("");
    }

    private record Candidate(int channel, Range range) {
    }

    private static List<Candidate> candidates(Band band, int width, String country) {
        return switch (band) {
            case GHZ_24 -> Stream.of(1, 6, 11)
                    .map(ch -> new Candidate(ch, Range.around(ChannelGrid.frequency(band, ch)))).toList();
            case GHZ_5 -> {
                int limit = UPPER_5.contains(country) ? 5835 : 5725;
                yield ChannelGrid.blocks5(width).stream().filter(r -> r.high() <= limit)
                        .filter(r -> !(WITHOUT_WEATHER.contains(country) && r.overlap(WEATHER) > 0))
                        .filter(r -> !(WITHOUT_MIDDLE_5.contains(country) && r.overlap(MIDDLE_5) > 0))
                        .map(r -> new Candidate((r.low() + 10 - 5000) / 5, r)).toList();
            }
            case GHZ_6 -> {
                int limit = UPPER_6.contains(country) ? 7125 : 6425;
                List<Integer> searched = ChannelGrid.ticks(band);
                yield width == 20
                        ? searched.stream().map(ch -> new Candidate(ch, Range.around(ChannelGrid.frequency(band, ch))))
                                .filter(c -> c.range().high() <= limit).toList()
                        : ChannelGrid.blocks6(width).stream().filter(r -> r.high() <= limit)
                                .flatMap(r -> searched.stream()
                                        .filter(ch -> r.contains(ChannelGrid.frequency(band, ch))).limit(1)
                                        .map(ch -> new Candidate(ch, r)))
                                .toList();
            }
        };
    }

    /** Several networks of one router are one sender and count once. */
    private static Choice rate(int channel, Range range, List<Hump> humps) {
        Map<String, Hump> senders = humps.stream().filter(h -> h.extent().possible().overlap(range) > 0)
                .collect(Collectors.toMap(h -> router(h.accessPoint()), Function.identity(),
                        (a, b) -> a.dbm() >= b.dbm() ? a : b));
        double load = senders.values().stream()
                .mapToDouble(h -> Math.pow(10, h.dbm() / 10.0) * h.extent().shareIn(range)).sum();
        List<Hump> foreign = senders.values().stream().filter(Hump::foreign).toList();
        return new Choice(channel, range, ChannelGrid.needsRadarCheck(range), load, foreign.size(),
                (int) foreign.stream().filter(h -> h.dbm() >= WifiPresenter.STRONG_SIGNAL_DBM).count(),
                foreign.stream().mapToInt(Hump::dbm).max().orElse(0), foreign.size() < senders.size());
    }

    public static String bandName(Band band) {
        return switch (band) {
            case GHZ_24 -> I18n.format("%.1f GHz", 2.4);
            case GHZ_5 -> "5 GHz";
            case GHZ_6 -> "6 GHz";
        };
    }

    /** @param snapshot latest scan without any access point, null before the first one */
    public static String nothingTitle(WifiSnapshot snapshot) {
        return snapshot == null || snapshot.error() != null ? I18n.t(state(snapshot).title())
                : I18n.t("wifi.channel.nothing.title");
    }

    public static String nothingReason(WifiSnapshot snapshot) {
        if (snapshot != null && snapshot.error() == null) {
            return I18n.t("wifi.channel.nothing");
        }
        WifiCheck.Finding state = state(snapshot);
        return I18n.t(state.explanation()) + (state.tip() == null ? "" : " " + I18n.t(state.tip()));
    }

    /** The connection check already explains why there is no result. */
    private static WifiCheck.Finding state(WifiSnapshot snapshot) {
        return WifiCheck.check(snapshot, List.of(), List.of(), Instant.EPOCH).findings().getFirst();
    }

    public static String headline(Advice a) {
        return switch (a.kind()) {
            case EMPTY -> I18n.t("wifi.channel.empty.title", bandName(a.band()));
            case KEEP -> I18n.t(
                    a.busy() ? "wifi.channel.keep.full.title"
                            : a.load() != null || a.current().load() <= QUIET ? "wifi.channel.keep.title"
                            : "wifi.channel.keep.busy.title",
                    Integer.toString(a.current().channel()));
            case CHANGE -> I18n.t("wifi.channel.change.title", Integer.toString(a.best().channel()),
                    Integer.toString(a.current().channel()));
            case CHOOSE -> I18n.t(a.quieter() ? "wifi.channel.choose.good.title" : "wifi.channel.choose.title",
                    Integer.toString(a.best().channel()));
        };
    }

    /** The reasons in whole sentences. */
    public static String reason(Advice a) {
        List<String> sentences = new ArrayList<>();
        switch (a.kind()) {
            case EMPTY -> sentences.add(I18n.t(a.band() == Band.GHZ_6 ? "wifi.channel.empty.6" : "wifi.channel.empty"));
            case KEEP -> {
                sentences.add(situation(a.current()));
                if (a.load() != null) {
                    sentences.add(I18n.t("wifi.channel.keep.load", Integer.toString(a.load())));
                }
                boolean quiet = a.current().load() <= QUIET;
                if (a.busy() || a.load() == null && !quiet) {
                    sentences.add(I18n.t("wifi.channel.keep.same"));
                    if (a.band() == Band.GHZ_24) {
                        sentences.add(I18n.t("wifi.channel.keep.use5"));
                    }
                } else if (quiet && a.current().foreign() > 0) {
                    sentences.add(I18n.t("wifi.channel.keep.quiet"));
                }
            }
            case CHANGE -> {
                sentences.add(situation(a.current()));
                sentences.add(situation(a.best()));
                if (a.current().own()) {
                    sentences.add(I18n.t("wifi.channel.change.own"));
                }
            }
            case CHOOSE -> {
                sentences.add(situation(a.best()));
                if (a.quieter()) {
                    sentences.add(I18n.t("wifi.channel.choose.quieter"));
                }
            }
        }
        if (a.recommended() != null) {
            int width = a.best().range().high() - a.best().range().low();
            if (width > 20) {
                sentences.add(I18n.t(a.kind() == Kind.CHOOSE ? "wifi.channel.block.assumed" : "wifi.channel.block",
                        Integer.toString(a.best().channel()), Integer.toString(width),
                        ChannelGrid.channelSpan(a.band(), a.best().range())));
            }
            if (a.best().radarCheck()) {
                sentences.add(I18n.t("wifi.channel.radar"));
            }
            if (a.noWaiting() != null) {
                sentences.add(I18n.t("wifi.channel.radar.without", Integer.toString(a.noWaiting().channel())));
            }
        }
        if (a.wide24()) {
            sentences.add(I18n.t("wifi.channel.wide24", bandName(Band.GHZ_24)));
        }
        return String.join(" ", sentences);
    }

    private static String situation(Choice c) {
        String channel = Integer.toString(c.channel());
        String others = switch (c.foreign()) {
            case 0 -> I18n.t("wifi.channel.others.none", channel);
            case 1 -> I18n.t("wifi.channel.others.one", channel, strength(c.strongest()));
            default -> I18n.t("wifi.channel.others.many", channel, Integer.toString(c.foreign()),
                    strength(c.strongest()));
        };
        return c.own() ? others + " " + I18n.t("wifi.channel.others.own") : others;
    }

    /** Signal in words with the value, e.g. "weak, -81 dBm". */
    private static String strength(int dbm) {
        return I18n.t(WifiPresenter.quality(dbm)) + ", " + dbm + " dBm";
    }

    /**
     * Name in the diagram; also mentions the access points whose curves are hidden under this one.
     *
     * @param hidden access points at the same place
     */
    public static String curveLabel(Hump h, List<Hump> hidden) {
        List<String> others = hidden.stream().map(Hump::label).filter(l -> !l.equals(h.label())).distinct().toList();
        return switch (others.size()) {
            case 0 -> shorten(h.label());
            case 1 -> shorten(h.label()) + " + " + shorten(others.getFirst());
            default -> shorten(h.label()) + " +" + others.size();
        };
    }

    private static String shorten(String text) {
        return text.length() <= 22 ? text : text.substring(0, 21) + "…";
    }

    /** Text for the access point under the mouse. */
    public static String describe(Hump h) {
        AccessPoint ap = h.accessPoint();
        List<String> lines = new ArrayList<>();
        lines.add(h.label());
        String channel = Integer.toString(ap.channel());
        if (ap.channelWidthMHz() == null) {
            lines.add(I18n.t("wifi.channel.tip.unknownWidth", channel));
        } else if (h.extent().exact() && ap.channelWidthMHz() > 20) {
            lines.add(I18n.t("wifi.channel.tip.block", channel, Integer.toString(ap.channelWidthMHz()),
                    ChannelGrid.channelSpan(h.band(), h.extent().certain())));
        } else {
            lines.add(I18n.t("wifi.channel.tip.channel", channel, Integer.toString(ap.channelWidthMHz())));
        }
        lines.add(I18n.t("wifi.channel.tip.signal", strength(h.dbm())));
        if (!h.extent().exact()) {
            lines.add(I18n.t(h.extent().certain().equals(h.extent().possible()) ? "wifi.channel.tip.partly"
                    : "wifi.channel.tip.uncertain"));
        }
        if (h.status() == Status.CONNECTED) {
            lines.add(I18n.t("wifi.channel.tip.connected"));
        } else if (h.status() == Status.OWN_NETWORK) {
            lines.add(I18n.t("wifi.channel.tip.own"));
        } else if (h.sameRouter()) {
            lines.add(I18n.t("wifi.channel.tip.sameRouter"));
        }
        return String.join("\n", lines);
    }
}
