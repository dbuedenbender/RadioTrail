package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.service.SignalPoint;
import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.ui.present.SeriesColors;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import javafx.geometry.VPos;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;

/**
 * Line chart with the signal of all devices over time. Drawn on a canvas, because with many devices tens of thousands
 * of points are redrawn every few seconds. The line under the mouse shows its name and value; a click selects it.
 */
public final class SignalHistoryChart extends Pane {

    /** One line; {@code signal} oldest first. */
    public record Series(int number, String label, String color, List<SignalPoint> signal) {
        public Series {
            signal = List.copyOf(signal);
        }
    }

    private record Hit(Series series, SignalPoint point) {
    }

    private static final double MIN_DBM = -100;
    private static final double MAX_DBM = -30;
    private static final Color GRID = Color.web("#e5e7eb");
    private static final Color AXIS = Color.web("#6b7280");
    private static final double LEFT = 48;
    private static final double RIGHT = 14;
    private static final double TOP = 12;
    private static final double BOTTOM = 40;
    private static final double HIT_PIXELS = 14;

    private final Canvas canvas = new Canvas();
    private final Duration maxGap;
    private List<Series> series = List.of();
    private Instant now = Instant.now();
    private int windowMinutes = 5;
    private int selected;
    private Hit hovered;

    /** @param maxGap longer pauses are gaps, not straight lines */
    public SignalHistoryChart(Duration maxGap, IntConsumer onSelect) {
        this.maxGap = maxGap;
        canvas.setManaged(false);
        getChildren().add(canvas);
        setMinSize(240, 200);
        widthProperty().addListener(o -> redraw());
        heightProperty().addListener(o -> redraw());
        setOnMouseMoved(e -> {
            hovered = nearest(e.getX(), e.getY());
            setCursor(hovered == null ? Cursor.DEFAULT : Cursor.HAND);
            redraw();
        });
        setOnMouseExited(e -> {
            hovered = null;
            redraw();
        });
        setOnMouseClicked(e -> {
            Hit hit = nearest(e.getX(), e.getY());
            if (hit != null) {
                onSelect.accept(hit.series().number());
            }
        });
    }

    public void show(List<Series> newSeries, int selectedNumber, int minutes, Instant time) {
        series = List.copyOf(newSeries);
        selected = selectedNumber;
        windowMinutes = minutes;
        now = time;
        if (hovered != null) {
            int number = hovered.series().number();
            SignalPoint point = hovered.point();
            hovered = series.stream().filter(s -> s.number() == number).findFirst()
                    .map(s -> new Hit(s, point)).orElse(null);
        }
        redraw();
    }

    private double x(Instant time) {
        double age = Duration.between(time, now).toMillis() / 60_000.0;
        return LEFT + (1 - age / windowMinutes) * (getWidth() - LEFT - RIGHT);
    }

    private double y(double dbm) {
        double clamped = Math.clamp(dbm, MIN_DBM, MAX_DBM);
        return TOP + (MAX_DBM - clamped) / (MAX_DBM - MIN_DBM) * (getHeight() - TOP - BOTTOM);
    }

    private Hit nearest(double mouseX, double mouseY) {
        Hit best = null;
        double nearest = HIT_PIXELS;
        for (Series s : series) {
            for (SignalPoint p : s.signal()) {
                double px = x(p.time());
                if (px < LEFT || Math.abs(px - mouseX) > HIT_PIXELS) {
                    continue;
                }
                double distance = Math.hypot(px - mouseX, y(p.rssi()) - mouseY);
                if (distance < nearest) {
                    nearest = distance;
                    best = new Hit(s, p);
                }
            }
        }
        return best;
    }

