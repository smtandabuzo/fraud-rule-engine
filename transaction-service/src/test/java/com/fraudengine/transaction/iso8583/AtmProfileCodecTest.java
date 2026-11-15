package com.fraudengine.transaction.iso8583;

import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class AtmProfileCodecTest {
    private Map<Integer, String> fields() {
        return new HashMap<>(Map.of(
                3, "010000", 4, "000000001000", 7, "1114203045",
                11, "123456", 12, "203045", 13, "1114",
                37, "ABC123456789", 41, "ATM00001", 49, "710"));
    }

    @Test void tc07001RequestAndResponseGoldenRoundTrip() {
        var request = new AtmProfileCodec.Message("0200", fields());
        assertEquals(request, AtmProfileCodec.decode(AtmProfileCodec.encode(request)));
        assertEquals(request, AtmProfileCodec.decodeFrame(AtmProfileCodec.frame(request)));
        var responseFields = fields();
        responseFields.remove(12);
        responseFields.remove(13);
        responseFields.put(39, "00");
        var response = new AtmProfileCodec.Message("0210", responseFields);
        assertEquals(response, AtmProfileCodec.decodeFrame(AtmProfileCodec.frame(response)));
        assertEquals(0, AtmProfileCodec.encode(request)[4] & 0x80);
    }

    @Test void tc07002ReversalSecondaryBitmapAndOriginalData() {
        var reversalFields = fields();
        reversalFields.put(90, "020012345611142030450000000000100000000002");
        var reversal = new AtmProfileCodec.Message("0420", reversalFields);
        assertEquals(42, reversalFields.get(90).length());
        assertNotEquals(0, AtmProfileCodec.encode(reversal)[4] & 0x80);
        assertEquals(reversal, AtmProfileCodec.decodeFrame(AtmProfileCodec.frame(reversal)));
        reversalFields.put(39, "00");
        var response = new AtmProfileCodec.Message("0430", reversalFields);
        assertEquals(response, AtmProfileCodec.decode(AtmProfileCodec.encode(response)));
    }

    @Test void tc07004RejectsUnsupportedFieldTruncationAndInvalidAmount() {
        var fields = fields();
        fields.put(2, "123456");
        assertThrows(IllegalArgumentException.class, () -> new AtmProfileCodec.Message("0200", fields));
        fields.remove(2);
        fields.put(4, "000000000000");
        assertThrows(IllegalArgumentException.class, () -> new AtmProfileCodec.Message("0200", fields));
        var valid = new AtmProfileCodec.Message("0200", fields());
        byte[] body = AtmProfileCodec.encode(valid);
        assertThrows(IllegalArgumentException.class, () -> AtmProfileCodec.decode(java.util.Arrays.copyOf(body, body.length - 1)));
        byte[] extra = java.util.Arrays.copyOf(body, body.length + 1);
        assertThrows(IllegalArgumentException.class, () -> AtmProfileCodec.decode(extra));
    }
}
