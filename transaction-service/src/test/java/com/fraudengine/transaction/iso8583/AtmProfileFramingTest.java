package com.fraudengine.transaction.iso8583;

import org.junit.jupiter.api.Test;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class AtmProfileFramingTest {
    private static AtmProfileCodec.Message request() {
        return new AtmProfileCodec.Message("0200", Map.of(
                3, "010000", 4, "000000001000", 7, "1114203045",
                11, "123456", 12, "203045", 13, "1114",
                37, "ABC123456789", 41, "ATM00001", 49, "710"));
    }

    @Test void tc07003FragmentedFrameReadsAndCoalescedFrames() throws Exception {
        var expected = request();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        AtmProfileFraming.write(output, expected);
        AtmProfileFraming.write(output, expected);
        byte[] data = output.toByteArray();
        InputStream fragmented = new ByteArrayInputStream(data) {
            @Override public synchronized int read(byte[] b, int off, int len) {
                return super.read(b, off, Math.min(len, 1));
            }
        };
        assertEquals(expected, AtmProfileFraming.read(fragmented));
        assertEquals(expected, AtmProfileFraming.read(fragmented));
        assertNull(AtmProfileFraming.read(fragmented));
    }

    @Test void tc07003RejectsTruncatedAndOversizedFrames() throws Exception {
        assertThrows(EOFException.class, () -> AtmProfileFraming.read(new ByteArrayInputStream(new byte[] {0})));
        assertThrows(IOException.class, () -> AtmProfileFraming.read(new ByteArrayInputStream(new byte[] {0x10, 0x01})));
        assertThrows(EOFException.class, () -> AtmProfileFraming.read(new ByteArrayInputStream(new byte[] {0, 12, '0'})));
        assertNull(AtmProfileFraming.read(new ByteArrayInputStream(new byte[0])));
    }

    @Test void tc07004RejectsUnsupportedBitmapAndInvalidDate() {
        byte[] valid = AtmProfileCodec.encode(request());
        byte[] unsupported = valid.clone();
        unsupported[4] |= 0x40; // DE2 (PAN) is explicitly unsupported
        assertThrows(IllegalArgumentException.class, () -> AtmProfileCodec.decode(unsupported));
        var fields = new java.util.HashMap<>(request().fields());
        fields.put(7, "1332203045");
        assertThrows(IllegalArgumentException.class, () -> new AtmProfileCodec.Message("0200", fields));
    }
}
