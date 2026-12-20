package com.mcspacesim.thoughts;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Map authors can suggest a strategy. Each use makes an editable copy, with no rewards or script hooks. */
public record PlanTemplate(String title, List<Card> cards, List<Arrow> links) {
    public record Card(String id, String text, String item, boolean todo) {}
    public record Arrow(String from, String to, String label) {}
    public static List<PlanTemplate> read(Path path) throws IOException {
        if(!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))return List.of();
        if(Files.size(path)>131072)throw new IOException();
        var plans=new Gson().fromJson(Files.readString(path),PlanTemplate[].class);
        if(plans==null||plans.length>16)throw new IOException();
        for(var p:plans)p.instantiate(new Notebook());
        return List.of(plans);
    }

    public Notebook.Page instantiate(Notebook book) {
        if(cards==null||cards.isEmpty()||cards.size()>128||links==null||links.size()>384)
            throw new IllegalArgumentException("模板容量异常");
        // Fully validate in a detached document before importing a single page.
        var page=new Notebook().create(Notebook.Kind.DECISION,title);
        var refs=new HashMap<String,String>();
        for(var c:cards){
            if(c.id==null||!c.id.matches("[a-zA-Z0-9_-]{1,48}")||refs.containsKey(c.id))
                throw new IllegalArgumentException("模板编号异常");
            refs.put(c.id,page.add(Objects.requireNonNullElse(c.text,""),Objects.requireNonNullElse(c.item,""),c.todo,0,0).id);
        }
        for(var edge:links) {
            int before=page.edges.size();
            page.link(refs.get(edge.from),refs.get(edge.to),Objects.requireNonNullElse(edge.label,""));
            if(before==page.edges.size())throw new IllegalArgumentException("重复连线");
        }
        page.arrange();
        if(book.pages.size()>=Notebook.MAX_PAGES)throw new IllegalArgumentException("任务数已满");
        book.pages.put(page.id,page);
        return page;
    }
}
