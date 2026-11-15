package com.fraudengine.transaction.iso8583;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Bounded TCP stream framing for the synthetic ATM profile.
 * Reads one frame at a time; works with fragmented and coalesced TCP writes.
 * Callers must configure a finite socket read timeout.
 */
public final class AtmProfileFraming {
    private AtmProfileFraming() {}

    public static AtmProfileCodec.Message read(InputStream input) throws IOException {
        int high = input.read();
        if (high < 0) return null; // clean EOF between frames
        int low = input.read();
        if (low < 0) throw new EOFException("Truncated frame prefix");
        int length = (high << 8) | low;
        if (length < 12 || length > AtmProfileCodec.MAX_BODY_BYTES)
            throw new IOException("Invalid ATM frame size");
        byte[] body = input.readNBytes(length);
        if (body.length != length) throw new EOFException("Truncated ATM frame");
        try {
            return AtmProfileCodec.decode(body);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid ATM profile message", invalid);
        }
    }

    public static void write(OutputStream output, AtmProfileCodec.Message message) throws IOException {
        output.write(AtmProfileCodec.frame(message));
        output.flush();
    }
}
