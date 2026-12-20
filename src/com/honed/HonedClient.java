package com.honed;

import com.mojang.datafixers.util.Either;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** The edge on screen: a dark red end on the durability bar and a sparkle on a keen tool's slot, a drawn durability bar
 *  (DurabilityBar) and "Keen: 24" in the tooltip, a stroke's preview in the tool's own tooltip, a stroke's sparks and
 *  shine, and the wet and damp whetstone textures. */
final class HonedClient {
    private static final int EDGE_RED = 0xFF8B1A1A;
    /** A wet whetstone looks damp for its last this many ticks before it's dry. */
    private static final int DAMP_TICKS = 600;

    private HonedClient() {
    }

    static void register(IEventBus modBus) {
        // ponytail: every item, since Melded tools only get their durability per stack; an edgeless stack costs two
        // component lookups per drawn slot. Register only damageable items if that ever shows in a profile.
        modBus.addListener(RegisterItemDecorationsEvent.class, event -> {
            for (Item item : BuiltInRegistries.ITEM) event.register(item, HonedClient::decorate);
        });
        // honed:wet picks the texture: 1 wet, 0.5 damp (models/item/whetstone.json overrides).
        modBus.addListener(FMLClientSetupEvent.class, e -> e.enqueueWork(() -> ItemProperties.register(Honed.WHETSTONE.get(),
            ResourceLocation.fromNamespaceAndPath(Honed.MOD_ID, "wet"), (stack, level, entity, seed) -> wetness(stack))));
        // Melded rebuilds a tool's whole tooltip in its own LOWEST tooltip listener and drops every line added before
        // it. Same-priority listeners run in the order they were added, so ours goes in once every mod has loaded.
        modBus.addListener(FMLLoadCompleteEvent.class, e -> e.enqueueWork(() ->
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ItemTooltipEvent.class, HonedClient::tooltip)));
        modBus.addListener(RegisterClientTooltipComponentFactoriesEvent.class, e -> e.register(DurabilityBar.class, bar -> bar));
        NeoForge.EVENT_BUS.addListener(RenderTooltipEvent.GatherComponents.class, HonedClient::bar);
        NeoForge.EVENT_BUS.addListener(ContainerScreenEvent.Render.Foreground.class, HonedClient::foreground);
        Honed.strokeFx = HonedClient::strokeFx;
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> drips());
    }

    /** Water drops falling off a wet (not damp) whetstone in any nearby player's hand: one drop per hand in each
     *  second-long window, at a hashed tick 5-14 into it, so 0.55-1.45 s apart with no state kept. Vanilla's Particles
     *  setting thins or drops them (LevelRenderer), and so does its 32-block cutoff. */
    private static void drips() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        long time = mc.level.getGameTime();
        for (Player player : mc.level.players()) {
            if (player.isInvisible()) continue;
            for (InteractionHand hand : InteractionHand.values()) {
                ItemStack stack = player.getItemInHand(hand);
                if (!stack.is(Honed.WHETSTONE.get()) || wetness(stack) < 1) continue;
                long key = player.getId() * 2L + hand.ordinal(), t = time + key * 7;
                if (t % 20 != 5 + Math.floorMod(Mth.murmurHash3Mixer((int) (t / 20) * 31 + (int) key), 10)) continue;
                HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
                double side = arm == HumanoidArm.RIGHT ? 1 : -1;
                Vec3 at;
                if (player == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson()) {
                    // Just in front of and below the camera on the hand's side, where the held item is on screen.
                    Vec3 forward = player.getViewVector(1), up = player.getUpVector(1);
                    at = player.getEyePosition().add(forward.scale(0.7)).add(forward.cross(up).scale(0.35 * side)).add(up.scale(-0.25));
                } else {
                    // The hand off the body's turn: a little forward of the shoulder line, at about hip height.
                    float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
                    double sin = Mth.sin(yaw), cos = Mth.cos(yaw);
                    at = player.position().add(-sin * 0.3 - cos * 0.37 * side, player.getBbHeight() * 0.42, cos * 0.3 - sin * 0.37 * side);
                }
                mc.level.addParticle(ParticleTypes.FALLING_WATER, at.x, at.y, at.z, 0, 0, 0);
            }
        }
    }

    private static float wetness(ItemStack stack) {
        if (!stack.has(Honed.WET.get())) return 0;
        Long until = stack.get(Honed.WET_UNTIL.get());
        Level level = Minecraft.getInstance().level;
        return until != null && level != null && until - level.getGameTime() <= DAMP_TICKS ? 0.5F : 1;
    }

    /** The stroke a right-click would make now, while strokePreview draws its target's tooltip. */
    private record Preview(ItemStack target, int damage, int edge, boolean helps, boolean whetstone) {
    }

    private static Preview preview;

    private static void tooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        Integer edge = stack.get(Honed.EDGE.get());
        Preview p = preview != null && preview.target == stack ? preview : null;
        // The durability line: bar() swaps it for the drawn bar. Vanilla's own (F3+H) would only repeat it.
        if (stack.isDamageableItem() && (stack.isDamaged() || edge != null && edge < Edge.FULL || DurabilityBar.kit(stack))) {
            event.getToolTip().removeIf(line -> line.getContents() instanceof TranslatableContents t && t.getKey().equals("item.durability"));
            // Under the name, or under Trusty's level line when that is there (either mod's listener may run first).
            List<Component> lines = event.getToolTip();
            int at = Math.min(1, lines.size());
            for (int i = 0; i < lines.size(); i++)
                if (lines.get(i).getContents() instanceof TranslatableContents t && t.getKey().equals("tooltip.trusty.level")) at = i + 1;
            lines.add(at, DurabilityBar.of(stack).label());
        }
        boolean patchable = stack.is(PatchKit.PATCHABLE);
        if (p != null) {
            // What the right-click would do, as the tooltip's last line.
            event.getToolTip().add(p.helps
                ? Component.translatable(p.whetstone ? "tooltip.honed.sharpen_preview" : "tooltip.honed.patch_preview").withStyle(ChatFormatting.GRAY)
                : Component.translatable(p.whetstone ? "message.honed.too_sharp" : "message.honed.too_sound", p.edge).withStyle(ChatFormatting.RED));
        } else if (stack.isDamaged() && (patchable || stack.is(Whetstone.SHARPENABLE))) {
            // A damaged tool the whetstone (or armor the patch kit) can't help yet: say from where it can. ponytail: the
            // dry whetstone's step; a wet one works a little sooner (3 points instead of 5).
            int next = Edge.afterStroke(edge == null ? Edge.FULL : edge, false);
            if (Edge.damageAfterStroke(stack.getDamageValue(), stack.getMaxDamage(), next) >= stack.getDamageValue())
                event.getToolTip().add(Component.translatable(patchable ? "tooltip.honed.patch_below" : "tooltip.honed.sharpen_below", next)
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        // What the head material does to sharpening, with the other details under Shift.
        String material = Head.material(stack);
        String trait = "trait.honed." + material.replace(':', '.');
        if (!material.isEmpty() && net.minecraft.client.gui.screens.Screen.hasShiftDown() && net.minecraft.client.resources.language.I18n.exists(trait))
            event.getToolTip().add(Component.translatable(trait).withStyle(ChatFormatting.GRAY));
        Integer keen = stack.get(Honed.KEEN.get());
        // Keen shows on the durability bar (DurabilityBar); the words only when there's no bar to show it on.
        if (keen != null && !(stack.isDamageableItem() && (stack.isDamaged() || edge != null && edge < Edge.FULL))) event.getToolTip().add(Component.translatable("tooltip.honed.keen", keen).withStyle(ChatFormatting.WHITE));
    }

    /** Swaps the durability line for the drawn bar (with the stroke on it while strokePreview draws this tooltip). */
    private static void bar(RenderTooltipEvent.GatherComponents event) {
        var elements = event.getTooltipElements();
        ItemStack stack = event.getItemStack();
        Preview p = preview != null && preview.target == stack && preview.helps ? preview : null;
        for (int i = 0; i < elements.size(); i++) {
            if (elements.get(i).left().orElse(null) instanceof Component c && c.getContents() instanceof TranslatableContents t
                && (t.getKey().equals(DurabilityBar.KEY) || t.getKey().equals(DurabilityBar.USES_KEY))) {
                elements.set(i, Either.right(p != null ? DurabilityBar.of(stack, p.damage, p.edge) : DurabilityBar.of(stack)));
                return;
            }
        }
    }

    private static void foreground(ContainerScreenEvent.Render.Foreground event) {
        strokeFx(event);
        strokePreview(event);
    }

    // A whetstone (or patch kit) on the cursor over something it works on, or the other way round: the tool's own
    // tooltip beside the cursor (the game shows none while something is carried), with the stroke pulsing on its
    // durability bar. Through the ItemStack overload, so other mods style it like any item tooltip.
    private static void strokePreview(ContainerScreenEvent.Render.Foreground event) {
        AbstractContainerScreen<?> screen = event.getContainerScreen();
        Slot slot = screen.getSlotUnderMouse();
        ItemStack carried = screen.getMenu().getCarried();
        if (slot == null || carried.isEmpty() || !slot.hasItem()) return;
        boolean kitCarried = carried.getItem() instanceof Whetstone || carried.getItem() instanceof PatchKit;
        ItemStack kit = kitCarried ? carried : slot.getItem(), target = kitCarried ? slot.getItem() : carried;
        boolean whetstone = kit.getItem() instanceof Whetstone;
        if (!(whetstone ? target.is(Whetstone.SHARPENABLE) : kit.getItem() instanceof PatchKit && target.is(PatchKit.PATCHABLE))) return;
        if (!target.isDamaged()) return;
        int edge, damage;
        if (whetstone) {
            Edge.Stroke stroke = Head.stroke(target, kit.has(Honed.WET.get()));
            edge = stroke.edge();
            damage = stroke.damage();
        } else {
            edge = Edge.afterStroke(target.getOrDefault(Honed.EDGE.get(), Edge.FULL), false);
            damage = Edge.damageAfterStroke(target.getDamageValue(), target.getMaxDamage(), edge);
        }
        preview = new Preview(target, damage, edge, damage < target.getDamageValue(), whetstone);
        try {
            // The pose is at the screen's top-left here (the Foreground event).
            event.getGuiGraphics().renderTooltip(Minecraft.getInstance().font, target,
                event.getMouseX() - screen.getGuiLeft(), event.getMouseY() - screen.getGuiTop());
        } finally {
            preview = null;
        }
    }

    /** A spark off a stroke, in screen pixels and pixels a second; drawn from its age, so nothing ticks. */
    private record Spark(double x, double y, double vx, double vy, long born, int life, int colour) {
    }

    private static final List<Spark> SPARKS = new ArrayList<>();
    private static final int SWEEP_MS = 320;
    private static final int[][] SPARK_COLOURS = {{0xFFE08A, 0xFFB347, 0xFFF4C2}, {0x8FC8EC, 0xCDE9F8, 0xFFE08A}, {0xC9A27A, 0xE6D2B5, 0x9C7650}};
    private static long sweepStart;
    /** The slot the shine runs over; null = the item on the cursor. */
    private static Slot sweepSlot;

    /** A stroke just landed (Whetstone / PatchKit, client side): sparks off the tool and a shine across it.
     *  kind: 0 dry whetstone, 1 wet whetstone, 2 patch kit. */
    private static void strokeFx(int kind) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof AbstractContainerScreen<?> screen)) return;
        Slot slot = screen.getSlotUnderMouse();
        ItemStack carried = screen.getMenu().getCarried();
        // The tool is in the slot when the kit is the carried one (or was: its last use leaves the cursor empty).
        boolean toolInSlot = slot != null && (carried.isEmpty() || carried.getItem() instanceof Whetstone || carried.getItem() instanceof PatchKit);
        double x = toolInSlot ? screen.getGuiLeft() + slot.x + 8 : mc.mouseHandler.xpos() * mc.getWindow().getGuiScaledWidth() / mc.getWindow().getScreenWidth();
        double y = toolInSlot ? screen.getGuiTop() + slot.y + 8 : mc.mouseHandler.ypos() * mc.getWindow().getGuiScaledHeight() / mc.getWindow().getScreenHeight();
        sweepSlot = toolInSlot ? slot : null;
        sweepStart = Util.getMillis();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int[] colours = SPARK_COLOURS[kind];
        for (int i = 0; i < 12; i++)
            SPARKS.add(new Spark(x + random.nextDouble(-4, 4), y + random.nextDouble(-4, 4), random.nextDouble(-70, 70), random.nextDouble(-95, -25),
                sweepStart, random.nextInt(350, 700), colours[random.nextInt(colours.length)]));
    }

    private static void strokeFx(ContainerScreenEvent.Render.Foreground event) {
        long now = Util.getMillis();
        SPARKS.removeIf(s -> now - s.born >= s.life);
        boolean sweep = now - sweepStart < SWEEP_MS;
        if (SPARKS.isEmpty() && !sweep) return;
        AbstractContainerScreen<?> screen = event.getContainerScreen();
        GuiGraphics g = event.getGuiGraphics();
        g.pose().pushPose();
        // To whole-screen pixels (the pose is at the screen's top-left here), over the carried item, under tooltips.
        g.pose().translate(-screen.getGuiLeft(), -screen.getGuiTop(), 350);
        if (sweep) {
            // A slanted white band crossing the item's 16 x 16 square.
            int left = sweepSlot != null ? screen.getGuiLeft() + sweepSlot.x : event.getMouseX() - 8;
            int top = sweepSlot != null ? screen.getGuiTop() + sweepSlot.y : event.getMouseY() - 8;
            int column = (int) ((now - sweepStart) * 30 / SWEEP_MS) - 7;
            for (int row = 0; row < 16; row++) {
                int from = Math.max(0, column + (8 - row) / 2), to = Math.min(16, column + (8 - row) / 2 + 3);
                if (to > from) g.fill(left + from, top + row, left + to, top + row + 1, 0x90FFFFFF);
            }
        }
        for (Spark s : SPARKS) {
            double age = (now - s.born) / 1000.0;
            int x = (int) (s.x + s.vx * age), y = (int) (s.y + s.vy * age + 110 * age * age); // falls at 220 px/s2
            g.fill(x, y, x + 1, y + 1, (int) (255 * (1 - (now - s.born) / (double) s.life)) << 24 | s.colour);
        }
        g.pose().popPose();
    }

    // On the slot, same render type as vanilla's bar: the edge's red end, and a sparkle while the tool is keen.
    private static boolean decorate(GuiGraphics graphics, Font font, ItemStack stack, int x, int y) {
        if (DurabilityBar.kit(stack)) {
            // A used whetstone or patch kit: a pip per use in place of the bar (their isBarVisible is false), in the
            // bar's colour while that use is left. ponytail: 1 px pips a pixel apart, so up to 8 uses fit the slot.
            if (!stack.isDamaged()) return false;
            int uses = Math.min(stack.getMaxDamage(), 8), left = stack.getMaxDamage() - stack.getDamageValue();
            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, 0.0F, 200.0F);
            graphics.fill(RenderType.guiOverlay(), x + 1, y + 13, x + 2 * uses, y + 15, 0xFF000000);
            for (int i = 0; i < uses; i++)
                graphics.fill(RenderType.guiOverlay(), x + 1 + 2 * i, y + 13, x + 2 + 2 * i, y + 14, i < left ? 0xFF000000 | stack.getBarColor() : 0xFF3A3A3A);
            graphics.pose().popPose();
            return false;
        }
        Integer edge = stack.get(Honed.EDGE.get());
        int cut = edge == null ? 0 : Edge.barCut(edge);
        boolean keen = stack.has(Honed.KEEN.get());
        if (cut <= 0 && !keen) return false;
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 200.0F);
        if (cut > 0) {
            // 13 x 1 px at x+2, y+13, over the bar's black 13 x 2 backing. Mending can mend past the edge up to full,
            // and vanilla hides a full tool's bar: draw the backing ourselves.
            if (!stack.isBarVisible()) graphics.fill(RenderType.guiOverlay(), x + 2, y + 13, x + 15, y + 15, 0xFF000000);
            graphics.fill(RenderType.guiOverlay(), x + 15 - cut, y + 13, x + 15, y + 14, EDGE_RED);
        }
        if (keen) {
            // A small twinkling plus in the top-right corner, where a blade's tip is.
            int arms = 0x60 + (int) (0x9F * (0.5 - 0.5 * Math.cos(Util.getMillis() % 1800 / 1800.0 * 2 * Math.PI))) << 24 | 0xFFE9A8;
            graphics.fill(RenderType.guiOverlay(), x + 12, y + 2, x + 15, y + 3, arms);
            graphics.fill(RenderType.guiOverlay(), x + 13, y + 1, x + 14, y + 4, arms);
            graphics.fill(RenderType.guiOverlay(), x + 13, y + 2, x + 14, y + 3, 0xFFFFFFFF);
        }
        graphics.pose().popPose();
        return false;
    }
}
