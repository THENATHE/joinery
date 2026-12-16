package com.thenathe.joinery.client;

/** Colours and proportions of the Hotkey Wheel radial. Colours are ARGB. */
final class RadialStyle {
    public static final int GOLD = 0xFFF1C56C;
    public static final int TEXT = 0xFFE6E8EA;
    public static final int DIM = 0xFF8A9199;

    public static final int SCREEN_DIM = 0x66000000;
    public static final int TEXT_BAND = 0x99000000;
    public static final int SECTOR = 0xDC263038;
    public static final int SECTOR_HOVERED = 0xEE53616C;
    public static final int LINE_IDLE = 0x998A9199;

    public static final int MIN_RADIUS = 36;
    public static final int MAX_RADIUS = 110;
    public static final double INNER_RADIUS_RATIO = 0.42;
    public static final double ICON_RADIUS_RATIO = 0.73;

    // Hover: the sector moves out along its direction, the icon moves a little further and grows.
    public static final int HOVER_SECTOR_OFFSET = 7;
    public static final int HOVER_ICON_OFFSET = 10;
    public static final float HOVER_ICON_SCALE = 1.25f;

    // How far beyond the drawn rim the cursor still selects before it counts as outside.
    public static final int OUTSIDE_MARGIN = 16;

    // The text block under the radial: hovered name, gold key line and grey hint, measured from the rim.
    // A hint too wide for the screen wraps, each extra line 10 pixels lower.
    public static final int NAME_OFFSET = 18;
    public static final int KEY_LINE_OFFSET = 31;
    public static final int HINT_OFFSET = 44;
    public static final int HINT_LINE_HEIGHT = 10;
    public static final int HINT_MARGIN = 8;
    // The title sits this far above the rim.
    public static final int TITLE_ABOVE = 24;
    // The hearts and hotbar take the bottom 39 GUI pixels; the text keeps 2 more clear of them.
    public static final int HUD_HEIGHT = 41;
    // The smallest radius the layout shrinks to on very short screens.
    public static final int MIN_SHRUNK_RADIUS = 30;


    private RadialStyle() {}
}
