package com.honed;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.LoggerFactory;

/**
 * A tool's edge: how far a whetstone can still sharpen it, in percent of its full durability. Every stroke wears it
 * down a step (5 points by default, never below 50); any other repair (anvil, grindstone, Melded kits and planks,
 * other mods) brings it back in full, Mending excepted (ItemStackEdgeMixin, MendingKeepsEdgeMixin). Stored on the stack
 * as honed:edge, missing = full. A wet whetstone wears it less. A stroke also leaves the tool keen (honed:keen) for a
 * share of its durability: faster mining, harder hits (Honed). Values in config/honed/whetstone.json. A Melded tool's
 * head material can bend these rules (Trait).
 */
public final class Edge {
    public static final int FULL = 100;
    /** Width of the durability bar vanilla draws, in pixels. */
    private static final int BAR = 13;

    private Edge() {
    }

    private static final class Settings {
        /** A stroke mends this share of the tool's full durability... */
        static final double STROKE_REPAIR;
        /** ...after wearing the edge down this many points... */
        static final int EDGE_LOSS;
        /** ...but never below this. */
        static final int EDGE_FLOOR;
        /** A stroke leaves the tool keen for this share of its full durability (0 = never keen)... */
        static final double KEEN_SHARE;
        /** ...mining this much faster and hitting this much harder (0.25 = +25%). */
        static final double KEEN_MINING_SPEED, KEEN_DAMAGE;
        /** Used on water, a whetstone stays wet for this many strokes (0 = can't be wetted)... */
        static final int WET_STROKES;
        /** ...and wears the edge down this many points a stroke instead of EDGE_LOSS. */
        static final int WET_EDGE_LOSS;
        /** A wet whetstone dries after this many ticks, strokes left or not (0 = never). */
        static final int WET_DRY_TICKS;

        static {
            double repair = 0.5, keenShare = 0.1, keenSpeed = 0.25, keenDamage = 0.15;
            int loss = 5, floor = 50, wetStrokes = 4, wetLoss = 3, drySeconds = 120;
            Path file = FMLPaths.CONFIGDIR.get().resolve("honed/whetstone.json");
            if (Files.isRegularFile(file)) try {
                JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                if (json.has("stroke_repair")) repair = Math.clamp(json.get("stroke_repair").getAsDouble(), 0.0, 1.0);
                if (json.has("edge_loss_per_stroke")) loss = Math.clamp(json.get("edge_loss_per_stroke").getAsInt(), 0, FULL);
                if (json.has("edge_floor")) floor = Math.clamp(json.get("edge_floor").getAsInt(), 0, FULL);
                if (json.has("keen_share")) keenShare = Math.clamp(json.get("keen_share").getAsDouble(), 0.0, 1.0);
                if (json.has("keen_mining_speed")) keenSpeed = Math.clamp(json.get("keen_mining_speed").getAsDouble(), 0.0, 10.0);
                if (json.has("keen_damage")) keenDamage = Math.clamp(json.get("keen_damage").getAsDouble(), 0.0, 10.0);
                if (json.has("wet_strokes")) wetStrokes = Math.clamp(json.get("wet_strokes").getAsInt(), 0, 1000);
                if (json.has("wet_edge_loss_per_stroke")) wetLoss = Math.clamp(json.get("wet_edge_loss_per_stroke").getAsInt(), 0, FULL);
                if (json.has("wet_dry_seconds")) drySeconds = Math.clamp(json.get("wet_dry_seconds").getAsInt(), 0, 86400);
            } catch (IOException | RuntimeException e) {
                LoggerFactory.getLogger(Edge.class).warn("Honed: couldn't read {}, using the defaults", file, e);
            }
            STROKE_REPAIR = repair;
            EDGE_LOSS = loss;
            EDGE_FLOOR = floor;
            KEEN_SHARE = keenShare;
            KEEN_MINING_SPEED = keenSpeed;
            KEEN_DAMAGE = keenDamage;
            WET_STROKES = wetStrokes;
            WET_EDGE_LOSS = wetLoss;
            WET_DRY_TICKS = drySeconds * 20;
        }
    }

