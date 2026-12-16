package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.planning.FinTrial;
import io.github.tki_sor.veilmatics.client.jei.ProcessPreview.Switch;
import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import io.github.tki_sor.veilmatics.simulation.CondensingJacket;
import io.github.tki_sor.veilmatics.simulation.planning.CondenserDuty;
import net.minecraft.world.level.material.Fluids;

/// Five independently covered faces around a boiler. A second control is
/// the stack of fin modules: lift its copper handle, drag it to a free
/// socket. Moving it never edits the machine or displaces a real stack.
final class CoolingPlate extends ProcessPlate {
    private static final int[] X = {96, 96, 120, 96, 76}, Y = {23, 44, 55, 66, 81};
    private static final Switch[] FACES = {Switch.COVER, Switch.GRID, Switch.TWIN, Switch.CORE, Switch.STORE};
    private static final List<ServiceTag> LINKS = List.of(Route.BUFFER.at(48, 24),
            Route.RECUPERATOR.at(65, 24, text("recover.try")), Route.MIST.at(80, 24, text("mist.link")));
    private static final int ACCESS = 0xFF49636A, GUNMETAL = 0xFF1B303A, BRONZE = 0xFF985A3F;
    private boolean rackGrabbed;

    CoolingPlate(MachineRecipe recipe) { super(recipe, null, new Track(143, 94, 52)); }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        retained(builder, recipe.kept().getFirst(), 10, 96, text("cooling.direct"));
        retained(builder, recipe.kept().get(1), 35, 96, text("steam.return"));
        retained(builder, new MachineRecipe.Stack(MachineRecipe.Port.TOP, ContentRegistry.FIN_BANK_ITEM.get(), 1),
                60, 96, text("cooling.optional"));
        ProcessLayout.medium(builder, Fluids.WATER, bucket, "jacket", 24, 37, 14, 51, text("cooling.air"));
    }

    int waterMb() { return preview().setting(0, ProcessWater.BUCKET_MB); }
    private FinTrial rack() { return FinTrial.unpack(preview().setting(1, 3)); }
    int ventMask() { return rack().exposed(); }
    int openFaces() { return rack().openFaces(); }
    int initialHeatJ() { return preview().setting(2, 0); }
    void selectJacket(int waterMb, int mask, int heatJ) { selectJacket(waterMb, mask, heatJ, 0, 0); }
    void selectJacket(int waterMb, int mask, int heatJ, int fitted, int ducts) {
        preview().settingAt(0, Math.clamp(waterMb, 0, ProcessWater.RESERVE_MB));
        preview().settingAt(1, FinTrial.fromMachine(mask & 31, fitted & 31, ducts).pack());
        preview().settingAt(2, Math.clamp(heatJ, 0, CondensingJacket.MAX_HEAT_J));
    }

    @Override List<ServiceTag> tags() { return LINKS; }
    private boolean fins(double x, double y) { return inside(x, y, 46, 38, 29, 51); }
    @Override boolean regulator(double x, double y) {
        return inside(x, y, 12, 32, 34, 60) || fins(x, y);
    }
    @Override void beginAdjust(double x, double y) {
        rackGrabbed = fins(x, y);
        adjust(x, y);
    }
    @Override void adjust(double x, double y) {
        if (!rackGrabbed) {
            int buckets = Math.clamp((int)Math.round((88 - y) * 16 / 51), 0, 16);
            preview().settingAt(0, buckets * ProcessWater.BUCKET_MB);
            return;
        }
        if (x >= 76) {
            int to = face(x, y);
            if (to >= 0) preview().settingAt(1, rack().move(to).pack());
        } else if (x >= 43) {
            preview().settingAt(1, rack().stack((int)Math.round((84 - y) / 10)).pack());
        }
    }

    private int face(double x, double y) {
        for (int i = 0; i < 5; i++) if (inside(x, y, X[i], Y[i], 14, 14)) return i;
        return -1;
    }
    @Override Switch switchAt(double x, double y) {
        int i = face(x, y);
        return i < 0 ? Switch.NONE : FACES[i];
    }
    @Override void operate(Switch key) {
        for (int i = 0; i < 5; i++) if (key == FACES[i]) preview().settingAt(1, rack().toggle(i).pack());
    }

    CondenserDuty duty() { return rack().plan(waterMb(), initialHeatJ()); }

    private static void cassette(GuiGraphicsExtractor g, int x, int y, boolean selected, int color) {
        g.fill(x, y, x+14, y+14, selected ? PAPER : ACCESS);
        g.fill(x+1, y+1, x+13, y+13, INK);
        for (int i = 2; i <= 11; i += 3) g.fill(x+2, y+i, x+12, y+i+1, SILVER);
        g.fill(x+3, y+1, x+5, y+13, BRONZE);
        g.fill(x+4, y+1, x+5, y+13, color);
        g.fill(x+9, y+1, x+10, y+13, color);
    }

    private static void rack(GuiGraphicsExtractor g, FinTrial rack, int now, boolean hot) {
        // A separate travel for the new stack and the thermometric column.
        g.fill(45, 39, 81, 89, INK);
        g.fill(45, 39, 77, 40, ACCESS);
        g.fill(50, 41, 71, 85, GUNMETAL);
        g.fill(52, 43, 69, 84, INK);
        for (int n = 1; n <= CondensingJacket.MAX_FINS; n++) {
            boolean up = n <= rack.sections();
            int y = 84 - n * 10;
            for (int j = 0; j < 4; j++) {
                int top = y + j * 2 + 1;
                g.fill(52, top, 69, top+1, up ? (j == 0 ? PAPER : SILVER) : ACCESS);
            }
            if (up) {
                g.fill(54, y, 56, y+10, BRONZE);
                g.fill(64, y, 66, y+10, ACCESS);
                if (hot) {
                    int phase = now / 3 % 10;
                    g.fill(54, y+8-phase, 56, y+10-phase, GOLD);
                    g.fill(64, y+phase, 66, y+phase+2, MINT);
                }
            }
            g.fill(71, y, 75, y+1, up ? GOLD : ACCESS);
        }
        int cursor = 84 - rack.sections() * 10;
        g.fill(47, cursor-2, 53, cursor+3, INK);
        g.fill(46, cursor-1, 54, cursor+2, rack.canBuild() ? GOLD : ACCESS);
        g.fill(47, cursor-1, 51, cursor, PAPER);
        g.fill(48, 84, 74, 85, BRONZE);
        g.fill(77, 40, 83, 83, INK);
    }

    /// JEI paints its three native stacks before the animated widget. Only draw rims underneath them.
    static void sockets(GuiGraphicsExtractor g) {
        g.fill(7, 91, 79, 116, INK);
        for (int left = 8; left <= 58; left += 25) {
            g.fill(left, 94, left+20, 114, left == 58 ? BRONZE : ACCESS);
            g.fill(left+1, 95, left+19, 113, INK);
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var setup = rack();
        int elapsed = (int) (frame.phase() * stats.ticks());
        var reading = setup.plan(waterMb(), initialHeatJ()).at(elapsed);
        var state = reading.jacket();
        boolean burning = reading.generating();
        gauge(g, 24, 37, 51, waterMb(), ProcessWater.RESERVE_MB, ProcessWater.BUCKET_MB);
        ProcessArt.text(g, Component.literal(EngineeringUnits.volume(waterMb())), 28, 22, 38, WATER);
        rack(g, setup, elapsed, state.heatJ() > 0);
        for (int i = 0; i < 5; i++) {
            if (setup.pinned(i) || setup.trial(i)) {
                cassette(g, X[i], Y[i], highlighting(FACES[i]), setup.pinned(i) ? GOLD : MINT);
                continue;
            }
            boolean blocked = (setup.exposed() & (1 << i)) == 0;
            lever(g, X[i], Y[i], blocked, highlighting(FACES[i]));
            if (!blocked && state.heatJ() > 0) {
                int y = Y[i] - 1 - (elapsed / 3 + i) % 5;
                if (y >= 19) g.fill(X[i] + 5, y, X[i] + 10, y + 1, MINT);
            }
        }
        int heat = Math.min(36, Math.round(state.heatJ() * 36f / Math.max(1, state.capacityJ())));
        if (heat > 0) g.fill(78, 80 - heat, 82, 80, burning ? GOLD : RED);
        var scale = setup.roots() == 0 ? text("cooling.vents", setup.openFaces())
                : text("cooling.trace", setup.openFaces(), setup.ducts());
        ProcessArt.text(g, scale, 167, 26, 62, MINT);
        ProcessArt.text(g, Component.literal(EngineeringUnits.power(state.rejectionW())), 167, 42, 61, WATER);
        ProcessArt.text(g, Component.literal(EngineeringUnits.energy(state.heatJ())), 167, 58, 61, GOLD);
        electric(g, 139, 76, 56, burning ? Component.literal(EngineeringUnits.power(Electrical.STEAM_W)) : ZERO, true);
        rail(g, 143, 94, 52, frame.phase(), GOLD);
        int wait = state.waitTicks();
        Component status = !state.primed() ? text("cell.dry") : !burning ?
                wait < 0 ? text("cooling.sealed") : text("cooling.rest", EngineeringUnits.duration(Electrical.seconds(wait)))
                : text("cooling.working", EngineeringUnits.power(state.continuousW()));
        ProcessArt.text(g, status, 139, 107, 116, burning ? SILVER : RED);
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var setup = rack();
        int i = face(x, y);
        if (fins(x,y)) {
            tip.add(text("cooling.raise", setup.sections(),
                    EngineeringUnits.power(2 * setup.sections() * CondensingJacket.DUCT_W)));
            tip.add(text(setup.canBuild() ? "cooling.move" : "cooling.full"));
        } else if (regulator(x, y)) {
            tip.add(text("cooling.store", EngineeringUnits.energy(duty().atStart().capacityJ())));
        } else if (i >= 0) {
            tip.add(text("cooling.face." + i));
            if (setup.pinned(i)) tip.add(text("cooling.fixed"));
            else if (setup.trial(i)) tip.add(text("cooling.lower"));
            else tip.add(text((ventMask() & (1 << i)) != 0 ? "cooling.cover" : "cooling.uncover"));
        } else {
            tip.add(text("cooling.air"));
            tip.add(text("cooling.direct"));
        }
        if (setup.roots() != 0) tip.add(text("cooling.flux", setup.roots(), setup.ducts(),
                EngineeringUnits.power(setup.ducts() * CondensingJacket.DUCT_W)));
    }
}
