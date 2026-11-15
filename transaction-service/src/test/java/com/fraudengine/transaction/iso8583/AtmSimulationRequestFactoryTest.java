package com.fraudengine.transaction.iso8583;

import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class AtmSimulationRequestFactoryTest {
    private static AtmSimulationRequestFactory.Scenario scenario() {
        return new AtmSimulationRequestFactory.Scenario("ATM00001", "SYN000000001",
                123456, 1000, LocalDateTime.of(2026, 11, 15, 13, 10, 25));
    }

    @Test void tc08001GeneratesDeterministicFramed0200WithExactProtocolFields() {
        byte[] first = AtmSimulationRequestFactory.framedWithdrawal(scenario());
        byte[] repeated = AtmSimulationRequestFactory.framedWithdrawal(scenario());
        assertArrayEquals(first, repeated);
        var parsed = AtmProfileCodec.decodeFrame(first);
        assertEquals("0200", parsed.mti());
        assertEquals("010000", parsed.fields().get(3));
        assertEquals("000000001000", parsed.fields().get(4));
        assertEquals("1115131025", parsed.fields().get(7));
        assertEquals("123456", parsed.fields().get(11));
        assertEquals("131025", parsed.fields().get(12));
        assertEquals("1115", parsed.fields().get(13));
        assertEquals("SYN000000001", parsed.fields().get(37));
        assertEquals("ATM00001", parsed.fields().get(41));
        assertEquals("710", parsed.fields().get(49));
        assertEquals(first.length - 2, ((first[0] & 255) << 8) | (first[1] & 255));
    }

    @Test void tc08001RejectedInvalidFixturesNeverGenerateWireMessages() {
        assertThrows(IllegalArgumentException.class, () ->
                new AtmSimulationRequestFactory.Scenario("ATM1", "SYN000000001",
                        123456, 1000, scenario().transactionTimeUtc()));
        assertThrows(IllegalArgumentException.class, () ->
                new AtmSimulationRequestFactory.Scenario("ATM00001", "BAD",
                        123456, 1000, scenario().transactionTimeUtc()));
        assertThrows(IllegalArgumentException.class, () ->
                new AtmSimulationRequestFactory.Scenario("ATM00001", "SYN000000001",
                        1000000, 1000, scenario().transactionTimeUtc()));
        assertThrows(IllegalArgumentException.class, () ->
                new AtmSimulationRequestFactory.Scenario("ATM00001", "SYN000000001",
                        123456, 0, scenario().transactionTimeUtc()));
        assertThrows(IllegalArgumentException.class, () ->
                new AtmSimulationRequestFactory.Scenario("ATM00001", "SYN000000001",
                        123456, 1000, null));
    }
}
