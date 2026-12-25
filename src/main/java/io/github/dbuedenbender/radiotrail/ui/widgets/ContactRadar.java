package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import io.github.dbuedenbender.radiotrail.ui.present.ContactPresenter.Status;
import io.github.dbuedenbender.radiotrail.ui.present.RadarLayout;
import io.github.dbuedenbender.radiotrail.ui.present.RadarLayout.Blip;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntConsumer;
import javafx.geometry.BoundingBox;
import javafx.geometry.Bounds;
import javafx.geometry.VPos;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;

/** Radar of the devices around the laptop. A click selects a device; the meaning is explained by the legend. */
public final class ContactRadar extends Pane {

    private static final Color DISC = Color.web("#0b1220");
    private static final Color RING = Color.web("#2c3d5c");
    private static final Color RING_TEXT = Color.web("#8fa3bf");
    private static final Color LABEL = Color.web("#e2e8f0");
    private static final Color SELECTION = Color.WHITE;
    private static final double MARGIN = 10;
    private static final double HIT_RADIUS = 16;
    private static final double LEGEND_HEIGHT = 40;
    private static final double LEGEND_ROW = 18;

    private final Canvas canvas = new Canvas();
    private final IntConsumer onSelect;
    private final IntConsumer onOpen;
    private List<Blip> blips = List.of();
    private int selected;
    private int hovered;

    /**
     * @param onSelect number of the clicked device
     * @param onOpen   number of the double-clicked device
     */
    public ContactRadar(IntConsumer onSelect, IntConsumer onOpen) {
        this.onSelect = onSelect;
        this.onOpen = onOpen;
        canvas.setManaged(false);
        getChildren().add(canvas);
        setMinSize(240, 240);
        widthProperty().addListener(o -> redraw());
        heightProperty().addListener(o -> redraw());
        setOnMouseMoved(e -> hover(at(e)));
        setOnMouseExited(e -> hover(0));
        setOnMouseClicked(e -> {
            int number = at(e);
            if (number != 0) {
                onSelect.accept(number);
                if (e.getClickCount() == 2) {
                    onOpen.accept(number);
                }
            }
        });
    }

    public void show(List<Blip> newBlips, int selectedNumber) {
        blips = List.copyOf(newBlips);
        selected = selectedNumber;
        redraw();
    }

    private void hover(int number) {
        setCursor(number == 0 ? Cursor.DEFAULT : Cursor.HAND);
        if (number != hovered) {
            hovered = number;
            redraw();
        }
    }

    private double radius() {
        return Math.min(getWidth(), getHeight() - LEGEND_HEIGHT) / 2 - MARGIN;
    }

    private double centerX() {
        return getWidth() / 2;
    }

    private double centerY() {
        return (getHeight() - LEGEND_HEIGHT) / 2;
    }

    private double x(double relative) {
        return centerX() + relative * radius();
    }

    private double y(double relative) {
        return centerY() + relative * radius();
    }

    /** Nearest device under the mouse, 0 = none. */
    private int at(MouseEvent e) {
        int number = 0;
        double nearest = HIT_RADIUS;
        for (Blip b : blips) {
            double distance = Math.hypot(e.getX() - x(b.x()), e.getY() - y(b.y()));
            if (distance <= nearest) {
                nearest = distance;
                number = b.number();
            }
        }
        return number;
    }

