package com.fraudengine.persistence.baseline;

import java.util.List;
import java.util.Objects;

/** Pure comparison only; no database access or migration authority. */
public final class BaselineClassifier {
    public enum Kind { EMPTY, HISTORICAL, CURRENT, MANAGED, UNKNOWN }
    public record Snapshot(String database, int serverVersion, boolean complete,
                           boolean historyPresent, List<String> definitions) {
        public Snapshot {
            definitions = List.copyOf(definitions).stream().sorted().toList();
        }
    }
    public record Manifest(Kind kind, List<String> definitions) {
        public Manifest {
            if (kind != Kind.EMPTY && kind != Kind.HISTORICAL && kind != Kind.CURRENT)
                throw new IllegalArgumentException("Unsupported unmanaged manifest");
            definitions = List.copyOf(definitions).stream().sorted().toList();
        }
    }
    public record Result(Kind kind, String reason) {}

    public Result classify(String expectedDatabase, Snapshot snapshot, List<Manifest> approved) {
        Objects.requireNonNull(snapshot);
        if (expectedDatabase == null || expectedDatabase.isBlank()
                || !expectedDatabase.equals(snapshot.database())
                || snapshot.serverVersion() < 160000 || snapshot.serverVersion() >= 170000
                || !snapshot.complete())
            return new Result(Kind.UNKNOWN, "Identity or catalogue completeness not verified");
        if (snapshot.historyPresent())
            return new Result(Kind.UNKNOWN, "Managed history validation not implemented");
        var matches = List.copyOf(approved).stream()
                .filter(m -> m.definitions().equals(snapshot.definitions())).toList();
        if (matches.size() != 1)
            return new Result(Kind.UNKNOWN, "No unique approved structural match");
        return new Result(matches.getFirst().kind(), "Exact approved structural match");
    }
}
