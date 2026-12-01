package com.flurben.flashbacknh.export.audio;

import java.io.File;
import java.io.IOException;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.ITickableSound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.audio.SoundEventAccessorComposite;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.audio.SoundManager;
import net.minecraft.client.audio.SoundPoolEntry;
import net.minecraft.entity.Entity;
import net.minecraftforge.client.ForgeHooksClient;

import com.flurben.flashbacknh.FlashbackNH;
import com.flurben.flashbacknh.mixins.early.AccessorSoundManager;

/**
 * The sound of an export. While frames are exported, every sound the replay plays is taken from the game's sound engine
 * and mixed here instead, frame by frame, as it would sound at the camera. The result is a WAV file as long as the
 * video, which then goes into the video file.
 *
 * <p>
 * Music is left out, as it is not part of the replay. Sounds have the volume of their category in the game's Music &
 * Sounds options; the master volume does not apply, so a game muted while exporting still exports with sound.
 */
public final class AudioExport {

    public static final int RATE = 48000;

    private static AudioExport active;

    public static AudioExport get() {
        return active;
    }

    private static final class Playing {

        final Mixer.Voice voice;
        final SoundPoolEntry entry;
        final SoundCategory category;

        Playing(Mixer.Voice voice, SoundPoolEntry entry, SoundCategory category) {
            this.voice = voice;
            this.entry = entry;
            this.category = category;
        }
    }

    private final File file;
    private final int fps;
    private final WavWriter wav;
    private final Mixer mixer = new Mixer(RATE);
    private final SoundDecoder decoder = new SoundDecoder();
    private final Map<ISound, Playing> playing = new IdentityHashMap<>();
    private final Mixer.Listener listener = new Mixer.Listener();
    private float[] buffer = new float[0];
    private long frames;
    private SoundManager manager;
    private String error;
    private int sounds;
    /** How often each sound played, for the log. */
    private final Map<String, Integer> played = new java.util.TreeMap<>();

    private AudioExport(File file, int fps) throws IOException {
        this.file = file;
        this.fps = fps;
        this.wav = new WavWriter(file, RATE);
    }

    /** Starts taking sounds for an export at this frame rate, written to this WAV file. */
    public static AudioExport start(File file, int fps) throws IOException {
        if (active != null) active.abort();
        active = new AudioExport(file, fps);
        return active;
    }

    public File getFile() {
        return file;
    }

    /** Why the sound could not be made, or null. */
    public String getError() {
        return error;
    }

    // ---------------------------------------------------------------- from the sound engine

    /** Instead of the game playing a sound. */
    public void play(SoundManager manager, ISound sound) {
        this.manager = manager;
        try {
            sound = ForgeHooksClient.playSound(manager, sound);
            if (sound == null) return;
            SoundEventAccessorComposite event = manager.sndHandler.getSound(sound.getPositionedSoundLocation());
            if (event == null) return;
            SoundCategory category = event.getSoundCategory();
            if (category == SoundCategory.MUSIC) return;
            SoundPoolEntry entry = event.func_148720_g();
            if (entry == null || entry == SoundHandler.missing_sound) return;
            AccessorSoundManager acc = (AccessorSoundManager) manager;
            float volume = acc.flashbacknh$volume(sound, entry, category);
            if (volume <= 0) return;
            SoundDecoder.Pcm pcm = decoder.get(entry.getSoundPoolEntryLocation());
            if (pcm == null) return;
            boolean loop = sound.canRepeat() && sound.getRepeatDelay() == 0;
            boolean positional = sound.getAttenuationType() != ISound.AttenuationType.NONE;
            Mixer.Voice v = new Mixer.Voice(sound, pcm, loop, positional);
            v.volume = volume;
            v.pitch = acc.flashbacknh$pitch(sound, entry);
            v.range = 16f * Math.max(1f, sound.getVolume());
            v.x = sound.getXPosF();
            v.y = sound.getYPosF();
            v.z = sound.getZPosF();
            Playing old = playing.put(sound, new Playing(v, entry, category));
            if (old != null) mixer.voices.remove(old.voice);
            mixer.add(v);
            sounds++;
            played.merge(
                sound.getPositionedSoundLocation()
                    .toString(),
                1,
                Integer::sum);
        } catch (Throwable t) {
            FlashbackNH.LOG.warn("Unable to add a sound to the export", t);
        }
    }