    /**
     * What a tool's head material changes about sharpening and keenness. Head finds the material on the
     * stack; the maths stays here, free of game classes (HonedCheck runs it without the game). The built-in list
     * is DEFAULT_TRAITS; config/honed/materials.json, when it exists, replaces the whole list (same shape).
     *
     * @param repair       multiplies the share of the tool a stroke mends
     * @param edgeLoss     multiplies the edge a stroke wears off
     * @param edgeFloor    the edge never drops below this percent (0 = the whetstone's own floor)
     * @param keenDuration multiplies how long a stroke leaves the tool keen
     * @param keenSpeed    multiplies the keen mining speed bonus; keenDamage the keen damage bonus
     * @param waterKeen    multiplies both keen bonuses while the holder is in water
     * @param dryAsWet     a dry stroke wears the edge as little as a wet one (it still leaves no keenness)
     * @param alwaysWet    every stroke counts as wet
     */
    public record Trait(double repair, double edgeLoss, int edgeFloor, double keenDuration, double keenSpeed, double keenDamage,
                        double waterKeen, boolean dryAsWet, boolean alwaysWet) {
        static final Trait NONE = new Trait(1, 1, 0, 1, 1, 1, 1, false, false);
    }

    /** A stroke's outcome: the tool's edge and damage after it, and the keen points it leaves (0 = none). */
    public record Stroke(int edge, int damage, int keen) {
    }

    private static final String DEFAULT_TRAITS = """
        {
          "melded:flint": {"dry_as_wet": true},
          "melded:copper": {"repair": 1.2},
          "melded:gold": {"keen_speed": 2.0, "keen_damage": 2.0, "keen_duration": 0.5},
          "melded:diamond": {"repair": 0.7, "keen_duration": 2.0},
          "melded:netherite": {"edge_floor": 65},
          "melded:obsidian": {"keen_damage": 2.0, "edge_loss": 2.0},
          "melded:quartz": {"keen_duration": 1.5},
          "melded:prismarine": {"water_keen": 2.0},
          "melded:blueice": {"always_wet": true}
        }""";

    private static final class Traits {
        static final Map<String, Trait> BY_MATERIAL = new HashMap<>();
        static {
            Path file = FMLPaths.CONFIGDIR.get().resolve("honed/materials.json");
            try {
                read(Files.isRegularFile(file) ? Files.readString(file) : DEFAULT_TRAITS);
            } catch (IOException | RuntimeException e) {
                LoggerFactory.getLogger(Edge.class).warn("Honed: couldn't read {}, using the built-in material traits", file, e);
                BY_MATERIAL.clear();
                read(DEFAULT_TRAITS);
            }
        }

        private static void read(String text) {
            JsonParser.parseString(text).getAsJsonObject().entrySet().forEach(entry -> {
                if (!entry.getValue().isJsonObject()) return; // "_comment" and the like
                JsonObject t = entry.getValue().getAsJsonObject();
                BY_MATERIAL.put(entry.getKey(), new Trait(number(t, "repair", 1), number(t, "edge_loss", 1), (int) number(t, "edge_floor", 0),
                    number(t, "keen_duration", 1), number(t, "keen_speed", 1), number(t, "keen_damage", 1), number(t, "water_keen", 1),
                    t.has("dry_as_wet") && t.get("dry_as_wet").getAsBoolean(), t.has("always_wet") && t.get("always_wet").getAsBoolean()));
            });
        }

        private static double number(JsonObject json, String key, double fallback) {
            return json.has(key) ? Math.clamp(json.get(key).getAsDouble(), 0.0, 100.0) : fallback;
        }
    }

    /** The trait of a head material ("melded:flint"); none for "" or a material without one. */
    static Trait trait(String material) {
        return material.isEmpty() ? Trait.NONE : Traits.BY_MATERIAL.getOrDefault(material, Trait.NONE);
    }

    /** What one whetstone stroke does to a tool, with a wet stone or a dry one (Head.stroke). The stroke doesn't help
     *  when the damage comes back unchanged. */
    static Stroke stroke(Trait t, int edge, int damage, int maxDamage, boolean wetStone) {
        return stroke(t, edge, damage, maxDamage, wetStone,
            Settings.EDGE_LOSS, Settings.WET_EDGE_LOSS, Settings.EDGE_FLOOR, Settings.STROKE_REPAIR, Settings.KEEN_SHARE);
    }

