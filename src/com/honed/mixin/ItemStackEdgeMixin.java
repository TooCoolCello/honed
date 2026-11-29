package com.honed.mixin;

import com.honed.Honed;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Damage going down is a repair, and any repair brings the full edge back: anvil and grindstone (their output is a
// copy of the input, edge and all), Melded repair kits and planks, other mods. Every one ends in a DAMAGE set, whether
// through setDamageValue or directly. The whetstone and Mending put their edge back on afterwards (Whetstone.sharpen,
// MendingKeepsEdgeMixin).
// Damage going up wears keenness off, point for point, however the tool loses it (mining, hits, mass breaks).
@Mixin(ItemStack.class)
public abstract class ItemStackEdgeMixin {
    @Inject(method = "set(Lnet/minecraft/core/component/DataComponentType;Ljava/lang/Object;)Ljava/lang/Object;", at = @At("HEAD"))
    private void honed$restoreEdge(DataComponentType<?> type, Object value, CallbackInfoReturnable<Object> cir) {
        if (type != DataComponents.DAMAGE || !(value instanceof Integer damage) || !Honed.EDGE.isBound()) return;
        ItemStack stack = (ItemStack) (Object) this;
        int before = stack.getOrDefault(DataComponents.DAMAGE, 0);
        if (stack.has(Honed.EDGE.get()) && damage < before) stack.remove(Honed.EDGE.get());
        Integer keen = stack.get(Honed.KEEN.get());
        if (keen == null || damage <= before) return;
        if (keen > damage - before) stack.set(Honed.KEEN.get(), keen - (damage - before));
        else stack.remove(Honed.KEEN.get());
    }
}
