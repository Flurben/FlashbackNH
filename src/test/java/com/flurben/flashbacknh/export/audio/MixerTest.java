package com.flurben.flashbacknh.export.audio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.file.Files;

import javax.sound.sampled.AudioFormat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MixerTest {

    private static SoundDecoder.Pcm constant(int frames, int channels, int rate) {
        float[] d = new float[frames * channels];
        java.util.Arrays.fill(d, 0.5f);
        return new SoundDecoder.Pcm(d, channels, rate);
    }

    private static Mixer.Voice voice(SoundDecoder.Pcm pcm, boolean positional, double x, double y, double z) {
        Mixer.Voice v = new Mixer.Voice(new Object(), pcm, false, positional);
        v.volume = 1f;
        v.pitch = 1f;
        v.x = x;
        v.y = y;
        v.z = z;
        return v;
    }

    /** Listener at the origin facing +Z (yaw 0), so +X is on its left and -X on its right. */
    private static Mixer.Listener listener() {
        Mixer.Listener l = new Mixer.Listener();
        l.set(0, 0, 0, 0, 0);
        return l;
    }

    @Test
    void facingSouthTheRightIsWest() {
        Mixer.Listener l = listener();
        assertEquals(-1, l.rightX, 1e-9);
        assertEquals(0, l.rightY, 1e-9);
        assertEquals(0, l.rightZ, 1e-9);
    }

    @Test
    void monoSoundIsPannedToItsSide() {
        Mixer m = new Mixer(48000);
        m.add(voice(constant(48000, 1, 48000), true, -4, 0, 0));
        float[] out = new float[200];
        m.render(out, 100, listener());
        assertTrue(out[1] > 0.3f, "right " + out[1]);
        assertEquals(0f, out[0], 1e-3f);
    }

    @Test
    void soundInFrontIsCentred() {
        Mixer m = new Mixer(48000);
        m.add(voice(constant(48000, 1, 48000), true, 0, 0, 8));
        float[] out = new float[200];
        m.render(out, 100, listener());
        assertEquals(out[0], out[1], 1e-6f);
        // half way to its range: half volume, split evenly between both sides
        assertEquals(0.5f * 0.5f * (float) Math.sqrt(0.5), out[0], 1e-4f);
    }

    @Test
    void soundOutOfRangeIsSilent() {
        Mixer m = new Mixer(48000);
        m.add(voice(constant(48000, 1, 48000), true, 0, 0, 20));
        float[] out = new float[200];
        m.render(out, 100, listener());
        for (float f : out) assertEquals(0f, f, 0f);
    }

    @Test
    void louderSoundsCarryFurther() {
        Mixer m = new Mixer(48000);
        Mixer.Voice v = voice(constant(48000, 1, 48000), true, 0, 0, 20);
        v.range = 32f;
        m.add(v);
        float[] out = new float[200];
        m.render(out, 100, listener());
        assertTrue(out[0] > 0f);
    }

    @Test
    void stereoSoundIsNotPanned() {
        Mixer m = new Mixer(48000);
        m.add(voice(constant(48000, 2, 48000), true, -4, 0, 0));
        float[] out = new float[200];
        m.render(out, 100, listener());
        assertEquals(out[0], out[1], 1e-6f);
        assertEquals(0.5f * 0.75f, out[0], 1e-4f);
    }

    @Test
    void higherPitchEndsSooner() {
        Mixer m = new Mixer(48000);
        Mixer.Voice v = voice(constant(1000, 1, 48000), false, 0, 0, 0);
        v.pitch = 2f;
        m.add(v);
        float[] out = new float[2000];
        assertTrue(
            m.render(out, 400, listener())
                .isEmpty());
        assertEquals(
            1,
            m.render(out, 400, listener())
                .size());
        assertTrue(m.voices.isEmpty());
        // the second block ends after 100 frames: 1000 source frames at twice the speed
        assertTrue(out[2 * 99] != 0f);
        assertEquals(0f, out[2 * 101], 0f);
    }

    @Test
    void slowerSourceRateIsResampled() {
        Mixer m = new Mixer(48000);
        m.add(voice(constant(24000, 1, 24000), false, 0, 0, 0));
        float[] out = new float[2 * 48000];
        assertTrue(
            m.render(out, 47000, listener())
                .isEmpty());
        assertEquals(
            1,
            m.render(out, 2000, listener())
                .size());
    }

    @Test
    void loopingSoundKeepsPlaying() {
        Mixer m = new Mixer(48000);
        Mixer.Voice v = new Mixer.Voice(new Object(), constant(100, 1, 48000), true, false);
        v.volume = 1f;
        v.pitch = 1f;
        m.add(v);
        float[] out = new float[2000];
        assertTrue(
            m.render(out, 1000, listener())
                .isEmpty());
        assertTrue(out[2 * 999] != 0f);
    }

    @Test
    void gainMovesSmoothlyWhenTheSoundMoves() {
        Mixer m = new Mixer(48000);
        Mixer.Voice v = voice(constant(48000, 1, 48000), true, 0, 0, 1);
        m.add(v);
        float[] out = new float[2000];
        m.render(out, 1000, listener());
        v.z = 15;
        m.render(out, 1000, listener());
        // starts near the old gain and moves to the new one without a jump
        assertTrue(out[0] > out[2 * 999]);
        for (int i = 1; i < 1000; i++) assertTrue(Math.abs(out[2 * i] - out[2 * i - 2]) < 1e-3f);
    }

    @Test
    void decodesBothByteOrders() {
        byte[] little = { 0x00, 0x40, 0x00, (byte) 0xC0 };
        byte[] big = { 0x40, 0x00, (byte) 0xC0, 0x00 };
        SoundDecoder.Pcm a = SoundDecoder.toPcm(little, new AudioFormat(44100, 16, 1, true, false));
        SoundDecoder.Pcm b = SoundDecoder.toPcm(big, new AudioFormat(44100, 16, 1, true, true));
        assertEquals(0.5f, a.data[0], 1e-6f);
        assertEquals(-0.5f, a.data[1], 1e-6f);
        assertEquals(0.5f, b.data[0], 1e-6f);
        assertEquals(-0.5f, b.data[1], 1e-6f);
        assertEquals(44100, a.rate);
        assertEquals(2, a.frames);
    }

    @Test
    void wavHeaderHasTheSizes(@TempDir File dir) throws Exception {
        File f = new File(dir, "a.wav");
        try (WavWriter w = new WavWriter(f, 48000)) {
            w.write(new float[] { 0f, 1f, -1f, 2f }, 4);
        }
        byte[] b = Files.readAllBytes(f.toPath());
        assertEquals(44 + 8, b.length);
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            r.seek(40);
            assertEquals(8, Integer.reverseBytes(r.readInt()));
            r.seek(4);
            assertEquals(36 + 8, Integer.reverseBytes(r.readInt()));
        }
        // clipped to full scale
        assertEquals(32767, (short) ((b[47] << 8) | (b[46] & 0xFF)));
        assertEquals(-32768, (short) ((b[49] << 8) | (b[48] & 0xFF)));
        assertEquals(32767, (short) ((b[51] << 8) | (b[50] & 0xFF)));
    }
}
