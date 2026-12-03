package com.flurben.flashbacknh.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.zip.GZIPOutputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UntrustedTest {

    @TempDir
    File tmp;

    @Test
    void pathsStayInside() throws IOException {
        File root = new File(tmp, "game");
        assertEquals(
            new File(root, "saves/World/data").getCanonicalFile(),
            Untrusted.inside(root, "saves/World/data/"));
        assertNotNull(Untrusted.inside(root, "saves/../saves/World"));
        assertNull(Untrusted.inside(root, "../other"));
        assertNull(Untrusted.inside(root, "saves/../../game2"));
        assertNull(Untrusted.inside(root, null));
    }

    @Test
    void unpackingStopsAtTheLimit() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
            gz.write(new byte[1 << 20]);
        }
        assertEquals(1 << 20, Untrusted.gunzip(out.toByteArray(), 1 << 20).length);
        assertThrows(IOException.class, () -> Untrusted.gunzip(out.toByteArray(), (1 << 20) - 1));
    }

    private static byte[] png(int w, int h) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(w, h, BufferedImage.TYPE_BYTE_BINARY), "png", out);
        return out.toByteArray();
    }

    @Test
    void hugeImagesAreRefused() throws IOException {
        assertEquals(
            320,
            Untrusted.readImage(png(320, 180))
                .getWidth());
        assertThrows(IOException.class, () -> Untrusted.readImage(png(5000, 10)));
        assertNull(Untrusted.readImage(new byte[0]));
    }
}