    private void redraw() {
        double w = getWidth();
        double h = getHeight();
        canvas.setWidth(w);
        canvas.setHeight(h);
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, w, h);
        if (w < LEFT + RIGHT + 40 || h < TOP + BOTTOM + 40) {
            return;
        }
        drawGrid(g, w, h);
        g.save();
        g.beginPath();
        g.rect(LEFT, TOP, w - LEFT - RIGHT, h - TOP - BOTTOM);
        g.clip();
        int emphasized = hovered != null ? hovered.series().number() : selected;
        // grey lines at the bottom, the emphasized one on top
        List<Series> order = new ArrayList<>(series);
        order.sort(java.util.Comparator.comparingInt((Series s) -> s.number() == emphasized ? 2
                : SeriesColors.GREY.equals(s.color()) ? 0 : 1));
        boolean dim = emphasized != 0 && order.stream().anyMatch(s -> s.number() == emphasized);
        for (Series s : order) {
            boolean strong = s.number() == emphasized;
            g.setGlobalAlpha(dim && !strong ? 0.4 : 1);
            drawLine(g, s, strong);
        }
        g.restore();
        if (hovered != null) {
            drawTooltip(g, w);
        }
    }

    private void drawLine(GraphicsContext g, Series s, boolean strong) {
        Color color = Color.web(s.color());
        g.setStroke(strong ? color.darker() : color);
        g.setFill(g.getStroke());
        g.setLineWidth(strong ? 3 : SeriesColors.GREY.equals(s.color()) ? 1 : 1.8);
        g.setLineCap(StrokeLineCap.ROUND);
        g.setLineJoin(StrokeLineJoin.ROUND);
        SignalPoint previous = null;
        boolean single = true;
        g.beginPath();
        for (SignalPoint p : s.signal()) {
            if (x(p.time()) < LEFT - 60) {
                continue;
            }
            if (previous == null || Duration.between(previous.time(), p.time()).compareTo(maxGap) > 0) {
                if (previous != null && single) {
                    dot(g, previous);
                }
                g.moveTo(x(p.time()), y(p.rssi()));
                single = true;
            } else {
                g.lineTo(x(p.time()), y(p.rssi()));
                single = false;
            }
            previous = p;
        }
        g.stroke();
        if (previous != null && single) {
            dot(g, previous);
        }
    }

    /** A value without neighbours would be invisible as a line. */
    private void dot(GraphicsContext g, SignalPoint p) {
        g.fillOval(x(p.time()) - 2, y(p.rssi()) - 2, 4, 4);
    }

    private void drawGrid(GraphicsContext g, double w, double h) {
        g.setFont(Font.font(11));
        g.setLineWidth(1);
        g.setTextBaseline(VPos.CENTER);
        g.setTextAlign(TextAlignment.RIGHT);
        for (int dbm = (int) MIN_DBM; dbm <= MAX_DBM; dbm += 10) {
            double py = Math.round(y(dbm)) + 0.5;
            g.setStroke(GRID);
            g.strokeLine(LEFT, py, w - RIGHT, py);
            g.setFill(AXIS);
            g.fillText(I18n.format("%d", dbm), LEFT - 6, py);
        }
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.TOP);
        int step = Math.max(1, windowMinutes / 5);
        for (int minute = -windowMinutes; minute <= 0; minute += step) {
            double px = Math.round(x(now.plusSeconds(minute * 60L))) + 0.5;
            g.setStroke(GRID);
            g.strokeLine(px, TOP, px, h - BOTTOM);
            g.setFill(AXIS);
            g.fillText(I18n.format("%d", minute), px, h - BOTTOM + 4);
        }
        g.fillText(I18n.t("chart.bleSignalAxes"), (LEFT + w - RIGHT) / 2, h - BOTTOM + 21);
    }

    private void drawTooltip(GraphicsContext g, double w) {
        SignalPoint p = hovered.point();
        double px = x(p.time());
        double py = y(p.rssi());
        if (px < LEFT) {
            return;
        }
        g.setFill(Color.WHITE);
        g.fillOval(px - 6, py - 6, 12, 12);
        g.setFill(Color.web(hovered.series().color()).darker());
        g.fillOval(px - 4, py - 4, 8, 8);
        String text = hovered.series().label() + "\n" + p.rssi() + " dBm  ·  " + Ui.dateTime(p.time(), "fmt.time");
        Text measure = new Text(text);
        Font font = Font.font(12);
        measure.setFont(font);
        double width = measure.getLayoutBounds().getWidth() + 20;
        double height = measure.getLayoutBounds().getHeight() + 14;
        double tx = px + 14 + width > w - 4 ? px - 14 - width : px + 14;
        double ty = Math.max(4, py - height - 6);
        g.setFill(Color.web("#101828"));
        g.fillRoundRect(tx, ty, width, height, 10, 10);
        g.setFill(Color.WHITE);
        g.setFont(font);
        g.setTextAlign(TextAlignment.LEFT);
        g.setTextBaseline(VPos.TOP);
        g.fillText(text, tx + 10, ty + 7);
    }
}
