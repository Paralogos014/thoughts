package com.mcspacesim.thoughts;

import java.nio.file.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import wenjian.api.ReadingTitles;
import static org.junit.jupiter.api.Assertions.*;

class ReadingTitleLinkTest {
    @Test void titleOnlySurvivesReconnectionAndCannotCrossOtherNotebookScopes(@TempDir Path game) throws Exception {
        UUID viewer=UUID.randomUUID(),source=UUID.randomUUID();
        var store=new NotebookStore(game,viewer,"server:A");
        var notebook=store.load();
        ReadingTitles.subscribe((id,label)->FileMemories.remember(notebook,id,label));
        ReadingTitles.displayed(null,"未签名草稿");
        assertTrue(notebook.pages.isEmpty());
        ReadingTitles.displayed(source,"出舱文件");
        var page=notebook.pages.values().iterator().next();
        assertEquals("出舱文件",page.title);
        assertTrue(page.cells.isEmpty());assertTrue(notebook.journal.isEmpty());
        page.add("我记得他没有提到时间","",false,1,2);
        ReadingTitles.displayed(source,"阅读重试");
        store.save(notebook);
        var readAgain=new NotebookStore(game,viewer,"server:A").load();
        assertFalse(FileMemories.remember(readAgain,source,"重新开封"));
        assertEquals(1,readAgain.pages.size());
        assertEquals(1,readAgain.pages.get(page.id).cells.size());
        assertTrue(new NotebookStore(game,UUID.randomUUID(),"server:A").load().pages.isEmpty());
        assertTrue(new NotebookStore(game,viewer,"server:B").load().pages.isEmpty());
        readAgain.remove(readAgain.pages.get(page.id));store.save(readAgain);
        assertTrue(store.load().pages.isEmpty());
    }
}
