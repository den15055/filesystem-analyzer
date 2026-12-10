package ru.sut.filesystem;

import java.io.IOException;
import java.nio.file.*;
import java.util.concurrent.CancellationException;

public final class Check {
    public static void main(String[] args) throws Exception {
        Path fixture = Path.of(args[0]);
        Scanner scanner = new Scanner();
        Entry root = scanner.scan(fixture.toString(), () -> false, n -> {});
        require(root.files == 2 && root.logical == 4572, "nested logical size and file count");
        require(root.children.stream().anyMatch(x -> x.toString().equals("Подкаталог") && x.logical == 3072),
                "Cyrillic names and subtree size");
        Entry empty = scanner.scan(fixture.resolve("Подкаталог/Пусто").toString(), () -> false, n -> {});
        require(empty.files == 0 && empty.logical == 0 && empty.allocated == 0, "empty directory");
        if (Files.isSymbolicLink(fixture.resolve("Ссылка")))
            require(root.skipped == 1, "symbolic link omitted");
        expectIOException(scanner, fixture.resolve("нет папки").toString());
        expectIOException(scanner, fixture.resolve("Образец.bin").toString());
        expectIOException(scanner, " ");
        try {
            scanner.scan(fixture.toString(), () -> true, n -> {});
            throw new AssertionError("Cancellation not detected");
        } catch (CancellationException expected) { }
        System.out.println("PASS: nested size, Cyrillic, empty directory, links, validation, cancellation");
    }

    private static void expectIOException(Scanner scanner, String path) {
        try {
            scanner.scan(path, () -> false, n -> {});
            throw new AssertionError("Accepted invalid input: " + path);
        } catch (IOException expected) { }
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
