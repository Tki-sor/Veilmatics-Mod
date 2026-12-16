package io.github.tki_sor.veilmatics.client.processscene;

import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;

import io.github.tki_sor.veilmatics.client.BankProjection;
import io.github.tki_sor.veilmatics.client.planner.ProductionPlanner;
import io.github.tki_sor.veilmatics.server.CrystalBank;
import io.github.tki_sor.veilmatics.server.CrystalBank.Circuit;
import io.github.tki_sor.veilmatics.server.CrystalBank.Setup;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/// An editable plan, not a world editor. Traffic is shown at the plant's rated duty.
final class BankScreen extends BenchScreen {
    private CrystalBank bank;
    private @Nullable Setup previous;
    private Circuit layer = Circuit.CORE;
    private BlockPos selected;
    private int warning;

    BankScreen(Screen parent, int count, boolean boosted, boolean condense) {
        super(parent, word("bank"), 159, 36, GREEN);
        bank = new CrystalBank(new Setup(count, boosted, condense, false));
        selected = bank.cells().getFirst();
    }

    private Setup layout() {
        return bank.setup();
    }

    private void change(Setup setup) {
        if (setup.equals(layout())) return;
        int cell = bank.cells().indexOf(selected), pump = bank.pumps().indexOf(selected);
        previous = layout();
        bank = new CrystalBank(setup);
        if (cell >= 0) selected = bank.cells().get(Math.min(setup.count() - 1, cell));
        else if (pump >= 0) selected = bank.pumps().get(Math.min(bank.pumps().size() - 1, pump));
        else if (!bank.ports().containsKey(selected)) selected = BlockPos.ZERO;
        warning = 0;
    }

    boolean apply(int count, boolean boosted, boolean condense) {
        if (!Setup.fits(count, boosted)) return false;
        change(new Setup(count, boosted, condense, layout().stacked()));
        Minecraft.getInstance().gui.setScreen(this);
        return true;
    }

    private void recount(int count, boolean boosted) {
        if (count < 1) return;
        if (!Setup.fits(count, boosted)) {
            warning = 48;
            return;
        }
        change(new Setup(count, boosted, layout().condense(), layout().stacked()));
    }

    @Override public void tick() {
        super.tick();
        if (warning > 0) --warning;
    }

    private boolean same(ProductionPlanner board) {
        var cfg = layout();
        return board.matchesLayout(cfg.count(), cfg.boosted(), cfg.condense());
    }

    private void plan() {
        var cfg = layout();
        if (parent instanceof ProductionPlanner board) {
            if (same(board)) onClose();
            else board.acceptLayout(cfg.count(), cfg.boosted(), cfg.condense());
        } else ProductionPlanner.openCircuit(this, cfg.count(), cfg.boosted(), cfg.condense());
    }

    private void layer(Circuit circuit) {
        layer = circuit;
        accent = switch (layer) {
            case WATER -> WATER;
            case POWER -> COPPER;
            case BELT -> INK;
            default -> GREEN;
        };
        if (layer != Circuit.CORE && !visible(selected)) selected = bank.cells().getFirst();
    }

    private boolean visible(BlockPos pos) {
        var part = bank.parts().get(pos);
        return layer == Circuit.CORE || part.circuit() == Circuit.CORE || part.circuit() == layer;
    }

    @Override void controls() {
        head(5, 36, "line", () -> layer(Circuit.BELT), () -> layer == Circuit.BELT);
        head(44, 36, "net", () -> layer(Circuit.POWER), () -> layer == Circuit.POWER);
        head(83, 36, "wet", () -> layer(Circuit.WATER), () -> layer == Circuit.WATER);
        head(122, 36, "all", () -> layer(Circuit.CORE), () -> layer == Circuit.CORE);
        head(161, 37, () -> word(BankProjection.showing(bank,layer) ? "site.disarm" : "site.project"),
                () -> BankProjection.toggle(bank,layer), () -> BankProjection.showing(bank,layer));
        int top = toolY();
        key(split, top, 19, 16, () -> Component.literal("−"), () -> recount(layout().count()-1, layout().boosted()), () -> false);
        key(split+dock-21, top, 19, 16, () -> Component.literal("+"), () -> recount(layout().count()+1, layout().boosted()), () -> false);
        keyRow(top + 19, new String[]{"flat", "tier"},
                i -> change(new Setup(layout().count(), layout().boosted(), layout().condense(), i == 1)),
                () -> layout().stacked() ? 1 : 0);
        keyRow(top + 37, new String[]{"normal", "fast"}, i -> recount(layout().count(), i == 1), () -> layout().boosted() ? 1 : 0);
        keyRow(top + 55, new String[]{"vent", "loop"},
                i -> change(new Setup(layout().count(), layout().boosted(), i == 1, layout().stacked())),
                () -> layout().condense() ? 1 : 0);
        key(split,foot-68,dock/2-1,16,() -> word("undo"),() -> { if (previous != null) change(previous); },() -> previous != null);
        key(split+dock/2+1,foot-68,dock-dock/2-3,16,() -> word("ports"),this::ports,() -> false);
        key(split, foot-49, dock-2, 16, () -> word(parent instanceof ProductionPlanner board ?
                same(board) ? "back_order" : "set_order" : "plan"), this::plan, () -> true);
    }

