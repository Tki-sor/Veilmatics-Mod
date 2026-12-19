package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;
import static mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.press.RollPass;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// A one-belt mill between two stores, including the otherwise easy-to-miss
/// pickup beat. A second mill is a separate pass, not a second output slot.
final class RollPlate extends ProcessPlate {
    private static final int GATE = 0, LINK = 1;
    private static final int STEEL = 0xff43616e, SHADOW = 0xff15262f, SEAT = 0xff293f4c;
    private static final Component WORK = amount(RollPass.WORK_J);
    private static final Component PART = amount(RollPass.INDEX_J);
    private static final Component EMPTY = amount(0);
    private static final Component OPEN = note("open"), STOP = note("stop"), HELD = note("held");

    private static Component amount(int joules) {
        return Component.literal(EngineeringUnits.energy(joules));
    }

    private static Component note(String key, Object... args) {
        return MachineRecipe.text("rolling." + key, args);
    }

    static List<MachineRecipe> recipes() {
        return List.of(CopyPassPlate.track(),CopyPassPlate.channel(),SheetRollPlate.recipe(false),SheetRollPlate.recipe(true),pass("iron", Items.IRON_INGOT, IRON_BLANK.get()),
                pass("plate", IRON_BLANK.get(), IRON_PLATE.get()),
                pass("coil", Items.COPPER_INGOT, COPPER_STRIP.get()));
    }

    private static MachineRecipe pass(String id, Item input, Item output) {
        return card(Machine.ROLLING, id, "rolling." + id, List.of(stack(Port.REAR, input, 1)),
                List.of(stack(Port.BOTTOM, BELT_ITEM.get(), 1), stack(Port.TOP, MOON_DRIVE.get(), 1)),
                List.of(stack(Port.FRONT, output, 1)),
                new ProcessStats(ProcessStats.Power.GRID_IN, RollPass.WORK_J,
                        RollPass.cribTicks(false), RollPass.cribTicks(true)),
                note("mount"), note("switch"));
    }

    private static String route(MachineRecipe r) {
        if (r.id().equals(Machine.ROLLING.recipeId("iron"))) return "iron";
        return r.id().equals(Machine.ROLLING.recipeId("plate")) ? "plate" : "coil";
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe r, long bucket) {
        b.addSlot(INPUT, 6, 49).addItemStacks(r.inputs().getFirst().displayStacks())
                .addRichTooltipCallback(ProcessLayout.hint(note("plain")));
        b.addSlot(OUTPUT, 182, 49).addItemStacks(r.outputs().getFirst().displayStacks())
                .addRichTooltipCallback(ProcessLayout.hint(note("out." + route(r))));
        b.addSlot(CRAFTING_STATION, 6, 25).addItemStacks(r.kept().getFirst().displayStacks())
                .addRichTooltipCallback(ProcessLayout.hint(note("belt")));
        b.addSlot(CRAFTING_STATION, 28, 25).setSlotName(ProcessLayout.MODULE)
                .addItemStacks(r.kept().getLast().displayStacks())
                .addRichTooltipCallback(ProcessLayout.hint(note("assist")));
    }

    private final ItemStack billet, product;
    private final boolean finish;
    private final Component link, explain;
    private final Component[] rate = {feed(false), feed(true)};
    private final Component[] rating = {peak(false), peak(true)};

    private static Component feed(boolean fast) {
        return Component.literal(EngineeringUnits.perMinute(RollPass.cribOutput(fast)));
    }

    private static Component peak(boolean fast) {
        return note("peak", EngineeringUnits.power(RollPass.ratedW(fast)));
    }

    RollPlate(MachineRecipe r) {
        super(r, new Modes(note("normal"), note("fast")), new Track(8, 116, 188));
        billet = r.inputs().getFirst().displayStacks().getFirst();
        product = r.outputs().getFirst().displayStacks().getFirst();
        finish = billet.is(IRON_BLANK.get());
        link = note("next." + route(r));
        explain = note("out." + route(r));
    }

