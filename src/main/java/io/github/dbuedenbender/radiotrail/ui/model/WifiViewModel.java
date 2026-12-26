package io.github.dbuedenbender.radiotrail.ui.model;

import java.time.Instant;

/** State of the Wi-Fi page that survives a language change. FX thread only. */
public final class WifiViewModel {

    private int selected;
    private Instant searchStart;
    private int tab;
    private String scope = "NETWORKS";
    private String filter = "";
    private String window = "5";

    /** Number of the selected access point, 0 = none. */
    public int selected() {
        return selected;
    }

    /** Selecting another access point ends the search. */
    public void select(int number) {
        if (number != selected) {
            searchStart = null;
        }
        selected = number;
    }

    /** Start of the search for the selected access point, null = no search. */
    public Instant searchStart() {
        return searchStart;
    }

    /** Starts the search for an access point; a running search for the same one goes on. */
    public void search(int number, Instant now) {
        select(number);
        if (searchStart == null) {
            searchStart = now;
        }
    }

    public void endSearch() {
        searchStart = null;
    }

    /** Index of the open tab. */
    public int tab() {
        return tab;
    }

    /** What the list and the radar show. */
    public String scope() {
        return scope;
    }

    public String filter() {
        return filter;
    }

    /** Time span of the signal history in minutes. */
    public String window() {
        return window;
    }

    public void show(int newTab, String newScope, String newFilter, String newWindow) {
        tab = newTab;
        scope = newScope;
        filter = newFilter;
        window = newWindow;
    }
}
