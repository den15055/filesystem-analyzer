package ru.sut.filesystem;

import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class Entry {
    enum Kind { DIRECTORY, FILE, LINK, OTHER, ERROR }

    final Path path;
    final Kind kind;
    final FileTime created;
    final String owner;
    final List<Entry> children = new ArrayList<>();
    long logical, allocated, files, missing, errors, skipped;
    String issue;

    Entry(Path path, Kind kind, FileTime created, String owner) {
        this.path = path;
        this.kind = kind;
        this.created = created;
        this.owner = owner;
    }

    void markError(String message) {
        errors++;
        issue = message;
    }

    void add(Entry child) {
        children.add(child);
        logical += child.logical;
        allocated += child.allocated;
        files += child.files;
        missing += child.missing;
        errors += child.errors;
        skipped += child.skipped;
    }

    void sort() {
        children.sort(Comparator.comparing((Entry e) -> e.kind != Kind.DIRECTORY)
                .thenComparing(Entry::toString, String.CASE_INSENSITIVE_ORDER));
    }

    @Override public String toString() {
        Path name = path.getFileName();
        return name == null ? path.toString() : name.toString();
    }
}
