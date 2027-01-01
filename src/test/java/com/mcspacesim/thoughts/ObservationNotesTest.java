package com.mcspacesim.thoughts;

import com.google.gson.Gson;
import com.mcspacesim.thoughts.Thoughts.Observation;
import io.netty.buffer.Unpooled;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static com.mcspacesim.thoughts.Notebook.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class ObservationNotesTest {
    private final Observation first = new Observation("field_" + "a1".repeat(16), "东棚", "听到低鸣后\n两头牛跑来");
    @TempDir Path game;

    private static ObservationNotes.Result receive(Notebook book, Observation note) {
        var queue = new ObservationNotes(book);
        queue.receive(note);
        return queue.collect();
    }

    private static Notebook.Page observations(Notebook book) {
        return book.pages.values().stream().filter(ObservationNotes::isPage).findFirst().orElseThrow();
    }

    @Test void boundedPrivatePacketHasItsOwnChannelAndAcceptsFullWidthChinese() {
        var longest = new Observation("o".repeat(48), "记".repeat(40), "牛".repeat(140));
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            Observation.CODEC.encode(buf, longest);
            assertEquals(longest, Observation.CODEC.decode(buf));
            assertFalse(buf.isReadable());
            assertNotEquals(Thoughts.Letter.TYPE, longest.type());
            assertNotEquals(Thoughts.Publication.TYPE, longest.type());
            assertFalse(longest.toString().contains("牛"));
            assertFalse(Thoughts.observe(null, first.id(), first.title(), first.body()));
            buf.writeUtf("bad/id").writeUtf(first.title()).writeUtf(first.body());
            assertThrows(IllegalArgumentException.class, () -> Observation.CODEC.decode(buf));
        } finally { buf.release(); }
        var book = new Notebook();
        assertEquals(1, receive(book, longest).added());
        assertEquals(longest.title() + " · " + longest.body(), observations(book).cells.values().iterator().next().text);
    }

    @Test void rejectsCollidingIdsBlankTextControlsAndTruncatedSurrogates() {
        for (String id : new String[] {null, "", " ", "x".repeat(49), "wenjian:a", "@reserved", "../private"}) {
            assertThrows(IllegalArgumentException.class, () -> new Observation(id, "标题", "正文"));
        }
        for (String title : new String[] {null, " ", "x".repeat(41), "伪造\n标题", "§c文字"}) {
            assertThrows(IllegalArgumentException.class, () -> new Observation(first.id(), title, "正文"));
        }
        for (String body : new String[] {null, "", "牛".repeat(141), "坏\u0000字", "坏\ud83d"}) {
            assertThrows(IllegalArgumentException.class, () -> new Observation(first.id(), "标题", body));
        }
    }

    @Test void importDoesNotTouchHandwrittenNamesLettersDecisionsOrRecallLog() {
        var old = new Gson().fromJson("{\"version\":1,\"pages\":{},\"journal\":[]}", Notebook.class);
        var own = old.create(NOTE, "生物观察");
        var letter = old.create(LISTEN, "生物观察");
        letter.origin = "server:" + first.id();
        var decision = old.create(DECISION, "生物观察");
        old.recording = true;
        assertEquals(1, receive(old, first).added());
        assertEquals(4, old.pages.size());
        assertTrue(own.cells.isEmpty() && letter.cells.isEmpty() && decision.cells.isEmpty());
        assertTrue(old.journal.isEmpty());
        assertEquals("东棚 · 听到低鸣后 两头牛跑来", observations(old).cells.values().iterator().next().text);
        old.validate();
    }

    @Test void renamedAndEditedObservationsRemainLinkedAndCanBeCopiedIntoDecisions() throws Exception {
        UUID owner = UUID.randomUUID();
        var store = new NotebookStore(game, owner, "server:pasture");
        var book = store.load();
        receive(book, first);
        var page = observations(book);
        var cell = page.cells.values().iterator().next();
        page.rename("牛群会认人吗");
        cell.edit("我的推测", "", true);
        cell.done = true;
        var experiment = page.add("换一位吹哨人", "", true, 165, 0);
        assertTrue(page.link(cell.id, experiment.id, "验证"));
        var edits = new CanvasEdits();
        edits.open(page);
        edits.copy(List.of(cell, experiment));
        var plan = book.create(DECISION, "周末再试");
        edits.open(plan);
        assertEquals(2, edits.paste(book, 0, 0).size());
        assertEquals(1, plan.edges.size());
        assertTrue(plan.cells.values().stream().noneMatch(c -> c.done));
        book.reference(plan, page, 350, 0);
        store.save(book);
        var restored = store.load();
        assertEquals(0, receive(restored, new Observation(first.id(), "重发", "不可覆盖")).added());
        var after = observations(restored);
        assertEquals("牛群会认人吗", after.title);
        assertEquals("我的推测", after.cells.get(cell.id).text);
        assertTrue(after.cells.get(cell.id).done);
        assertEquals(page.edges, after.edges);
        assertEquals(1, restored.pages.get(plan.id).edges.size());
        assertTrue(new NotebookStore(game, owner, "server:another").load().pages.isEmpty());
        assertTrue(new NotebookStore(game, UUID.randomUUID(), "server:pasture").load().pages.isEmpty());
    }

    @Test void stagingKeepsUndoStableAndDoesNotCoverManuallyMovedCards() {
        var book = new Notebook();
        receive(book, first);
        var page = observations(book);
        var cell = page.cells.values().iterator().next();
        cell.move(164, 0);
        var edits = new CanvasEdits();
        edits.open(page);
        edits.edit(cell, () -> cell.edit("编辑中", "", false));
        var queue = new ObservationNotes(book);
        queue.receive(new Observation("second", "另一侧", "向外跑"));
        queue.receive(new Observation("second", "换标题", "不得替换"));
        assertTrue(queue.pending());
        assertEquals(1, page.cells.size());
        edits.step(cell, false);
        edits.clear();
        assertEquals(1, queue.collect().added());
        assertFalse(queue.pending());
        var added = page.cells.values().stream().filter(c -> c.text.startsWith("另一侧")).findFirst().orElseThrow();
        assertTrue(Math.abs(cell.x - added.x) >= CanvasLayout.WIDTH || Math.abs(cell.y - added.y) >= CanvasLayout.HEIGHT);
    }

    @Test void movingThenForgettingARecordDoesNotResurrectItOnSync() throws Exception {
        var store = new NotebookStore(game, UUID.randomUUID(), "local:meadow");
        var book = store.load();
        receive(book, first);
        var page = observations(book);
        var other = book.create(NOTE, "摘录");
        var edits = new CanvasEdits();
        edits.open(page);
        edits.cut(book, page.cells.values());
        edits.open(other);
        edits.paste(book);
        assertTrue(page.cells.isEmpty());
        assertEquals(0, receive(book, first).added());
        book.remove(page);
        book.remove(other);
        store.save(book);
        var restored = store.load();
        assertEquals(0, receive(restored, first).added());
        assertTrue(restored.pages.isEmpty());
    }

    @Test void observationsUseOrdinarySlotsEvenWhenTheFallacySectionIsFull() throws Exception {
        var store = new NotebookStore(game, UUID.randomUUID(), "local:pasture");
        var book = store.load();
        for (int i = 0; i < Notebook.MAX_FALLACIES; i++) book.createFallacy("观察" + i, "", "");
        for (int i = 1; i < Notebook.MAX_PAGES; i++) book.create(NOTE, "普通页" + i);
        assertEquals(1, receive(book, first).added());
        assertFalse(book.hasOrdinarySpace());
        var page = observations(book);
        while (page.cells.size() < Notebook.MAX_CELLS) page.add("手写", "", false, 0, 0);
        var next = new Observation("next", "脚印", "沿着河岸");
        assertEquals(new ObservationNotes.Result(0, true), receive(book, next));
        store.save(book);
        var restored = store.load();
        assertEquals(384, restored.pages.size());
        assertEquals(256, restored.fallacies(null, "").size());
        assertEquals(new ObservationNotes.Result(0, false), receive(restored, first));
        restored.remove(restored.fallacies(null, "").getFirst());
        assertEquals(new ObservationNotes.Result(0, true), receive(restored, next));
        restored.remove(restored.pages.values().stream().filter(p -> p.title.equals("普通页1")).findFirst().orElseThrow());
        assertEquals(1, receive(restored, next).added());
        restored.validate();
    }

    @Test void fullNotebookCanRetryAndTheImportIndexIsBounded() {
        var book = new Notebook();
        while (book.pages.size() < Notebook.MAX_PAGES) book.create(NOTE, "手写");
        assertEquals(new ObservationNotes.Result(0, true), receive(book, first));
        book.remove(book.pages.values().iterator().next());
        assertEquals(1, receive(book, first).added());
        var empty = new Notebook();
        var queue = new ObservationNotes(empty);
        for (int i = 0; i <= ObservationNotes.LIMIT; i++) queue.receive(new Observation("key_" + i, "标题", "观察"));
        assertEquals(new ObservationNotes.Result(ObservationNotes.LIMIT, true), queue.collect());
        assertEquals(4, empty.pages.size());
        assertTrue(empty.pages.values().stream().allMatch(p -> p.cells.size() == Notebook.MAX_CELLS));
        assertEquals(new ObservationNotes.Result(0, false), receive(empty, new Observation("key_0", "旧", "观察")));
        assertEquals(new ObservationNotes.Result(0, true), receive(empty, first));
        empty.validate();
    }
}
