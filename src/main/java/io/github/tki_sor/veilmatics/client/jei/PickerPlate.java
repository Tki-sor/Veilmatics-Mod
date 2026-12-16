package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.PickerArmEntity.HALF;
import static io.github.tki_sor.veilmatics.server.PickerArmEntity.STROKE_J;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.AssemblyClock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// A reusable teaching jig, not a conversion recipe. The trays, arm and feed
/// are real JEI lookup targets. The nine demonstrator parts are not ingredients.
final class PickerPlate extends ProcessPlate {
    private static final Identifier JIG = texture("swing_picker");
    private static final String[] PARTS = {"arm", "tray", "belt", "power"};
    private static final int BLOCK = 18, FIT = 19;
    private static final Component IDLE = Component.literal(EngineeringUnits.power(0));
    private static final Component SINGLE = Component.literal(EngineeringUnits.energy(STROKE_J));
    private static final Component WAIT = Component.literal("· · ·");
    private static final Component HALF_TIME = Component.literal(EngineeringUnits.duration(Electrical.seconds(HALF)));
    private static final Component STOPPER = text("picker.jam"), RELEASE = text("picker.unjam");

    private final ItemStack[] samples = {
            new ItemStack(Items.IRON_INGOT), new ItemStack(Items.AMETHYST_SHARD), new ItemStack(Items.COPPER_INGOT),
            new ItemStack(Items.GOLD_NUGGET), new ItemStack(Items.REDSTONE), new ItemStack(Items.QUARTZ),
            new ItemStack(Items.LAPIS_LAZULI), new ItemStack(Items.COAL), new ItemStack(Items.EMERALD)
    };
    private final ItemStack plug = new ItemStack(Items.BRICKS);
    private boolean folded;

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "swing_picker", "picker.title", List.of(),
                List.of(stack(Port.TOP, PICKER_ARM_ITEM.get(), 1), stack(Port.LEFT, TRANSFER_TRAY_ITEM.get(), 2),
                        stack(Port.FRONT, BELT_ITEM.get(), 1), stack(Port.BOTTOM, POWER_CABLE_ITEM.get(), 1),
                        stack(Port.REAR, ROTARY_GRIPPER.get(), 1)),
                List.of(), new ProcessStats(ProcessStats.Power.GRID_IN, 2 * STROKE_J, AssemblyClock.armTicks(false),
                        AssemblyClock.armTicks(true)),
                text("picker.lesson"), text("picker.live"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < PARTS.length; i++) {
            Component tip = i == 3 ? text("picker.power", SINGLE) : text("picker." + PARTS[i]);
            builder.addSlot(CRAFTING_STATION, 4 + 20 * i, 23).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(tip));
        }
        builder.addSlot(CRAFTING_STATION,84,23).setSlotName(ProcessLayout.MODULE)
                .addItemStacks(recipe.kept().getLast().displayStacks())
                .addRichTooltipCallback(ProcessLayout.hint(text("picker.parts")));
    }

    PickerPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("picker.one"), text("picker.pair")), new Track(8, 116, 188));
    }

    void route(boolean tandem, boolean offAxis) {
        selectUpgrade(tandem);
        folded = offAxis;
    }

    @Override Component displayTitle() {
        return folded && !upgraded() ? text("picker.folded") : super.displayTitle();
    }

    @Override void selectUpgrade(boolean advanced) {
        if (upgraded() == advanced) return;
        var p = preview();
        long t = now();
        boolean resume = !p.paused() || p.stalled();
        p.load(100,t);
        p.select(advanced,t);
        p.seek(0,t);
        if (resume) p.togglePause(t);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings readings) {
        if (folded) tip.add(text("picker.bend"));
        tip.add(text("picker.limit",60 * Electrical.TICKS_PER_SECOND / AssemblyClock.armTicks(fast),readings.power()));
        tip.add(fast ? text("picker.link") : text("picker.clock",HALF_TIME));
        if (fast) tip.add(text("picker.service"));
    }

    private int source() { return preview().setting(0, 1); }
    private int target() { return preview().setting(1, 7); }
    private static int x(int key) { return (key < 9 ? 13 : 151) + key % 3 * 20; }
    private static int y(int key) { return 54 + key % 9 / 3 * 20; }

    @Override int keyAt(double u, double v) {
        if (!upgraded() && u >= 82 && u < 102 && v >= 21 && v < 41) return FIT;
        if (u >= 72 && u < 132 && v >= 98 && v < 109) return BLOCK;
        if (v < 44 || v >= 104) return -1;
        int row = (int) (v - 44) / 20 * 3;
        if (u >= 3 && u < 63) return row + (int) (u - 3) / 20;
        if (u >= 141 && u < 201) return 9 + row + (int) (u - 141) / 20;
        return -1;
    }

    @Override void pressKey(int key) {
        if (key == FIT) { selectUpgrade(true); return; }
        var player = preview();
        long t = now();
        if (stalled()) {
            if (key != BLOCK && key != target() + 9) return;
            player.load(100, t);
            player.seek(upgraded() ? 0 : .5, t);
        } else if (key == BLOCK) {
            // Simulate a race with a second feeder. A target that was already
            // full at pickup would not spend even the first stroke.
            player.seek(upgraded() ? .999 : .499, t);
            player.load(0, t);
            return;
        } else {
            player.settingAt(key < 9 ? 0 : 1, key % 9);
            player.seek(0, t);
        }
        if (player.paused()) player.togglePause(t);
    }

    @Override Component stage(double phase) {
        if (upgraded()) return text(phase < .08 ? "picker.take" : phase < .92 ? "picker.swing" : "picker.drop");
        return phase < .5 ? text("picker.carry", samples[source()].getHoverName()) : text("picker.home");
    }

    @Override void describeProcess(ITooltipBuilder tip, double u, double v) {
        int key = keyAt(u, v);
        if (key == FIT) {
            tip.add(text("picker.install"));
            tip.add(text("picker.parts"));
            tip.add(text("picker.service"));
        } else if (stalled() && key >= 0) {
            tip.add(text("picker.hold"));
            tip.add(text("picker.release"));
        } else if (key == BLOCK) {
            tip.add(text("picker.race"));
            tip.add(text("picker.safe"));
        } else if (key >= 0) {
            tip.add(key < 9 ? text("picker.from", key + 1, samples[key].getHoverName())
                    : text("picker.to", key - 8));
            tip.add(text("picker.teach"));
            tip.add(text("picker.live"));
        } else {
            if (folded) tip.add(text("picker.bend"));
            tip.add(upgraded() ? text("picker.cost", rates().energy()) : text("picker.power", SINGLE));
            tip.add(upgraded() ? text("picker.link") : text("picker.clock", HALF_TIME));
        }
    }

    private static void trim(GuiGraphicsExtractor g, int u, int v, int w, int h, int color) {
        g.fill(u, v, u + w, v + 1, color);
        g.fill(u, v + h - 1, u + w, v + h, color);
        g.fill(u, v + 1, u + 1, v + h - 1, color);
        g.fill(u + w - 1, v + 1, u + w, v + h - 1, color);
    }

    private static void bar(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
        int dx = x1 - x0, dy = y1 - y0, width = (int) Math.round(Math.hypot(dx, dy));
        if (width < 3) return;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x0, y0);
        pose.rotate((float) Math.atan2(dy, dx));
        g.fill(0, -3, width, 4, INK);
        g.fill(0, -2, width, 3, 0xFF56717A);
        g.fill(0, -2, width, -1, PAPER);
        g.fill(0, -1, width, 1, 0xFF152E35);
        g.fill(0, -2, 3, 3, GOLD);
        g.fill(width - 3, -2, width, 3, GOLD);
        pose.popMatrix();
    }

    private static void pivot(GuiGraphicsExtractor g, int u, int v) {
        g.fill(u - 4, v - 4, u + 5, v + 5, INK);
        g.fill(u - 3, v - 3, u + 4, v + 4, 0xFFB36138);
        g.fill(u - 3, v - 3, u + 4, v - 1, GOLD);
        g.fill(u - 1, v - 1, u + 2, v + 2, INK);
        g.fill(u - 1, v - 1, u + 2, v, SILVER);
    }

    private void readings(GuiGraphicsExtractor g, int light) {
        // Add the fifth socket without moving the two trays, the scrubber
        // or any recipe slots which an existing tab already exposes.
        g.fill(82,20,204,39,0xff101f26);
        trim(g,82,21,20,20,overKey(FIT) ? PAPER : upgraded() ? MINT : 0xff38535c);
        if (!upgraded()) {
            int ink = overKey(FIT) ? GOLD : 0xff789195;
            g.fill(88,30,96,32,ink);
            g.fill(91,27,93,35,ink);
        }
        var scale = rates();
        var held = upgraded() ? scale.energy() : SINGLE;
        for (int i = 0; i < 3; ++i) {
            int start = 104 + 33 * i;
            g.fill(start,24,start+1,35,i == 0 ? GOLD : i == 1 ? MINT : SILVER);
        }
        ProcessArt.text(g, stalled() ? IDLE : scale.power(),121,26,30,GOLD);
        ProcessArt.text(g, stalled() ? held : scale.energy(),154,26,30,light);
        ProcessArt.text(g, stalled() ? WAIT : scale.duration(),187,26,30,PAPER);
    }

    private static void jaw(GuiGraphicsExtractor g, int u, int v, boolean closed, int color) {
        int spread = closed ? 8 : 10;
        for (int side = -1; side <= 1; side += 2) {
            int jaw = u + spread * side;
            g.fill(jaw - 1, v - 5, jaw + 2, v + 5, INK);
            g.fill(jaw, v - 4, jaw + 1, v + 4, color);
        }
    }

    /// The two wrists travel on opposite sides of the same turn. Only
    /// the outgoing wrist holds a sample. The empty one meets the next
    /// piece as the other hands off, not a second pickup per half turn.
    private void rotor(GuiGraphicsExtractor g, int left, int right, float phase, int light) {
        boolean jam = stalled();
        float t = Math.clamp((phase - .08F) / .84F, 0F, 1F);
        float ease = t * t * (3 - 2 * t);
        float bow = ease * (1 - ease) * 4;
        int u = Math.round(x(left) + (x(right)-x(left)) * ease);
        int v = Math.round(y(left) + (y(right)-y(left)) * ease);
        int backU = Math.round(x(right) + (x(left)-x(right)) * ease);
        int backV = Math.round(y(right) + (y(left)-y(right)) * ease);
        v = Math.round(v + (53-v) * bow);
        backV = Math.round(backV + (89-backV) * bow);
        if (jam) {
            g.item(plug, x(right)-8, y(right)-8);
            u = 129;
            v = Math.clamp(y(right),55,84);
            backU = 75;
            backV = Math.clamp(y(left),55,84);
        }
        bar(g,102,72,backU,backV);
        pivot(g,backU,backV);
        jaw(g,backU,backV,false,SILVER);
        bar(g,102,72,u,v);
        pivot(g,102,72);
        g.fill(100,71,104,73,light);
        jaw(g,u,v,jam || phase >= .05F && phase < .95F,light);
        g.item(samples[left],u-8,v-8);
    }

    private void shuttle(GuiGraphicsExtractor g, int left, int right, float phase, int light) {
        boolean carrying = phase < .5F;
        float arc = carrying ? phase * 2 : 2 - phase * 2;
        float sweep = arc * arc * (3 - 2 * arc);
        float rise = 4 * sweep * (1 - sweep);
        int u = Math.round(x(left) + (x(right) - x(left)) * sweep);
        int v = Math.max(49, Math.round(y(left) + (y(right) - y(left)) * sweep - 9 * rise));
        if (stalled()) {
            g.item(plug, x(right) - 8, y(right) - 8);
            u = 129;
            v = Math.min(y(right), 85);
        } else if (!carrying) {
            g.item(samples[left], x(right) - 8, y(right) - 8);
        }

        // A folding wrist clears the two tray lips even when the nearest
        // pockets are selected. Its payload only changes hands at the rim.
        int elbowX = Math.round(102 + (u - 102) * .52F + (14 * rise));
        int elbowY = Math.max(46, Math.round((v + 84) / 2F - 23));
        bar(g, 102, 86, elbowX, elbowY);
        bar(g, elbowX, elbowY, u, v);
        pivot(g, 102, 86);
        pivot(g, elbowX, elbowY);
        jaw(g,u,v,carrying,carrying ? light : SILVER);
        if (carrying) g.item(samples[left], u - 8, v - 8);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        g.blit(GuiPipeline.TEXTURED, JIG, 0, 0, 0, 0, 204, 122, 204, 122);
        int left = source(), right = target() + 9;
        int light = stalled() ? RED : MINT;
        readings(g, light);

        for (int key = 0; key < BLOCK; key++) {
            int u = x(key), v = y(key);
            if (key < 9 && key != left) g.item(samples[key], u - 8, v - 8);
            if (key == left || key == right || overKey(key)) {
                int color = overKey(key) ? PAPER : key == left ? MINT : stalled() ? RED : GOLD;
                trim(g, u - 10, v - 10, 20, 20, color);
                g.fill(u - 4, v + 7, u + 5, v + 9, color);
            }
        }

        if (upgraded()) rotor(g, left, right, frame.phase(), light);
        else shuttle(g, left, right, frame.phase(), light);

        if (overKey(BLOCK)) trim(g, 72, 98, 60, 11, PAPER);
        g.fill(75, 101, 80, 106, stalled() ? RED : MINT);
        g.fill(124, 101, 129, 106, stalled() ? RED : 0xFF486269);
        ProcessArt.text(g, stalled() ? RELEASE : STOPPER, 102, 99, 40, stalled() ? RED : PAPER);
        int thumb = 8 + Math.round(188 * frame.phase());
        if (thumb > 8) g.fill(8, 115, thumb, 117, light);
        if (!upgraded()) g.fill(101, 111, 103, 119, GOLD);
        g.fill(thumb - 1, 112, thumb + 2, 119, PAPER);
    }
}
