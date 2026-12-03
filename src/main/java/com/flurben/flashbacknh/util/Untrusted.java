package com.flurben.flashbacknh.util;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Iterator;
import java.util.zip.GZIPInputStream;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/** Handling of what a replay file contains, which may come from somebody else. */
public final class Untrusted {

    /** Larger than any image a recording stores. */
    private static final int MAX_IMAGE_SIDE = 4096;

    private Untrusted() {}

    /** Reads an image, or returns null for none. The size is checked before the pixels take any memory. */
    public static BufferedImage readImage(byte[] data) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return null;
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                int w = reader.getWidth(0), h = reader.getHeight(0);
                if (w > MAX_IMAGE_SIDE || h > MAX_IMAGE_SIDE) {
                    throw new IOException("Image of " + w + "x" + h + " is too large");
                }
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        }
    }

    /** Unpacks gzip data, but not more than this many bytes. */
    public static byte[] gunzip(byte[] data, int limit) throws IOException {
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(data))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) {
                if (out.size() + n > limit) throw new IOException("Damaged replay: data is larger than " + limit);
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    /** The file or folder at a relative path, or null when the path leads out of the root folder. */
    public static File inside(File root, String relative) {
        if (relative == null) return null;
        try {
            File base = root.getCanonicalFile();
            File file = new File(base, relative).getCanonicalFile();
            return file.toPath()
                .startsWith(base.toPath()) ? file : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
