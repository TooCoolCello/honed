package com.honed;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * A whetstone for keeping a tool going between proper repairs: pick it up in the inventory and right-click a damaged
 * tool or weapon with it (like putting something in a bundle). Each stroke wears the tool's edge down a step and then
 * mends half its durability, but never past the edge (Edge); a broken Melded tool works again once it's mended. Each
 * stroke also wears the whetstone a point and leaves the tool keen for a while. Used on water it's wet for a few
 * strokes, which wear the edge less. What it can sharpen: the item tag honed:sharpenable.
 */
public final class Whetstone extends Item {
    private static final TagKey<Item> SHARPENABLE = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Honed.MOD_ID, "sharpenable"));

    Whetstone(Item.Properties properties) {
        super(properties);
    }

    // Carried whetstone right-clicked onto a slot. Runs on both sides with the same result, so the client's guess
    // matches what the server sends back.
    @Override
    public boolean overrideStackedOnOther(ItemStack whetstone, Slot slot, ClickAction action, Player player) {
        return action == ClickAction.SECONDARY && sharpen(whetstone, slot.getItem(), player);
    }

    // Tool carried, right-clicked onto the whetstone in a slot: the same.
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack whetstone, ItemStack tool, Slot slot, ClickAction action, Player player, SlotAccess carried) {
        return action == ClickAction.SECONDARY && sharpen(whetstone, tool, player);
    }

    // A tool that's already as sharp as its next edge allows still takes the click (no stroke, no wear): otherwise the
    // click after the last stroke that helped would swap the tool and the whetstone.
    // Trusty counts strokes with a mixin at the tool.setDamageValue call (the first one here): keep it first.
    private static boolean sharpen(ItemStack whetstone, ItemStack tool, Player player) {
        if (!tool.is(SHARPENABLE)) return false;
        int wet = whetstone.getOrDefault(Honed.WET.get(), 0);
        int edge = Edge.afterStroke(tool.getOrDefault(Honed.EDGE.get(), Edge.FULL), wet > 0);
        int damage = Edge.damageAfterStroke(tool.getDamageValue(), tool.getMaxDamage(), edge);
        if (damage >= tool.getDamageValue()) return true;
        tool.setDamageValue(damage); // a repair, so ItemStackEdgeMixin takes the edge off here...
        tool.set(Honed.EDGE.get(), edge); // ...and the worn one goes on after
        int keen = Edge.keenPoints(tool.getMaxDamage());
        if (keen > 0) tool.set(Honed.KEEN.get(), keen);
        if (wet > 1) whetstone.set(Honed.WET.get(), wet - 1);
        else whetstone.remove(Honed.WET.get());
        if (whetstone.getDamageValue() + 1 >= whetstone.getMaxDamage()) {
            whetstone.shrink(1);
            player.playSound(SoundEvents.ITEM_BREAK, 0.8F, 0.9F);
        } else {
            whetstone.setDamageValue(whetstone.getDamageValue() + 1);
        }
        player.playSound(SoundEvents.GRINDSTONE_USE, 0.5F, 1.6F);
        return true;
    }

    // Used on water, like filling a bottle: wet for the next few strokes (topped back up if it's still wet).
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack whetstone = player.getItemInHand(hand);
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        if (Edge.wetStrokes() <= 0 || hit.getType() != HitResult.Type.BLOCK || !level.mayInteract(player, hit.getBlockPos())
            || !level.getFluidState(hit.getBlockPos()).is(FluidTags.WATER)) return InteractionResultHolder.pass(whetstone);
        whetstone.set(Honed.WET.get(), Edge.wetStrokes());
        player.playSound(SoundEvents.BOTTLE_FILL, 1.0F, 1.0F);
        return InteractionResultHolder.sidedSuccess(whetstone, level.isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.honed.whetstone.tooltip").withStyle(ChatFormatting.GRAY));
        Integer wet = stack.get(Honed.WET.get());
        if (wet != null) tooltip.add(Component.translatable("item.honed.whetstone.wet", wet).withStyle(ChatFormatting.AQUA));
        else tooltip.add(Component.translatable("item.honed.whetstone.dry").withStyle(ChatFormatting.DARK_GRAY));
    }
}
