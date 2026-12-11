package com.honed;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import com.mojang.serialization.Codec;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(Honed.MOD_ID)
public final class Honed {
    public static final String MOD_ID = "honed";

    /** Awards one of the mod's advancements (data/honed/advancement): their "done" criterion is only given here. */
    static void grant(Player player, String id) {
        if (!(player instanceof net.minecraft.server.level.ServerPlayer p)) return;
        var advancement = p.server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath(MOD_ID, id));
        if (advancement != null) p.getAdvancements().award(advancement, "done");
    }
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MOD_ID);

    public static final DeferredItem<Whetstone> WHETSTONE = ITEMS.registerItem("whetstone", Whetstone::new, new Item.Properties().durability(8));
    public static final DeferredItem<PatchKit> PATCH_KIT = ITEMS.registerItem("patch_kit", PatchKit::new, new Item.Properties().durability(8));
    /** A tool's edge in percent (Edge). Synced so the client can draw it on the durability bar. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> EDGE = COMPONENTS.registerComponentType("edge",
        builder -> builder.persistent(ExtraCodecs.intRange(0, Edge.FULL)).networkSynchronized(ByteBufCodecs.VAR_INT));
    /** Points of durability a freshly sharpened tool stays keen for (Edge.keenPoints). Synced for the mining speed. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> KEEN = COMPONENTS.registerComponentType("keen",
        builder -> builder.persistent(ExtraCodecs.POSITIVE_INT).networkSynchronized(ByteBufCodecs.VAR_INT));
    /** Strokes a wet whetstone has left before it's dry (Whetstone.use). Synced for its texture. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> WET = COMPONENTS.registerComponentType("wet",
        builder -> builder.persistent(ExtraCodecs.POSITIVE_INT).networkSynchronized(ByteBufCodecs.VAR_INT));
    /** The game time a wet whetstone is dry at (Whetstone.dry). Synced so the client's stroke guess matches the server. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Long>> WET_UNTIL = COMPONENTS.registerComponentType("wet_until",
        builder -> builder.persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG));

    /** A stroke's sparks and shine; HonedClient sets it. kind: 0 dry whetstone, 1 wet whetstone, 2 patch kit. */
    static java.util.function.IntConsumer strokeFx = kind -> {
    };

    public Honed(IEventBus modBus) {
        ITEMS.register(modBus);
        COMPONENTS.register(modBus);
        modBus.addListener(BuildCreativeModeTabContentsEvent.class, event -> {
            if (event.getTabKey().location().equals(ResourceLocation.withDefaultNamespace("tools_and_utilities"))) {
                event.accept(WHETSTONE);
                event.accept(PATCH_KIT);
            }
        });
        // A keen tool mines faster (on both sides, so the client mines at the server's pace) and hits harder. Events, not
        // attribute modifiers: Melded rewrites a tool's attribute_modifiers every tick.
        NeoForge.EVENT_BUS.addListener(PlayerEvent.BreakSpeed.class, event -> {
            ItemStack tool = event.getEntity().getMainHandItem();
            if (tool.has(KEEN.get())) event.setNewSpeed(event.getNewSpeed() * Head.keenSpeed(tool, event.getEntity().isInWater()));
        });
        // Only the player's own swing: not arrows or thrown tridents (their direct entity is the projectile).
        NeoForge.EVENT_BUS.addListener(LivingIncomingDamageEvent.class, event -> {
            DamageSource source = event.getSource();
            ItemStack weapon = source.getWeaponItem();
            if (source.getEntity() instanceof Player && source.getDirectEntity() == source.getEntity() && weapon != null && weapon.has(KEEN.get()))
                event.setAmount(event.getAmount() * Head.keenDamage(weapon, source.getEntity().isInWater()));
        });
        if (FMLEnvironment.dist.isClient()) HonedClient.register(modBus);
    }
}
