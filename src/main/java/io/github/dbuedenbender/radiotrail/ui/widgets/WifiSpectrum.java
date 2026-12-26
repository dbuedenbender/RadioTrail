package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.ui.present.ChannelGrid;
import io.github.dbuedenbender.radiotrail.ui.present.ChannelGrid.Axis;
import io.github.dbuedenbender.radiotrail.ui.present.ChannelGrid.Band;
import io.github.dbuedenbender.radiotrail.ui.present.ChannelGrid.Range;
import io.github.dbuedenbender.radiotrail.ui.present.WifiChannels;
import io.github.dbuedenbender.radiotrail.ui.present.WifiChannels.Hump;
import io.github.dbuedenbender.radiotrail.ui.present.WifiPresenter.Status;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntConsumer;
import javafx.geometry.BoundingBox;
import javafx.geometry.Bounds;
import javafx.geometry.VPos;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;

/** Access points of a band as humps over the channels they occupy; the height is the signal. A click selects one. */
final class WifiSpectrum extends Pane {

    private static final double MIN_DBM = -100;
    private static final double MAX_DBM = -30;
    private static final double LEFT = 48;
    private static final double RIGHT = 10;
    private static final double TOP = 20;
    private static final double AXIS_HEIGHT = 24;
    private static final double RADAR_HEIGHT = 18;
    private static final double LEGEND_ROW = 18;
    private static final double HIT_PIXELS = 6;
    /** Humps closer together than this cannot be hit separately; clicking again selects the next one. */
    private static final double SAME_PIXELS = 3;
    private static final Color GRID = Color.web("#e5e7eb");
    private static final Color AXIS = Color.web("#6b7280");
    private static final Color TEXT = Color.web("#0f172a");
    private static final Color CONNECTED = Color.web("#1d4ed8");
    private static final Color OWN = Color.web("#3b82f6");
    private static final Color OTHER = Color.web("#94a3b8");
    private static final Color SELECTED = Color.web("#0f172a");
    private static final Color RECOMMENDED = Color.web("#15803d");

    private record LegendEntry(String text, Runnable symbol, double width) {
    }

    private final Canvas canvas = new Canvas();
    private List<Hump> humps = List.of();
    private Band band = Band.GHZ_24;
    private Axis axis = new Axis(List.of(new Range(2397, 2487)));
    private Range recommended;
    private int selected;
    private List<Hump> hovered = List.of();
    private double mouseX;
    private double mouseY;
    private double legendHeight = LEGEND_ROW;

    WifiSpectrum(IntConsumer onSelect) {
        canvas.setManaged(false);
        getChildren().add(canvas);
        setMinSize(240, 170);
        widthProperty().addListener(o -> redraw());
        heightProperty().addListener(o -> redraw());
        setOnMouseMoved(e -> {
            mouseX = e.getX();
            mouseY = e.getY();
            hovered = at(mouseX, mouseY);
            setCursor(hovered.isEmpty() ? Cursor.DEFAULT : Cursor.HAND);
            redraw();
        });
        setOnMouseExited(e -> {
            hovered = List.of();
            redraw();
        });
        setOnMouseClicked(e -> {
            List<Hump> hit = at(e.getX(), e.getY());
            if (!hit.isEmpty()) {
                List<Integer> numbers = hit.stream().map(Hump::number).toList();
                onSelect.accept(numbers.get((numbers.indexOf(selected) + 1) % numbers.size()));
            }
        });
    }

    /**
     * @param newHumps       access points of the band, the strongest first
     * @param newRecommended channel to highlight, null = none
     */
    void show(Band newBand, List<Hump> newHumps, Axis newAxis, Range newRecommended, int selectedNumber) {
        band = newBand;
        humps = List.copyOf(newHumps);
        axis = newAxis;
        recommended = newRecommended;
        selected = selectedNumber;
        hovered = hovered.isEmpty() ? hovered : at(mouseX, mouseY);
        redraw();
    }

    private double x(double frequency) {
        return LEFT + axis.position(frequency) * (getWidth() - LEFT - RIGHT);
    }

    private double base() {
        return getHeight() - AXIS_HEIGHT - legendHeight - (band == Band.GHZ_5 ? RADAR_HEIGHT : 0);
    }

    private double y(double dbm) {
        return TOP + (MAX_DBM - Math.clamp(dbm, MIN_DBM + 2, MAX_DBM)) / (MAX_DBM - MIN_DBM) * (base() - TOP);
    }

    private boolean drawable(Range r) {
        return !Double.isNaN(x(r.low())) && !Double.isNaN(x(r.high()));
    }

    /** Height of the outline at the given place, in canvas coordinates. */
    private double outlineY(Hump h, Range r, double px) {
        double place = (px - x(r.low())) / (x(r.high()) - x(r.low()));
        return base() - (base() - y(h.dbm())) * ChannelGrid.outline(place, r.high() - r.low());
    }

