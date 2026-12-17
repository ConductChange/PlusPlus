package com.plusplus.util;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public final class Bytes {

    private Bytes() {
    }

    public static void writeVarInt(OutputStream out, int value) throws IOException {
        while ((value & ~0x7F) != 0) {
            out.write((value & 0x7F) | 0x80);
            value >>>= 7;
        }
        out.write(value);
    }

    public static void writeVarLong(OutputStream out, long value) throws IOException {
        while ((value & ~0x7FL) != 0) {
            out.write((int) (value & 0x7F) | 0x80);
            value >>>= 7;
        }
        out.write((int) value);
    }

    public static void writeSignedVarInt(OutputStream out, int value) throws IOException {
        writeVarInt(out, (value << 1) ^ (value >> 31));
    }

    public static void writeSignedVarLong(OutputStream out, long value) throws IOException {
        writeVarLong(out, (value << 1) ^ (value >> 63));
    }

    public static void writeLong(OutputStream out, long value) throws IOException {
        for (int shift = 56; shift >= 0; shift -= 8) {
            out.write((int) (value >>> shift));
        }
    }

    public static void writeString(OutputStream out, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        writeVarInt(out, bytes.length);
        out.write(bytes);
    }

    public static final class CorruptException extends IOException {

        public CorruptException(String message) {
            super(message);
        }
    }

    public static final class Reader {

        private final byte[] data;
        private int pos;

        public Reader(byte[] data) {
            this.data = data;
        }

        public boolean hasMore() {
            return pos < data.length;
        }

        public int readByte() throws CorruptException {
            if (pos >= data.length) {
                throw new CorruptException("Unexpected end of data");
            }
            return data[pos++] & 0xFF;
        }

        public int readVarInt() throws CorruptException {
            int result = 0;
            for (int shift = 0; shift < 35; shift += 7) {
                int b = readByte();
                if (shift == 28 && (b & 0x70) != 0) {
                    throw new CorruptException("VarInt too big");
                }
                result |= (b & 0x7F) << shift;
                if ((b & 0x80) == 0) {
                    return result;
                }
            }
            throw new CorruptException("VarInt too long");
        }

        public long readVarLong() throws CorruptException {
            long result = 0;
            for (int shift = 0; shift < 70; shift += 7) {
                int b = readByte();
                if (shift == 63 && (b & 0x7E) != 0) {
                    throw new CorruptException("VarLong too big");
                }
                result |= (long) (b & 0x7F) << shift;
                if ((b & 0x80) == 0) {
                    return result;
                }
            }
            throw new CorruptException("VarLong too long");
        }

        public int readSignedVarInt() throws CorruptException {
            int raw = readVarInt();
            return (raw >>> 1) ^ -(raw & 1);
        }

        public long readSignedVarLong() throws CorruptException {
            long raw = readVarLong();
            return (raw >>> 1) ^ -(raw & 1);
        }

        public long readLong() throws CorruptException {
            long result = 0;
            for (int i = 0; i < 8; i++) {
                result = (result << 8) | readByte();
            }
            return result;
        }

        public String readString() throws CorruptException {
            int length = readVarInt();
            if (length < 0 || length > data.length - pos) {
                throw new CorruptException("Bad string length " + length);
            }
            String value = new String(data, pos, length, StandardCharsets.UTF_8);
            pos += length;
            return value;
        }
    }
}
