package com.mcspacesim.thoughts;

import com.google.gson.Gson;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NotebookTest {
    private final Gson gson = new Gson();

    @Test void multipleDecisionTreesHaveIndependentCellsAndEdges() {
        var book = new Notebook();
        var first = book.create(Notebook.Kind.DECISION, "First");
        var second = book.create(Notebook.Kind.DECISION, "Second");
        var a = first.add("A", "", false, 0, 0);
        var b = first.add("B", "", false, 0, 0);
        assertTrue(first.link(a.id, b.id, "yes"));
        assertTrue(second.cells.isEmpty());
        assertTrue(second.edges.isEmpty());
        assertThrows(IllegalArgumentException.class, () -> second.link(a.id, b.id, ""));
        book.validate();
    }

    @Test void decisionGraphRejectsLongCyclesAndSelfEdgesButAllowsBranches() {
        var page = new Notebook().create(Notebook.Kind.DECISION, "Plan");
        var a = page.add("A", "", false, 0, 0);
        var b = page.add("B", "", false, 0, 0);
        var c = page.add("C", "", false, 0, 0);
        page.link(a.id, b.id, "yes");
        page.link(b.id, c.id, "next");
        assertTrue(page.link(a.id, c.id, "skip"));
        assertThrows(IllegalArgumentException.class, () -> page.link(c.id, a.id, "loop"));
        assertThrows(IllegalArgumentException.class, () -> page.link(a.id, a.id, "self"));
        assertEquals(3, page.edges.size());
        assertFalse(page.link(a.id, b.id, "yes"));
        assertTrue(page.link(a.id, b.id, "no"));
        assertEquals(3, page.edges.size());
    }

    @Test void ordinaryPagesCanContainCircularRelations() {
        var page = new Notebook().create(Notebook.Kind.NOTE, "Notes");
        var a = page.add("A", "", false, 0, 0);
        var b = page.add("B", "", false, 0, 0);
        page.link(a.id, b.id, "");
        assertTrue(page.link(b.id, a.id, ""));
    }

    @Test void automaticDecisionLayoutUsesLongestPathAndStableRows() {
        var page = new Notebook().create(Notebook.Kind.DECISION, "Plan");
        var a = page.add("A", "", true, 700, 500);
        var b = page.add("B", "", false, 0, 0);
        var c = page.add("C", "", false, 0, 0);
        var d = page.add("D", "", false, 0, 0);
        a.done = true;
        page.link(a.id, b.id, "");
        page.link(a.id, c.id, "");
        page.link(b.id, d.id, "");
        page.link(c.id, d.id, "");
        page.arrange();
        assertEquals(List.of(0, 164, 164, 328), List.of(a.x, b.x, c.x, d.x));
        assertEquals(List.of(0, 0, 78, 0), List.of(a.y, b.y, c.y, d.y));
        page.arrange();
        assertEquals(328, d.x);
        assertEquals(78, c.y);
        assertTrue(a.done);
    }

    @Test void ordinaryLayoutUsesThreeColumns() {
        var page = new Notebook().create(Notebook.Kind.NOTE, "Grid");
        for (int i = 0; i < 4; i++) page.add("Cell " + i, "", false, 0, 0);
        page.arrange();
        var cells = List.copyOf(page.cells.values());
        assertEquals(List.of(0, 164, 328, 0), cells.stream().map(c -> c.x).toList());
        assertEquals(List.of(0, 0, 0, 78), cells.stream().map(c -> c.y).toList());
    }

    @Test void referencedPagesCannotBeDeletedUntilEveryReferenceIsRemoved() {
        var book = new Notebook();
        var source = book.create(Notebook.Kind.NOTE, "Source");
        var first = book.create(Notebook.Kind.DECISION, "First");
        var second = book.create(Notebook.Kind.DECISION, "Second");
        var a = book.reference(first, source, 10, 20);
        var b = book.reference(second, source, 0, 0);
        assertEquals(source.id, a.ref);
        source.rename("Renamed");
        assertEquals(source.id, a.ref);
        assertThrows(IllegalArgumentException.class, () -> book.remove(source));
        first.remove(a.id);
        assertThrows(IllegalArgumentException.class, () -> book.remove(source));
        second.remove(b.id);
        book.remove(source);
        assertFalse(book.pages.containsKey(source.id));
        assertThrows(IllegalArgumentException.class, () -> book.reference(first, second, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> book.reference(first, source, 0, 0));
    }

    @Test void deletingCellRemovesAllIncidentEdges() {
        var page = new Notebook().create(Notebook.Kind.DECISION, "Plan");
        var a = page.add("A", "", false, 0, 0);
        var b = page.add("B", "", false, 0, 0);
        var c = page.add("C", "", false, 0, 0);
        page.link(a.id, b.id, "");
        page.link(b.id, c.id, "");
        page.link(a.id, c.id, "");
        page.remove(b.id);
        assertEquals(List.of(new Notebook.Edge(a.id, c.id, "")), page.edges);
    }

    @Test void completionSurvivesMovesLinksRenameAndValidationUntilMeaningChanges() {
        var book = new Notebook();
        var page = book.create(Notebook.Kind.NOTE, "Checklist");
        var cell = page.add("Repair", "minecraft:iron_ingot", true, 0, 0);
        var other = page.add("Inspect", "", false, 0, 0);
        cell.done = true;
        cell.move(50000, -50000);
        page.link(cell.id, other.id, "then");
        page.rename("Work");
        cell.edit(" Repair ", "minecraft:iron_ingot", true);
        book.validate();
        assertTrue(cell.done);
        assertEquals(30000, cell.x);
        assertEquals(-30000, cell.y);
        assertEquals("1/1", page.count());
        cell.edit("Repair engine", cell.item, true);
        assertFalse(cell.done);
        cell.done = true;
        cell.edit(cell.text, "minecraft:gold_ingot", true);
        assertFalse(cell.done);
        cell.done = true;
        cell.edit(cell.text, cell.item, false);
        assertFalse(cell.done);
        assertEquals("", page.count());
    }

    @Test void alarmsChooseEarliestDueAndDoNotConsumeOrAutomaticallyCompleteIt() {
        var book = new Notebook();
        var late = book.create(Notebook.Kind.TIMER, "Late");
        var early = book.create(Notebook.Kind.TIMER, "Early");
        late.remind(1000, 2);
        early.remind(1000, 1);
        assertNull(book.due(60999));
        assertSame(early, book.due(61000));
        assertSame(early, book.due(121000));
        early.dueAt = 0;
        assertSame(late, book.due(121000));
        assertThrows(IllegalArgumentException.class, () -> late.remind(0, 0));
        assertThrows(IllegalArgumentException.class, () -> late.remind(0, 525601));
        assertThrows(ArithmeticException.class, () -> late.remind(Long.MAX_VALUE, 1));
        var note = book.create(Notebook.Kind.NOTE, "Note");
        assertThrows(IllegalArgumentException.class, () -> note.remind(0, 1));
    }

    @Test void recordingIsOptInBoundedAndRecallIsNewestFirstIgnoringCase() {
        var book = new Notebook();
        book.record("Disabled");
        assertTrue(book.journal.isEmpty());
        book.recording = true;
        book.record("  ");
        for (int i = 0; i < 513; i++) book.record("Entry " + i);
        assertEquals(512, book.journal.size());
        assertEquals("Entry 1", book.journal.getFirst());
        assertEquals("Entry 512", book.recall(" ENTRY ").getFirst());
        book.record("x".repeat(511) + "\uD83D\uDE80");
        assertEquals(511, book.journal.getLast().length());
        assertTrue(book.recall("missing").isEmpty());
        book.recording = false;
        book.record("Ignored");
        assertFalse(book.journal.contains("Ignored"));
    }

    @Test void gsonRoundTripPreservesIdentityReferencesChecksAndAlarms() {
        var book = new Notebook();
        var task = book.create(Notebook.Kind.TIMER, "Task");
        task.origin = "private-message";
        task.remind(1000, 5);
        var done = task.add("Ready", "minecraft:stone", true, 12, 34);
        done.done = true;
        var plan = book.create(Notebook.Kind.DECISION, "Plan");
        var ref = book.reference(plan, task, 1, 2);
        var next = plan.add("Next", "", false, 3, 4);
        plan.link(ref.id, next.id, "yes");
        book.recording = true;
        book.record("Remember");
        var restored = gson.fromJson(gson.toJson(book), Notebook.class);
        restored.validate();
        assertEquals(gson.toJson(book), gson.toJson(restored));
        assertTrue(restored.pages.get(task.id).cells.get(done.id).done);
        assertEquals(task.id, restored.pages.get(plan.id).cells.get(ref.id).ref);
        assertEquals(301000, restored.pages.get(task.id).dueAt);
    }

    @Test void loadValidationRejectsDanglingReferencesCyclesDuplicatesAndUnknownVersion() {
        var book = new Notebook();
        var page = book.create(Notebook.Kind.DECISION, "Plan");
        var a = page.add("A", "", false, 0, 0);
        var b = page.add("B", "", false, 0, 0);
        page.link(a.id, b.id, "");
        String clean = gson.toJson(book);
        var dangling = gson.fromJson(clean, Notebook.class);
        dangling.pages.get(page.id).cells.get(a.id).ref = "absent";
        assertThrows(IllegalArgumentException.class, dangling::validate);
        var cyclic = gson.fromJson(clean, Notebook.class);
        cyclic.pages.get(page.id).edges.add(new Notebook.Edge(b.id, a.id, ""));
        assertThrows(IllegalArgumentException.class, cyclic::validate);
        var duplicate = gson.fromJson(clean, Notebook.class);
        duplicate.pages.get(page.id).edges.add(new Notebook.Edge(a.id, b.id, ""));
        assertThrows(IllegalArgumentException.class, duplicate::validate);
        var future = gson.fromJson(clean, Notebook.class);
        future.version = 2;
        assertThrows(IllegalArgumentException.class, future::validate);
        var mismatch = gson.fromJson(clean, Notebook.class);
        mismatch.pages.get(page.id).id = "wrong";
        assertThrows(IllegalArgumentException.class, mismatch::validate);
    }

    @Test void pageAndCellLimitsRejectOverflowWithoutAddingEntries() {
        var book = new Notebook();
        var page = book.create(Notebook.Kind.NOTE, "Capacity");
        for (int i = 0; i < Notebook.MAX_CELLS; i++) page.add("Cell", "", false, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> page.add("Extra", "", false, 0, 0));
        for (int i = 1; i < Notebook.MAX_PAGES; i++) book.create(Notebook.Kind.NOTE, "Page");
        assertThrows(IllegalArgumentException.class, () -> book.create(Notebook.Kind.NOTE, "Extra"));
        assertEquals(Notebook.MAX_CELLS, page.cells.size());
        assertEquals(Notebook.MAX_PAGES, book.pages.size());
    }

    @Test void edgeLimitAllowsRelabelingExistingRelationship() {
        var page = new Notebook().create(Notebook.Kind.NOTE, "Relations");
        for (int i = 0; i < 21; i++) page.add("Cell " + i, "", false, 0, 0);
        var ids = List.copyOf(page.cells.keySet());
        outer: for (String from : ids) for (String to : ids) {
            if (!from.equals(to)) page.link(from, to, "");
            if (page.edges.size() == Notebook.MAX_EDGES) break outer;
        }
        assertThrows(IllegalArgumentException.class, () -> page.link(ids.get(20), ids.get(19), "extra"));
        assertTrue(page.link(ids.getFirst(), ids.get(1), "changed"));
        assertEquals(Notebook.MAX_EDGES, page.edges.size());
    }

    @Test void invalidContentsAndOversizedLoadedJournalAreRejected() {
        var book = new Notebook();
        assertThrows(IllegalArgumentException.class, () -> book.create(Notebook.Kind.NOTE, " "));
        assertThrows(IllegalArgumentException.class, () -> book.create(Notebook.Kind.NOTE, "x".repeat(65)));
        var page = book.create(Notebook.Kind.NOTE, "Valid");
        assertThrows(IllegalArgumentException.class, () -> page.add("", "", false, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> page.add("x".repeat(1025), "", false, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> page.add("Icon", "x".repeat(161), false, 0, 0));
        var a = page.add("A", "", false, 0, 0);
        var b = page.add("B", "", false, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> page.link(a.id, b.id, "x".repeat(25)));
        for (int i = 0; i < 513; i++) book.journal.add("Loaded");
        var restored = gson.fromJson(gson.toJson(book), Notebook.class);
        assertThrows(IllegalArgumentException.class, restored::validate);
    }
}
