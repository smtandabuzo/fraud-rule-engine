package com.fraudengine.persistence.baseline;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static com.fraudengine.persistence.baseline.BaselineClassifier.Kind.*;

class BaselineClassifierTest {
    private final BaselineClassifier classifier = new BaselineClassifier();
    private final List<BaselineClassifier.Manifest> manifests = List.of(
            new BaselineClassifier.Manifest(EMPTY, List.of()),
            new BaselineClassifier.Manifest(HISTORICAL, List.of("table:a")),
            new BaselineClassifier.Manifest(CURRENT, List.of("table:a", "table:b")));
    private BaselineClassifier.Kind classify(String db, int version, boolean complete,
                                             boolean history, String... definitions) {
        return classifier.classify("fraud", new BaselineClassifier.Snapshot(
                db, version, complete, history, List.of(definitions)), manifests).kind();
    }
    @Test void exactMatchesAndOrderIndependence() {
        assertEquals(EMPTY, classify("fraud",160016,true,false));
        assertEquals(HISTORICAL, classify("fraud",160016,true,false,"table:a"));
        assertEquals(CURRENT, classify("fraud",160016,true,false,"table:b","table:a"));
    }
    @Test void rejectsDriftAndUnverifiedInputs() {
        assertEquals(UNKNOWN, classify("fraud",160016,true,false,"table:b"));
        assertEquals(UNKNOWN, classify("fraud",160016,true,false,"table:a","table:c"));
        assertEquals(UNKNOWN, classify("other",160016,true,false));
        assertEquals(UNKNOWN, classify("fraud",170000,true,false));
        assertEquals(UNKNOWN, classify("fraud",160016,false,false));
        assertEquals(UNKNOWN, classify("fraud",160016,true,true));
    }
    @Test void rejectsAmbiguousManifests() {
        var snapshot = new BaselineClassifier.Snapshot("fraud",160016,true,false,List.of());
        assertEquals(UNKNOWN, classifier.classify("fraud",snapshot,List.of(
                manifests.getFirst(),manifests.getFirst())).kind());
    }
}
