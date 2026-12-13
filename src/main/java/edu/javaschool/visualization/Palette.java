package edu.javaschool.visualization;

import java.awt.Color;

/** Shared colours so a thread or kind of event looks the same everywhere in the Animation page. */
final class Palette {
    static final Color SELECTED = new Color(202, 111, 21);
    static final Color SELECTED_FILL = new Color(255, 242, 216);
    static final Color OBSERVED = new Color(25, 112, 71);
    static final Color CONCEPT = new Color(92, 99, 112);
    static final Color ERROR = new Color(176, 42, 37);

    private static final Color[] THREADS = {
            new Color(46, 103, 169), new Color(42, 131, 104), new Color(123, 82, 160),
            new Color(160, 100, 40), new Color(30, 140, 160), new Color(176, 70, 110)};

    static Color thread(int index) {
        return THREADS[Math.floorMod(index, THREADS.length)];
    }

    static Color event(RuntimeEvent.Kind kind) {
        return switch (kind) {
            case CALL -> new Color(46, 103, 169);
            case RETURN -> new Color(112, 76, 160);
            case EXCEPTION -> ERROR;
            case PRINTED -> new Color(18, 124, 116);
            case THREAD_STARTED, THREAD_ENDED -> SELECTED;
        };
    }

    static String hex(Color color) {
        return String.format("#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());
    }

    private Palette() { }
}
