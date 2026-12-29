package com.mcspacesim.thoughts;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static com.mcspacesim.thoughts.Notebook.*;
import static org.junit.jupiter.api.Assertions.*;

class MultiSelectionTest {
    private final Notebook book = new Notebook();
    private final Page page = book.create(Kind.NOTE, "备料");
    private final Cell a = page.add("木板", "minecraft:oak_planks", true, -30, -20);
    private final Cell b = page.add("箱子", "", false, 143, 55);
    private final Cell c = page.add("交付", "", true, 335, 0);
    private final Set<Cell> pair = Set.of(a,b);
    private final CanvasEdits edits = new CanvasEdits();

    MultiSelectionTest() {
        a.done = true;
        page.link(a.id,b.id,"合成");
        page.link(b.id,c.id,"送出");
        page.link(c.id,a.id,"再订");
        edits.open(page);
    }

    @Test void reverseMarqueeUsesIntersectionsAndExcludesTouchingEdges() {
        assertEquals(List.of(a,b), CanvasLayout.inside(page.cells.values(),335,56,107,36));
        assertEquals(List.of(a), CanvasLayout.inside(page.cells.values(),-30,-20,143,55));
        assertTrue(CanvasLayout.inside(page.cells.values(),108,37,143,55).isEmpty());
    }

    @Test void copyRemapsOnlyInternalArrowsAndKeepsGeometryAfterSourceChanges() {
        page.link(b.id,a.id,"拆开");
        edits.copy(pair);
        a.x = 999; a.text = "改稿"; page.edges.clear();
        List<Cell> copy = edits.paste(book, -1000, 500);
        var x = copy.getFirst(); var y = copy.getLast();
        assertNotEquals(a.id,x.id);
        assertNotEquals(b.id,y.id);
        assertEquals("木板",x.text);
        assertEquals(a.item,x.item);
        assertTrue(x.todo); assertFalse(x.done);
        assertEquals(173,y.x-x.x);
        assertEquals(75,y.y-x.y);
        assertEquals(List.of(new Edge(x.id,y.id,"合成"),new Edge(y.id,x.id,"拆开")),page.edges);
        var second = edits.paste(book,-1000,500);
        assertNotEquals(x.id,second.getFirst().id);
        assertTrue(second.getFirst().x!=x.x || second.getFirst().y!=x.y);
        assertEquals(new Edge(second.getFirst().id,second.getLast().id,"合成"),page.edges.get(2));
        book.validate();
    }

    @Test void aWholePasteIsOneUndoAndRedoRestoresSelectionAndIds() {
        edits.copy(pair);
        var copies = edits.paste(book,0,0,pair);
        var ids = copies.stream().map(cell->cell.id).toList();
        var edge = page.edges.getLast();
        assertEquals(5,page.cells.size());
        var original = edits.step(copies,false);
        assertEquals(pair,Set.copyOf(original));
        assertEquals(3,page.cells.size());
        assertEquals(3,page.edges.size());
        assertFalse(edits.canStep(false));
        var restored = edits.step(original,true);
        assertEquals(ids,restored.stream().map(cell->cell.id).toList());
        assertEquals(edge,page.edges.getLast());
        book.validate();
    }

    @Test void commonClampKeepsDistancesAtOppositeCanvasBoundaries() {
        var bounds = CanvasLayout.Bounds.of(pair);
        CanvasLayout.translate(pair,bounds.dx(Long.MAX_VALUE),bounds.dy(Long.MIN_VALUE));
        assertEquals(30000,b.x);assertEquals(-30000,a.y);
        assertEquals(173,b.x-a.x);assertEquals(75,b.y-a.y);
        assertEquals(335,c.x);
        edits.copy(pair);
        var dest = book.create(Kind.NOTE,"远端");
        edits.open(dest);
        var copies = edits.paste(book,Integer.MIN_VALUE,Integer.MAX_VALUE);
        assertEquals(-30000,copies.getFirst().x);
        assertEquals(30000,copies.getLast().y);
        assertEquals(173,copies.getLast().x-copies.getFirst().x);
        assertEquals(75,copies.getLast().y-copies.getFirst().y);
    }

    @Test void cyclicNoteCannotPartiallyPasteIntoDecisionOrPolluteUndo() {
        edits.copy(page.cells.values());
        var dest = book.create(Kind.DECISION,"计划");
        var original = dest.add("已有","",true,0,0);
        edits.open(dest);
        assertThrows(IllegalArgumentException.class,()->edits.paste(book,0,0,List.of(original)));
        assertEquals(List.of(original),List.copyOf(dest.cells.values()));
        assertTrue(dest.edges.isEmpty());
        assertFalse(edits.canStep(false));
        edits.open(page);edits.copy(pair);edits.open(dest);
        assertEquals(2,edits.paste(book,400,0).size());
        assertEquals(1,dest.edges.size());
        book.validate();
    }

    @Test void groupWithFixedPromptCannotBeCopiedOrReplaceEarlierClipboard() {
        edits.copy(pair);
        page.cells.remove(c.id); c.id = "@secret";page.cells.put(c.id,c);
        assertThrows(IllegalArgumentException.class,()->edits.copy(Set.of(a,c)));
        var dest=book.create(Kind.NOTE,"目标");
        edits.open(dest);
        assertEquals(List.of("木板","箱子"),edits.paste(book,0,0).stream().map(cell->cell.text).toList());
        edits.clear();
        assertFalse(edits.canPaste());
    }

    @Test void mixedReferencesRequireAValidDecisionDestinationForTheWholeGroup() {
        var from = book.create(Kind.DECISION,"甲");
        var own = from.add("确认","",true,0,0);
        var reference = book.reference(from,page,164,0);
        from.link(own.id,reference.id,"前往");
        edits.open(from);edits.copy(from.cells.values());
        edits.open(page);
        assertThrows(IllegalArgumentException.class,()->edits.paste(book,0,0));
        assertEquals(3,page.cells.size());
        var dest = book.create(Kind.DECISION,"乙");
        edits.open(dest);
        var copies = edits.paste(book,0,0);
        assertEquals(page.id,copies.getLast().ref);
        assertEquals(new Edge(copies.getFirst().id,copies.getLast().id,"前往"),dest.edges.getFirst());
        book.forget(book.previewForget(page,null));
        assertThrows(IllegalArgumentException.class,()->edits.paste(book,0,0));
        assertEquals(1,dest.cells.size());
        book.validate();
    }

    @Test void bothCapacityLimitsRejectWithoutAddingAnyCards() {
        edits.copy(pair);
        var dest = book.create(Kind.NOTE,"满页");
        edits.open(dest);
        for(int i=0;i<MAX_CELLS-1;i++)dest.add("卡片","",false,i*160,0);
        assertThrows(IllegalArgumentException.class,()->edits.paste(book,0,0));
        assertEquals(MAX_CELLS-1,dest.cells.size());
        dest.remove(dest.cells.keySet().iterator().next());
        for(Cell x:dest.cells.values())for(Cell y:dest.cells.values())
            if(x!=y && dest.edges.size()<MAX_EDGES)dest.link(x.id,y.id,"");
        assertThrows(IllegalArgumentException.class,()->edits.paste(book,0,0));
        assertEquals(MAX_CELLS-2,dest.cells.size());
        assertEquals(MAX_EDGES,dest.edges.size());
        book.validate();
    }
}
