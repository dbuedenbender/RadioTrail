package io.github.dbuedenbender.radiotrail.ui.widgets;

import io.github.dbuedenbender.radiotrail.i18n.I18n;
import java.util.function.BiFunction;
import java.util.function.Function;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;

/** Table columns for the radio views: translated title with tooltip, number format and traffic-light colour. */
public final class Tables {

    private Tables() {
    }

    /** Column with translated title; the tooltip on the column header ({@code key + ".tip"}) explains the content. */
    public static <S, T> TableColumn<S, T> column(String key, Function<S, T> value, double width) {
        TableColumn<S, T> column = new TableColumn<>();
        Label header = new Label(I18n.t(key));
        Ui.tip(header, key + ".tip");
        column.setGraphic(header);
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(value.apply(cell.getValue())));
        // choose the width so the column title is not truncated
        column.setPrefWidth(Math.max(width, header.getText().length() * 7.5 + 28));
        return column;
    }

    /** Decimal value with one decimal place in the number format of the language; sorts numerically. */
    public static <S> TableColumn<S, Double> decimal(String key, Function<S, Double> value, double width) {
        return styled(key, value, width, v -> String.format("%.1f", v), null);
    }

    /**
     * Column with custom rendering and optional traffic-light colour (bold).
     *
     * @param text  text for the value (value is never null)
     * @param color colour for row and value, null = no highlighting; the whole function may be null
     */
    public static <S, T> TableColumn<S, T> styled(String key, Function<S, T> value, double width, Function<T, String> text,
            BiFunction<S, T, String> color) {
        TableColumn<S, T> column = column(key, value, width);
        column.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setStyle("");
                    return;
                }
                setText(text.apply(item));
                S row = getTableRow() == null ? null : getTableRow().getItem();
                String c = color == null || row == null ? null : color.apply(row, item);
                setStyle(c == null ? "" : "-fx-text-fill: " + c + "; -fx-font-weight: bold;");
            }
        });
        return column;
    }
}
