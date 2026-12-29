package com.mcspacesim.thoughts.client;

import com.mcspacesim.thoughts.Notebook.Cell;

/** Drawing and pointer hit testing use the very same three segments in canvas coordinates. */
record EdgePath(int x, int y, int mid, int tx, int ty, int dir) {
    static EdgePath between(Cell a, Cell b, int width, int height) {
        int y = a.y + height / 2, ty = b.y + height / 2;
        if (Math.abs(b.x - a.x) < width)
            return new EdgePath(a.x + width, y, Math.max(a.x, b.x) + width + 9, b.x + width, ty, -1);
        boolean right = b.x > a.x;
        int x = right ? a.x + width : a.x, tx = right ? b.x : b.x + width;
        return new EdgePath(x, y, (x + tx) / 2, tx, ty, right ? 1 : -1);
    }
    int captionY() { return (y + ty) / 2 - 7; }
    int captionWidth() { return Math.clamp(Math.abs(tx - x) - 4, 20, 112); }
    boolean hit(double mx, double my, double zoom, int captionPad) {
        double r = 4 / zoom;
        return captionPad > 0 && Math.abs(mx - mid) <= captionPad && Math.abs(my - captionY()) <= 7
                || Math.abs(my - y) <= r && between(mx, x, mid, r)
                || Math.abs(mx - mid) <= r && between(my, y, ty, r)
                || Math.abs(my - ty) <= r && between(mx, mid, tx, r);
    }
    private static boolean between(double value, int a, int b, double r) {
        return value >= Math.min(a, b) - r && value <= Math.max(a, b) + r;
    }
}
