package com.mcspacesim.thoughts;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Private client document. Neither ticking a box nor following an edge produces a game event. */
public final class Notebook {
    public enum Kind {
        NOTE("记录"), TIMER("定时"), MEMORY("回忆"), LISTEN("聆听"), DECISION("决策");
        public final String label;
        Kind(String label) { this.label = label; }
    }
    public static final int MAX_PAGES = 128, MAX_CELLS = 128, MAX_EDGES = 384;
    public int version = 1;
    public final Map<String,Page> pages = new LinkedHashMap<>();
    public final List<String> journal = new ArrayList<>();
    public boolean recording;

    public Page create(Kind kind, String title) {
        require(pages.size() < MAX_PAGES, "已达到 128 个任务上限");
        Page p = new Page();
        p.kind = Objects.requireNonNull(kind);
        p.rename(title);
        pages.put(p.id, p);
        return p;
    }

    /** Legacy callers have no confirmation UI. Never implicitly cascade through their decisions. */
    public void remove(Page page) {
        Forget action = previewForget(page, null);
        require(action.references() == 0, "该页被决策引用，请在手记中确认遗忘");
        forget(action);
    }

    /** An in-memory confirmation bound to this exact notebook, not a title or a saved id.
     * No mutation occurs on preview. A replacement book, page or cell invalidates a stale dialog. */
    public final class Forget {
        public final Page page;
        public final Cell cell;
        private final Map<Page,List<Cell>> references = new LinkedHashMap<>();
        private final int cells, links;
        private final long dueAt;

        private Forget(Page page, Cell cell) {
            require(page != null && pages.get(page.id) == page, "这页已不在当前手记中");
            require(cell == null ? !page.id.startsWith("@")
                    : page.cells.get(cell.id) == cell && !cell.id.startsWith("@"), "不能遗忘预设原文或失效的单元格");
            this.page = page;
            this.cell = cell;
            this.dueAt = cell == null ? page.dueAt : 0;
            this.cells = cell == null ? page.cells.size() : 1;
            int count = 0;
            if (cell != null) {
                count = page.incident(Set.of(cell.id));
            } else {
                count = page.edges.size();
                for (Page other : pages.values()) {
                    if (other == page || other.kind != Kind.DECISION) continue;
                    var matches = other.cells.values().stream().filter(c -> page.id.equals(c.ref)).toList();
                    if (matches.isEmpty()) continue;
                    require(matches.stream().noneMatch(c -> c.id.startsWith("@")), "不能遗忘预设条件");
                    references.put(other, matches);
                    count += other.incident(ids(matches));
                }
            }
            links = count;
        }
        private Notebook owner() { return Notebook.this; }
        public int cells() { return cells; }
        public int links() { return links; }
        public int references() { return references.values().stream().mapToInt(List::size).sum(); }
        public int decisions() { return references.size(); }
        public boolean reminder() { return dueAt > 0; }
    }

    public Forget previewForget(Page page, Cell cell) { return new Forget(page, cell); }

    private static Set<String> ids(List<Cell> cells) {
        var ids = new HashSet<String>();
        for (Cell c : cells) ids.add(c.id);
        return ids;
    }

    public void forget(Forget action) {
        require(action != null && action.owner() == this, "手记已切换，请重新选择");
        var now = previewForget(action.page, action.cell);
        require(now.cells == action.cells && now.links == action.links && now.dueAt == action.dueAt
                && now.references.equals(action.references), "关联内容已变化，请返回后重新确认");
        if (action.cell != null) {
            action.page.remove(action.cell.id);
            return;
        }
        // Only remove the reference cards and their incident edges. Never follow a reference
        // backwards from a deleted decision to its source, or clear an unrelated checkmark.
        now.references.forEach((other, matches) -> other.drop(ids(matches)));
        action.page.dueAt = 0;
        pages.remove(action.page.id);
    }

    public Cell reference(Page decision, Page source, int x, int y) {
        require(decision.kind == Kind.DECISION && source.kind != Kind.DECISION &&
            pages.get(decision.id) == decision && pages.get(source.id) == source, "只能引用已有的记录、定时、回忆或聆听任务");
        Cell c = decision.add(source.title, "", false, x, y);
        c.ref = source.id;
        return c;
    }

    public Page due(long now) {
        Page first = null;
        for (Page p : pages.values())
            if (p.kind == Kind.TIMER && p.dueAt > 0 && p.dueAt <= now && (first == null || p.dueAt < first.dueAt)) first = p;
        return first;
    }

    public void record(String line) {
        if (!recording || line.isBlank()) return;
        if (journal.size() >= 512) journal.removeFirst();
        journal.add(cut(line, 512));
    }

    public List<String> recall(String query) {
        String key = query.trim().toLowerCase(Locale.ROOT);
        return journal.reversed().stream().filter(t -> t.toLowerCase(Locale.ROOT).contains(key)).toList();
    }

