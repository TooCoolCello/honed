package com.honed;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** A tool's head material and what it does to sharpening (Edge.Trait). The material is the Melded component
 *  melded:head_material, looked up by name: Melded is optional, and a tool without the component has no trait. */
public final class Head {
    private static final ResourceLocation MELDED_HEAD = ResourceLocation.fromNamespaceAndPath("melded", "head_material");

    private Head() {
    }

    /** The tool's head material ("melded:flint"), or "" when it has none. */
    public static String material(ItemStack tool) {
        DataComponentType<?> head = BuiltInRegistries.DATA_COMPONENT_TYPE.get(MELDED_HEAD);
        Object material = head == null ? null : tool.get(head);
        return material == null ? "" : material.toString();
    }

    /** What one whetstone stroke does to this tool, with a wet stone or a dry one. */
    public static Edge.Stroke stroke(ItemStack tool, boolean wetStone) {
        return Edge.stroke(Edge.trait(material(tool)), tool.getOrDefault(Honed.EDGE.get(), Edge.FULL), tool.getDamageValue(), tool.getMaxDamage(), wetStone);
    }

    /** What a keen tool's mining speed and melee damage are multiplied by. */
    public static float keenSpeed(ItemStack tool, boolean inWater) {
        return Edge.keenSpeed(Edge.trait(material(tool)), inWater);
    }

    public static float keenDamage(ItemStack tool, boolean inWater) {
        return Edge.keenDamage(Edge.trait(material(tool)), inWater);
    }
}
