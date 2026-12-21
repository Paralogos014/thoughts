package com.mcspacesim.thoughts;

import java.util.UUID;

/** A read title is an index entry, never a copy of the material or its notifications. */
public final class FileMemories {
    private FileMemories() {}
    public static boolean isFile(Notebook.Page page) {
        return page.kind==Notebook.Kind.MEMORY && page.origin.startsWith("wenjian:");
    }
    public static boolean remember(Notebook book, UUID key, String title) {
        if(book==null || key==null || title==null || title.isBlank())return false;
        String origin="wenjian:"+key;
        for(var page:book.pages.values())if(page.origin.equals(origin))return false;
        if(book.pages.size()>=Notebook.MAX_PAGES)return false;
        String clean=title.strip().replaceAll("[\\p{Cntrl}]", " ");
        if(clean.length()>64)clean=clean.substring(0,Character.isHighSurrogate(clean.charAt(63))?63:64);
        if(clean.isBlank())return false;
        var page=book.create(Notebook.Kind.MEMORY,clean);
        page.origin=origin;
        return true;
    }
}