    @Override int keyAt(double x, double y) {
        if (y < 91 || y >= 109) return -1;
        if (x >= 4 && x < 66) return GATE;
        if (x >= 137 && x < 200) return LINK;
        return -1;
    }

    @Override boolean readout(double x, double y) {
        return x >= 68 && x < 135 && y >= 91 && y < 109;
    }

    @Override boolean stalled() { return preview().setting(GATE, 0) != 0; }

    @Override void pressKey(int key) {
        if (key == LINK) {
            boolean faster = upgraded();
            MachineBook.open(Machine.ROLLING.recipeId(finish ? "iron" : "plate"), p -> p.selectUpgrade(faster));
        } else if (key == GATE) {
            long now = now();
            var clock = preview();
            if (!stalled()) {
                clock.settingAt(GATE, clock.paused() ? 2 : 1);
                clock.seek(2.0 / 3, now);
            } else {
                boolean resume = clock.setting(GATE, 0) == 1;
                clock.settingAt(GATE, 0);
                if (resume && clock.paused()) clock.togglePause(now);
            }
        }
    }


    @Override Component stage(double phase) {
        return note(switch (RollPass.indexedJ(phase)) {
            case 0 -> "draw";
            case RollPass.INDEX_J -> "grip";
            default -> "eject";
        });
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        tip.add(note("payment", amount(RollPass.indexedJ(phase)), WORK));
    }

    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings readings) {
        tip.add(note("limit", EngineeringUnits.duration(Electrical.seconds(RollPass.ticks(fast))),
                EngineeringUnits.duration(Electrical.seconds(BeltTransfer.stepTicks(fast)))));
        tip.add(note("stock", readings.duration(), readings.power()));
    }

    @Override void describeMeasure(ITooltipBuilder tip) {
        describeMode(tip, upgraded(), rates());
        tip.add(note("change"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        switch (keyAt(x, y)) {
            case GATE -> tip.add(note(stalled() ? "hold" : "trial"));
            case LINK -> {
                tip.add(explain);
                tip.add(note("jump"));
            }
            default -> {
                if (x >= 132 && y < 48 || y >= 76 && y < 91)
                    tip.add(note("energy", WORK, EngineeringUnits.power(RollPass.ratedW(upgraded()))));
                else if (x < 62) tip.add(note("belt"));
                else if (x > 142) tip.add(stalled() ? note("hold") : explain);
                else {
                    tip.add(note("mount"));
                    tip.add(note("switch"));
                }
            }
        }
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, SHADOW);
        g.fill(0, 43, 204, 75, INK);
        for (int x : new int[]{4, 180}) {
            g.fill(x, 47, x + 20, 67, STEEL);
            g.fill(x + 1, 48, x + 19, 66, SHADOW);
            g.fill(x + 4, 67, x + 16, 69, SEAT);
        }
        g.fill(4, 23, 24, 43, INK);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        float phase = frame.phase();
        int paid = RollPass.indexedJ(phase);
        int accent = finish ? MINT : GOLD;
        boolean held = stalled();
        if (upgraded()) g.fill(26, 23, 46, 43, 0xff21424c);
        // Rollers run in opposite directions; pickup uses no drive credit.
        float angle = (float) (Math.PI * Math.clamp((phase * 3 - 1) * .5, 0, 1));
        int dx = held ? 0 : Math.round(phase * 21) % 7;
        g.fill(25, 63, 179, 70, STEEL);
        g.fill(25, 66, 179, 70, SEAT);
        for (int x = 26 + dx; x < 178; x += 7) g.fill(x, 63, x + 1, 66, INK);
        for (int x : new int[]{27, 63, 101, 138, 174}) {
            g.fill(x - 2, 67, x + 3, 72, INK);
            g.fill(x - 1, 68, x + 2, 71, upgraded() ? MINT : SILVER);
        }
        // A closed gate holds one converted part here; there is no mill inventory.
        float move = phase * 3;
        int center = held ? 120 : Math.round(move < 1 ? 32 + move * 54
                : move < 2 ? 86 + (move - 1) * 16 : 102 + (move - 2) * 68);


        g.fill(79, 28, 83, 64, STEEL);
        g.fill(121, 28, 125, 64, STEEL);
        g.fill(77, 23, 127, 27, accent);
        g.fill(77, 27, 127, 29, SEAT);
        g.fill(80, 30, 124, 59, 0x90354a54);
        if (center >= 86 && center <= 117) {
            // Feedstock is edge-on here. A full inventory sprite would hide the nip.
            g.fill(center-7,54,center+8,56,SEAT);
            g.fill(center-7,54,center+8,55,finish?SILVER:GOLD);
        } else g.item(paid < RollPass.WORK_J ? billet : product, center - 8, 49);
        // Backup rolls carry the load; the smaller working pair touches the strip.
        wheel(g, 102, 39, 6, -angle, STEEL);
        wheel(g, 102, 49, 4, angle, SILVER);
        wheel(g, 102, 59, 4, -angle, SILVER);
        wheel(g, 102, 69, 6, angle, STEEL);
        for (int x : new int[]{77, 119}) {
            g.fill(x, 31, x + 8, 38, INK);
            g.fill(x + 1, 32, x + 7, 37, STEEL);
            g.fill(x + 3, 33, x + 5, 36, accent);
            g.fill(x, 58, x + 8, 65, SEAT);
            g.fill(x, 58, x + 8, 60, accent);
        }
        int post = held ? 50 : 35;
        g.fill(127, post, 130, post + 13, held ? RED : STEEL);
        g.fill(126, post, 131, post + 3, held ? RED : MINT);

        text(g, rating[upgraded() ? 1 : 0], 166, 27, 65, GOLD);
        text(g, paid == 0 ? EMPTY : paid == RollPass.WORK_J ? WORK : PART, 102, 78, 45, PAPER);
        for (int i = 0; i < 2; i++) {
            int x = i == 0 ? 9 : 130;
            boolean full = paid >= (i + 1) * RollPass.INDEX_J;
            g.fill(x, 79, x + 65, 84, INK);
            g.fill(x + 1, 80, x + 64, 83, full ? GOLD : STEEL);
        }
        button(g, 4, 66, held ? OPEN : STOP, overKey(GATE), held ? MINT : RED);
        button(g, 137, 200, link, overKey(LINK), accent);
        text(g, held ? HELD : perMinute() ? rate[upgraded() ? 1 : 0] : rates().duration(), 102, 96, 65, held ? RED : PAPER);
        g.fill(8, 115, 197, 117, STEEL);
        int pen = Math.round(188 * phase) + 8;
        g.fill(8, 115, pen, 117, accent);
        g.fill(70, 114, 71, 118, SILVER);
        g.fill(133, 114, 134, 118, SILVER);
        g.fill(pen - 1, 113, pen + 2, 119, PAPER);
    }

    private static void button(GuiGraphicsExtractor g, int x, int right, Component name, boolean hot, int rim) {
        g.fill(x, 91, right, 109, hot ? STEEL : SEAT);
        g.fill(x, 91, x + 2, 109, rim);
        text(g, name, (x + right) / 2 + 1, 96, right - x - 6, hot ? PAPER : rim);
    }

    private static void wheel(GuiGraphicsExtractor g,int x,int y,int r,float turn,int metal) {
        // Octagonal journals stay distinct even at GUI scale one.
        int cut=Math.max(1,r/3);
        g.fill(x-r+cut,y-r,x+r-cut+1,y+r+1,INK);
        g.fill(x-r,y-r+cut,x+r+1,y+r-cut+1,INK);
        g.fill(x-r+cut,y-r+1,x+r-cut+1,y+r,metal);
        g.fill(x-r+1,y-r+cut,x+r,y+r-cut+1,metal);
        g.fill(x-1,y-1,x+1,y+1,SEAT);
        int dx=Math.round((r-2)*(float)Math.cos(turn)),dy=Math.round((r-2)*(float)Math.sin(turn));
        g.fill(x+dx,y+dy,x+dx+2,y+dy+1,PAPER);
    }
}
