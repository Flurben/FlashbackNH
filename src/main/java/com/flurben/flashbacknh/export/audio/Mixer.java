package com.flurben.flashbacknh.export.audio;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Mixes sounds to stereo the way the game's sound engine places them: a positional sound gets quieter in a straight
 * line
 * up to its distance (16 blocks, more for louder sounds), and a mono one is panned by where it is relative to the
 * listener. Stereo sounds play as they are. Pitch changes speed and pitch together, as in the game.
 */
final class Mixer {

    /** Where the listener is and which way is its right. */
    static final class Listener {

        double x, y, z;
        double rightX = -1, rightY, rightZ;

        /** From the game's yaw and pitch in degrees, the way the game orients its sound listener. */
        void set(double x, double y, double z, float yaw, float pitch) {
            this.x = x;
            this.y = y;
            this.z = z;
            double a = Math.toRadians(yaw + 90.0);
            double p = Math.toRadians(-pitch);
            double pu = Math.toRadians(-pitch + 90.0);
            double atX = Math.cos(a) * Math.cos(p), atY = Math.sin(p), atZ = Math.sin(a) * Math.cos(p);
            double upX = Math.cos(a) * Math.cos(pu), upY = Math.sin(pu), upZ = Math.sin(a) * Math.cos(pu);
            // right = at x up
            rightX = atY * upZ - atZ * upY;
            rightY = atZ * upX - atX * upZ;
            rightZ = atX * upY - atY * upX;
        }
    }

    static final class Voice {

        final Object key;
        final SoundDecoder.Pcm pcm;
        final boolean loop;
        final boolean positional;
        double x, y, z;
        float volume;
        float pitch;
        /** Distance at which it can no longer be heard. */
        float range = 16f;
        double cursor;
        float lastLeft = Float.NaN, lastRight;

        Voice(Object key, SoundDecoder.Pcm pcm, boolean loop, boolean positional) {
            this.key = key;
            this.pcm = pcm;
            this.loop = loop;
            this.positional = positional;
        }
    }

    /** Most sounds at once; past it the oldest ones stop. */
    static final int MAX_VOICES = 512;
    private static final float CENTER = (float) Math.sqrt(0.5);

    final int rate;
    final List<Voice> voices = new ArrayList<>();

    Mixer(int rate) {
        this.rate = rate;
    }

    void add(Voice v) {
        voices.add(v);
        while (voices.size() > MAX_VOICES) voices.remove(0);
    }

    /**
     * Mixes the next {@code frames} stereo frames into {@code out} (interleaved, overwritten). Gains move smoothly from
     * the previous call's to this call's, so a moving sound or camera does not click. Returns the voices that ended.
     */
    List<Voice> render(float[] out, int frames, Listener l) {
        java.util.Arrays.fill(out, 0, frames * 2, 0f);
        List<Voice> ended = null;
        for (Iterator<Voice> it = voices.iterator(); it.hasNext();) {
            Voice v = it.next();
            if (!mix(v, out, frames, l)) {
                it.remove();
                if (ended == null) ended = new ArrayList<>();
                ended.add(v);
            }
        }
        return ended == null ? java.util.Collections.emptyList() : ended;
    }

    /** False when the voice has played to its end. */
    private boolean mix(Voice v, float[] out, int frames, Listener l) {
        SoundDecoder.Pcm pcm = v.pcm;
        if (pcm.frames == 0) return false;
        float gain = v.volume;
        float left, right;
        if (v.positional) {
            double dx = v.x - l.x, dy = v.y - l.y, dz = v.z - l.z;
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            gain *= (float) Math.max(0, Math.min(1, 1 - d / v.range));
        }
        if (pcm.channels == 2) {
            left = right = gain;
        } else if (v.positional) {
            double dx = v.x - l.x, dy = v.y - l.y, dz = v.z - l.z;
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double pan = d < 1e-6 ? 0 : (dx * l.rightX + dy * l.rightY + dz * l.rightZ) / d;
            double angle = (Math.max(-1, Math.min(1, pan)) + 1) * Math.PI / 4;
            left = gain * (float) Math.cos(angle);
            right = gain * (float) Math.sin(angle);
        } else {
            left = right = gain * CENTER;
        }
        float startLeft = Float.isNaN(v.lastLeft) ? left : v.lastLeft;
        float startRight = Float.isNaN(v.lastLeft) ? right : v.lastRight;
        v.lastLeft = left;
        v.lastRight = right;

        double step = (double) pcm.rate * v.pitch / rate;
        float[] data = pcm.data;
        int last = pcm.frames - 1;
        double cursor = v.cursor;
        for (int i = 0; i < frames; i++) {
            if (cursor > last) {
                if (!v.loop) {
                    v.cursor = cursor;
                    return false;
                }
                cursor -= pcm.frames;
            }
            int a = (int) cursor;
            float t = (float) (cursor - a);
            int b = a + 1 > last ? (v.loop ? 0 : last) : a + 1;
            float k = frames <= 1 ? 1f : (float) i / frames;
            float gl = startLeft + (left - startLeft) * k;
            float gr = startRight + (right - startRight) * k;
            if (pcm.channels == 2) {
                float sl = data[2 * a] + (data[2 * b] - data[2 * a]) * t;
                float sr = data[2 * a + 1] + (data[2 * b + 1] - data[2 * a + 1]) * t;
                out[2 * i] += sl * gl;
                out[2 * i + 1] += sr * gr;
            } else {
                float s = data[a] + (data[b] - data[a]) * t;
                out[2 * i] += s * gl;
                out[2 * i + 1] += s * gr;
            }
            cursor += step;
        }
        v.cursor = cursor;
        return v.loop || cursor <= last;
    }
}
