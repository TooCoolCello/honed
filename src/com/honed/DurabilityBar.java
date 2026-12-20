package com.honed;

import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;

/**
 * The tooltip's durability line, drawn: "Durability 412 / 500", "Edge 85%" on the right, and a bar under it. The bar's
 * fill is the durability left; its red end is what the whetstone can no longer restore (the lost edge). While the tool
 * is keen the last of the fill is gold, as long as the keen points left (where the gold ends, keenness does), and a
 * sparkle sits by the edge label.
 * The bar is always BAR_WIDTH long, the same as Trusty's level bar (LevelBar.BAR_WIDTH there).
 * As a stroke's preview (strokeDamage >= 0): a pulsing fill up to where the stroke mends the tool, and a pulsing red
 * piece for the edge that stroke costs. Its own client component too (HonedClient registers the factory).
 * For a whetstone or patch kit (pips): "Uses 5 / 8" and one pip per use, lit while that use is left.
 */
record DurabilityBar(int damage, int maxDamage, int edge, boolean armor, int strokeDamage, int strokeEdge, int keen, boolean pips)
    implements TooltipComponent, ClientTooltipComponent {
    private static final int BAR_WIDTH = 120, GAP = 8;
    private static final int BACK = 0xFF101010, FLASH = 0xFFFF3B3B, ICON = 9;
    private static final ResourceLocation KEEN = ResourceLocation.fromNamespaceAndPath(Honed.MOD_ID, "keen");
    // Four shaded rows each, top to bottom: the empty track, the durability left, the lost edge.
    private static final int[] TRACK = {0x1E1E1E, 0x2E2E2E, 0x2E2E2E, 0x2E2E2E}, FILL = {0xF4F4F4, 0xDCDCDC, 0xBFBFBF, 0x8E8E8E},
        LOST = {0xD9534A, 0xB83227, 0x8B1A1A, 0x5E0F0F}, GOLD = {0xFFF0A0, 0xFFD84A, 0xF2B830, 0xB8801C};

    /** The bar for a stack as it is. */
    static DurabilityBar of(ItemStack stack) {
        return of(stack, -1, 0);
    }

    /** The bar for a stack with a stroke's result shown on it. */
    static DurabilityBar of(ItemStack stack, int strokeDamage, int strokeEdge) {
        return new DurabilityBar(stack.getDamageValue(), stack.getMaxDamage(), stack.getOrDefault(Honed.EDGE.get(), Edge.FULL),
            stack.is(PatchKit.PATCHABLE), strokeDamage, strokeEdge, stack.getOrDefault(Honed.KEEN.get(), 0), kit(stack));
    }

    /** A whetstone or patch kit: its durability is its uses, shown as pips (here and on the slot, HonedClient.decorate). */
    static boolean kit(ItemStack stack) {
        return stack.getItem() instanceof Whetstone || stack.getItem() instanceof PatchKit;
    }

    /** The text lines this bar stands in for; HonedClient swaps the line for the bar by these keys. */
    static final String KEY = "tooltip.honed.durability", USES_KEY = "tooltip.honed.uses";

    Component label() {
        return Component.translatable(pips ? USES_KEY : KEY, maxDamage - damage, maxDamage).withColor(0xFFFFFF);
    }

    private Component edgeLabel() {
        return edge >= Edge.FULL && strokeDamage < 0 ? Component.empty()
            : Component.translatable(armor ? "tooltip.honed.fit" : "tooltip.honed.edge", strokeDamage < 0 ? edge : strokeEdge).withColor(0xC04040);
    }

    @Override
    public int getHeight() {
        return 19;
    }

    @Override
    public int getWidth(Font font) {
        int edgeWidth = font.width(edgeLabel());
        return Math.max(BAR_WIDTH, font.width(label()) + (edgeWidth > 0 ? GAP + edgeWidth : 0) + (keen > 0 ? GAP + ICON : 0));
    }

    /** Pixels of an inner bar this wide that a share (part of whole) fills. */
    static int px(int part, int whole, int inner) {
        return whole <= 0 ? 0 : Math.clamp(Math.round(inner * part / (float) whole), 0, inner);
    }

    private static void rows(GuiGraphics g, int from, int to, int top, int[] shades, int alpha) {
        for (int row = 0; row < shades.length && to > from; row++) g.fill(from, top + row, to, top + row + 1, alpha << 24 | shades[row]);
    }

    @Override
    public void renderImage(Font font, int x, int y, GuiGraphics g) {
        int width = getWidth(font), inner = BAR_WIDTH - 2, left = x + 1, top = y + 11;
        g.drawString(font, label(), x, y, 0xFFFFFF, true);
        g.drawString(font, edgeLabel(), x + width - font.width(edgeLabel()), y, 0xFFFFFF, true);
        if (keen > 0) g.blitSprite(KEEN, x + width - font.width(edgeLabel()) - (font.width(edgeLabel()) > 0 ? 2 : 0) - ICON, y - 1, ICON, ICON);
        if (pips) {
            // The bar's length split evenly, a pixel between pips.
            for (int i = 0; i < maxDamage; i++) {
                int from = x + i * BAR_WIDTH / maxDamage, to = x + (i + 1) * BAR_WIDTH / maxDamage - 1;
                g.fill(from, y + 10, to, y + 16, BACK);
                rows(g, from + 1, to - 1, top, i < maxDamage - damage ? FILL : TRACK, 0xFF);
            }
            return;
        }
        g.fill(x, y + 10, x + BAR_WIDTH, y + 16, BACK);
        rows(g, left, left + inner, top, TRACK, 0xFF);
        int filled = px(maxDamage - damage, maxDamage, inner), kept = px(edge, Edge.FULL, inner);
        rows(g, left + kept, left + inner, top, LOST, 0xFF);
        rows(g, left, left + filled, top, FILL, 0xFF);
        if (keen > 0 && filled > 0) {
            // The keen stretch: gold, a sheen crossing it left to right, gold motes rising off it (from the clock alone).
            int from = left + Math.max(0, filled - Math.max(2, px(keen, maxDamage, inner))), to = left + filled;
            long now = Util.getMillis();
            rows(g, from, to, top, GOLD, 0xFF);
            int head = from + (int) (now % 1400 * (to - from + 10) / 1400) - 5;
            for (int row = 0; row < 4; row++) {
                int a = Math.clamp(head - row, from, to), b = Math.clamp(head - row + 4, from, to);
                if (b > a) g.fill(a, top + row, b, top + row + 1, 0xC0FFFFFF);
            }
            for (int i = 0; i < 5; i++) {
                long t = now + i * 240L;
                double age = t % 1200 / 1200.0;
                int px = from + Math.floorMod(i * 73856093 ^ (int) (t / 1200) * 19349663, to - from), py = top - 1 - (int) (age * 8);
                g.fill(px, py, px + 1, py + 1, (int) (230 * (1 - age)) << 24 | 0xFFE27A);
            }
        }
        if (strokeDamage < 0) return;
        int mended = px(maxDamage - strokeDamage, maxDamage, inner), keptAfter = px(strokeEdge, Edge.FULL, inner);
        // A slow sine pulse, 0..1 every 1.4 s.
        double pulse = 0.5 - 0.5 * Math.cos(Util.getMillis() % 1400 / 1400.0 * 2 * Math.PI);
        // Both at least a pixel wide, so a small gain or a 3-point wet stroke still shows.
        rows(g, left + filled, left + Math.max(mended, Math.min(filled + 1, inner)), top, FILL, 0x48 + (int) (pulse * 0xA0));
        if (strokeEdge < edge)
            g.fill(left + Math.min(keptAfter, kept - 1), top, left + kept, top + 4, 0x40 + (int) (pulse * 0xBF) << 24 | FLASH & 0xFFFFFF);
    }
}
