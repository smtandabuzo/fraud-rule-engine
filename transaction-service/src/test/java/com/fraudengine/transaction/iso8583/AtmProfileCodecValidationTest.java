package com.fraudengine.transaction.iso8583;

import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class AtmProfileCodecValidationTest {
    private static Map<Integer, String> requestFields() {
        return new HashMap<>(Map.of(3, "010000", 4, "000000001000", 7, "1114203045",
                11, "123456", 12, "203045", 13, "1114",
                37, "ABC123456789", 41, "ATM00001", 49, "710"));
    }

    @Test void tc07004RejectsInvalidCurrencyDateTimeProcessingCodeAndResponseShape() {
        Map<Integer, String> fields = requestFields();
        fields.put(49, "000");
        assertThrows(IllegalArgumentException.class, () -> new AtmProfileCodec.Message("0200", fields));
        fields.put(49, "710");
        fields.put(7, "1131256161");
        assertThrows(IllegalArgumentException.class, () -> new AtmProfileCodec.Message("0200", fields));
        fields.put(7, "1114203045");
        fields.put(3, "999999");
        assertThrows(IllegalArgumentException.class, () -> new AtmProfileCodec.Message("0200", fields));
        fields.put(3, "010000");
        fields.put(39, "00");
        assertThrows(IllegalArgumentException.class, () -> new AtmProfileCodec.Message("0200", fields));
        fields.remove(39);
        assertThrows(IllegalArgumentException.class, () -> new AtmProfileCodec.Message("0210", fields));
        assertThrows(IllegalArgumentException.class, () -> new AtmProfileCodec.Message("0420", fields));
        assertThrows(IllegalArgumentException.class, () -> new AtmProfileCodec.Message("9999", fields));
    }

    @Test void tc07004RejectsUnsupportedSecondaryBitsAndIncorrectLengthPrefix() {
        byte[] body = AtmProfileCodec.encode(new AtmProfileCodec.Message("0200", requestFields()));
        byte[] secondary = new byte[body.length + 8];
        System.arraycopy(body, 0, secondary, 0, 12);
        System.arraycopy(body, 12, secondary, 20, body.length - 12);
        secondary[4] |= (byte) 0x80;
        secondary[12] |= (byte) 0x80; // DE65 unsupported
        assertThrows(IllegalArgumentException.class, () -> AtmProfileCodec.decode(secondary));
        byte[] frame = AtmProfileCodec.frame(new AtmProfileCodec.Message("0200", requestFields()));
        frame[0] = 0;
        frame[1] = 1;
        assertThrows(IllegalArgumentException.class, () -> AtmProfileCodec.decodeFrame(frame));
    }

    @Test void tc07005ResponsePreservesProtocolCorrelationFields() {
        var request = new AtmProfileCodec.Message("0200", requestFields());
        var responseFields = requestFields();
        responseFields.remove(12);
        responseFields.remove(13);
        responseFields.put(39, "05");
        var response = AtmProfileCodec.decodeFrame(
                AtmProfileCodec.frame(new AtmProfileCodec.Message("0210", responseFields)));
        for (int de : new int[] {3, 4, 7, 11, 37, 41, 49})
            assertEquals(request.fields().get(de), response.fields().get(de), "DE" + de);
        assertEquals("05", response.fields().get(39));
    }
}