    static Stroke stroke(Trait t, int edge, int damage, int maxDamage, boolean wetStone, int loss, int wetLoss, int floor, double repair, double keenShare) {
        boolean wet = wetStone || t.alwaysWet();
        int after = afterStroke(edge, (int) Math.round((wet || t.dryAsWet() ? wetLoss : loss) * t.edgeLoss()), t.edgeFloor() > 0 ? t.edgeFloor() : floor);
        return new Stroke(after, damageAfterStroke(damage, maxDamage, after, Math.min(1.0, repair * t.repair())),
            wet ? keenPoints(maxDamage, keenShare * t.keenDuration()) : 0); // only a wet stroke leaves the tool keen
    }

    /** The edge after one more stroke, with a wet whetstone or a dry one. */
    public static int afterStroke(int edge, boolean wet) {
        return afterStroke(edge, wet ? Settings.WET_EDGE_LOSS : Settings.EDGE_LOSS, Settings.EDGE_FLOOR);
    }

    // min(edge, ...): an edge already below the floor (the floor was raised in the config) doesn't grow back.
    static int afterStroke(int edge, int loss, int floor) {
        return Math.min(edge, Math.max(floor, edge - loss));
    }

    /** Damage after a stroke that leaves the tool with this edge; the same damage if it's already as sharp as that. */
    public static int damageAfterStroke(int damage, int maxDamage, int edge) {
        return damageAfterStroke(damage, maxDamage, edge, Settings.STROKE_REPAIR);
    }

    static int damageAfterStroke(int damage, int maxDamage, int edge, double repair) {
        int lowest = maxDamage - maxDamage * edge / FULL;
        return Math.min(damage, Math.max(lowest, damage - Math.max(1, (int) Math.round(maxDamage * repair))));
    }

    /** Points of durability a stroke leaves a tool keen for; 0 when keenness is off. */
    public static int keenPoints(int maxDamage) {
        return keenPoints(maxDamage, Settings.KEEN_SHARE);
    }

    static int keenPoints(int maxDamage, double share) {
        return share <= 0 ? 0 : Math.max(1, (int) Math.round(maxDamage * share));
    }

    /** Whether a damage change is only the old damage scaled to a new full durability (within a point of rounding),
     *  as Melded does after a part swap: not a repair, not wear. */
    public static boolean rescaled(int before, int damage, int oldMax, int newMax) {
        long scaled = Math.round(before * (double) newMax / oldMax);
        return Math.abs(damage - Math.clamp(scaled, 0, Math.max(0, newMax - 1))) <= 1;
    }

    /** Keen points after the tool's full durability changed: the same share of the tool, a point at least. */
    public static int rescaleKeen(int keen, int oldMax, int newMax) {
        return Math.max(1, (int) Math.round(keen * (double) newMax / oldMax));
    }

    /** What a keen tool's mining speed and melee damage are multiplied by. */
    static float keenSpeed(Trait t, boolean inWater) {
        return 1 + (float) (Settings.KEEN_MINING_SPEED * t.keenSpeed() * (inWater ? t.waterKeen() : 1));
    }

    static float keenDamage(Trait t, boolean inWater) {
        return 1 + (float) (Settings.KEEN_DAMAGE * t.keenDamage() * (inWater ? t.waterKeen() : 1));
    }

    /** Strokes a whetstone stays wet for after it's used on water. */
    public static int wetStrokes() {
        return Settings.WET_STROKES;
    }

    /** Ticks until a wet whetstone is dry again (0 = it stays wet until its strokes are used). */
    public static int dryTicks() {
        return Settings.WET_DRY_TICKS;
    }

    /** Pixels at the right end of the durability bar the whetstone can't restore. Rounded like vanilla's bar width, so a
     *  tool sharpened up to its edge meets the red end exactly. */
    public static int barCut(int edge) {
        return BAR - Math.round(BAR * edge / (float) FULL);
    }
}
