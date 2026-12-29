package com.mcspacesim.thoughts;

import com.mcspacesim.thoughts.Notebook.Cell;
import com.mcspacesim.thoughts.Notebook.Edge;
import com.mcspacesim.thoughts.Notebook.Page;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import static com.mcspacesim.thoughts.Notebook.require;

/** Owned by one open screen. Never serialize the clipboard or history with a notebook. */
public final class CanvasEdits {
    private static final int LIMIT = 50;
    private final ArrayDeque<History> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private Page page;
    private Fragment clipboard;
    private Cut cut;
    private record Fragment(List<Card> cards, List<Edge> edges) {}
    private record Cut(Notebook book, Page source, Snapshot before, long externalLinks) {}
    private record History(Snapshot here, Transfer transfer) {}
    // A cross-page paste owns both halves of a single undo entry on the destination.
    private record Transfer(Cut cut, Snapshot after) {
        void step(boolean forward) {
            verifySource(cut, forward ? cut.before : after);
            (forward ? after : cut.before).restore(cut.source);
        }
    }
    private static void verifySource(Cut cut, Snapshot expected) {
        require(cut.book.pages.get(cut.source.id) == cut.source
                && expected.equals(new Snapshot(cut.source, List.of())), "原页已变化，请重新选择");
    }

    // Server prompts stay on the live desk. History needs just their position and checkmark.
    private record Card(String id, String text, String item, String ref, boolean todo, boolean done, int x, int y) {
        Card(Cell c) {
            this(c.id, c.id.startsWith("@") ? "" : c.text, c.item, c.ref, c.todo, c.done, c.x, c.y);
        }
        Cell restore(Page page) {
            Cell c = page.cells.get(id);
            if (c == null) {
                require(!id.startsWith("@"), "预设已更新");
                c = new Cell();
                c.id = id;
            }
            if (!id.startsWith("@")) {
                c.text = text; c.item = item; c.ref = ref; c.todo = todo;
            }
            c.done = done;
            c.move(x, y);
            return c;
        }
    }

    private record Snapshot(List<Card> cells, List<Edge> edges, List<String> selection) {
        Snapshot(Page page, Collection<Cell> selected) {
            this(page.cells.values().stream().map(Card::new).toList(), List.copyOf(page.edges),
                    selected.stream().map(c -> c.id).toList());
        }
        List<Cell> restore(Page page) {
            var restored = cells.stream().map(c -> c.restore(page)).toList();
            page.cells.clear();
            for (var c : restored) page.cells.put(c.id, c);
            page.edges.clear();
            page.edges.addAll(edges);
            return selection.stream().map(page.cells::get).toList();
        }
    }

