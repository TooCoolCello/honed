package com.honed.mixin;

import com.honed.Edge;
import com.honed.Honed;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Damage going down is a repair, and any repair brings the full edge back: anvil and grindstone (their output is a
// copy of the input, edge and all), Melded repair kits and planks, other mods. Every one ends in a DAMAGE set, whether
// through setDamageValue or directly. The whetstone and Mending put their edge back on afterwards (Whetstone.sharpen,
// MendingKeepsEdgeMixin).
// Damage going up wears keenness off, point for point, however the tool loses it (mining, hits, mass breaks).
// A new head on a Melded tool (its melded:head_material changes) is a new edge: full, and not keen.
// A change of full durability is neither: Melded (a handle or binding swap, ModularToolStats.apply) sets MAX_DAMAGE and
// then DAMAGE scaled to it. The edge is a percentage and stays; keenness is in points and is scaled the same way.
@Mixin(ItemStack.class)
public abstract class ItemStackEdgeMixin {
    @Unique
    private static final ResourceLocation HONED$MELDED_HEAD = ResourceLocation.fromNamespaceAndPath("melded", "head_material");

    /** The full durability before the last MAX_DAMAGE change, until the next DAMAGE set (0 = none). Not copied with the stack. */
    @Unique
    private int honed$oldMax;

    @Inject(method = "set(Lnet/minecraft/core/component/DataComponentType;Ljava/lang/Object;)Ljava/lang/Object;", at = @At("HEAD"))
    private void honed$restoreEdge(DataComponentType<?> type, Object value, CallbackInfoReturnable<Object> cir) {
        if (!Honed.EDGE.isBound()) return;
        ItemStack stack = (ItemStack) (Object) this;
        if (type == DataComponents.MAX_DAMAGE) {
            if (value instanceof Integer max && stack.getMaxDamage() > 0 && max != stack.getMaxDamage()) honed$oldMax = stack.getMaxDamage();
            return;
        }
        if (type != DataComponents.DAMAGE) {
            // Only a tool with an edge or keenness to lose pays for the name lookup. Melded is optional.
            if (value != null && (stack.has(Honed.EDGE.get()) || stack.has(Honed.KEEN.get())) && stack.has(type)
                && !value.equals(stack.get(type)) && HONED$MELDED_HEAD.equals(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type))) {
                stack.remove(Honed.EDGE.get());
                stack.remove(Honed.KEEN.get());
            }
            return;
        }
        if (!(value instanceof Integer damage)) return;
        int before = stack.getOrDefault(DataComponents.DAMAGE, 0);
        int oldMax = honed$oldMax;
        honed$oldMax = 0;
        if (oldMax > 0 && Edge.rescaled(before, damage, oldMax, stack.getMaxDamage())) {
            Integer points = stack.get(Honed.KEEN.get());
            if (points != null) stack.set(Honed.KEEN.get(), Edge.rescaleKeen(points, oldMax, stack.getMaxDamage()));
            return;
        }
        if (stack.has(Honed.EDGE.get()) && damage < before) stack.remove(Honed.EDGE.get());
        Integer keen = stack.get(Honed.KEEN.get());
        if (keen == null || damage <= before) return;
        if (keen > damage - before) stack.set(Honed.KEEN.get(), keen - (damage - before));
        else stack.remove(Honed.KEEN.get());
    }
}
