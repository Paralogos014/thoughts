package com.mcspacesim.thoughts;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class FileMemoriesTest {
    @Test void titleOnlyAndRenameDeduplication() {
        var book=new Notebook();var key=UUID.randomUUID();
        assertTrue(FileMemories.remember(book,key,"文件标题"));
        var p=book.pages.values().iterator().next();
        assertEquals("wenjian:"+key,p.origin);assertEquals(Notebook.Kind.MEMORY,p.kind);
        assertTrue(p.cells.isEmpty());assertTrue(p.edges.isEmpty());assertEquals(0,p.dueAt);
        p.rename("我的名字");p.add("个人笔记","",false,0,0);
        assertFalse(FileMemories.remember(book,key,"新标题"));
        assertEquals("我的名字",p.title);assertEquals(1,p.cells.size());assertTrue(book.journal.isEmpty());
    }
    @Test void sameTitleDifferentMaterialAndScope() {
        var key=UUID.randomUUID();var book=new Notebook();
        assertTrue(FileMemories.remember(book,key,"同名"));
        assertTrue(FileMemories.remember(book,UUID.randomUUID(),"同名"));
        assertTrue(FileMemories.remember(new Notebook(),key,"同名"));
        assertEquals(2,book.pages.size());
    }
    @Test void forgetThenReadAgain() {
        var b=new Notebook();var key=UUID.randomUUID();FileMemories.remember(b,key,"标题");
        b.remove(b.pages.values().iterator().next());assertTrue(FileMemories.remember(b,key,"标题"));
    }
    @Test void fullNotebookNeverDeletesNotesOrAddsJournal() {
        var b=new Notebook();for(int i=0;i<128;i++)b.create(Notebook.Kind.NOTE,"笔记"+i).add("私密","",false,0,0);
        assertFalse(FileMemories.remember(b,UUID.randomUUID(),"文件"));
        assertEquals(128,b.pages.size());assertTrue(b.pages.values().stream().allMatch(p->p.cells.size()==1));
        assertTrue(b.journal.isEmpty());
    }
    @Test void unloadedAndInvalidInputAreIgnored() {
        assertFalse(FileMemories.remember(null,UUID.randomUUID(),"标题"));
        var b=new Notebook();assertFalse(FileMemories.remember(b,null,"标题"));
        assertFalse(FileMemories.remember(b,UUID.randomUUID()," "));assertTrue(b.pages.isEmpty());
    }
}
