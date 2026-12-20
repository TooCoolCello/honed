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
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * A whetstone for keeping a tool going between proper repairs: pick it up in the inventory and right-click a damaged
 * tool or weapon with it (like putting something in a bundle). Each stroke wears the tool's edge down a step and then
 * mends half its durability, but never past the edge (Edge); a broken Melded tool works again once it's mended. Each
 * stroke also wears the whetstone a point, and a wet one leaves the tool keen for a while. Used on water or a water cauldron, or
 * held in rain or water, it's wet for a few
 * strokes, which wear the edge less, and dries again after a couple of minutes. What it can sharpen: the item tag honed:sharpenable.
 */
public final class Whetstone extends Item {
    static final TagKey<Item> SHARPENABLE = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Honed.MOD_ID, "sharpenable"));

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
        dry(whetstone, player.level());
        int wet = whetstone.getOrDefault(Honed.WET.get(), 0);
        Edge.Stroke stroke = Head.stroke(tool, wet > 0);
        if (stroke.damage() >= tool.getDamageValue()) return true; // HonedClient.strokePreview says why, beside the cursor
        tool.setDamageValue(stroke.damage()); // a repair, so ItemStackEdgeMixin takes the edge off here...
        tool.set(Honed.EDGE.get(), stroke.edge()); // ...and the worn one goes on after
        if (stroke.keen() > 0) tool.set(Honed.KEEN.get(), stroke.keen()); // only a wet stroke leaves the tool keen (Edge.stroke)
        Honed.grant(player, "sharpen");
        if (stroke.keen() > 0) Honed.grant(player, "keen");
        if (wet > 1) whetstone.set(Honed.WET.get(), wet - 1);
        else unwet(whetstone);
        if (whetstone.getDamageValue() + 1 >= whetstone.getMaxDamage()) {
            whetstone.shrink(1);
            player.playSound(SoundEvents.ITEM_BREAK, 0.8F, 0.9F);
        } else {
            whetstone.setDamageValue(whetstone.getDamageValue() + 1);
        }
        // A dry stroke rasps high; a wet one is lower and softer, with a drip.
        float pitch = (wet > 0 ? 1.2F : 1.6F) + (player.getRandom().nextFloat() - 0.5F) * 0.15F;
        player.playSound(SoundEvents.GRINDSTONE_USE, wet > 0 ? 0.4F : 0.5F, pitch);
        if (wet > 0) player.playSound(SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, 0.6F, 1.1F);
        if (player.level().isClientSide()) Honed.strokeFx.accept(wet > 0 ? 1 : 0);
        return true;
    }

    // Used on water, like filling a bottle: wet for the next few strokes (topped back up if it's still wet).
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack whetstone = player.getItemInHand(hand);
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        if (Edge.wetStrokes() <= 0 || hit.getType() != HitResult.Type.BLOCK || !level.mayInteract(player, hit.getBlockPos())
            || !level.getFluidState(hit.getBlockPos()).is(FluidTags.WATER)) return InteractionResultHolder.pass(whetstone);
        wet(whetstone, level);
        player.playSound(SoundEvents.BOTTLE_FILL, 1.0F, 1.0F);
        return InteractionResultHolder.sidedSuccess(whetstone, level.isClientSide());
    }

    // Dipped in a water cauldron: the same, and the cauldron keeps its water.
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        if (Edge.wetStrokes() <= 0 || !level.getBlockState(context.getClickedPos()).is(Blocks.WATER_CAULDRON)) return InteractionResult.PASS;
        wet(context.getItemInHand(), level);
        if (context.getPlayer() != null) context.getPlayer().playSound(SoundEvents.BOTTLE_FILL, 1.0F, 1.0F);
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    private static void wet(ItemStack whetstone, Level level) {
        whetstone.set(Honed.WET.get(), Edge.wetStrokes());
        if (Edge.dryTicks() > 0) whetstone.set(Honed.WET_UNTIL.get(), level.getGameTime() + Edge.dryTicks());
    }

    // Wetting and drying change the stack in the hand about once a second in rain: no re-equip bob for that.
    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || !oldStack.is(newStack.getItem());
    }

    // A wet whetstone dries by itself. Checked once a second while it's carried, and before a stroke (so one left in a
    // chest is dry when it's next used). Held in a hand in rain or water, it gets and stays wet.
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide() || level.getGameTime() % 20 != 0) return;
        if (Edge.wetStrokes() > 0 && entity instanceof LivingEntity holder && (selected || holder.getOffhandItem() == stack) && holder.isInWaterOrRain())
            wet(stack, level);
        else dry(stack, level);
    }

    // honed:wet_until is the game time it's dry at: one stamp, not a countdown, so the held item doesn't bob every tick.
    private static void dry(ItemStack whetstone, Level level) {
        if (!whetstone.has(Honed.WET.get()) || Edge.dryTicks() <= 0) return;
        Long until = whetstone.get(Honed.WET_UNTIL.get());
        if (until == null) whetstone.set(Honed.WET_UNTIL.get(), level.getGameTime() + Edge.dryTicks()); // wetted before 1.4.0
        else if (level.getGameTime() >= until) unwet(whetstone);
    }

    private static void unwet(ItemStack whetstone) {
        whetstone.remove(Honed.WET.get());
        whetstone.remove(Honed.WET_UNTIL.get());
    }

    // Its uses show as pips on the slot (HonedClient.decorate), not as the bar.
    @Override
    public boolean isBarVisible(ItemStack stack) {
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.honed.whetstone.tooltip").withStyle(ChatFormatting.GRAY));
        Integer wet = stack.get(Honed.WET.get());
        if (wet != null) tooltip.add(Component.translatable("item.honed.whetstone.wet", wet).withStyle(ChatFormatting.AQUA));
        else tooltip.add(Component.translatable("item.honed.whetstone.dry").withStyle(ChatFormatting.DARK_GRAY));
    }
}
