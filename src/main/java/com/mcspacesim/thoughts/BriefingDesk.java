package com.mcspacesim.thoughts;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import com.mcspacesim.thoughts.Notebook.Cell;
import com.mcspacesim.thoughts.Notebook.Page;
import static com.mcspacesim.thoughts.Notebook.require;

/**
 * The live view borrows immutable server text. Only State may be persisted, never this desk.
 * The external ids are namespaced so local UUIDs cannot become published cells accidentally.
 */
public final class BriefingDesk {
    private final Briefing source;
    private final State state;
    private final Notebook view = new Notebook();
    private final Map<String,String> descriptions = new LinkedHashMap<>();

    private static final class State {
        int version = 1;
        String primary="", secondary="";
        Map<String,String> notes=new LinkedHashMap<>();
        Notebook plans=new Notebook();
        void validate() {
            require(version==1 && notes.size()<=30 && (primary.isEmpty() || !primary.equals(secondary)),
                    "批注数据版本或容量异常");
            for (var entry:notes.entrySet())
                require(entry.getKey().length()<=48 && entry.getValue().length()<=1024,"批注数据异常");
            plans.validate();
            for(var p:plans.pages.values()) require(p.kind==Notebook.Kind.DECISION, "方案数据异常");
        }
    }

    public static BriefingDesk open(Briefing source,NotebookStore store) throws IOException {
        State saved=store.read(State.class,State::new,State::validate);
        try { return new BriefingDesk(source,saved); }
        catch(RuntimeException invalid) { throw new IOException("Invalid local plan",invalid); }
    }
    public BriefingDesk(Briefing source) { this(source,new State()); }
    private BriefingDesk(Briefing source,State saved) {
        this.source=source;
        state=saved;
        // An impressions-only update cannot reveal, reset or overwrite a withdrawn plan.
        if (source.plans().isEmpty()) return;
        for (var plan:source.plans()) {
            String key="@"+plan.id();
            Page old=state.plans.pages.get(key);
            Page p=old==null ? new Page() : copy(old);
            p.id=key; p.kind=Notebook.Kind.DECISION; p.title=plan.title();
            descriptions.put(key,plan.text());
            for (var step:plan.steps()) {
                String id="@"+step.id();
                Cell cell=p.cells.computeIfAbsent(id,unused->new Cell());
                cell.id=id; cell.text=step.text(); cell.todo=true;
            }
            if (old==null) {
                for (var step:plan.steps()) for(var from:step.after()) p.link("@"+from,"@"+step.id(),"");
                p.arrange();
            } else {
                // Changed or removed server content must never reappear from a stale disk entry.
                var allowed=plan.steps().stream().map(s->"@"+s.id()).toList();
                for (String id:java.util.List.copyOf(p.cells.keySet()))
                    if (id.startsWith("@") && !allowed.contains(id)) p.drop(java.util.Set.of(id));
            }
            view.pages.put(p.id,p);
        }
        for (Page p:state.plans.pages.values()) if (!fixed(p)) view.pages.put(p.id,copy(p));
        view.validate();
    }

    public Notebook book() { return view; }
    /** Never carry an editor onto a different publication, recipient card or revised prompt. */
    public boolean canKeepDraft(Briefing next, Briefing.Subject person) {
        return person != null && !source.scope().isEmpty() && source.scope().equals(next.scope())
                && source.people().contains(person) && next.people().contains(person);
    }
    public String description(Page p) { return descriptions.getOrDefault(p.id,""); }
    public boolean fixed(Page p) { return p!=null && p.id.startsWith("@"); }
    public boolean fixed(Cell c) { return c!=null && c.id.startsWith("@"); }
    public String note(String id) { return hasSubject(id)?state.notes.getOrDefault(id,""):""; }
    private boolean hasSubject(String id) { return source.people().stream().anyMatch(s->s.id().equals(id)); }
    public void note(String id,String text) {
        require(hasSubject(id) && text.length()<=1024,"资料已撤回或批注过长");
        if (text.isBlank()) state.notes.remove(id); else state.notes.put(id,text);
    }
    /** Stays in the UI only. A new publication must never inherit a previous confirmation. */
    public static final class NoteForget {
        private final BriefingDesk owner;
        private final String id, text;
        private NoteForget(BriefingDesk owner, String id) {
            this.owner=owner; this.id=id; text=owner.note(id);
        }
    }
    public NoteForget previewForgetNote(String id) {
        require(!note(id).isBlank(), "没有可遗忘的批注");
        return new NoteForget(this, id);
    }
    public void forgetNote(NoteForget request) {
        require(request != null && request.owner==this && request.text.equals(note(request.id)), "批注已更新，请重新选择");
        state.notes.remove(request.id);
    }
    public void forget(Notebook.Forget action) {
        view.forget(action);
        if (action.cell != null) return;
        if (action.page.id.equals(state.primary)) state.primary = "";
        if (action.page.id.equals(state.secondary)) state.secondary = "";
    }
    public Page selected(boolean primary) {
        return view.pages.get(primary?state.primary:state.secondary);
    }
    public void choose(boolean primary,Page p) {
        require(!source.plans().isEmpty(),"方案尚未开放");
        require(p==null || view.pages.get(p.id)==p,"方案已移除");
        require(p==null || p!=selected(!primary),"请先清空另一项，不能同时选同一方案");
        String id=p==null?"":p.id;
        if(primary) state.primary=id; else state.secondary=id;
    }

    // Explicit allow-list for everything that can leave memory. Do not serialize a live page
    // even temporarily. The placeholder has no title or prompt from the server.
    private Page copy(Page from) {
        var p=new Page();
        p.id=from.id; p.kind=Notebook.Kind.DECISION;
        p.title=fixed(from)?"·":from.title;
        for (Cell src:from.cells.values()) {
            Cell c=new Cell();
            c.id=src.id; c.todo=src.todo; c.done=src.done;
            c.text=fixed(src)?"·":src.text;
            c.item=fixed(src)?"":src.item;
            c.move(src.x,src.y);
            p.cells.put(c.id,c);
        }
        p.edges.addAll(from.edges);
        return p;
    }
    /** A failed write must not keep the old desk's server text alive after a withdrawal. */
    public static final class Pending {
        private final String scope;
        private final State edits;
        private Pending(String scope, State edits) { this.scope=scope; this.edits=edits; }
        public String scope() { return scope; }
        public BriefingDesk resume(Briefing next) {
            require(!scope.isEmpty() && scope.equals(next.scope()), "不能跨场次恢复批注");
            return new BriefingDesk(next, edits);
        }
        public void save(NotebookStore store) throws IOException { store.write(edits); }
    }

    public Pending pending() {
        if(!source.plans().isEmpty()) {
            // Removed custom plans stay deleted. Inactive server plans keep only their old edits.
            state.plans.pages.values().removeIf(p->!fixed(p));
            for (Page p:view.pages.values()) state.plans.pages.put(p.id,copy(p));
            if (!state.plans.pages.containsKey(state.primary)) state.primary="";
            if (!state.plans.pages.containsKey(state.secondary)) state.secondary="";
        }
        state.validate();
        return new Pending(source.scope(), state);
    }
    public void save(NotebookStore store) throws IOException { pending().save(store); }
}
