package com.mcspacesim.thoughts;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import static com.mcspacesim.thoughts.Notebook.*;

/** Explicit local snapshots of vanilla books, separate from the optional title-only file index. */
public final class BookMemories {
    private BookMemories() {}

    public static boolean remember(Notebook book, boolean draft, String title, String author, List<String> pages) {
        require(pages.size() <= MAX_CELLS, "书页过多，未加入思绪");
        var page = new Page();
        page.kind = Kind.MEMORY;
        String name = title.strip();
        StringBuilder key = new StringBuilder(draft ? "draft" : "written");
        key.append(':').append(title.length()).append(':').append(title);
        key.append(':').append(author.length()).append(':').append(author);
        // Stage all cards before publishing a page. A long page must never leave a partial import.
        for (int i = 0; i < pages.size(); i++) {
            String text = pages.get(i).strip();
            if (text.isEmpty()) continue;
            require(text.length() <= MAX_CELLS * 1024, "书页过长，未加入思绪");
            if (name.isEmpty()) name = (draft ? "书与笔" : "署名的书") + " · " + text.lines().findFirst().orElseThrow();
            key.append(':').append(i).append(':').append(text.length()).append(':').append(text);
            String prefix = "第 " + (i + 1) + " 页\n";
            while (!text.isEmpty()) {
                require(page.cells.size() < MAX_CELLS, "全书超过 128 格，未加入思绪");
                String part = cut(text, 1024 - prefix.length());
                page.add(prefix + part, "", false, 0, 0);
                text = text.substring(part.length());
                prefix = "第 " + (i + 1) + " 页（续）\n";
            }
        }
        require(!page.cells.isEmpty(), "书中还没有文字");
        if (!author.isBlank()) name += " · " + author;
        page.rename(cut(name.replaceAll("[\\p{Cntrl}]", " "), 64));
        page.origin = "book:" + UUID.nameUUIDFromBytes(key.toString().getBytes(StandardCharsets.UTF_8));
        for (Page previous : book.pages.values()) if (previous.origin.equals(page.origin)) return false;
        page.arrange();
        book.insert(page);
        return true;
    }
}
