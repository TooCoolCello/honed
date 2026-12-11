import java.lang.reflect.Method;

// Edge maths: the edge drops 5 a stroke down to 50, a stroke mends half the tool but never past the edge, a tool
// already as sharp as its next edge isn't sharpened, and the red end of the bar meets vanilla's bar at the edge. Wet
// strokes reach the floor later; keenness is a share of the tool's durability.
public class HonedCheck {
    public static void main(String[] args) throws Exception {
        Class<?> edge = Class.forName("com.honed.Edge");
        Method after = edge.getDeclaredMethod("afterStroke", int.class, int.class, int.class);
        Method damage = edge.getDeclaredMethod("damageAfterStroke", int.class, int.class, int.class, double.class);
        Method cut = edge.getDeclaredMethod("barCut", int.class);
        after.setAccessible(true);
        damage.setAccessible(true);
        int[][] edges = {{100, 95}, {55, 50}, {52, 50}, {50, 50}, {40, 40}};
        for (int[] e : edges) check((Integer) after.invoke(null, e[0], 5, 50) == e[1], "edge after a stroke from " + e[0]);
        // Broken tool, 100 durability: 50% (edge 95), then 90% (edge 90), then a stroke at once does nothing (edge 85).
        int d = (Integer) damage.invoke(null, 100, 100, 95, 0.5);
        check(d == 50, "first stroke on a broken tool: damage " + d);
        d = (Integer) damage.invoke(null, d, 100, 90, 0.5);
        check(d == 10, "second stroke: damage " + d);
        check((Integer) damage.invoke(null, d, 100, 85, 0.5) == 10, "third stroke past the edge sharpened");
        // Broken Melded pickaxe (stops at max - 1), 250 durability: half of 250 back, rounded.
        d = (Integer) damage.invoke(null, 249, 250, 95, 0.5);
        check(d == 124, "Melded broken pickaxe: damage " + d);
        // At the floor the whetstone still works, up to half.
        check((Integer) damage.invoke(null, 200, 250, 50, 0.5) == 125, "stroke at the floor");
        // Tiny tool: at least a point per stroke.
        check((Integer) damage.invoke(null, 3, 4, 95, 0.1) == 2, "a point at least");
        check((Integer) cut.invoke(null, 100) == 0 && (Integer) cut.invoke(null, 95) == 1 && (Integer) cut.invoke(null, 50) == 6,
            "bar cut 100/95/50 = " + cut.invoke(null, 100) + "/" + cut.invoke(null, 95) + "/" + cut.invoke(null, 50));
        // Strokes from a full edge to the floor: 10 dry (5 a stroke), 17 wet (3 a stroke).
        int[] strokes = new int[2];
        for (int w = 0; w < 2; w++)
            for (int e = 100; e > 50; strokes[w]++) e = (Integer) after.invoke(null, e, w == 0 ? 5 : 3, 50);
        check(strokes[0] == 10 && strokes[1] == 17, "strokes to the floor dry/wet = " + strokes[0] + "/" + strokes[1]);
        // Keen for 10% of the tool: iron 25, diamond 156, at least a point, none when switched off.
        Method keen = edge.getDeclaredMethod("keenPoints", int.class, double.class);
        keen.setAccessible(true);
        check((Integer) keen.invoke(null, 250, 0.1) == 25 && (Integer) keen.invoke(null, 1561, 0.1) == 156
            && (Integer) keen.invoke(null, 4, 0.1) == 1 && (Integer) keen.invoke(null, 250, 0.0) == 0, "keen points");
        // Head material traits: flint's dry stroke costs a wet one's edge and leaves no keenness, blue ice is always
        // wet, copper mends more, netherite's floor is higher, diamond stays keen twice as long.
        Class<?> trait = Class.forName("com.honed.Edge$Trait");
        Method stroke = null;
        for (Method m : edge.getDeclaredMethods()) if (m.getName().equals("stroke") && m.getParameterCount() == 10) stroke = m;
        stroke.setAccessible(true);
        var make = trait.getDeclaredConstructors()[0];
        Object none = make.newInstance(1.0, 1.0, 0, 1.0, 1.0, 1.0, 1.0, false, false), flint = make.newInstance(1.0, 1.0, 0, 1.0, 1.0, 1.0, 1.0, true, false),
            ice = make.newInstance(1.0, 1.0, 0, 1.0, 1.0, 1.0, 1.0, false, true), copper = make.newInstance(1.2, 1.0, 0, 1.0, 1.0, 1.0, 1.0, false, false),
            netherite = make.newInstance(1.0, 1.0, 65, 1.0, 1.0, 1.0, 1.0, false, false), diamond = make.newInstance(0.7, 1.0, 0, 2.0, 1.0, 1.0, 1.0, false, false);
        check(stroke.invoke(null, none, 100, 100, 100, false, 5, 3, 50, 0.5, 0.1).toString().equals("Stroke[edge=95, damage=50, keen=0]"), "plain dry stroke");
        check(stroke.invoke(null, none, 100, 100, 100, true, 5, 3, 50, 0.5, 0.1).toString().equals("Stroke[edge=97, damage=50, keen=10]"), "plain wet stroke");
        check(stroke.invoke(null, flint, 100, 100, 100, false, 5, 3, 50, 0.5, 0.1).toString().equals("Stroke[edge=97, damage=50, keen=0]"), "flint dry stroke");
        check(stroke.invoke(null, ice, 100, 100, 100, false, 5, 3, 50, 0.5, 0.1).toString().equals("Stroke[edge=97, damage=50, keen=10]"), "blue ice dry stroke");
        check(stroke.invoke(null, copper, 100, 100, 100, false, 5, 3, 50, 0.5, 0.1).toString().equals("Stroke[edge=95, damage=40, keen=0]"), "copper stroke");
        check(stroke.invoke(null, netherite, 66, 100, 100, false, 5, 3, 50, 0.5, 0.1).toString().equals("Stroke[edge=65, damage=50, keen=0]"), "netherite floor");
        check(stroke.invoke(null, diamond, 100, 100, 100, true, 5, 3, 50, 0.5, 0.1).toString().equals("Stroke[edge=97, damage=65, keen=20]"), "diamond wet stroke");
        Method rescaled = edge.getDeclaredMethod("rescaled", int.class, int.class, int.class, int.class);
        Method rescaleKeen = edge.getDeclaredMethod("rescaleKeen", int.class, int.class, int.class);
        check((Boolean) rescaled.invoke(null, 100, 160, 250, 400) && (Boolean) rescaled.invoke(null, 100, 50, 250, 125)
            && (Boolean) rescaled.invoke(null, 249, 124, 250, 125), "a part swap scales damage up, down, and clamps under the new full");
        check(!(Boolean) rescaled.invoke(null, 100, 0, 250, 400) && !(Boolean) rescaled.invoke(null, 100, 100, 250, 400),
            "a repair or an unchanged damage after a new full durability is not a rescale");
        check((Integer) rescaleKeen.invoke(null, 25, 250, 400) == 40 && (Integer) rescaleKeen.invoke(null, 1, 250, 59) == 1, "keen scales with the tool");
        System.out.println("HonedCheck ok: broken tool sharpens to 50%, 90%, then waits; bar cut 0/1/6 px at 100/95/50;"
            + " 10 dry / 17 wet strokes to the floor; keen 25 on iron, 156 on diamond");
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
