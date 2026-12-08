package openmsme.fpo.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Consumer;
import java.util.function.Function;

import openmsme.fpo.domain.Registry;

/**
 * Keeps the registry in memory and on disk in one plain JSON file. Writes go to a
 * temporary file in the same directory and are renamed over the old one, so an
 * interrupted save leaves the previous good file intact. If a change is refused
 * or the save fails, memory is rolled back to what is on disk.
 */
final class Store {

    private final Path path;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private Registry book;

    private Store(Path path, Registry book) {
        this.path = path;
        this.book = book;
    }

    /** Loads the data file, or starts empty. Nothing is created until the first save. */
    static Store open(Path file) throws IOException {
        Path abs = file.toAbsolutePath().normalize();
        if (!Files.exists(abs) || Files.size(abs) == 0) {
            return new Store(abs, new Registry());
        }
        String raw = Files.readString(abs, StandardCharsets.UTF_8);
        try {
            return new Store(abs, Codec.registry(Json.parseObject(raw)));
        } catch (IllegalArgumentException e) {
            throw new IOException("the data file " + abs + " could not be read: " + e.getMessage(), e);
        }
    }

    Path path() {
        return path;
    }

    <T> T read(Function<Registry, T> fn) {
        lock.readLock().lock();
        try {
            return fn.apply(book);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Applies a change and saves it; on any failure the change is undone and the error rethrown. */
    <T> T write(Function<Registry, T> fn) throws IOException {
        lock.writeLock().lock();
        try {
            String before = Json.write(Codec.registry(book));
            try {
                T out = fn.apply(book);
                save(Json.pretty(Codec.registry(book)));
                return out;
            } catch (RuntimeException | IOException e) {
                book = Codec.registry(Json.parseObject(before));
                throw e;
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    void update(Consumer<Registry> fn) throws IOException {
        write(b -> {
            fn.accept(b);
            return null;
        });
    }

    private void save(String content) throws IOException {
        Path dir = path.getParent();
        if (dir != null) {
            Files.createDirectories(dir);
        }
        Path tmp = Files.createTempFile(dir, ".fpo-", ".tmp");
        try {
            try {
                Files.setPosixFilePermissions(tmp, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException e) {
                // Not a POSIX file system (Windows): the default permissions stand.
            }
            Files.writeString(tmp, content, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
