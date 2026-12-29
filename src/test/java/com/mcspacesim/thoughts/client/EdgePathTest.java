package com.mcspacesim.thoughts.client;

import com.mcspacesim.thoughts.Notebook.Cell;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EdgePathTest {
    @Test void bothDirectionsBendsAndScaledHitArea() {
        Cell a = new Cell(), b = new Cell();
        b.move(200, 80);
        for (var p : new EdgePath[]{EdgePath.between(a,b,138,57), EdgePath.between(b,a,138,57)}) {
            assertTrue(p.hit(145, 28, 1, 0));
            assertTrue(p.hit(169, 60, 1, 0));
            assertTrue(p.hit(182, 108, 1, 0));
            assertFalse(p.hit(155, 61, 1, 0));
            assertTrue(p.hit(155, 61, 1, 16));
            assertTrue(p.hit(145, 35, .5, 0));
            assertFalse(p.hit(145, 35, 2, 0));
        }
        b.move(30, 80);
        var p = EdgePath.between(a,b,138,57);
        assertTrue(p.hit(177, 60, 1, 0));
        assertEquals(-1, p.dir());
    }
}
