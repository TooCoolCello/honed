package com.honed;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * The whetstone's armor sister: right-click a worn armor piece with it in the inventory (or the other way round) to
 * patch it. The same edge rules as a dry whetstone stroke (Edge): each patch wears the piece's edge, shown as "Fit",
 * down a step and mends half its durability up to it, and any proper repair brings it back. No keenness and no
 * wetting. What it patches: the item tag honed:patchable.
 */
public final class PatchKit extends Item {
    static final TagKey<Item> PATCHABLE = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Honed.MOD_ID, "patchable"));

    PatchKit(Item.Properties properties) {
        super(properties);
    }

    @Override
    public boolean overrideStackedOnOther(ItemStack kit, Slot slot, ClickAction action, Player player) {
        return action == ClickAction.SECONDARY && patch(kit, slot.getItem(), player);
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack kit, ItemStack armor, Slot slot, ClickAction action, Player player, SlotAccess carried) {
        return action == ClickAction.SECONDARY && patch(kit, armor, player);
    }

    // Like Whetstone.sharpen: a piece already as sound as its next edge allows still takes the click, with no wear.
    private static boolean patch(ItemStack kit, ItemStack armor, Player player) {
        if (!armor.is(PATCHABLE)) return false;
        int edge = Edge.afterStroke(armor.getOrDefault(Honed.EDGE.get(), Edge.FULL), false);
        int damage = Edge.damageAfterStroke(armor.getDamageValue(), armor.getMaxDamage(), edge);
        if (damage >= armor.getDamageValue()) return true; // HonedClient.strokePreview says why, beside the cursor
        armor.setDamageValue(damage); // a repair, so ItemStackEdgeMixin takes the edge off here...
        armor.set(Honed.EDGE.get(), edge); // ...and the worn one goes on after
        Honed.grant(player, "patch");
        if (kit.getDamageValue() + 1 >= kit.getMaxDamage()) {
            kit.shrink(1);
            player.playSound(SoundEvents.ITEM_BREAK, 0.8F, 0.9F);
        } else {
            kit.setDamageValue(kit.getDamageValue() + 1);
        }
        player.playSound(SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.8F, 1.2F);
        if (player.level().isClientSide()) Honed.strokeFx.accept(2);
        return true;
    }

    // Its uses show as pips on the slot (HonedClient.decorate), not as the bar.
    @Override
    public boolean isBarVisible(ItemStack stack) {
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.honed.patch_kit.tooltip").withStyle(ChatFormatting.GRAY));
    }
}
