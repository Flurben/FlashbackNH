package com.flurben.flashbacknh.export.audio;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;

/** Writes 16-bit stereo PCM to a WAV file as it is made; the sizes in the header are filled in at the end. */
final class WavWriter implements AutoCloseable {

    private final File file;
    private final int rate;
    private final OutputStream out;
    private final byte[] bytes = new byte[8192];
    private long dataBytes;
    private boolean closed;

    WavWriter(File file, int rate) throws IOException {
        this.file = file;
        this.rate = rate;
        this.out = new BufferedOutputStream(new FileOutputStream(file), 1 << 16);
        out.write(header(0));
    }

    /** Interleaved stereo samples, -1 to 1; louder ones are clipped. */
    void write(float[] samples, int count) throws IOException {
        int i = 0;
        while (i < count) {
            int n = Math.min(count - i, bytes.length / 2);
            for (int j = 0; j < n; j++) {
                float f = samples[i + j];
                int s = f >= 1f ? 32767 : f <= -1f ? -32768 : Math.round(f * 32767f);
                bytes[2 * j] = (byte) s;
                bytes[2 * j + 1] = (byte) (s >> 8);
            }
            out.write(bytes, 0, n * 2);
            dataBytes += n * 2L;
            i += n;
        }
    }

    @Override
    public void close() throws IOException {
        if (closed) return;
        closed = true;
        out.close();
        try (RandomAccessFile raf = new RandomAccessFile(file, "rw")) {
            raf.seek(0);
            raf.write(header(dataBytes));
        }
    }

    private byte[] header(long data) {
        int size = (int) Math.min(data, 0xFFFFFFFFL - 36);
        byte[] h = new byte[44];
        put(h, 0, "RIFF");
        putInt(h, 4, 36 + size);
        put(h, 8, "WAVE");
        put(h, 12, "fmt ");
        putInt(h, 16, 16);
        putShort(h, 20, 1); // PCM
        putShort(h, 22, 2); // stereo
        putInt(h, 24, rate);
        putInt(h, 28, rate * 4);
        putShort(h, 32, 4);
        putShort(h, 34, 16);
        put(h, 36, "data");
        putInt(h, 40, size);
        return h;
    }

    private static void put(byte[] b, int off, String s) {
        for (int i = 0; i < 4; i++) b[off + i] = (byte) s.charAt(i);
    }

    private static void putInt(byte[] b, int off, int v) {
        for (int i = 0; i < 4; i++) b[off + i] = (byte) (v >>> (8 * i));
    }

    private static void putShort(byte[] b, int off, int v) {
        b[off] = (byte) v;
        b[off + 1] = (byte) (v >>> 8);
    }
}
