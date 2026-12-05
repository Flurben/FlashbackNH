package com.flurben.flashbacknh.mixins.early;

import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.EntityLivingBase;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.flurben.flashbacknh.replay.ReplayHandler;

/**
 * Hidden armor: the armor passes of players and mobs (pass 0 helmet to 3 boots) are skipped. Checked after Cosmetic
 * Armor swapped in what it shows, so that is hidden too. Only for a slot that holds something, as other renderers use
 * these passes for other layers.
 */
@Mixin(RendererLivingEntity.class)
public abstract class MixinRendererLivingEntity {

    @Shadow
    protected abstract int shouldRenderPass(EntityLivingBase entity, int pass, float partialTicks);

    @Redirect(
        method = "doRender(Lnet/minecraft/entity/EntityLivingBase;DDDFF)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/RendererLivingEntity;shouldRenderPass(Lnet/minecraft/entity/EntityLivingBase;IF)I"))
    private int flashbacknh$hideArmor(RendererLivingEntity self, EntityLivingBase entity, int pass,
        float partialTicks) {
        ReplayHandler h = ReplayHandler.get();
        if (h != null && pass < 4 && entity.getEquipmentInSlot(4 - pass) != null && h.isArmorHidden(entity, 3 - pass))
            return -1;
        return shouldRenderPass(entity, pass, partialTicks);
    }
}
