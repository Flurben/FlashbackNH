package com.flurben.flashbacknh.mixins.early;

import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundManager;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.flurben.flashbacknh.export.audio.AudioExport;
import com.flurben.flashbacknh.replay.ReplayHandler;

/**
 * While a video with audio is exported, sounds go into the export's mix instead of the speakers. While a replay's
 * window is in the background, new sounds are dropped.
 */
@Mixin(SoundManager.class)
public class MixinSoundManager {

    @Inject(method = "playSound", at = @At("HEAD"), cancellable = true)
    private void flashbacknh$play(ISound sound, CallbackInfo ci) {
        AudioExport a = AudioExport.get();
        if (a != null) a.play((SoundManager) (Object) this, sound);
        if (a != null || ReplayHandler.soundsMuted()) ci.cancel();
    }

    @Inject(method = "stopSound", at = @At("HEAD"))
    private void flashbacknh$stop(ISound sound, CallbackInfo ci) {
        AudioExport a = AudioExport.get();
        if (a != null) a.stop(sound);
    }

    @Inject(method = "stopAllSounds", at = @At("HEAD"))
    private void flashbacknh$stopAll(CallbackInfo ci) {
        AudioExport a = AudioExport.get();
        if (a != null) a.stopAll();
    }

    @Inject(method = "isSoundPlaying", at = @At("HEAD"), cancellable = true)
    private void flashbacknh$isPlaying(ISound sound, CallbackInfoReturnable<Boolean> cir) {
        AudioExport a = AudioExport.get();
        if (a != null) cir.setReturnValue(a.isPlaying(sound));
    }

    @Inject(method = "updateAllSounds", at = @At("HEAD"))
    private void flashbacknh$tick(CallbackInfo ci) {
        AudioExport a = AudioExport.get();
        if (a != null) a.tick((SoundManager) (Object) this);
    }
}
