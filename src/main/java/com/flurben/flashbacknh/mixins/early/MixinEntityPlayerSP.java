package com.flurben.flashbacknh.mixins.early;

import net.minecraft.client.entity.EntityPlayerSP;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import com.flurben.flashbacknh.recording.LocalSounds;

/** Records the sounds of the local player, which the server does not send back to it. */
@Mixin(EntityPlayerSP.class)
public class MixinEntityPlayerSP {

    @ModifyArg(
        method = "playSound",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;playSound(DDDLjava/lang/String;FFZ)V"),
        index = 3)
    private String flashbacknh$recordSound(double x, double y, double z, String name, float volume, float pitch,
        boolean distanceDelay) {
        LocalSounds.entitySound(this, name, x, y, z, volume, pitch);
        return name;
    }
}