    public static final class Page {
        public String id = UUID.randomUUID().toString();
        public Kind kind;
        public String title = "";
        public String origin = "";
        public long dueAt;
        public final Map<String,Cell> cells = new LinkedHashMap<>();
        public final List<Edge> edges = new ArrayList<>();
        public void rename(String name) {
            require(!name.isBlank() && name.length() <= 64, "任务名需 1～64 字符");
            title = name.strip();
        }
        public void remind(long now, int minutes) {
            require(kind == Kind.TIMER && minutes > 0 && minutes <= 525600, "分钟数需为 1～525600");
            dueAt = Math.addExact(now, minutes * 60_000L);
        }
        public Cell add(String text, String item, boolean todo, int x, int y) {
            require(cells.size() < MAX_CELLS, "本页已达 128 个单元格");
            Cell cell = new Cell();
            cell.edit(text, item, todo);
            cell.move(x,y);
            cells.put(cell.id, cell);
            return cell;
        }
        public void remove(String id) {
            require(!id.startsWith("@"), "不能遗忘预设条件");
            drop(Set.of(id));
        }
        private int incident(Set<String> ids) {
            return (int)edges.stream().filter(e -> ids.contains(e.from) || ids.contains(e.to)).count();
        }
        // A publisher may withdraw a fixed step independently of a reader's own edits.
        void drop(Set<String> ids) {
            cells.keySet().removeAll(ids);
            edges.removeIf(e -> ids.contains(e.from) || ids.contains(e.to));
        }
        public boolean link(String from, String to, String label) {
            require(cells.containsKey(from) && cells.containsKey(to) && !from.equals(to), "请选择两个不同的单元格");
            require(label.length() <= 24, "关系说明最多 24 字符");
            var edge = new Edge(from,to,label.strip());
            for (int i=0;i<edges.size();i++) {
                Edge old=edges.get(i);
                if (old.from.equals(from) && old.to.equals(to)) {
                    if (old.equals(edge)) return false;
                    edges.set(i,edge);
                    return true;
                }
            }
            require(edges.size() < MAX_EDGES, "本页关系已满");
            require(kind != Kind.DECISION || !reachable(to,from), "决策路径不能形成循环");
            edges.add(edge);
            return true;
        }
        private boolean reachable(String from, String to) {
            var pending = new ArrayDeque<String>();
            var seen = new HashSet<String>();
            pending.add(from);
            while (!pending.isEmpty()) {
                String id = pending.removeFirst();
                if (!seen.add(id)) continue;
                if (id.equals(to)) return true;
                for (var e : edges) if (e.from.equals(id)) pending.addLast(e.to);
            }
            return false;
        }
        public String count() {
            int checked=0,total=0;
            for (var c : cells.values()) if(c.todo) { total++; if(c.done) checked++; }
            return total==0 ? "" : checked + "/" + total;
        }
        /** Layer a directed acyclic plan left to right. Input order breaks ties deterministically. */
        public void arrange() {
            var depth = new LinkedHashMap<String,Integer>();
            for (String id : cells.keySet()) depth.put(id,0);
            if (kind == Kind.DECISION) {
                for (int i=0;i<cells.size();i++) {
                    boolean changed=false;
                    for (Edge e : edges) if (depth.get(e.to) <= depth.get(e.from)) {
                        depth.put(e.to,depth.get(e.from)+1);
                        changed=true;
                    }
                    if (!changed) break;
                }
            }
            int n = 0;
            var rows = new LinkedHashMap<Integer,Integer>();
            for (Cell cell : cells.values()) {
                int col = kind == Kind.DECISION ? depth.get(cell.id) : (n++ % 3);
                int row = rows.merge(col,1,Integer::sum)-1;
                cell.move(col*164, row*78);
            }
        }
    }

    public static final class Cell {
        public String id = UUID.randomUUID().toString();
        public String text="", item="", ref="";
        public int x,y;
        public boolean todo,done;
        public void move(int x,int y) { this.x=Math.clamp(x,-30000,30000); this.y=Math.clamp(y,-30000,30000); }
        public void edit(String content, String icon, boolean checkbox) {
            content = content.strip();
            require(content.length() <= 1024 && icon.length() <= 160 && (!content.isBlank() || !icon.isBlank()),
                    "请填写内容或选择物品");
            // Moving/relinking a card does not change the player's assertion. Only its meaning resets it.
            if (!content.equals(text) || !icon.equals(item) || checkbox != todo || !checkbox) done=false;
            text = content; item = icon; todo = checkbox;
        }
    }
    public record Edge(String from,String to,String label) {}
    public static void require(boolean ok, String message) {
        if(!ok) throw new IllegalArgumentException(message);
    }
    public static String cut(String s, int limit) {
        if (s.length() <= limit) return s;
        return s.substring(0, Character.isHighSurrogate(s.charAt(limit-1)) ? limit-1 : limit);
    }
    public void validate() {
        require(version == 1 && pages.size() <= MAX_PAGES && journal.size() <= 512, "思绪数据版本或容量异常");
        for (String line:journal) require(line!=null && line.length()<=512,"回忆记录异常");
        for (var p: pages.values()) {
            require(p.kind != null && p.id != null && !p.id.isBlank() && pages.get(p.id) == p && p.cells.size()<=MAX_CELLS &&
                    p.edges.size()<=MAX_EDGES && p.origin != null, "任务数据异常");
            p.rename(p.title);
            for(var c: p.cells.values()) {
                require(c.id!=null && !c.id.isBlank() && p.cells.get(c.id)==c && (c.ref.isEmpty() || p.kind==Kind.DECISION &&
                        pages.containsKey(c.ref) && pages.get(c.ref).kind!=Kind.DECISION), "单元格引用异常");
                c.edit(c.text,c.item,c.todo);
                c.move(c.x,c.y);
            }
            var edges = List.copyOf(p.edges);
            p.edges.clear();
            for (Edge e:edges) {
                int size=p.edges.size();
                require(p.link(e.from,e.to,e.label) && p.edges.size()>size, "重复连接");
            }
        }
    }
}
