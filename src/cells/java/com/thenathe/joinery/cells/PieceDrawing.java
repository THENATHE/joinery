package com.thenathe.joinery.cells;

/** Whether this thread is drawing one piece of a shared space rather than a block of the world. */
public final class PieceDrawing {
    private static final ThreadLocal<Boolean> ACTIVE = ThreadLocal.withInitial(() -> false);

    private PieceDrawing() {}

    public static boolean isActive() {
        return ACTIVE.get();
    }

    public static void run(Runnable drawing) {
        ACTIVE.set(true);
        try {
            drawing.run();
        } finally {
            ACTIVE.set(false);
        }
    }
}
