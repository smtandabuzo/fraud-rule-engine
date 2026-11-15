package com.fraudengine.transaction.iso8583;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalTime;
import java.time.MonthDay;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Synthetic ISO 8583:1987 ATM demonstration profile. NOT a general ISO 8583 codec.
 * Never log raw frames; no PAN, track, PIN or MAC fields are supported.
 */
public final class AtmProfileCodec {
    public static final int MAX_BODY_BYTES = 4096;
    private static final Set<String> MTIS = Set.of("0200", "0210", "0420", "0430");
    private static final Map<Integer, Integer> WIDTHS = Map.ofEntries(
            Map.entry(3, 6), Map.entry(4, 12), Map.entry(7, 10),
            Map.entry(11, 6), Map.entry(12, 6), Map.entry(13, 4),
            Map.entry(37, 12), Map.entry(39, 2), Map.entry(41, 8),
            Map.entry(49, 3), Map.entry(90, 42));
    private static final Set<Integer> NUMERIC = Set.of(3, 4, 7, 11, 12, 13, 49, 90);

    private AtmProfileCodec() {}

    public record Message(String mti, Map<Integer, String> fields) {
        public Message {
            if (!MTIS.contains(mti)) throw new IllegalArgumentException("Unsupported MTI");
            if (fields == null) throw new IllegalArgumentException("Fields required");
            fields = Collections.unmodifiableMap(new TreeMap<>(fields));
            validate(mti, fields);
        }
    }

    public static byte[] encode(Message message) {
        byte[] bitmap = new byte[message.fields().containsKey(90) ? 16 : 8];
        for (int de : message.fields().keySet()) {
            int index = (de - 1) / 8;
            bitmap[index] |= (byte) (0x80 >>> ((de - 1) % 8));
        }
        if (bitmap.length == 16) bitmap[0] |= (byte) 0x80;
        StringBuilder data = new StringBuilder(message.mti());
        for (Map.Entry<Integer, String> field : message.fields().entrySet()) data.append(field.getValue());
        byte[] ascii = data.toString().getBytes(StandardCharsets.US_ASCII);
        byte[] body = new byte[4 + bitmap.length + ascii.length - 4];
        System.arraycopy(ascii, 0, body, 0, 4);
        System.arraycopy(bitmap, 0, body, 4, bitmap.length);
        System.arraycopy(ascii, 4, body, 4 + bitmap.length, ascii.length - 4);
        if (body.length > MAX_BODY_BYTES) throw new IllegalArgumentException("Frame too large");
        return body;
    }

    public static Message decode(byte[] body) {
        if (body == null || body.length < 12 || body.length > MAX_BODY_BYTES)
            throw new IllegalArgumentException("Invalid body size");
        String mti = new String(body, 0, 4, StandardCharsets.US_ASCII);
        if (!MTIS.contains(mti)) throw new IllegalArgumentException("Unsupported MTI");
        int bitmapSize = (body[4] & 0x80) != 0 ? 16 : 8;
        if (body.length < 4 + bitmapSize) throw new IllegalArgumentException("Truncated bitmap");
        TreeMap<Integer, String> fields = new TreeMap<>();
        int offset = 4 + bitmapSize;
        for (int de = 2; de <= bitmapSize * 8; de++) {
            if ((body[4 + (de - 1) / 8] & (0x80 >>> ((de - 1) % 8))) == 0) continue;
            Integer width = WIDTHS.get(de);
            if (width == null) throw new IllegalArgumentException("Unsupported data element");
            if (offset + width > body.length) throw new IllegalArgumentException("Truncated field");
            for (int i = offset; i < offset + width; i++)
                if (body[i] < 0x20 || body[i] > 0x7e) throw new IllegalArgumentException("Invalid ASCII field");
            fields.put(de, new String(body, offset, width, StandardCharsets.US_ASCII));
            offset += width;
        }
        if (offset != body.length) throw new IllegalArgumentException("Trailing bytes");
        if (bitmapSize == 16 && !fields.containsKey(90))
            throw new IllegalArgumentException("Unsupported secondary bitmap");
        return new Message(mti, fields);
    }

    public static byte[] frame(Message message) {
        byte[] body = encode(message);
        return ByteBuffer.allocate(2 + body.length).putShort((short) body.length).put(body).array();
    }

    public static Message decodeFrame(byte[] frame) {
        if (frame == null || frame.length < 2) throw new IllegalArgumentException("Truncated frame");
        int length = ((frame[0] & 0xff) << 8) | (frame[1] & 0xff);
        if (length > MAX_BODY_BYTES || length != frame.length - 2)
            throw new IllegalArgumentException("Invalid frame length");
        return decode(Arrays.copyOfRange(frame, 2, frame.length));
    }

    private static void validate(String mti, Map<Integer, String> fields) {
        Set<Integer> required = Set.of(3, 4, 7, 11, 37, 41, 49);
        if (!fields.keySet().containsAll(required)) throw new IllegalArgumentException("Missing required field");
        if (mti.equals("0200") && (!fields.containsKey(12) || !fields.containsKey(13)))
            throw new IllegalArgumentException("Missing local date/time");
        if ((mti.equals("0210") || mti.equals("0430")) != fields.containsKey(39))
            throw new IllegalArgumentException("Response code mismatch");
        if ((mti.equals("0420") && !fields.containsKey(90)) || ((mti.equals("0200") || mti.equals("0210")) && fields.containsKey(90)))
            throw new IllegalArgumentException("Original data mismatch");
        if (mti.equals("0200") && !fields.get(3).equals("010000"))
            throw new IllegalArgumentException("Unsupported processing code");
        for (Map.Entry<Integer, String> field : fields.entrySet()) {
            int de = field.getKey();
            Integer width = WIDTHS.get(de);
            String value = field.getValue();
            if (width == null || value == null || value.length() != width)
                throw new IllegalArgumentException("Unsupported or invalid field length");
            for (int i = 0; i < value.length(); i++)
                if (value.charAt(i) < 0x20 || value.charAt(i) > 0x7e)
                    throw new IllegalArgumentException("Invalid field character");
            if (NUMERIC.contains(de) && !value.matches("[0-9]+"))
                throw new IllegalArgumentException("Non-numeric field");
        }
        if (Long.parseLong(fields.get(4)) <= 0) throw new IllegalArgumentException("Invalid amount");
        if (fields.get(49).equals("000")) throw new IllegalArgumentException("Invalid currency");
        try {
            String transmission = fields.get(7);
            MonthDay.of(Integer.parseInt(transmission.substring(0, 2)), Integer.parseInt(transmission.substring(2, 4)));
            LocalTime.of(Integer.parseInt(transmission.substring(4, 6)), Integer.parseInt(transmission.substring(6, 8)), Integer.parseInt(transmission.substring(8, 10)));
            if (fields.containsKey(12)) {
                String localTime = fields.get(12);
                LocalTime.of(Integer.parseInt(localTime.substring(0, 2)), Integer.parseInt(localTime.substring(2, 4)), Integer.parseInt(localTime.substring(4, 6)));
            }
            if (fields.containsKey(13)) {
                String localDate = fields.get(13);
                MonthDay.of(Integer.parseInt(localDate.substring(0, 2)), Integer.parseInt(localDate.substring(2, 4)));
            }
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("Invalid date/time", e);
        }
    }
}
