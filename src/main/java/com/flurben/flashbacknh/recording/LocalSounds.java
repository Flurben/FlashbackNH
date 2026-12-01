package com.flurben.flashbacknh.recording;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;

import com.flurben.flashbacknh.replay.ReplayHandler;

/**
 * Sounds the client makes itself for the local player. A server plays a player's own sounds to everyone else, so the
 * recording gets them from the client instead: steps, swimming, eating and drinking, the hurt sound, hitting and
 * breaking blocks.
 */
public final class LocalSounds {

    private LocalSounds() {}

    private static Recorder recorder() {
        if (ReplayHandler.isReplaying()) return null;
        return RecordingManager.INSTANCE.getCurrent();
    }

    /** A sound of an entity; only the local player's are recorded. */
    public static void entitySound(Object entity, String name, double x, double y, double z, float volume,
        float pitch) {
        if (entity != Minecraft.getMinecraft().thePlayer) return;
        Recorder r = recorder();
        if (r != null) r.localSound(name, x, y, z, volume, pitch);
    }

    /** A sound the local player's actions play, such as hitting a block. */
    public static void sound(ISound sound) {
        Recorder r = recorder();
        if (r == null || sound == null) return;
        r.localSound(
            sound.getPositionedSoundLocation()
                .toString(),
            sound.getXPosF(),
            sound.getYPosF(),
            sound.getZPosF(),
            sound.getVolume(),
            sound.getPitch());
    }

    /** A level event the local player's actions play, such as breaking a block. */
    public static void effect(int type, int x, int y, int z, int data) {
        Recorder r = recorder();
        if (r != null) r.localEffect(type, x, y, z, data);
    }
}
