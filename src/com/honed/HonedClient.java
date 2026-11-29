package com.honed;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** The edge on screen: a dark red end on the durability bar, "Edge: 85%" (armor: "Fit: 85%") and "Keen: 24" in the
 *  tooltip, and the wet whetstone's darker texture. */
final class HonedClient {
    private static final int EDGE_RED = 0xFF8B1A1A;

    private HonedClient() {
    }

    static void register(IEventBus modBus) {
        // ponytail: every item, since Melded tools only get their durability per stack; an edgeless stack costs one
        // component lookup per drawn slot. Register only damageable items if that ever shows in a profile.
        modBus.addListener(RegisterItemDecorationsEvent.class, event -> {
            for (Item item : BuiltInRegistries.ITEM) event.register(item, HonedClient::drawEdge);
        });
        // honed:wet picks the darker wet texture (models/item/whetstone.json overrides).
        modBus.addListener(FMLClientSetupEvent.class, e -> e.enqueueWork(() -> ItemProperties.register(Honed.WHETSTONE.get(),
            ResourceLocation.fromNamespaceAndPath(Honed.MOD_ID, "wet"), (stack, level, entity, seed) -> stack.has(Honed.WET.get()) ? 1 : 0)));
        // Melded rebuilds a tool's whole tooltip in its own LOWEST tooltip listener and drops every line added before
        // it. Same-priority listeners run in the order they were added, so ours goes in once every mod has loaded.
        modBus.addListener(FMLLoadCompleteEvent.class, e -> e.enqueueWork(() ->
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ItemTooltipEvent.class, HonedClient::tooltip)));
    }

    private static void tooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        Integer edge = stack.get(Honed.EDGE.get());
        if (edge != null && edge < Edge.FULL)
            event.getToolTip().add(Component.translatable(stack.is(PatchKit.PATCHABLE) ? "tooltip.honed.fit" : "tooltip.honed.edge", edge)
                .withStyle(ChatFormatting.GRAY));
        Integer keen = stack.get(Honed.KEEN.get());
        if (keen != null) event.getToolTip().add(Component.translatable("tooltip.honed.keen", keen).withStyle(ChatFormatting.WHITE));
    }

    // Same place and render type as vanilla's bar (13 x 1 px at x+2, y+13, over its black 13 x 2 backing).
    private static boolean drawEdge(GuiGraphics graphics, Font font, ItemStack stack, int x, int y) {
        Integer edge = stack.get(Honed.EDGE.get());
        if (edge == null) return false;
        int cut = Edge.barCut(edge);
        if (cut <= 0) return false;
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 200.0F);
        // Mending can mend past the edge up to full, and vanilla hides a full tool's bar: draw the backing ourselves.
        if (!stack.isBarVisible()) graphics.fill(RenderType.guiOverlay(), x + 2, y + 13, x + 15, y + 15, 0xFF000000);
        graphics.fill(RenderType.guiOverlay(), x + 15 - cut, y + 13, x + 15, y + 14, EDGE_RED);
        graphics.pose().popPose();
        return false;
    }
}