    private void ports() {
        var part = bank.parts().get(selected);
        Minecraft.getInstance().gui.setScreen(new SocketBench(this, part.state(), bank.ports().get(selected)));
    }

    @Override double seconds() { return Electrical.seconds(layout().ticks()); }
    @Override float fit() {
        boolean large = !layout().stacked() && layout().count() >= 3;
        return Math.min(frame.width() / (large ? 16f : 13.3f),
                frame.height() / (large ? layout().count() == 4 ? 12.8f : 10.6f : 9.3f));
    }
    @Override BenchRenderer.Subject model() { return new BankModel(bank, layer, selected, phase, completedBatches); }

    private @Nullable BlockPos pick(BenchProjection lens, double px, double py) {
        BlockPos best = null;
        double depth = Double.NEGATIVE_INFINITY;
        for (var at : bank.ports().keySet()) {
            if (!visible(at)) continue;
            var hit = lens.pick(px, py, -at.getX(), at.getY() - BankModel.offset(bank), -at.getZ(), .55);
            if (hit != null && hit.depth() > depth) {
                depth = hit.depth();
                best = at;
            }
        }
        return best;
    }

    @Override void tapped(BenchProjection lens, double px, double py, boolean alternate) {
        var choice = pick(lens, px, py);
        if (choice != null) {
            selected = choice;
            if (alternate) ports();
        }
    }

    @Override void details(GuiGraphicsExtractor g, BenchProjection lens) {
        int top = toolY();
        var m = bank.meters();
        var count = word("cell_count", layout().count());
        int space = dock - 43;
        label(g, split + 20 + Math.max(0, (space-font.width(count))/2), top + 4, space, count, INK);
        int dy = Math.clamp((room()-111)/3, 10, 17);
        int py = top + 76 + Math.max(0, (room()-114-3*dy)/3);
        switch (layer) {
            case WATER -> {
                pair(g, py, word("pump"), "× "+bank.pumps().size(), WATER);
                pair(g, py+dy, word("tube"), "× "+bank.pipes().size(), STEEL);
                pair(g, py+2*dy, word("saving"), flow(m.recycledMb()), GREEN);
            }
            case POWER -> {
                pair(g, py, word("wire"), "× "+bank.cables().size(), STEEL);
                pair(g, py+dy, word("power"), power(m.generatedW()), COPPER);
                pair(g, py+2*dy, word("spare"), power(Electrical.CABLE_W-m.generatedW()), GREEN);
            }
            case BELT -> {
                pair(g, py, word("lane"), perMinute(BeltTransfer.itemsPerMinute(layout().boosted())), INK);
                pair(g, py+dy, word("wafer"), perMinute(m.crystals()*60), GREEN);
                pair(g, py+2*dy, word("grain"), perMinute(m.crystals()*60), COPPER);
            }
            default -> {
                pair(g, py, word("wafer"), perMinute(m.crystals()*60), GREEN);
                pair(g, py+dy, word("power"), power(m.generatedW()), COPPER);
                pair(g, py+2*dy, word("makeup"), flow(m.freshMb()), WATER);
            }
        }
        if (warning > 0) {
            chip(g, frame.left()+5, frame.top()+5, word("limited", power(Math.min(Electrical.STEAM_W,Electrical.CABLE_W))), RED);
        } else {
            var hover = frame.containsPoint(g.mouseX(), g.mouseY()) ? pick(lens, g.mouseX(), g.mouseY()) : null;
            var at = hover == null ? selected : hover;
            var info = bank.parts().get(at).state().getBlock().getName();
            chip(g, frame.left()+5, frame.top()+5, info, hover == null ? accent : INK);
        }
        if (frame.height() >= 196 || BankProjection.showing(bank,layer)) {
            label(g, frame.left()+8, frame.bottom()-15, frame.width()-43,
                    word(BankProjection.showing(bank,layer) ? "site.pinned" : "bank_hint"), STEEL);
        }
    }
}
