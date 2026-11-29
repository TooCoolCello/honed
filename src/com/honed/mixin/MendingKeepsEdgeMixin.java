package com.honed.mixin;

import com.honed.Honed;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Mending isn't a repair that brings the edge back (it would every few XP orbs): its mend keeps the edge the tool had.
@Mixin(ExperienceOrb.class)
public abstract class MendingKeepsEdgeMixin {
    @WrapOperation(method = "repairPlayerItems", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;setDamageValue(I)V"))
    private void honed$keepEdge(ItemStack stack, int damage, Operation<Void> original) {
        Integer edge = stack.get(Honed.EDGE.get());
        original.call(stack, damage);
        if (edge != null) stack.set(Honed.EDGE.get(), edge);
    }
}
