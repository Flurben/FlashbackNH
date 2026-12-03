package com.flurben.flashbacknh.format;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Files that are damaged or made to do harm have to fail with an IOException, not take all memory. */
class DamagedReplayTest {

    @TempDir
    File tmp;

    private static byte[] varInts(int... values) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int v : values) RecordWriter.writeVarInt(out, v);
        return out.toByteArray();
    }

    @Test
    void entriesLargerThanTheLimitAreRefused() throws IOException {
        File zip = new File(tmp, "bomb.zip");
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip))) {
            out.putNextEntry(new ZipEntry(ReplayFormat.ENTRY_META));
            byte[] block = new byte[1 << 20];
            for (int i = 0; i <= ReplayArchive.MAX_META >> 20; i++) out.write(block);
            out.closeEntry();
        }
        assertThrows(IOException.class, () -> ReplayArchive.readMeta(zip));
    }

    @Test
    void repeatOfARecordWithABadLength() throws IOException {
        for (int length : new int[] { -1, Integer.MAX_VALUE - 8 }) {
            File f = new File(tmp, "repeat" + length);
            byte[] inner = varInts(length);
            try (DataOutputStream out = new DataOutputStream(new FileOutputStream(f))) {
                out.writeInt(ReplayFormat.MAGIC);
                out.writeInt(ReplayFormat.VERSION);
                // a record at 8 whose payload, at 10, looks like a record of its own
                out.write(99);
                out.write(1 + inner.length);
                out.write(1);
                out.write(inner);
                out.write(ReplayFormat.REC_REPEAT);
                out.write(Long.BYTES);
                out.writeLong(10);
            }
            try (ReplayStream s = ReplayStream.open(f)) {
                assertThrows(IOException.class, () -> s.readTick(0, r -> {}));
            }
        }
    }

    @Test
    void tileBatchCounts() throws IOException {
        byte[][] bad = { varInts(Integer.MAX_VALUE - 8), varInts(-1), varInts(0, Integer.MAX_VALUE - 8),
            varInts(0, 1, 0, 0, Integer.MAX_VALUE - 8), varInts(1, Integer.MAX_VALUE - 8) };
        for (byte[] data : bad) assertThrows(IOException.class, () -> TileBatch.read(data, null));
    }

    @Test
    void explosionCountThatOverflows() {
        ByteBuffer b = ByteBuffer.allocate(64);
        b.put((byte) PacketChunks.EXPLOSION);
        for (int i = 0; i < 4; i++) b.putFloat(0);
        b.putInt(0x55555556);
        assertNull(PacketChunks.of(b.array()));
    }

    @Test
    void missingMarkersAreDropped() {
        assertEquals(0, ReplayMeta.fromJson("{\"markers\":[null]}").markers.size());
    }
}
