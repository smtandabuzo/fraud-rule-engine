package com.fraudengine.transaction.iso8583;

import org.junit.jupiter.api.Test;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

/** TC-07-006: synthetic profile diagnostics must not echo untrusted frame bytes. */
class AtmProfilePrivacyTest {
    private static AtmProfileCodec.Message request() {
        return new AtmProfileCodec.Message("0200", Map.of(
                3, "010000", 4, "000000001000", 7, "1114203045",
                11, "123456", 12, "203045", 13, "1114",
                37, "ABC123456789", 41, "ATM00001", 49, "710"));
    }

    @Test void tc07006MalformedFrameDoesNotEchoPayloadOrSensitiveIdentifiers() {
        byte[] body = AtmProfileCodec.encode(request());
        body[4] |= 0x40; // unsupported PAN bit; reject without logging or echoing bytes
        var error = assertThrows(IllegalArgumentException.class, () -> AtmProfileCodec.decode(body));
        assertFalse(error.getMessage().contains("ABC123456789"));
        assertFalse(error.getMessage().contains("ATM00001"));
        assertFalse(error.getMessage().contains("123456"));
    }

    @Test void tc07006StreamingFailureSuppressesRawPayload() {
        byte[] frame = AtmProfileCodec.frame(request());
        frame[6] |= 0x40; // bitmap byte at offset 6 (prefix + MTI)
        IOException error = assertThrows(IOException.class,
                () -> AtmProfileFraming.read(new ByteArrayInputStream(frame)));
        assertEquals("Invalid ATM profile message", error.getMessage());
        assertFalse(error.getMessage().contains("ABC123456789"));
    }

    @Test void tc07006NoPanPinOrTrackDataElementAccepted() {
        for (int de : new int[] {2, 35, 45, 52}) {
            var fields = new java.util.HashMap<>(request().fields());
            fields.put(de, "SENSITIVE");
            assertThrows(IllegalArgumentException.class,
                    () -> new AtmProfileCodec.Message("0200", fields));
        }
    }
}
