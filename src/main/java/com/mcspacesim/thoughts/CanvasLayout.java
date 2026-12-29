package com.mcspacesim.thoughts;

import com.mcspacesim.thoughts.Notebook.Cell;
import java.util.Collection;
import java.util.List;

/** Coordinates are in board units, independent of GUI scale, zoom and pan. */
public final class CanvasLayout {
    public static final int WIDTH = 138, HEIGHT = 57;
    private CanvasLayout() {}

    public static List<Cell> inside(Collection<Cell> cells, double x1, double y1, double x2, double y2) {
        double left = Math.min(x1, x2), right = Math.max(x1, x2);
        double top = Math.min(y1, y2), bottom = Math.max(y1, y2);
        return cells.stream().filter(c -> c.x < right && c.x + WIDTH > left
                && c.y < bottom && c.y + HEIGHT > top).toList();
    }

    public record Bounds(int left, int top, int right, int bottom) {
        public static Bounds of(Collection<Cell> cells) {
            Notebook.require(!cells.isEmpty(), "请先选择单元格");
            int x1 = Integer.MAX_VALUE, y1 = x1, x2 = Integer.MIN_VALUE, y2 = x2;
            for (var c : cells) {
                x1 = Math.min(x1, c.x); y1 = Math.min(y1, c.y);
                x2 = Math.max(x2, c.x + WIDTH); y2 = Math.max(y2, c.y + HEIGHT);
            }
            return new Bounds(x1, y1, x2, y2);
        }
        // Clamp the translation once, so even a drag against a boundary preserves spacing.
        public int dx(long desired) { return Math.clamp(desired, -30000 - left, 30000 + WIDTH - right); }
        public int dy(long desired) { return Math.clamp(desired, -30000 - top, 30000 + HEIGHT - bottom); }
    }

    public static void translate(Collection<Cell> cells, int dx, int dy) {
        for (Cell c : cells) c.move(c.x + dx, c.y + dy);
    }

    /** Move the detached copy as a unit. Prefer the pointer, then search nearby clear positions. */
    static void place(Collection<Cell> existing, Collection<Cell> copies, int centerX, int centerY) {
        var bounds = Bounds.of(copies);
        int x = bounds.dx((long)centerX - (bounds.left + bounds.right) / 2);
        int y = bounds.dy((long)centerY - (bounds.top + bounds.bottom) / 2);
        for (int radius = 0; radius <= 16; radius++) {
            for (int col = -radius; col <= radius; col++) {
                int row = radius - Math.abs(col);
                int dx = bounds.dx(x + col * (WIDTH + 8));
                for (int sign = 1; sign >= -1; sign -= 2) {
                    int dy = bounds.dy(y + sign * row * (HEIGHT + 8));
                    if (fits(existing, copies, dx, dy)) {
                        translate(copies, dx, dy);
                        return;
                    }
                    if (row == 0) break;
                }
            }
        }
        throw new IllegalArgumentException("附近空间不足，请平移到空白处再粘贴");
    }
    private static boolean fits(Collection<Cell> existing, Collection<Cell> copies, int dx, int dy) {
        for (Cell c : copies) for (Cell other : existing)
            if (Math.abs(c.x + dx - other.x) < WIDTH + 3 && Math.abs(c.y + dy - other.y) < HEIGHT + 3)
                return false;
        return true;
    }
}
