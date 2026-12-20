package com.mcspacesim.thoughts;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/** A different journal per profile and server/save. Never replace a damaged/newer file with an empty journal. */
public final class NotebookStore {
    private static final Gson JSON = new Gson();
    private static final long LIMIT = 32L << 20;
    private final Path path;
    private boolean valid;

    public NotebookStore(Path game, UUID owner, String world) {
        try {
            byte[] key = (owner + "\n" + world).getBytes(StandardCharsets.UTF_8);
            String name = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key));
            path = game.resolve("thoughts/notebooks").resolve(name+".json");
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    public Notebook load() throws IOException {
        valid=false;
        return read(Notebook.class, Notebook::new, Notebook::validate);
    }

    // The same corruption guard and atomic write policy also apply to private local overlays.
    <T> T read(Class<T> type,java.util.function.Supplier<T> empty,
               java.util.function.Consumer<T> validate) throws IOException {
        valid=false;
        T book = empty.get();
        if (!Files.notExists(path)) {
            if (!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS) || Files.size(path)>LIMIT)
                throw new IOException("Invalid journal");
            try {
                book = JSON.fromJson(Files.readString(path),type);
                validate.accept(book);
            } catch (RuntimeException bad) { throw new IOException("Invalid journal",bad); }
        }
        valid=true;
        return book;
    }

    public void save(Notebook book) throws IOException {
        write(book);
    }

    void write(Object book) throws IOException {
        if (!valid) throw new IOException("Unreadable journal protected");
        String data = JSON.toJson(book);
        if (data.getBytes(StandardCharsets.UTF_8).length>LIMIT) throw new IOException("Journal too large");
        Files.createDirectories(path.getParent());
        Path tmp = Files.createTempFile(path.getParent(),"thought-", ".tmp");
        try {
            Files.writeString(tmp,data);
            if (Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))
                Files.copy(path,path.resolveSibling(path.getFileName()+".bak"),StandardCopyOption.REPLACE_EXISTING);
            try { Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException unavailable) {
                Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);
            }
        } finally { Files.deleteIfExists(tmp); }
    }
}
