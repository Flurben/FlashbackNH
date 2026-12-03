package com.flurben.flashbacknh.mixins.early;

import net.minecraft.client.renderer.ItemRenderer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.flurben.flashbacknh.replay.ReplayHandler;

/** The replay camera has no hand. With shaders, Angelica draws it without the event that hides it otherwise. */
@Mixin(ItemRenderer.class)
public class MixinItemRenderer {

    @Inject(method = "renderItemInFirstPerson", at = @At("HEAD"), cancellable = true)
    private void flashbacknh$noHand(float partialTicks, CallbackInfo ci) {
        if (ReplayHandler.isReplaying()) ci.cancel();
    }
}