    /** Access points whose outline is nearest to the mouse; several if they lie on top of each other. */
    private List<Hump> at(double px, double py) {
        double nearest = Double.MAX_VALUE;
        List<Hump> under = new ArrayList<>();
        for (Hump h : humps) {
            Range r = h.extent().certain();
            if (drawable(r) && px >= x(r.low()) && px <= x(r.high()) && py <= base()
                    && py >= outlineY(h, r, px) - HIT_PIXELS) {
                under.add(h);
                nearest = Math.min(nearest, Math.abs(py - outlineY(h, r, px)));
            }
        }
        double limit = nearest + SAME_PIXELS;
        return under.stream().filter(h -> Math.abs(py - outlineY(h, h.extent().certain(), px)) <= limit).toList();
    }

    /** The one the tooltip describes and a click selects. */
    private Hump target() {
        if (hovered.isEmpty()) {
            return null;
        }
        return hovered.stream().filter(h -> h.number() == selected).findFirst().orElse(hovered.getFirst());
    }

    private void redraw() {
        double w = getWidth();
        double h = getHeight();
        canvas.setWidth(w);
        canvas.setHeight(h);
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, w, h);
        if (w < 200 || h < 130) {
            return;
        }
        List<List<LegendEntry>> legend = legendRows(g);
        legendHeight = Math.max(1, legend.size()) * LEGEND_ROW;
        drawRecommendation(g);
        drawGrid(g);
        List<Hump> drawn = new ArrayList<>(humps.stream().filter(p -> drawable(p.extent().certain())).toList());
        Hump target = target();
        drawn.sort(Comparator.comparing((Hump p) -> isEmphasized(p, target))
                .thenComparing(p -> p.status() != Status.OTHER));
        drawn.forEach(p -> drawHump(g, p, target));
        drawLabels(g, target);
        drawLegend(g, legend);
        if (humps.isEmpty()) {
            g.setFont(Font.font(13));
            g.setFill(AXIS);
            g.setTextAlign(TextAlignment.CENTER);
            g.fillText(I18n.t("wifi.channel.empty.chart"), (LEFT + w - RIGHT) / 2, (TOP + base()) / 2);
        }
        if (target != null) {
            drawTooltip(g, target);
        }
    }

    private boolean isEmphasized(Hump h, Hump target) {
        return h.number() == selected || h == target;
    }

    private void drawRecommendation(GraphicsContext g) {
        if (recommended == null || !drawable(recommended)) {
            return;
        }
        double x1 = x(recommended.low());
        double x2 = x(recommended.high());
        g.setFill(RECOMMENDED.deriveColor(0, 1, 1, 0.10));
        g.fillRect(x1, TOP, x2 - x1, base() - TOP);
        g.setStroke(RECOMMENDED);
        g.setLineWidth(1.5);
        g.strokeLine(x1, TOP, x2, TOP);
        g.strokeLine(x1, TOP, x1, base());
        g.strokeLine(x2, TOP, x2, base());
        String text = I18n.t("wifi.channel.recommended");
        Font font = Font.font(null, FontWeight.BOLD, 11.5);
        double half = width(text, font) / 2;
        g.setFont(font);
        g.setFill(RECOMMENDED);
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.CENTER);
        g.fillText(text, Math.clamp((x1 + x2) / 2, LEFT + half, getWidth() - RIGHT - half), TOP - 10);
    }

    private void drawGrid(GraphicsContext g) {
        g.setFont(Font.font(11));
        g.setLineWidth(1);
        g.setTextBaseline(VPos.CENTER);
        g.setTextAlign(TextAlignment.RIGHT);
        for (int dbm = -100; dbm <= MAX_DBM; dbm += 20) {
            double py = Math.round(dbm == -100 ? base() : y(dbm)) + 0.5;
            g.setStroke(dbm == -100 ? OTHER : GRID);
            for (Range part : axis.parts()) {
                g.strokeLine(x(part.low()), py, x(part.high()), py);
            }
            g.setFill(AXIS);
            g.fillText(I18n.format("%d", dbm), LEFT - 6, py);
        }
        g.setTextAlign(TextAlignment.LEFT);
        g.fillText("dBm", 4, TOP - 10);
        g.setTextAlign(TextAlignment.CENTER);
        double y = base() + 11;
        double free = LEFT;
        for (int channel : ChannelGrid.ticks(band)) {
            double px = x(ChannelGrid.frequency(band, channel));
            double half = width(Integer.toString(channel), g.getFont()) / 2 + 2;
            if (Double.isNaN(px) || px - half < free) {
                continue;
            }
            free = px + half;
            g.setStroke(OTHER);
            g.strokeLine(px, base(), px, base() + 3);
            g.fillText(Integer.toString(channel), px, y);
        }
        g.setTextAlign(TextAlignment.LEFT);
        g.fillText(I18n.t("wifi.channel.axis"), 4, y);
        drawRadarParts(g);
    }

    private void drawRadarParts(GraphicsContext g) {
        g.setTextAlign(TextAlignment.CENTER);
        double y = base() + 23;
        for (Range part : ChannelGrid.radarParts(band)) {
            double x1 = x(part.low()) + 1;
            double x2 = x(part.high()) - 1;
            g.setStroke(AXIS);
            g.strokePolyline(new double[] {x1, x1, x2, x2}, new double[] {y - 3, y, y, y - 3}, 4);
            String text = I18n.t("wifi.channel.radar.axis");
            if (width(text, g.getFont()) <= x2 - x1) {
                g.setFill(AXIS);
                g.fillText(text, (x1 + x2) / 2, y + 9);
            }
        }
    }

    private static Color color(Hump h) {
        return h.status() == Status.CONNECTED ? CONNECTED
                : h.status() == Status.OWN_NETWORK || h.sameRouter() ? OWN : OTHER;
    }

    private void drawHump(GraphicsContext g, Hump h, Hump target) {
        boolean emphasized = isEmphasized(h, target);
        Color color = color(h);
        Range possible = h.extent().possible();
        g.setStroke(emphasized ? SELECTED : color);
        if (!possible.equals(h.extent().certain()) && drawable(possible)) {
            path(g, h, possible);
            g.setLineWidth(1);
            g.setLineDashes(4, 4);
            g.stroke();
            g.setLineDashes();
        }
        path(g, h, h.extent().certain());
        g.setFill(color.deriveColor(0, 1, 1, emphasized ? 0.4 : color == OTHER ? 0.08 : 0.22));
        g.fill();
        g.setLineWidth(emphasized ? 3 : h.status() == Status.CONNECTED ? 2.5 : color == OTHER ? 1.2 : 1.8);
        g.stroke();
        Range r = h.extent().certain();
        mark(g, (x(r.low()) + x(r.high())) / 2, y(h.dbm()), color);
    }

    private void path(GraphicsContext g, Hump h, Range r) {
        double x1 = x(r.low());
        double x2 = x(r.high());
        g.beginPath();
        g.moveTo(x1, base());
        for (double px = x1 + 1; px < x2; px++) {
            g.lineTo(px, outlineY(h, r, px));
        }
        g.lineTo(x2, base());
    }

    /** Dot for the connection, ring for the user's other access points, nothing for foreign ones. */
    private static void mark(GraphicsContext g, double x, double y, Color color) {
        if (color == OTHER) {
            return;
        }
        g.setFill(color == CONNECTED ? color : Color.WHITE);
        g.fillOval(x - 4.5, y - 4.5, 9, 9);
        g.setStroke(color == CONNECTED ? Color.WHITE : color);
        g.setLineWidth(color == CONNECTED ? 1.2 : 2);
        g.strokeOval(x - 4.5, y - 4.5, 9, 9);
    }

    /** Names where there is room; the selected, the hovered and the connected access point come first. */
    private void drawLabels(GraphicsContext g, Hump target) {
        List<Bounds> used = new ArrayList<>();
        List<Hump> order = new ArrayList<>(humps);
        order.sort(Comparator.comparing((Hump h) -> !isEmphasized(h, target))
                .thenComparing(h -> h.status() != Status.CONNECTED));
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.CENTER);
        List<Bounds> marks = new ArrayList<>();
        for (Hump h : humps) {
            Range r = h.extent().certain();
            if (color(h) != OTHER && drawable(r)) {
                marks.add(new BoundingBox((x(r.low()) + x(r.high())) / 2 - 5, y(h.dbm()) - 5, 10, 10));
            }
        }
        for (Hump h : order) {
            Range r = h.extent().certain();
            if (!drawable(r)) {
                continue;
            }
            boolean important = isEmphasized(h, target) || h.status() == Status.CONNECTED;
            Font font = Font.font(null, important ? FontWeight.BOLD : FontWeight.NORMAL, 11);
            String text = WifiChannels.curveLabel(h, humps.stream().filter(o -> o != h && covers(h, o)).toList());
            double half = width(text, font) / 2 + 3;
            double center = Math.clamp((x(r.low()) + x(r.high())) / 2, LEFT + half, getWidth() - RIGHT - half);
            double y = Math.max(TOP + 8, y(h.dbm()) - 13);
            Bounds bounds = new BoundingBox(center - half, y - 7, 2 * half, 14);
            if (used.stream().anyMatch(bounds::intersects)
                    || !important && marks.stream().anyMatch(bounds::intersects)) {
                continue;
            }
            used.add(bounds);
            g.setFill(Color.web("#ffffff", 0.8));
            g.fillRoundRect(bounds.getMinX(), bounds.getMinY(), bounds.getWidth(), bounds.getHeight(), 6, 6);
            g.setFont(font);
            g.setFill(important ? TEXT : AXIS);
            g.fillText(text, center, y);
        }
    }

    /** The two curves cannot be told apart. */
    private boolean covers(Hump a, Hump b) {
        return a.extent().certain().equals(b.extent().certain()) && Math.abs(y(a.dbm()) - y(b.dbm())) < SAME_PIXELS;
    }

    private static double width(String text, Font font) {
        Text measure = new Text(text);
        measure.setFont(font);
        return measure.getLayoutBounds().getWidth();
    }

    private List<List<LegendEntry>> legendRows(GraphicsContext g) {
        List<LegendEntry> entries = new ArrayList<>();
        entry(entries, "wifi.channel.legend.connected", humps.stream().anyMatch(h -> color(h) == CONNECTED),
                () -> legendHump(g, CONNECTED));
        entry(entries, "wifi.channel.legend.own", humps.stream().anyMatch(h -> color(h) == OWN),
                () -> legendHump(g, OWN));
        entry(entries, "wifi.channel.legend.other", humps.stream().anyMatch(h -> color(h) == OTHER),
                () -> legendHump(g, OTHER));
        entry(entries, "wifi.channel.legend.uncertain",
                humps.stream().anyMatch(h -> !h.extent().possible().equals(h.extent().certain())), () -> {
                    g.setStroke(AXIS);
                    g.setLineWidth(1.2);
                    g.setLineDashes(4, 4);
                    g.strokeLine(0, 0, 18, 0);
                    g.setLineDashes();
                });
        List<List<LegendEntry>> rows = new ArrayList<>();
        double x = 0;
        for (LegendEntry entry : entries) {
            if (rows.isEmpty() || x + entry.width() > getWidth() - 8) {
                rows.add(new ArrayList<>());
                x = 0;
            }
            rows.getLast().add(entry);
            x += entry.width();
        }
        return rows;
    }

    private static void entry(List<LegendEntry> entries, String key, boolean shown, Runnable symbol) {
        if (shown) {
            String text = I18n.t(key);
            entries.add(new LegendEntry(text, symbol, width(text, Font.font(11.5)) + 40));
        }
    }

    private static void legendHump(GraphicsContext g, Color color) {
        g.setFill(color.deriveColor(0, 1, 1, 0.22));
        g.fillRoundRect(1, -4, 16, 9, 5, 5);
        g.setStroke(color);
        g.setLineWidth(1.5);
        g.strokeRoundRect(1, -4, 16, 9, 5, 5);
        mark(g, 9, -3, color);
    }

    private void drawLegend(GraphicsContext g, List<List<LegendEntry>> rows) {
        g.setTextAlign(TextAlignment.LEFT);
        g.setTextBaseline(VPos.CENTER);
        double y = getHeight() - legendHeight + LEGEND_ROW / 2;
        for (List<LegendEntry> row : rows) {
            double x = Math.max(4, (getWidth() - row.stream().mapToDouble(LegendEntry::width).sum()) / 2);
            for (LegendEntry entry : row) {
                g.save();
                g.translate(x, y);
                entry.symbol().run();
                g.restore();
                g.setFont(Font.font(11.5));
                g.setFill(Color.web("#475467"));
                g.fillText(entry.text(), x + 24, y);
                x += entry.width();
            }
            y += LEGEND_ROW;
        }
    }

    private void drawTooltip(GraphicsContext g, Hump h) {
        String text = WifiChannels.describe(h) + (hovered.size() < 2 ? ""
                : "\n" + I18n.t("wifi.channel.tip.more", Integer.toString(hovered.size() - 1)));
        Font font = Font.font(12);
        Text measure = new Text(text);
        measure.setFont(font);
        if (measure.getLayoutBounds().getWidth() > getWidth() - 40) {
            measure.setWrappingWidth(getWidth() - 40);
        }
        double width = measure.getLayoutBounds().getWidth() + 20;
        double height = measure.getLayoutBounds().getHeight() + 14;
        double x = mouseX + 14 + width > getWidth() - 4 ? Math.max(4, mouseX - 14 - width) : mouseX + 14;
        double y = Math.clamp(mouseY - height - 6, 2, Math.max(2, getHeight() - height - 2));
        g.setFill(Color.web("#101828"));
        g.fillRoundRect(x, y, width, height, 10, 10);
        g.setFill(Color.WHITE);
        g.setFont(font);
        g.setTextAlign(TextAlignment.LEFT);
        g.setTextBaseline(VPos.TOP);
        g.fillText(text, x + 10, y + 7);
    }
}
