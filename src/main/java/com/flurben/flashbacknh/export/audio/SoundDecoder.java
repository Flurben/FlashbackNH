package com.flurben.flashbacknh.export.audio;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.util.HashMap;
import java.util.Map;

import javax.sound.sampled.AudioFormat;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

import com.flurben.flashbacknh.FlashbackNH;

import paulscode.sound.SoundBuffer;
import paulscode.sound.codecs.CodecJOrbis;

/**
 * Decodes the game's sound files into samples, with the OGG decoder the game itself plays them with. Sounds come from
 * the resource manager, so resource packs and mods' sounds are what the game would play. Each file is decoded once.
 */
final class SoundDecoder {

    /** Decoded samples: interleaved, -1 to 1. */
    static final class Pcm {

        final float[] data;
        final int channels;
        final int rate;
        final int frames;

        Pcm(float[] data, int channels, int rate) {
            this.data = data;
            this.channels = channels;
            this.rate = rate;
            this.frames = data.length / channels;
        }
    }

    private static final Pcm FAILED = new Pcm(new float[0], 1, 1);

    private final Map<ResourceLocation, Pcm> cache = new HashMap<>();

    /** The samples of a sound file, or null when it cannot be decoded. */
    Pcm get(ResourceLocation file) {
        Pcm pcm = cache.get(file);
        if (pcm == null) {
            pcm = decode(file);
            cache.put(file, pcm == null ? FAILED : pcm);
        }
        return pcm == FAILED ? null : pcm;
    }

    void clear() {
        cache.clear();
    }

    private static Pcm decode(ResourceLocation file) {
        CodecJOrbis codec = new CodecJOrbis();
        try {
            if (!codec.initialize(url(file))) {
                FlashbackNH.LOG.warn("Unable to read the sound {} for the export", file);
                return null;
            }
            SoundBuffer buffer = codec.readAll();
            if (buffer == null || buffer.audioData == null || buffer.audioFormat == null) {
                FlashbackNH.LOG.warn("Unable to decode the sound {} for the export", file);
                return null;
            }
            return toPcm(buffer.audioData, buffer.audioFormat);
        } catch (Throwable t) {
            FlashbackNH.LOG.warn("Unable to decode the sound {} for the export", file, t);
            return null;
        } finally {
            try {
                codec.cleanup();
            } catch (Throwable ignored) {}
        }
    }

    /** 16-bit samples in either byte order. */
    static Pcm toPcm(byte[] bytes, AudioFormat format) {
        int channels = Math.max(1, format.getChannels());
        if (format.getSampleSizeInBits() != 16 || channels > 2) {
            FlashbackNH.LOG.warn("Unsupported sound format for the export: {}", format);
            return null;
        }
        boolean big = format.isBigEndian();
        int n = bytes.length / 2;
        n -= n % channels;
        float[] data = new float[n];
        for (int i = 0; i < n; i++) {
            int lo = bytes[2 * i + (big ? 1 : 0)] & 0xFF;
            int hi = bytes[2 * i + (big ? 0 : 1)];
            data[i] = (short) ((hi << 8) | lo) / 32768f;
        }
        return new Pcm(data, channels, Math.max(1, Math.round(format.getSampleRate())));
    }

    private static URL url(final ResourceLocation file) throws IOException {
        URLStreamHandler handler = new URLStreamHandler() {

            @Override
            protected URLConnection openConnection(URL u) {
                return new URLConnection(u) {

                    @Override
                    public void connect() {}

                    @Override
                    public InputStream getInputStream() throws IOException {
                        return Minecraft.getMinecraft()
                            .getResourceManager()
                            .getResource(file)
                            .getInputStream();
                    }
                };
            }
        };
        return new URL(null, "flashbacknh-sound:" + file.getResourceDomain() + ":" + file.getResourcePath(), handler);
    }
}
