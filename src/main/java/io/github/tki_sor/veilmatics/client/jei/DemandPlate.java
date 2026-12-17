package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.GOLD;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.MINT;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;
import static mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.DemandSlipItem;
import io.github.tki_sor.veilmatics.simulation.DemandTape;
import io.github.tki_sor.veilmatics.simulation.DemandWatch;
import io.github.tki_sor.veilmatics.simulation.DemandTrial;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.recipe.IFocusGroup;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// A working load chart: the two shoulders are driven by the same ratchet
/// as the real relay. Sketches and pin changes live only in this JEI leaf.
final class DemandPlate extends ProcessPlate {
    private static final Identifier PARTS = ProcessArt.texture("relay_parts");
    private static final String SLIP = "veilmatics.load_trace";
    private static final int SOURCE = 5, RESTORE = 6;
    private static final int LEFT = 12, TOP = 37, WIDTH = 100;
    private static final int TRIP = 0xffbc3a20, TEAL = 0xff18685e, WALNUT = 0xff593723;
    private static final Component[] PINS = {Component.literal("2"), Component.literal("4"),
            Component.literal("6"), Component.literal("8")};
    private static final Component[] CAP_PINS = {Component.literal("10"), Component.literal("25"),
            Component.literal("50"), Component.literal("75")};
    private static final Component RESERVE = text("grid.reserve_outage");
    private static final Component[] PAPER_LABEL = {text("grid.tool"), text("grid.depot"),
            text("grid.site"), text("grid.sketch")};
    private static final int LENGTH = DemandTape.LIMIT * DemandTape.PERIOD;
    private static final Scrubber STRIP = new Scrubber() {
        @Override public boolean contains(double x, double y) {
            return x >= LEFT && x <= LEFT + WIDTH && y >= 79 && y < 94;
        }
        @Override public double fraction(double x, double y) {
            return Math.clamp((x - LEFT) / WIDTH, 0, 1);
        }
    };
    private ItemStack impression = ItemStack.EMPTY;
    private int reading = -1, red = -1;
    private boolean stored;
    private Component current = Component.empty(), mark = Component.empty();

    DemandPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("grid.shed"), text("grid.swap")), STRIP, LENGTH);
    }

    static MachineRecipe card() {
        return MachineRecipes.card(Machine.POWER_GRID, "relay", "grid.relay",
                List.of(stack(Port.REAR, Items.PAPER, 1)),
                List.of(stack(Port.TOP, ContentRegistry.DEMAND_WATCH_ITEM.get(), 1),
                        stack(Port.LEFT, ContentRegistry.SHAFT_FORK_ITEM.get(), 1)),
                List.of(stack(Port.FRONT, ContentRegistry.DEMAND_SLIP.get(), 1)),
                ProcessStats.unpowered(LENGTH), text("grid.load_begin"), text("grid.load_compare"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        retained(builder, recipe.kept().get(0), 6, 101, text("grid.load_watch"));
        ProcessIndicators.stack(builder, INPUT, recipe.inputs().getFirst(), 29, 101, text("grid.load_sheet"));
        var roll = recipe.outputs().getFirst();
        ProcessIndicators.stack(builder, OUTPUT, roll, 52, 101, text("grid.load_pin")).setSlotName(SLIP);
        // Looking up a printed sheet by use and by origin both open its own trace.
        builder.addInvisibleIngredients(CRAFTING_STATION).addItemStacks(roll.displayStacks());
        retained(builder, recipe.kept().get(1), 75, 101, text("grid.load_fork"));
    }

    void focus(IFocusGroup group) {
        for (var target : group.getAllFocuses()) {
            var sheet = target.getTypedValue().getItemStack().orElse(ItemStack.EMPTY);
            var tape = DemandSlipItem.read(sheet);
            if (tape == null || !tape.valid()) continue;
            impression = sheet.copyWithCount(1);
            preview().demand = new DemandTrial(tape);
            preview().cycleTicks(tape.durationTicks(), now());
            break;
        }
    }

    @Override boolean adjustable(IRecipeSlotDrawable slot) {
        return SLIP.equals(slot.getSlotName().orElse(""));
    }

    @Override void displayOrder(IRecipeSlotDrawable slot) {
        if (!impression.isEmpty() && !ItemStack.matches(impression, slot.getDisplayedItemStack().orElse(ItemStack.EMPTY))) {
            slot.clearDisplayOverrides();
            slot.createDisplayOverrides().add(impression);
        }
    }

    private DemandTrial spool() {
        var page = preview();
        if (page.demand == null) page.demand = new DemandTrial();
        return page.demand;
    }

    private static Component label(DemandTrial p) {
        if (p.reserve() && !p.sketch() && !p.onSite()) return RESERVE;
        return PAPER_LABEL[p.sketch() ? 3 : p.onSite() ? 2 : p.charging() ? 1 : 0];
    }

    private static String units(DemandTrial p, int raw) {
        return p.reserve() ? DemandWatch.percent(raw) + "%" : EngineeringUnits.power(raw);
    }

    private static void ordinate(ITooltipBuilder tip, DemandTrial p, int beat) {
        tip.add(text("grid.load_line", units(p, p.demand(beat))));
        if (p.reserve()) tip.add(text("grid.reserve_goal", EngineeringUnits.energy(p.storedJ(beat)),
                EngineeringUnits.energy(p.goalJ())));
    }

    private static void thresholds(ITooltipBuilder tip, DemandTrial p, int key) {
        int w = DemandWatch.threshold(key, p.reserve());
        tip.add(text(p.reserve() ? "grid.reserve_low" : "grid.load_drop", units(p, w)));
        int off = w + (p.reserve() ? DemandWatch.MAX / 10 : -DemandWatch.MAX / 8);
        tip.add(text(p.reserve() ? "grid.reserve_recover" : "grid.load_lift", units(p, off)));
    }

    @Override int keyAt(double x, double y) {
        if (x >= 12 && x < 70 && y >= 23 && y < 35) return SOURCE;
        if (y >= 98 && y < 119) {
            if (x >= 96 && x < 120) return RESTORE;
            if (x >= 126 && x < 198) return (int)(x - 126) / 18 + 1;
        }
        return -1;
    }

    @Override void pressKey(int key) {
        var p = spool();
        if (key == SOURCE) {
            p.next();
            preview().cycleTicks(p.period(), now());
        } else if (key == RESTORE) p.reset();
        else p.mark(key);
    }

    private static int value(double y) {
        return Math.clamp((int)Math.round((TOP + 40 - y) / 2.5), 0, 16) * DemandWatch.MAX / 16;
    }
    @Override boolean regulator(double x, double y) {
        return x >= LEFT && x < LEFT+WIDTH && y >= 35 && y < 79;
    }

    @Override void beginAdjust(double x, double y) {
        var p = spool();
        p.begin(p.beat(STRIP.fraction(x,y)), value(y));
    }
    @Override void adjust(double x, double y) {
        var p = spool();
        p.draw(p.beat(STRIP.fraction(x,y)), value(y));
    }

    @Override Component stage(double phase) {
        return text(spool().tripped(phase) ? upgraded() ? "grid.turned" : "grid.hold"
                : upgraded() ? "grid.prime" : "grid.together");
    }

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 256, 240);
    }

    private static void jaw(GuiGraphicsExtractor g, int center, int sign, boolean moving, int beat) {
        part(g, center-7, 72, (moving ? beat : 0) * 16, 225, 15, 15);
        part(g, center - 4 + sign * (moving ? 10 : 14), 72, moving ? 147 : 133, 225, 8, 14);
        g.fill(center-3, 89, center+4, 91, moving ? MINT : 0xff5e4540);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var p = spool();
        float phase = frame.phase();
        int selected = p.beat(phase);
        int power = p.demand(selected);
        if (stored != p.reserve()) {
            stored = p.reserve();
            reading = red = -1;
        }
        if (reading != power) {
            current = Component.literal(units(p, power));
            reading = power;
        }
        if (red != p.threshold()) {
            mark = Component.literal(units(p, p.threshold()));
            red = p.threshold();
        }
        ProcessArt.text(g, label(p), 44, 25, 42, overKey(SOURCE) ? TRIP : WALNUT);
        ProcessArt.text(g, mark, 94, 25, 36, TRIP);
        for (int j=0; j<p.size(); ++j) {
            int a = LEFT + WIDTH*j/p.size(), b = LEFT + WIDTH*(j+1)/p.size();
            int w = p.demand(j);
            if (w > 0) {
                int top = TOP + 40 - Math.max(1, (40*w + DemandWatch.MAX/2) / DemandWatch.MAX);
                g.fill(a, top, b-1, 77, p.changed(j) ? 0xff765aa0 : j == selected ? TEAL : 0xff54a189);
                g.fill(a, top, b-1, top+1, p.changed(j) ? 0xff41296c : TEAL);
            }
            if (p.output(j)) g.fill(a, 80, b, 83, TRIP);
            if (p.original(j)) g.fill(a, 85, b, 88, WALNUT);
        }
        int m = 77 - 40*p.threshold()/DemandWatch.MAX;
        if (stored) {
            // The return contact closes ten percentage points above the trip.
            for (int i = LEFT; i < LEFT + WIDTH; i += 5) g.fill(i, m-4, i+3, m-3, WALNUT);
        }
        g.fill(LEFT-1, m, LEFT+WIDTH+1, m+1, TRIP);
        g.fill(111, m-1, 115, m+2, TRIP);
        int x = LEFT + Math.round(phase*WIDTH);
        g.fill(x, 35, x+1, 90, 0xff382127);
        g.fill(x-2, 89, x+3, 92, WALNUT);
        int angle = Math.clamp(Math.round(32f * power / DemandWatch.MAX), 0, 32);
        part(g, 130, 28, (angle & 3)*64, (angle >> 2)*25, 64, 25);
        ProcessArt.text(g, current, 162, 53, 41, MINT);

        boolean hold = p.tripped(phase);
        int spin = frame.sprite(p.size(), 8);
        jaw(g, 138, 1, !hold, spin);
        jaw(g, 186, -1, hold == upgraded(), 7-spin);
        g.fill(157, 66, 168, 69, hold ? 0xffdd6634 : 0xff688582);
        if (hold) g.fill(158, 66, 167, 67, GOLD);
        if (overKey(RESTORE)) g.fill(98, 100, 117, 116, 0x3affde86);
        for (int i=0;i<4;++i) {
            int sx=126+i*18;
            boolean latched = i+1 == p.mark();
            if (latched) {
                g.fill(sx+1, 101, sx+16, 116, 0xff9c3e29);
                g.fill(sx+3, 114, sx+14, 115, GOLD);
            }
            ProcessArt.text(g, stored ? CAP_PINS[i] : PINS[i], sx+8, 103, 13, overKey(i+1) ? GOLD : latched ? PAPER : SILVER);
        }
    }

    @Override void describeMode(ITooltipBuilder tip, boolean swap, Ratings rates) {
        tip.add(text(swap ? "grid.load_swap" : "grid.load_shed"));
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var p = spool();
        ordinate(tip, p, p.beat(phase));
        tip.add(text("grid.load_track"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var p = spool();
        int key = keyAt(x,y);
        if (key == SOURCE) {
            tip.add(label(p));
            tip.add(text("grid.load_source"));
        } else if (key == RESTORE) tip.add(text("grid.load_restore"));
        else if (key >= 1) {
            thresholds(tip, p, key);
        } else if (regulator(x,y)) {
            int i = p.beat(STRIP.fraction(x,y));
            ordinate(tip, p, i);
            if (p.changed(i)) tip.add(text("grid.load_previous", units(p, p.previous(i))));
            tip.add(text(p.reserve() ? "grid.reserve_paint" : "grid.load_paint", units(p, value(y))));
        } else if (x >= 123 && y >= 64) {
            tip.add(stage(preview().frame(now()).phase()));
            describeMode(tip, upgraded(), rates());
        } else if (x >= 123 || x >= 71 && y < 35) {
            tip.add(text("grid.load_original", units(p, p.originalThreshold())));
            thresholds(tip, p, p.mark());
        }
    }
}
