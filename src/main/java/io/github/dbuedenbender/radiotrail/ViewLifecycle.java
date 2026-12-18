package io.github.dbuedenbender.radiotrail;

/** Optional callbacks for controllers whose views are cached by {@link io.github.dbuedenbender.radiotrail.ui.Navigator}. */
public interface ViewLifecycle {

    /** View is shown: register listeners, refresh the display. */
    default void onShow() {
    }

    /** View is left: remove listeners so that no invisible work is done. */
    default void onHide() {
    }
}
