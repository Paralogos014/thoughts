package com.mcspacesim.thoughts;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static com.mcspacesim.thoughts.Notebook.*;
import static org.junit.jupiter.api.Assertions.*;

class CutAndForgetTest {
    private final Notebook book = new Notebook();
    private final Page source = book.create(Kind.TIMER, "装配");
    private final Page dest = book.create(Kind.NOTE, "订单");
    private final Cell a = source.add("铁锭", "minecraft:iron_ingot", true, -70, 30);
    private final Cell b = source.add("漏斗", "", false, 100, 45);
    private final Cell c = source.add("还箱", "", true, 320, 15);
    private final List<Cell> pair = List.of(b, a);
    private final CanvasEdits edits = new CanvasEdits();

    CutAndForgetTest() {
        source.dueAt = 5000;
        a.done = true;
        source.link(a.id, b.id, "合成");
        source.link(b.id, c.id, "交付");
        source.link(c.id, a.id, "补货");
        edits.open(source);
    }

    @Test void previewCountsEachIncidentEdgeOnceAndLeavesUnrelatedCardsAndArrows() {
        var d = source.add("复核", "", false, 540, 15);
        source.link(c.id, d.id, "保留");
        var action = book.previewForgetSelection(source, pair);
        assertEquals(2, action.cells());
        assertEquals(3, action.links());
        assertEquals(2, action.externalLinks());
        assertEquals(4, source.cells.size());
        assertEquals(4, source.edges.size());
        book.forget(action);
        assertEquals(List.of(c,d), List.copyOf(source.cells.values()));
        assertEquals(List.of(new Edge(c.id, d.id, "保留")), source.edges);
        assertThrows(IllegalArgumentException.class, () -> book.forget(action));
        book.validate();
    }

    @Test void selectAllDoesNotDeleteThePageReminderOrIncomingReferences() {
        Page decision = book.create(Kind.DECISION, "计划");
        Cell ref = book.reference(decision, source, 0, 0);
        var all = book.previewForgetSelection(source, source.cells.values());
        assertFalse(all.wholePage());
        assertFalse(all.reminder());
        assertEquals(0, all.references());
        book.forget(all);
        assertTrue(source.cells.isEmpty() && source.edges.isEmpty());
        assertSame(ref, decision.cells.get(ref.id));
        assertSame(source, book.due(6000));
        book.validate();
    }

    @Test void emptyDuplicateMixedFixedAndStaleSelectionsAreRejectedAsAUnit() {
        assertThrows(IllegalArgumentException.class, () -> book.previewForgetSelection(source, List.of()));
        assertThrows(IllegalArgumentException.class, () -> book.previewForgetSelection(source, List.of(a,a)));
        var action = book.previewForgetSelection(source, pair);
        source.link(c.id, a.id, "同样数量但连线已变");
        assertThrows(IllegalArgumentException.class, () -> book.forget(action));
        source.cells.remove(b.id);
        b.id = "@preset";
        source.cells.put(b.id, b);
        assertThrows(IllegalArgumentException.class, () -> book.previewForgetSelection(source, pair));
        assertThrows(IllegalArgumentException.class, () -> edits.cut(book, pair));
        assertFalse(edits.canPaste());
        assertSame(a, source.cells.get(a.id));
    }

    @Test void oneShotCrossPageMoveAndUndoRedoArePairedAndPersist(@TempDir Path dir) throws Exception {
        var original = List.copyOf(source.edges);
        Cell other = dest.add("原有", "", true, 0, 0);
        edits.cut(book, pair);
        assertEquals(2, edits.externalLinks());
        assertEquals(3, source.cells.size());
        edits.open(dest);
        var moved = edits.paste(book, 600, -500, List.of(other));
        assertEquals(List.of(c), List.copyOf(source.cells.values()));
        assertTrue(source.edges.isEmpty());
        assertEquals(List.of(original.getFirst()), dest.edges);
        assertEquals(List.of(a.id,b.id), moved.stream().map(cell -> cell.id).toList());
        assertEquals(170, moved.getLast().x - moved.getFirst().x);
        assertEquals(15, moved.getLast().y - moved.getFirst().y);
        assertTrue(moved.getFirst().done);
        assertEquals(a.item, moved.getFirst().item);
        assertFalse(edits.canPaste());
        assertThrows(IllegalArgumentException.class, () -> edits.paste(book));
        edits.edit(moved, () -> moved.getFirst().done = false);
        edits.step(moved, false);
        assertTrue(moved.getFirst().done);
        assertEquals(List.of(other), edits.step(moved, false));
        assertEquals(List.of(other), List.copyOf(dest.cells.values()));
        assertTrue(dest.edges.isEmpty());
        assertEquals(original, source.edges);
        assertEquals(-70, source.cells.get(a.id).x);
        assertFalse(edits.canStep(false));
        assertEquals(2, edits.step(List.of(other), true).size());
        assertEquals(List.of(c), List.copyOf(source.cells.values()));
        assertEquals(List.of(original.getFirst()), dest.edges);
        var store = new NotebookStore(dir, UUID.randomUUID(), "local:cut");
        store.load();
        store.save(book);
        var saved = store.load();
        assertEquals(5000, saved.pages.get(source.id).dueAt);
        assertEquals(1, saved.pages.get(source.id).cells.size());
        assertTrue(saved.pages.get(dest.id).cells.get(a.id).done);
        assertEquals(dest.edges, saved.pages.get(dest.id).edges);
    }

