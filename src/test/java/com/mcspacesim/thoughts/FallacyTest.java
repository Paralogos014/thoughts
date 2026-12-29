package com.mcspacesim.thoughts;

import com.mcspacesim.thoughts.Notebook.Fallacy;
import com.mcspacesim.thoughts.Notebook.Kind;
import com.mcspacesim.thoughts.Notebook.Stage;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class FallacyTest {
    @Test void aFullLegacyNotebookCanStillLogEveryObservationAndReopen(@TempDir Path game) throws Exception {
        var store = new NotebookStore(game, UUID.randomUUID(), "save");
        var legacy = store.load();
        for (int i = 0; i < 128; i++) legacy.create(Kind.NOTE, "原记录" + i);
        store.save(legacy);
        var book = store.load();
        for (int i = 0; i < 161; i++) book.createFallacy("发现" + i, "观察", "");
        store.save(book);
        var restored = store.load();
        assertEquals(161, restored.fallacies(Stage.OPEN, "").size());
        assertEquals(128, restored.pages.values().stream().filter(p -> p.fallacy == null).count());
        assertFalse(restored.hasOrdinarySpace());
        assertThrows(IllegalArgumentException.class, () -> restored.create(Kind.TIMER, "提醒"));
        for (int i = 161; i < 256; i++) restored.createFallacy("发现" + i, "", "");
        assertThrows(IllegalArgumentException.class, () -> restored.createFallacy("越界", "", ""));
        store.save(restored);
        assertEquals(384, store.load().pages.size());
    }

    @Test void fallaciesCannotConsumeOrdinarySlotsAndImportsCannotBypassTheirLimit() {
        var book = new Notebook();
        for (int i = 0; i < 256; i++) book.createFallacy("发现" + i, "", "");
        assertThrows(IllegalArgumentException.class, () -> book.createFallacy("越界", "", ""));
        var template = new PlanTemplate("决策", List.of(new PlanTemplate.Card("x", "动手", "", false)), List.of());
        for (int i = 0; i < 125; i++) book.create(Kind.NOTE, "原记录" + i);
        assertTrue(book.hasOrdinarySpace());
        assertTrue(FileMemories.remember(book, UUID.randomUUID(), "标题"));
        assertTrue(BookMemories.remember(book, false, "原书", "", List.of("原文")));
        template.instantiate(book);
        assertFalse(book.hasOrdinarySpace());
        assertFalse(FileMemories.remember(book, UUID.randomUUID(), "另一个标题"));
        assertThrows(IllegalArgumentException.class, () -> BookMemories.remember(book, true, "另一本", "", List.of("草稿")));
        assertThrows(IllegalArgumentException.class, () -> template.instantiate(book));
        assertThrows(IllegalArgumentException.class, () -> book.create(Kind.NOTE, "计算手记"));
        book.remove(book.fallacies(null, "").getFirst());
        assertFalse(book.hasOrdinarySpace());
        book.createFallacy("重新发现", "", "");
        book.validate();
    }

    @Test void validationChecksEachPartitionEvenBelowTheCombinedLimit() {
        var book = new Notebook();
        for (int i = 0; i < 128; i++) book.create(Kind.NOTE, "记录");
        var extra = book.createFallacy("初见", "", "");
        extra.fallacy = null;
        assertThrows(IllegalArgumentException.class, book::validate);
        var other = new Notebook();
        for (int i = 0; i < 256; i++) other.createFallacy("观察", "", "");
        other.create(Kind.NOTE, "记录").fallacy = new Fallacy("", Stage.OPEN);
        assertThrows(IllegalArgumentException.class, other::validate);
    }

    @Test void aNewExplanationKeepsTheFirstObservationAndEarlierModel(@TempDir Path game) throws Exception {
        var owner = UUID.randomUUID();
        var store = new NotebookStore(game, owner, "save");
        var book = store.load();
        var note = book.create(Kind.NOTE, "活塞");
        store.save(book);
        book = store.load();
        assertNull(book.pages.get(note.id).fallacy);
        assertTrue(book.fallacies(null, "").isEmpty());

        var p = book.createFallacy("活塞", "红石 · QC", "第一座仓库");
        var old = p.add(Fallacy.entry("旧解释", "", "只看旁边的电源"), "", false, 0, 78);
        var newer = p.add(Fallacy.entry("新解释", "第三座仓库", "还要区分何时检查"), "", false, 164, 78);
        p.link(old.id, newer.id, "保留旧例");
        p.rename("迟到的动作");
        p.fallacy = new Fallacy("红石 · QC", Stage.EXPLAINED);
        store.save(book);
        var restored = store.load();
        var entry = restored.pages.get(p.id);
        assertEquals(Kind.NOTE, entry.kind);
        assertEquals(3, entry.cells.size());
        assertEquals("初见（第一座仓库） · 活塞", entry.cells.values().iterator().next().text);
        assertEquals(old.text, entry.cells.get(old.id).text);
        for (String key : List.of("第三座", "第一座", "旧解释", " qc ", "迟到", "保留旧例"))
            assertEquals(List.of(entry), restored.fallacies(Stage.EXPLAINED, key));
        assertTrue(restored.fallacies(Stage.OPEN, "").isEmpty());
        entry.fallacy = new Fallacy("红石", Stage.OPEN);
        assertEquals(List.of(entry), restored.fallacies(Stage.OPEN, "新解释"));
        assertTrue(new NotebookStore(game, owner, "other").load().fallacies(null, "").isEmpty());
        assertTrue(new NotebookStore(game, UUID.randomUUID(), "save").load().fallacies(null, "").isEmpty());
    }

    @Test void onlyLocalObservationsEnterTheSectionAndReferencesRequireConfirmation() {
        var book = new Notebook();
        var question = book.createFallacy("买价与卖价", "交易", "");
        var panel = book.create(Kind.DECISION, "调查线索");
        var ordinary = book.create(Kind.NOTE, question.title);
        var ref = book.reference(panel, question, 0, 0);
        assertEquals(List.of(question), book.fallacies(Stage.OPEN, "买价"));
        panel.fallacy = question.fallacy;
        assertThrows(IllegalArgumentException.class, book::validate);
        panel.fallacy = null;
        assertThrows(IllegalArgumentException.class, () -> book.remove(question));
        assertTrue(panel.cells.containsKey(ref.id));
        book.forget(book.previewForget(question, null));
        assertTrue(panel.cells.isEmpty());
        assertSame(ordinary, book.pages.get(ordinary.id));
        assertTrue(book.fallacies(null, "").isEmpty());
        book.validate();
    }

    @Test void invalidInputsNeverLeaveAPartialNote() {
        var book = new Notebook();
        String longText = "字".repeat(25);
        assertThrows(IllegalArgumentException.class, () -> book.createFallacy("现象", longText, ""));
        assertThrows(IllegalArgumentException.class, () -> book.createFallacy("现象", "", longText));
        assertThrows(IllegalArgumentException.class, () -> book.createFallacy(" ", "", ""));
        assertThrows(IllegalArgumentException.class, () -> Fallacy.entry("线索", "", " "));
        assertThrows(IllegalArgumentException.class, () -> Fallacy.entry("线索", "", "字".repeat(1024)));
        assertThrows(IllegalArgumentException.class, () -> new Fallacy("观察", null));
        assertTrue(book.pages.isEmpty());
    }
}
