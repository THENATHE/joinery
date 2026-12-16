package com.thenathe.joinery.client;

import java.util.ArrayList;
import java.util.List;

/**
 * Sector maths for a radial menu. Selection and drawing use the same boundaries, so the
 * highlighted sector is always the one a release or click would choose.
 *
 * <p>Slot 0 points straight up and slots run clockwise. All values are relative to the centre,
 * in GUI pixels.
 */
final class RadialGeometry {
    private static final double TURN = Math.PI * 2;
    // Angular width of the seam left on each side of a sector boundary, in radians.
    private static final double SEAM = 0.014;

    private RadialGeometry() {}

    /** The slot under a point, or -1 inside the inner radius, beyond the outer radius, or with no slots. */
    public static int selection(double x, double y, double innerRadius, double outerRadius, int count) {
        double distance = Math.hypot(x, y);
        if (count <= 0 || distance < innerRadius || distance > outerRadius) {
            return -1;
        }
        double angle = Math.atan2(y, x) + Math.PI / 2 + Math.PI / count;
        angle = (angle % TURN + TURN) % TURN;
        return Math.min(count - 1, (int) (angle * count / TURN));
    }

    /** Where a radial sits: its centre's height and its outer radius, in GUI pixels. It is always centred horizontally. */
    public record Layout(int centerY, int radius) {}

    /**
     * Places a radial on a screen of this size, with its hint taking {@code hintLines} lines. Where the text block
     * under it already clears the hearts and hotbar, it keeps its usual place and size. On shorter screens it moves
     * up, and shrinks only as far as needed, so the text ends above the hearts and the title stays on screen.
     */
    public static Layout layout(int width, int height, int hintLines) {
        int centerY = (height - 32) / 2;
        int radius = Math.clamp(Math.min(width / 2 - 22, (height - 90) / 2), RadialStyle.MIN_RADIUS, RadialStyle.MAX_RADIUS);
        int textBelow = RadialStyle.HINT_OFFSET + RadialStyle.HINT_LINE_HEIGHT * (hintLines - 1) + 9;
        int hudTop = height - RadialStyle.HUD_HEIGHT;
        if (centerY + radius + textBelow <= hudTop) {
            return new Layout(centerY, radius);
        }
        int fittingRadius = (hudTop - textBelow - RadialStyle.TITLE_ABOVE) / 2;
        radius = Math.max(RadialStyle.MIN_SHRUNK_RADIUS, Math.min(radius, fittingRadius));
        centerY = Math.max(radius + RadialStyle.TITLE_ABOVE, hudTop - textBelow - radius);
        return new Layout(centerY, radius);
    }

    /** The direction of a slot's centre, in radians, in screen space where Y points down. */
    public static double angle(int slot, int count) {
        return slot * TURN / count - Math.PI / 2;
    }

    /** One horizontal row of pixels belonging to a single sector. */
    public record Run(int x, int y, int length, int sector) {}

    /**
     * The ring as horizontal pixel runs, with a thin seam between sectors. Build it once per
     * layout and draw each run as a one-pixel-tall fill.
     */
    public static List<Run> ring(int innerRadius, int outerRadius, int count) {
        List<Run> runs = new ArrayList<>();
        if (count <= 0) {
            return runs;
        }
        for (int y = -outerRadius; y <= outerRadius; y++) {
            int start = -outerRadius;
            int previous = -1;
            // One column past the edge so the last run of each row is always closed.
            for (int x = -outerRadius; x <= outerRadius + 1; x++) {
                int sector = x > outerRadius ? -1 : selection(x, y, innerRadius, outerRadius, count);
                if (sector >= 0 && count > 1 && insideSeam(x, y, sector, count)) {
                    sector = -1;
                }
                if (sector != previous) {
                    if (previous >= 0) {
                        runs.add(new Run(start, y, x - start, previous));
                    }
                    start = x;
                    previous = sector;
                }
            }
        }
        return runs;
    }

    private static boolean insideSeam(int x, int y, int sector, int count) {
        double offset = Math.atan2(y, x) - angle(sector, count);
        offset = Math.atan2(Math.sin(offset), Math.cos(offset));
        return Math.abs(offset) > Math.PI / count - SEAM;
    }
}
