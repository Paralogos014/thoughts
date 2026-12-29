package com.mcspacesim.thoughts;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class BookMemoriesTest {
    @Test void signedBookKeepsOrderAndNotesOnRepeatRead(@TempDir Path root) throws Exception {
        var store = new NotebookStore(root, UUID.randomUUID(), "local");
        var book = store.load();
        var pages = List.of("第一页", " ", "末页\n第二行");
        assertTrue(BookMemories.remember(book, false, "航海记", "小夏", pages));
        var memory = book.pages.values().iterator().next();
        assertEquals(Notebook.Kind.MEMORY, memory.kind);
        assertEquals("航海记 · 小夏", memory.title);
        assertEquals(List.of("第 1 页\n第一页", "第 3 页\n末页\n第二行"),
                memory.cells.values().stream().map(c -> c.text).toList());
        memory.add("批注", "", false, 0, 100);
        store.save(book);
        book = store.load();
        assertFalse(BookMemories.remember(book, false, "航海记", "小夏", pages));
        assertEquals(3, book.pages.get(memory.id).cells.size());
        book.remove(book.pages.get(memory.id));
        assertTrue(BookMemories.remember(book, false, "航海记", "小夏", pages));
        assertEquals(1, book.pages.size());
    }

    @Test void liveDraftChangesCreateANewVersionAndSplitWithoutTruncatingPairs() {
        Notebook book = new Notebook();
        String text = "手".repeat(1017) + "🌲" + "书".repeat(15);
        assertTrue(BookMemories.remember(book, true, "", "", List.of(text)));
        var memory = book.pages.values().iterator().next();
        assertTrue(memory.title.startsWith("书与笔"));
        assertEquals(2, memory.cells.size());
        assertEquals(text, String.join("", memory.cells.values().stream()
                .map(c -> c.text.substring(c.text.indexOf('\n') + 1)).toList()));
        assertTrue(BookMemories.remember(book, true, "", "", List.of(text + "改")));
        assertEquals(2, book.pages.size());
        book.validate();
    }

    @Test void emptyAndOversizeImportsAreAtomic() {
        var book = new Notebook();
        assertThrows(IllegalArgumentException.class, () -> BookMemories.remember(book, true, "", "", List.of(" ")));
        assertThrows(IllegalArgumentException.class, () -> BookMemories.remember(book, false, "长书", "",
                java.util.Collections.nCopies(100, "字".repeat(1024))));
        assertTrue(book.pages.isEmpty());
        for (int i = 0; i < Notebook.MAX_PAGES; i++) book.create(Notebook.Kind.NOTE, "记录");
        assertThrows(IllegalArgumentException.class, () -> BookMemories.remember(book, true, "", "", List.of("草稿")));
        assertEquals(Notebook.MAX_PAGES, book.pages.size());
    }
}