    private void redraw() {
        canvas.setWidth(getWidth());
        canvas.setHeight(getHeight());
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, getWidth(), getHeight());
        if (radius() < 60) {
            return;
        }
        drawRings(g);
        blips.forEach(b -> drawBlip(g, b));
        drawLabels(g);
        drawLegend(g);
    }

    private void drawRings(GraphicsContext g) {
        double r = radius();
        g.setFill(DISC);
        g.fillOval(centerX() - r, centerY() - r, 2 * r, 2 * r);
        g.setLineWidth(1);
        g.setFont(Font.font(11));
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.CENTER);
        for (int meters : RadarLayout.RINGS) {
            double ring = RadarLayout.radius(meters) * r;
            g.setStroke(RING);
            g.strokeOval(centerX() - ring, centerY() - ring, 2 * ring, 2 * ring);
            String text = meters + " m";
            g.setFill(DISC);
            g.fillRect(centerX() - 16, centerY() - ring - 7, 32, 14);
            g.setFill(RING_TEXT);
            g.fillText(text, centerX(), centerY() - ring);
        }
        // the laptop
        g.setFill(RING_TEXT);
        g.fillRoundRect(centerX() - 7, centerY() - 5, 14, 9, 2, 2);
        g.fillRect(centerX() - 9, centerY() + 5, 18, 2);
    }

    private static Color color(Status status) {
        return switch (status) {
            case FRESH -> Color.web("#fbbf24");
            case WATCHED -> Color.web("#60a5fa");
            case KNOWN -> Color.web("#5eead4");
            case OTHER -> Color.web("#94a3b8");
        };
    }

    private void drawBlip(GraphicsContext g, Blip b) {
        double x = x(b.x());
        double y = y(b.y());
        g.setGlobalAlpha(b.opacity());
        Color color = color(b.status());
        if (!Double.isNaN(b.tailX())) {
            g.setStroke(color.deriveColor(0, 1, 1, 0.45));
            g.setLineWidth(3);
            g.strokeLine(x(b.tailX()), y(b.tailY()), x, y);
        }
        double size = b.status() == Status.OTHER ? 4.5 : 6;
        mark(g, x, y, size, b.beacon(), color);
        if (b.status() == Status.FRESH) {
            g.setStroke(color);
            g.setLineWidth(1.5);
            g.strokeOval(x - 11, y - 11, 22, 22);
        }
        g.setGlobalAlpha(1);
        if (b.number() == selected || b.number() == hovered) {
            g.setStroke(SELECTION);
            g.setLineWidth(b.number() == selected ? 2.5 : 1.2);
            g.strokeOval(x - 14, y - 14, 28, 28);
        }
    }

    /** Beacons and trackers are diamonds, all others dots. */
    private static void mark(GraphicsContext g, double x, double y, double size, boolean beacon, Color color) {
        g.setFill(color);
        if (beacon) {
            double s = size * 1.35;
            g.fillPolygon(new double[] {x, x + s, x, x - s}, new double[] {y - s, y, y + s, y}, 4);
        } else {
            g.fillOval(x - size, y - size, 2 * size, 2 * size);
        }
    }

    /** Labels where there is room, important ones first; the selected and the hovered device always have one. */
    private void drawLabels(GraphicsContext g) {
        List<Bounds> used = new ArrayList<>();
        List<Blip> order = new ArrayList<>(blips.reversed());
        order.sort(java.util.Comparator.comparing(b -> b.number() != hovered && b.number() != selected));
        g.setTextBaseline(VPos.CENTER);
        g.setTextAlign(TextAlignment.LEFT);
        for (int meters : RadarLayout.RINGS) {
            used.add(new BoundingBox(centerX() - 16, centerY() - RadarLayout.radius(meters) * radius() - 7, 32, 14));
        }
        for (Blip b : order) {
            boolean forced = b.number() == selected || b.number() == hovered;
            if (!forced && !b.nearby() && b.status() == Status.OTHER) {
                continue;
            }
            Font font = Font.font(null, b.status() == Status.OTHER && !forced ? FontWeight.NORMAL : FontWeight.BOLD, 11.5);
            String text = shorten(b.label());
            Text measure = new Text(text);
            measure.setFont(font);
            double width = measure.getLayoutBounds().getWidth();
            double x = x(b.x()) + 14;
            if (x + width > getWidth() - 4) {
                x = x(b.x()) - 14 - width;
            }
            double y = y(b.y());
            Bounds bounds = new BoundingBox(x - 3, y - 8, width + 6, 16);
            if (!forced && used.stream().anyMatch(bounds::intersects)) {
                continue;
            }
            used.add(bounds);
            g.setFill(DISC.deriveColor(0, 1, 1, 0.78));
            g.fillRoundRect(bounds.getMinX(), bounds.getMinY(), bounds.getWidth(), bounds.getHeight(), 6, 6);
            g.setFont(font);
            g.setFill(LABEL);
            g.fillText(text, x, y);
        }
    }

    private static String shorten(String text) {
        return text.length() <= 24 ? text : text.substring(0, 23) + "…";
    }

    private void drawLegend(GraphicsContext g) {
        String[] texts = {I18n.t("ble.legend.new"), I18n.t("ble.legend.watched"), I18n.t("ble.legend.named"),
            I18n.t("ble.legend.other"), I18n.t("ble.legend.beacon")};
        Color[] colors = {color(Status.FRESH), color(Status.WATCHED), color(Status.KNOWN), color(Status.OTHER),
            color(Status.OTHER)};
        Font font = Font.font(11.5);
        double[] widths = new double[texts.length];
        for (int i = 0; i < texts.length; i++) {
            Text measure = new Text(texts[i]);
            measure.setFont(font);
            widths[i] = measure.getLayoutBounds().getWidth() + 30;
        }
        g.setFont(font);
        g.setTextAlign(TextAlignment.LEFT);
        g.setTextBaseline(VPos.CENTER);
        // two rows in a small window
        int split = Arrays.stream(widths).sum() <= getWidth() ? texts.length : 3;
        double x = 0;
        double y = getHeight() - LEGEND_HEIGHT / 2 - (split < texts.length ? LEGEND_ROW / 2 : 0);
        for (int i = 0; i < texts.length; i++) {
            if (i == 0 || i == split) {
                int end = i == 0 ? split : texts.length;
                x = Math.max(4, (getWidth() - Arrays.stream(widths, i, end).sum()) / 2);
                y += i == 0 ? 0 : LEGEND_ROW;
            }
            // darker than on the disc, because the legend lies on the light card
            mark(g, x + 6, y, 5, i == texts.length - 1, colors[i].deriveColor(0, 1.1, 0.85, 1));
            g.setFill(Color.web("#475467"));
            g.fillText(texts[i], x + 16, y);
            x += widths[i];
        }
    }
}
