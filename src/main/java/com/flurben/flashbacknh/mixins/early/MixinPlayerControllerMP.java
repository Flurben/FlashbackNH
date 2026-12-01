package com.flurben.flashbacknh.mixins.early;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.stats.StatFileWriter;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.flurben.flashbacknh.recording.LocalSounds;
import com.flurben.flashbacknh.replay.CameraEntity;
import com.flurben.flashbacknh.replay.ReplayHandler;

/** In a replay the client player is the free camera. */
@Mixin(PlayerControllerMP.class)
public class MixinPlayerControllerMP {

    @Shadow
    @Final
    private Minecraft mc;

    @Shadow
    @Final
    private NetHandlerPlayClient netClientHandler;

    @Inject(method = "func_147493_a", at = @At("HEAD"), cancellable = true)
    private void flashbacknh$createCamera(World world, StatFileWriter stats,
        CallbackInfoReturnable<EntityClientPlayerMP> cir) {
        if (ReplayHandler.isReplaying()) {
            cir.setReturnValue(new CameraEntity(mc, world, netClientHandler, stats));
        }
    }

    /** The sound and particles of a block the local player breaks, which the server sends only to others. */
    @ModifyArg(
        method = "onPlayerDestroyBlock",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/WorldClient;playAuxSFX(IIIII)V"),
        index = 4)
    private int flashbacknh$recordBreak(int type, int x, int y, int z, int data) {
        LocalSounds.effect(type, x, y, z, data);
        return data;
    }

    /** The sound of hitting a block, which only the client plays. */
    @ModifyArg(
        method = "onPlayerDamageBlock",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/audio/SoundHandler;playSound(Lnet/minecraft/client/audio/ISound;)V"))
    private ISound flashbacknh$recordHit(ISound sound) {
        LocalSounds.sound(sound);
        return sound;
    }

    /** Vanilla turns a new player around; the camera keeps its view when the world resets. */
    @Inject(method = "flipPlayer", at = @At("HEAD"), cancellable = true)
    private void flashbacknh$keepCameraRotation(EntityPlayer player, CallbackInfo ci) {
        if (ReplayHandler.isReplaying()) ci.cancel();
    }
}