    public void stop(ISound sound) {
        Playing p = playing.remove(sound);
        if (p != null) mixer.voices.remove(p.voice);
    }

    public void stopAll() {
        playing.clear();
        mixer.voices.clear();
    }

    public boolean isPlaying(ISound sound) {
        return playing.containsKey(sound);
    }

    /** Every game tick: sounds that move or change, such as minecarts, are updated as the game would. */
    public void tick(SoundManager manager) {
        this.manager = manager;
        AccessorSoundManager acc = (AccessorSoundManager) manager;
        for (Map.Entry<ISound, Playing> e : playing.entrySet()
            .toArray(new Map.Entry[0])) {
            if (!(e.getKey() instanceof ITickableSound)) continue;
            ITickableSound t = (ITickableSound) e.getKey();
            Playing p = e.getValue();
            try {
                t.update();
                if (t.isDonePlaying()) {
                    stop(t);
                    continue;
                }
                p.voice.volume = acc.flashbacknh$volume(t, p.entry, p.category);
                p.voice.pitch = acc.flashbacknh$pitch(t, p.entry);
                p.voice.x = t.getXPosF();
                p.voice.y = t.getYPosF();
                p.voice.z = t.getZPosF();
            } catch (Throwable ex) {
                stop(t);
            }
        }
    }

    // ---------------------------------------------------------------- from the exporter

    /** Mixes the sound of the frame just saved, heard from this entity (the camera) at this height above it. */
    public void frameSaved(Entity camera, float partialTicks, double eyeHeight) {
        if (error != null) return;
        if (camera != null) {
            double x = camera.prevPosX + (camera.posX - camera.prevPosX) * partialTicks;
            double y = camera.prevPosY + (camera.posY - camera.prevPosY) * partialTicks + eyeHeight;
            double z = camera.prevPosZ + (camera.posZ - camera.prevPosZ) * partialTicks;
            float yaw = camera.prevRotationYaw + (camera.rotationYaw - camera.prevRotationYaw) * partialTicks;
            float pitch = camera.prevRotationPitch + (camera.rotationPitch - camera.prevRotationPitch) * partialTicks;
            listener.set(x, y, z, yaw, pitch);
        }
        int n = (int) ((frames + 1) * RATE / fps - frames * RATE / fps);
        frames++;
        if (buffer.length < n * 2) buffer = new float[n * 2];
        List<Mixer.Voice> ended = mixer.render(buffer, n, listener);
        for (Mixer.Voice v : ended) {
            ISound sound = (ISound) v.key;
            Playing p = playing.get(sound);
            if (p == null || p.voice != v) continue;
            playing.remove(sound);
            // a sound that repeats after a pause comes back the way the game brings it back
            if (sound.canRepeat() && sound.getRepeatDelay() > 0 && manager != null) {
                manager.addDelayedSound(sound, sound.getRepeatDelay());
            }
        }
        try {
            wav.write(buffer, n * 2);
        } catch (IOException e) {
            error = "Unable to write the sound: " + e.getMessage();
            FlashbackNH.LOG.error("Unable to write the export's sound", e);
        }
    }

    /** Stops taking sounds and finishes the WAV file. */
    public void finish() throws IOException {
        if (active == this) active = null;
        decoder.clear();
        stopAll();
        wav.close();
        FlashbackNH.LOG.info("Export sound: {} sounds, {} frames, {}: {}", sounds, frames, file, played);
        if (error != null) throw new IOException(error);
    }

    /** Stops taking sounds and deletes the WAV file. */
    public void abort() {
        if (active == this) active = null;
        decoder.clear();
        stopAll();
        try {
            wav.close();
        } catch (IOException ignored) {}
        if (file.exists() && !file.delete()) file.deleteOnExit();
    }
}
