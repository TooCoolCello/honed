package com.honed;

import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * EMI's "Field Repair" pages for the whetstone and the patch kit: a short loop that shows the kit picked up, carried
 * onto a worn tool and right-clicked twice (the tool's bar mends and its red end grows, by the real Edge maths), with
 * the rules under it. They come up for the kit and for everything it works on. EMI finds this class by its annotation
 * and only when EMI is installed; nothing else refers to it.
 */
@EmiEntrypoint
public final class HonedEmi implements EmiPlugin {
    private static final EmiRecipeCategory CATEGORY = new EmiRecipeCategory(
        ResourceLocation.fromNamespaceAndPath(Honed.MOD_ID, "field_repair"), EmiStack.of(Honed.WHETSTONE.get()));

    @Override
    public void register(EmiRegistry registry) {
        registry.addCategory(CATEGORY);
        registry.addWorkstation(CATEGORY, EmiStack.of(Honed.WHETSTONE.get()));
        registry.addWorkstation(CATEGORY, EmiStack.of(Honed.PATCH_KIT.get()));
        registry.addRecipe(new Page("whetstone", Honed.WHETSTONE.get(), Whetstone.SHARPENABLE, Items.IRON_PICKAXE, false));
        registry.addRecipe(new Page("patch_kit", Honed.PATCH_KIT.get(), PatchKit.PATCHABLE, Items.IRON_CHESTPLATE, false));
    }

    private static final class Page implements EmiRecipe {
        private static final int WIDTH = 134, TOOL_X = 24, HOME_X = 92, SLOT_Y = 2, TEXT_Y = 26, LOOP_MS = 6000;
        private final String id;
        private final Item kit;
        private final TagKey<Item> targets;
        /** The example tool before a stroke, after one, after two. */
        private final ItemStack[] states = new ItemStack[3];

        Page(String id, Item kit, TagKey<Item> targets, Item example, boolean keen) {
            this.id = id;
            this.kit = kit;
            this.targets = targets;
            ItemStack tool = new ItemStack(example);
            tool.setDamageValue(tool.getMaxDamage() * 4 / 5);
            states[0] = tool;
            for (int i = 1; i < 3; i++) {
                ItemStack next = states[i - 1].copy();
                int edge = Edge.afterStroke(next.getOrDefault(Honed.EDGE.get(), Edge.FULL), false);
                next.setDamageValue(Edge.damageAfterStroke(next.getDamageValue(), next.getMaxDamage(), edge));
                next.set(Honed.EDGE.get(), edge); // after the repair, which takes the old edge off (ItemStackEdgeMixin)
                if (keen) next.set(Honed.KEEN.get(), Math.max(1, Edge.keenPoints(next.getMaxDamage())));
                states[i] = next;
            }
        }

        private List<FormattedCharSequence> text() {
            return Minecraft.getInstance().font.split(Component.translatable("emi.honed." + id), WIDTH);
        }

        @Override
        public EmiRecipeCategory getCategory() {
            return CATEGORY;
        }

        @Override
        public ResourceLocation getId() {
            return ResourceLocation.fromNamespaceAndPath(Honed.MOD_ID, "/field_repair/" + id);
        }

        // Listed both ways, like EMI's info pages, so the page shows for "recipes" and for "uses" of the kit.
        @Override
        public List<EmiIngredient> getInputs() {
            return List.of(EmiIngredient.of(targets), EmiStack.of(kit));
        }

        @Override
        public List<EmiStack> getOutputs() {
            return List.of(EmiStack.of(kit));
        }

        @Override
        public boolean supportsRecipeTree() {
            return false;
        }

        @Override
        public int getDisplayWidth() {
            return WIDTH;
        }

        @Override
        public int getDisplayHeight() {
            return TEXT_Y + text().size() * 10;
        }

        @Override
        public void addWidgets(WidgetHolder widgets) {
            widgets.addDrawable(0, 0, WIDTH, TEXT_Y, (g, mouseX, mouseY, delta) -> draw(g));
            List<FormattedCharSequence> lines = text();
            for (int i = 0; i < lines.size(); i++) widgets.addText(lines.get(i), 0, TEXT_Y + i * 10, 0, false);
        }

        // 0.9 s rest, 1 s carry, clicks at 2.1 s and 3.3 s, hold, 0.8 s back home.
        private void draw(GuiGraphics g) {
            Font font = Minecraft.getInstance().font;
            int t = (int) (Util.getMillis() % LOOP_MS);
            slot(g, TOOL_X);
            slot(g, HOME_X);
            ItemStack tool = states[t < 2100 ? 0 : t < 3300 ? 1 : 2];
            g.renderItem(tool, TOOL_X + 1, SLOT_Y + 1);
            g.renderItemDecorations(font, tool, TOOL_X + 1, SLOT_Y + 1);
            boolean click = t >= 2100 && t < 2400 || t >= 3300 && t < 3600;
            mouse(g, 62, SLOT_Y + 3, click);
            // The kit: at home, carried over the tool (a little down and right of it, like a held item), or on its way.
            float carried = t < 900 ? 0 : t < 1900 ? (t - 900) / 1000F : t < 5200 ? 1 : 1 - (t - 5200) / 800F;
            carried = carried * carried * (3 - 2 * carried);
            g.pose().pushPose();
            g.pose().translate(Mth.lerp(carried, HOME_X + 1, TOOL_X + 6), SLOT_Y + 1 + 5 * carried, 200);
            g.renderItem(new ItemStack(kit), 0, 0);
            g.pose().popPose();
        }

        private static void slot(GuiGraphics g, int x) {
            g.fill(x, SLOT_Y, x + 18, SLOT_Y + 18, 0xFF8B8B8B);
            g.fill(x, SLOT_Y, x + 17, SLOT_Y + 1, 0xFF373737);
            g.fill(x, SLOT_Y, x + 1, SLOT_Y + 17, 0xFF373737);
            g.fill(x + 1, SLOT_Y + 17, x + 18, SLOT_Y + 18, 0xFFFFFFFF);
            g.fill(x + 17, SLOT_Y + 1, x + 18, SLOT_Y + 18, 0xFFFFFFFF);
        }

        /** A little mouse, 9 x 12; its right button lights up for a click. */
        private static void mouse(GuiGraphics g, int x, int y, boolean click) {
            g.fill(x + 1, y, x + 8, y + 12, 0xFF373737);
            g.fill(x, y + 1, x + 9, y + 11, 0xFF373737);
            g.fill(x + 1, y + 1, x + 8, y + 11, 0xFFE0E0E0);
            g.fill(x + 4, y + 1, x + 5, y + 5, 0xFF373737);
            g.fill(x + 1, y + 5, x + 8, y + 6, 0xFF373737);
            if (click) g.fill(x + 5, y + 1, x + 8, y + 5, 0xFFFF3B3B);
        }
    }
}
