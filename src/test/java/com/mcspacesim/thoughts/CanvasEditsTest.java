package com.mcspacesim.thoughts;

import org.junit.jupiter.api.Test;
import static com.mcspacesim.thoughts.Notebook.*;
import static org.junit.jupiter.api.Assertions.*;

class CanvasEditsTest {
    final Notebook book = new Notebook();
    final Page page = book.create(Kind.NOTE, "备料");
    final Cell a = page.add("苹果", "minecraft:apple", true, 3, 5);
    final Cell b = page.add("返回", "", false, 160, 30);
    final CanvasEdits edits = new CanvasEdits();
    CanvasEditsTest() { edits.open(page); a.done = true; }

    @Test void undoOneDirectionWithoutAffectingTheReverseOrChecks() {
        page.link(a.id, b.id, "去");
        page.link(b.id, a.id, "回");
        var both = java.util.List.copyOf(page.edges);
        edits.edit(a, () -> page.edges.removeFirst());
        assertEquals(java.util.List.of(both.getLast()), page.edges);
        assertSame(a, edits.step(b, false));
        assertEquals(both, page.edges);
        assertSame(b, edits.step(a, true));
        assertEquals(java.util.List.of(both.getLast()), page.edges);
        assertTrue(a.done);
        book.validate();
    }

    @Test void editsRestoreCheckmarksPositionsAndNeverRewindTheJournalOrTimers() {
        edits.edit(a, () -> a.edit("换成面包", "", true));
        edits.edit(a, page::arrange);
        page.dueAt = 777;
        book.recording = true;
        book.record("事件");
        edits.step(a, false);
        assertEquals(3, a.x);
        assertFalse(a.done);
        edits.step(a, false);
        assertEquals("苹果", a.text);
        assertTrue(a.done);
        assertEquals(777, page.dueAt);
        assertEquals(1, book.journal.size());
        edits.edit(a, () -> a.move(3, 5)); // no-op doesn't discard redo
        edits.step(a, true);
        edits.edit(a, () -> a.move(10, 20));
        assertThrows(IllegalArgumentException.class, () -> edits.step(a, true));
    }

    @Test void pasteIsAnIndependentUncheckedCardAndCanBeUndoneAndRedone() {
        edits.copy(a);
        a.text = "改稿";
        edits.paste(book, 0, 0, java.util.List.of(a));
        var copy = page.cells.values().stream().toList().getLast();
        assertNotEquals(a.id, copy.id);
        assertEquals("苹果", copy.text);
        assertEquals(a.item, copy.item);
        assertTrue(copy.todo);
        assertFalse(copy.done);
        assertSame(a, edits.step(copy, false));
        assertFalse(page.cells.containsKey(copy.id));
        assertEquals(copy.id, edits.step(a, true).id);
        edits.clear();
        edits.open(page);
        assertThrows(IllegalArgumentException.class, () -> edits.paste(book));
        assertThrows(IllegalArgumentException.class, () -> edits.step(a, false));
    }

    @Test void referenceCannotLeakIntoOrdinaryPagesOrOutliveItsSource() {
        Page decision = book.create(Kind.DECISION, "选择");
        var card = book.reference(decision, page, 0, 0);
        edits.open(decision);
        edits.copy(card);
        assertEquals(page.id, edits.paste(book).ref);
        edits.open(page);
        assertThrows(IllegalArgumentException.class, () -> edits.paste(book));
        edits.open(decision);
        book.forget(book.previewForget(page, null));
        assertThrows(IllegalArgumentException.class, () -> edits.paste(book));
        book.validate();
    }

    @Test void fixedPromptsCannotBeCopiedOrReplacedByUndo() {
        page.cells.remove(a.id); a.id = "@one"; page.cells.put(a.id, a);
        assertThrows(IllegalArgumentException.class, () -> edits.copy(a));
        edits.edit(a, () -> a.done = false);
        a.text = "现有原文";
        assertSame(a, edits.step(a, false));
        assertEquals("现有原文", a.text);
        assertTrue(a.done);
    }

    @Test void historyIsBoundedAndNoOpsAndFailuresDoNotConsumeEntries() {
        for (int i = 0; i < 52; i++) edits.edit(a, () -> a.x++);
        assertThrows(IllegalArgumentException.class, () -> edits.edit(a, () -> page.link(a.id, a.id, "")));
        for (int i = 0; i < 50; i++) edits.step(a, false);
        assertEquals(5, a.x);
        assertThrows(IllegalArgumentException.class, () -> edits.step(a, false));
    }
}
