package com.mcspacesim.thoughts;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PlanTemplateTest {
    @Test void templateIsCopiedNeverShared() throws Exception {
        var preset=PlanTemplate.read(Path.of("../docs/examples/thoughts-templates.sample.json")).getFirst();
        var book=new Notebook();var a=preset.instantiate(book);var b=preset.instantiate(book);
        a.cells.values().stream().filter(c->c.todo).findFirst().orElseThrow().done=true;
        assertEquals(4,b.edges.size());assertEquals("1/3",a.count());assertEquals("0/3",b.count());
        book.validate();
    }
    @Test void badMapCannotPartiallyImport() {
        var t=new PlanTemplate("Plan",List.of(new PlanTemplate.Card("a","A",null,true),
                new PlanTemplate.Card("b","B",null,true)),List.of(new PlanTemplate.Arrow("a","b",null),
                new PlanTemplate.Arrow("b","a",null)));
        var book=new Notebook();
        assertThrows(IllegalArgumentException.class,()->t.instantiate(book));
        assertTrue(book.pages.isEmpty());
    }
}
