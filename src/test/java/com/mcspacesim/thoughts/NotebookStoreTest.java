package com.mcspacesim.thoughts;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class NotebookStoreTest {
    @TempDir Path game;
    private final UUID owner=UUID.randomUUID();
    @Test void serversAndProfilesDoNotShareOrExposeTheirAddress() throws Exception {
        var a=new NotebookStore(game,owner,"server:a.example:1234");
        var b=new NotebookStore(game,owner,"server:b.example");
        var guest=new NotebookStore(game,UUID.randomUUID(),"server:a.example:1234");
        var book=a.load();book.create(Notebook.Kind.TIMER,"关机").remind(123,30);
        a.save(book);
        assertTrue(b.load().pages.isEmpty());assertTrue(guest.load().pages.isEmpty());
        var restored=new NotebookStore(game,owner,"server:a.example:1234").load();
        assertEquals("关机",restored.due(1800123L).title);
        try(var fs=Files.list(game.resolve("thoughts/notebooks"))) {
            assertTrue(fs.allMatch(p->p.getFileName().toString().matches("[a-f0-9]{64}\\.json")));
        }
    }
    @Test void malformedFileIsNeverOverwrittenAndPreviousRevisionExists() throws Exception {
        var store=new NotebookStore(game,owner,"save");
        var book=store.load();book.create(Notebook.Kind.NOTE,"原本");store.save(book);
        book.create(Notebook.Kind.NOTE,"新的");store.save(book);
        Path path;
        try(var files=Files.list(game.resolve("thoughts/notebooks"))) {
            path=files.filter(f->f.toString().endsWith(".json")).findFirst().orElseThrow();
        }
        String backup=Files.readString(path.resolveSibling(path.getFileName()+".bak"));
        assertTrue(backup.contains("原本"));assertFalse(backup.contains("新的"));
        Files.writeString(path,"{corrupt");
        assertThrows(IOException.class,store::load);
        assertThrows(IOException.class,()->store.save(book));
        assertEquals("{corrupt",Files.readString(path));
    }
}
