package com.mcspacesim.thoughts;

import com.mcspacesim.thoughts.Thoughts.Observation;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/** Bound to one local notebook. Nothing in the queue or its receipts is sent back to the source. */
public final class ObservationNotes {
    static final int LIMIT = 512;
    private static final String ORIGIN = "thoughts:creature_observation";
    private static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,48}");
    private final Notebook book;
    private final Map<String, Observation> incoming = new LinkedHashMap<>();
    private boolean full;

    public ObservationNotes(Notebook book) { this.book = Objects.requireNonNull(book); }
    static boolean validId(String id) { return id != null && ID.matcher(id).matches(); }

    public static boolean isPage(Notebook.Page page) {
        return page.kind == Notebook.Kind.NOTE && page.fallacy == null && ORIGIN.equals(page.origin);
    }

    public void receive(Observation note) {
        if (book.observationIds.contains(note.id()) || incoming.containsKey(note.id())) return;
        if (book.observationIds.size() + incoming.size() >= LIMIT) {
            full = true;
            return;
        }
        incoming.put(note.id(), note);
    }

    public boolean pending() { return full || !incoming.isEmpty(); }

    public record Result(int added, boolean full) {}

    /** Apply between editing sessions so no undo snapshot can silently erase a new card. */
    public Result collect() {
        int added = 0;
        for (var note : incoming.values()) {
            String cellId = ORIGIN + "/" + note.id();
            // Older clients can preserve a card id even if they drop the optional receipts.
            if (book.observationIds.contains(note.id()) ||
                    book.pages.values().stream().anyMatch(p -> p.cells.containsKey(cellId))) continue;
            Notebook.Page page = destination();
            if (page == null) {
                full = true;
                break;
            }
            var cell = new Notebook.Cell();
            cell.id = cellId;
            cell.edit(note.title().strip() + " · " + note.body().strip().replaceAll("[\r\n]+", " "), "", false);
            int slot = page.cells.size();
            CanvasLayout.place(page.cells.values(), List.of(cell),
                    slot % 3 * 164 + CanvasLayout.WIDTH / 2, slot / 3 * 78 + CanvasLayout.HEIGHT / 2);
            page.cells.put(cell.id, cell);
            book.observationIds.add(note.id());
            added++;
        }
        var result = new Result(added, full);
        incoming.clear();
        full = false;
        return result;
    }

    private Notebook.Page destination() {
        int number = 1;
        for (var page : book.pages.values()) {
            if (!isPage(page)) continue;
            if (page.cells.size() < Notebook.MAX_CELLS) return page;
            number++;
        }
        if (!book.hasOrdinarySpace()) return null;
        var page = book.create(Notebook.Kind.NOTE, number == 1 ? "生物观察" : "生物观察 " + number);
        page.origin = ORIGIN;
        return page;
    }
}
