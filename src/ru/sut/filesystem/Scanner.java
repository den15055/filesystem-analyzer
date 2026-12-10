package ru.sut.filesystem;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

final class Scanner {
    private static final LinkOption NOFOLLOW = LinkOption.NOFOLLOW_LINKS;

    Entry scan(String text, BooleanSupplier cancelled, LongConsumer progress) throws IOException {
        if (text.isBlank()) throw new IOException("Укажите путь к папке.");
        Path root = Path.of(text.strip()).toAbsolutePath().normalize();
        BasicFileAttributes attrs = Files.readAttributes(root, BasicFileAttributes.class, NOFOLLOW);
        if (!attrs.isDirectory() || Allocation.reparsePoint(root))
            throw new IOException("Выберите обычную папку, а не файл или ссылку.");
        Walk visitor = new Walk(cancelled, progress);
        Files.walkFileTree(root, visitor);
        return visitor.root;
    }

    private static Entry make(Path path, Entry.Kind kind, BasicFileAttributes attrs) {
        String owner = "Нет данных";
        try {
            owner = Files.getOwner(path, NOFOLLOW).getName();
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            // Владелец является дополнительным атрибутом.
        }
        return new Entry(path, kind, attrs.creationTime(), owner);
    }

    private static final class Walk extends SimpleFileVisitor<Path> {
        final Deque<Entry> stack = new ArrayDeque<>();
        final BooleanSupplier cancelled;
        final LongConsumer progress;
        long seen;
        Entry root;

        Walk(BooleanSupplier cancelled, LongConsumer progress) {
            this.cancelled = cancelled;
            this.progress = progress;
        }

        void check() {
            if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted())
                throw new CancellationException();
            if (++seen % 256 == 0) progress.accept(seen);
        }

        @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
            check();
            if (Allocation.reparsePoint(dir) && !stack.isEmpty()) {
                Entry link = make(dir, Entry.Kind.LINK, attrs);
                link.skipped = 1;
                stack.peek().add(link);
                return FileVisitResult.SKIP_SUBTREE;
            }
            Entry entry = make(dir, Entry.Kind.DIRECTORY, attrs);
            if (stack.isEmpty()) root = entry;
            stack.push(entry);
            return FileVisitResult.CONTINUE;
        }

        @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
            check();
            if (stack.isEmpty()) throw new IOException("Путь перестал быть папкой во время анализа.");
            Entry.Kind kind = attrs.isSymbolicLink() || Allocation.reparsePoint(file) ? Entry.Kind.LINK
                    : attrs.isRegularFile() ? Entry.Kind.FILE : Entry.Kind.OTHER;
            Entry entry = make(file, kind, attrs);
            if (kind == Entry.Kind.FILE) {
                entry.logical = attrs.size();
                entry.files = 1;
                long bytes = Allocation.bytes(file);
                if (bytes < 0) entry.missing = 1;
                else entry.allocated = bytes;
            } else {
                entry.skipped = 1;
            }
            stack.peek().add(entry);
            return FileVisitResult.CONTINUE;
        }

        @Override public FileVisitResult visitFileFailed(Path file, IOException error) throws IOException {
            check();
            if (stack.isEmpty()) throw error;
            Entry failed = new Entry(file, Entry.Kind.ERROR, null, "Нет данных");
            failed.markError(errorText(error));
            stack.peek().add(failed);
            return FileVisitResult.CONTINUE;
        }

        @Override public FileVisitResult postVisitDirectory(Path dir, IOException error) {
            check();
            Entry done = stack.pop();
            if (error != null) done.markError(errorText(error));
            done.sort();
            if (!stack.isEmpty()) stack.peek().add(done);
            return FileVisitResult.CONTINUE;
        }
    }

    static String errorText(Throwable error) {
        if (error instanceof NoSuchFileException) return "Путь не найден или элемент был удалён.";
        if (error instanceof AccessDeniedException || error instanceof SecurityException) return "Нет доступа.";
        if (error instanceof InvalidPathException) return "Некорректный формат пути.";
        String message = error.getMessage();
        return message == null || message.isBlank() ? "Не удалось прочитать данные." : message;
    }
}
