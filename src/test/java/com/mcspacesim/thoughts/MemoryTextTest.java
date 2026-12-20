package com.mcspacesim.thoughts;

import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class MemoryTextTest {
    @Test void systemLogTranslationIsLocalAndKeepsSearchableSource(@TempDir Path temp)throws Exception {
        var config=temp.resolve("words.json");
        Files.writeString(config,"{\"power low\":\"电量不足\",\"电量不足\":\"bad\"}");
        var text=MemoryText.load(config);var book=new Notebook();
        book.record(text.translate("test joined the game"));
        assertTrue(book.journal.isEmpty());
        book.recording=true;
        book.record("13:39:24 "+text.translate("station: power low"));
        assertEquals(1,book.recall("13:39").size());
        assertEquals(book.recall("power low"),book.recall("电量不足"));
        assertEquals(1,book.recall("电量不足").size());
        assertTrue(book.recall("bad").isEmpty());
        assertTrue(text.translate("Pilot joined the game").contains("加入了游戏"));
    }
}
