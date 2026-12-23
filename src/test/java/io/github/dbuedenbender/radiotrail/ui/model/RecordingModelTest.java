package io.github.dbuedenbender.radiotrail.ui.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import org.junit.jupiter.api.Test;

class RecordingModelTest {

    /** The status lines are bound like in the analysis page. */
    @Test
    void resultReportedByADiscardedPageReachesTheNewOne() {
        RecordingModel model = new RecordingModel();
        StringProperty discarded = page(model);
        StringProperty current = page(model);
        discarded.set("failed");
        assertEquals("failed", current.get());
        assertEquals("failed", page(model).get(), "page loaded only after the result");
        current.set("");
        assertEquals("", page(model).get());
    }

    private static StringProperty page(RecordingModel model) {
        StringProperty status = new SimpleStringProperty("");
        status.bindBidirectional(model.statusProperty());
        return status;
    }
}