    @Test void samePageMoveAtCapacityKeepsOutsideLinksAndUndo() {
        while (source.cells.size() < MAX_CELLS) source.add("占位", "", false, source.cells.size()*160, 100);
        var edges = List.copyOf(source.edges);
        edits.cut(book, pair);
        var moved = edits.paste(book, -800, -300, pair);
        assertEquals(List.of(a,b), moved);
        assertEquals(MAX_CELLS, source.cells.size());
        assertEquals(edges, source.edges);
        assertNotEquals(-70, a.x);
        assertEquals(170, b.x - a.x);
        assertEquals(pair, edits.step(moved, false));
        assertEquals(-70, a.x);
        book.validate();
    }

    @Test void fullTargetAndCyclicDecisionAllowRetryWithNoPartialMutation() {
        Page tree = book.create(Kind.DECISION, "无环");
        edits.cut(book, source.cells.values());
        edits.open(tree);
        assertThrows(IllegalArgumentException.class, () -> edits.paste(book));
        assertTrue(tree.cells.isEmpty());
        assertFalse(edits.canStep(false));
        edits.open(dest);
        while (dest.cells.size() < MAX_CELLS) dest.add("占位", "", false, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> edits.paste(book));
        assertTrue(edits.cutting());
        assertEquals(3, source.edges.size());
        assertEquals(MAX_CELLS, dest.cells.size());
        var spare = book.create(Kind.NOTE, "可用");
        edits.open(spare);
        assertEquals(3, edits.paste(book, 0, 0).size());
        assertEquals(3, spare.edges.size());
        assertTrue(source.cells.isEmpty());
        book.validate();
    }

    @Test void cutReferenceRemainsBoundToItsOriginalTask() {
        Page tree = book.create(Kind.DECISION, "甲");
        var ref = book.reference(tree, source, 10, 5);
        edits.open(tree);
        edits.cut(book, List.of(ref));
        edits.open(dest);
        assertThrows(IllegalArgumentException.class, () -> edits.paste(book));
        assertSame(ref, tree.cells.get(ref.id));
        edits.open(book.create(Kind.DECISION, "乙"));
        assertEquals(source.id, edits.paste(book).ref);
        assertTrue(tree.cells.isEmpty());
        book.validate();
    }

    @Test void cancelReplaceAndStaleSourceNeverRemoveOriginals() {
        edits.cut(book, pair);
        edits.cancelCut();
        assertFalse(edits.canPaste());
        edits.cut(book, pair);
        edits.copy(c);
        assertFalse(edits.cutting());
        edits.cut(book, pair);
        var other = new Notebook();
        edits.open(other.create(Kind.NOTE, "另一份手记"));
        assertThrows(IllegalArgumentException.class, () -> edits.paste(other));
        edits.open(dest);
        a.text = "剪切后修改";
        assertThrows(IllegalArgumentException.class, () -> edits.paste(book));
        assertTrue(dest.cells.isEmpty());
        assertEquals(3, source.cells.size());
        edits.clear();
        assertFalse(edits.cutting());
    }

    @Test void staleSourceAlsoBlocksUndoBeforeEitherPageIsTouched() {
        edits.cut(book, pair);
        edits.open(dest);
        var moved = edits.paste(book, 0, 0);
        c.text = "其他修改";
        assertThrows(IllegalArgumentException.class, () -> edits.step(moved, false));
        assertEquals(List.of(c), List.copyOf(source.cells.values()));
        assertEquals(moved, List.copyOf(dest.cells.values()));
        assertTrue(edits.canStep(false));
        book.validate();
    }
}