    public void open(Page next) {
        page = next;
        undo.clear();
        redo.clear();
    }
    public void clear() {
        open(null);
        clipboard = null; cut = null;
    }
    public boolean canPaste() { return clipboard != null; }
    public boolean cutting() { return cut != null; }
    public boolean movingAcrossPages() { return cutting() && cut.source != page; }
    public int cutCount() { return cutting() ? clipboard.cards.size() : 0; }
    public long externalLinks() { return cutting() ? cut.externalLinks : 0; }
    public void cancelCut() {
        if (cutting()) { clipboard = null; cut = null; }
    }
    public boolean canStep(boolean forward) { return !(forward ? redo : undo).isEmpty(); }
    private static List<Cell> single(Cell cell) { return cell == null ? List.of() : List.of(cell); }
    public void edit(Cell selected, Runnable change) { edit(single(selected), change); }
    public void edit(Collection<Cell> selected, Runnable change) {
        var before = new Snapshot(page, selected);
        change.run();
        if (before.equals(new Snapshot(page, selected))) return;
        remember(before, null);
    }
    private void remember(Snapshot before, Transfer transfer) {
        if (undo.size() == LIMIT) undo.removeFirst();
        undo.addLast(new History(before, transfer));
        redo.clear();
    }
    public Cell step(Cell selected, boolean forward) {
        var restored = step(single(selected), forward);
        return restored.isEmpty() ? null : restored.getFirst();
    }
    public List<Cell> step(Collection<Cell> selected, boolean forward) {
        var from = forward ? redo : undo;
        require(!from.isEmpty(), forward ? "没有可重做的操作" : "没有可撤销的操作");
        var entry = from.getLast();
        var inverse = new History(new Snapshot(page, selected), entry.transfer);
        if (entry.transfer != null) entry.transfer.step(forward);
        var restored = entry.here.restore(page);
        from.removeLast();
        (forward ? undo : redo).addLast(inverse);
        return restored;
    }
    public void copy(Cell selected) { copy(single(selected)); }
    public void copy(Collection<Cell> selected) {
        require(!selected.isEmpty() && page != null, "请先选择单元格");
        for (Cell c : selected) {
            require(page.cells.get(c.id) == c, "选区已失效");
            require(!c.id.startsWith("@"), "不能复制或剪切预设原文，请重新框选");
        }
        // Page order is also the drawing order for overlapping cards. Never retain live objects.
        var cards = page.cells.values().stream().filter(selected::contains).map(Card::new).toList();
        var edges = page.edges.stream().filter(e -> selected.contains(page.cells.get(e.from()))
                && selected.contains(page.cells.get(e.to()))).toList();
        clipboard = new Fragment(cards, edges);
        cut = null;
    }
    public void cut(Notebook book, Collection<Cell> selected) {
        require(page != null && book.pages.get(page.id) == page, "手记已切换");
        copy(selected);
        long outside = page.edges.stream().filter(e -> selected.contains(page.cells.get(e.from()))
                != selected.contains(page.cells.get(e.to()))).count();
        cut = new Cut(book, page, new Snapshot(page, List.of()), outside);
    }
    public Cell paste(Notebook book) {
        return paste(book, 0, 0).getFirst();
    }
    public List<Cell> paste(Notebook book, int centerX, int centerY) {
        return paste(book, centerX, centerY, List.of());
    }
    public List<Cell> paste(Notebook book, int centerX, int centerY, Collection<Cell> selected) {
        require(clipboard != null, "请先复制或剪切单元格");
        require(page != null && book.pages.get(page.id) == page, "手记已切换");
        if (cutting()) {
            require(cut.book == book, "手记已切换");
            verifySource(cut, cut.before);
        }
        boolean inPlace = cutting() && cut.source == page;
        if (!inPlace) {
            require(page.cells.size() + clipboard.cards.size() <= Notebook.MAX_CELLS, "粘贴后将超过 128 格");
            require(page.edges.size() + clipboard.edges.size() <= Notebook.MAX_EDGES, "粘贴后将超过 384 条连线");
        }
        // Build an isolated fragment first. A missing reference or a cycle in a decision
        // must reject the entire paste without adding any cards to the live page.
        var staged = new Page();
        staged.kind = page.kind;
        var ids = new HashMap<String, String>();
        for (var card : clipboard.cards) {
            if (!card.ref.isEmpty()) {
                Page source = book.pages.get(card.ref);
                require(page.kind == Notebook.Kind.DECISION && source != null && source.kind != Notebook.Kind.DECISION,
                        "引用卡只能粘贴到决策树，且原任务必须存在");
            }
            Cell c;
            if (cutting()) {
                require(inPlace || !page.cells.containsKey(card.id), "目标页已有相同单元格");
                c = card.restore(staged);
                staged.cells.put(c.id, c);
            } else {
                c = staged.add(card.text, card.item, card.todo, card.x, card.y);
                c.ref = card.ref;
            }
            ids.put(card.id, c.id);
        }
        for (Edge edge : clipboard.edges) staged.link(ids.get(edge.from()), ids.get(edge.to()), edge.label());
        var existing = inPlace ? page.cells.values().stream().filter(c -> !ids.containsKey(c.id)).toList()
                : page.cells.values();
        CanvasLayout.place(existing, staged.cells.values(), centerX, centerY);
        if (inPlace) {
            var moved = staged.cells.values().stream().map(c -> page.cells.get(c.id)).toList();
            edit(selected, () -> staged.cells.forEach((id, c) -> page.cells.get(id).move(c.x, c.y)));
            cancelCut();
            return moved;
        }
        var before = new Snapshot(page, selected);
        Transfer transfer = null;
        if (cutting()) {
            cut.source.drop(ids.keySet());
            transfer = new Transfer(cut, new Snapshot(cut.source, List.of()));
            cancelCut();
        }
        page.cells.putAll(staged.cells);
        page.edges.addAll(staged.edges);
        remember(before, transfer);
        return List.copyOf(staged.cells.values());
    }
}
