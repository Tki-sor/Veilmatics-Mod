package io.github.tki_sor.veilmatics.client.processscene;

import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;

import io.github.tki_sor.veilmatics.client.BankProjection;
import io.github.tki_sor.veilmatics.client.planner.ProductionPlanner;
import io.github.tki_sor.veilmatics.server.CrystalBank;
import io.github.tki_sor.veilmatics.server.CrystalBank.Circuit;
import io.github.tki_sor.veilmatics.server.CrystalBank.Setup;
import io.github.tki_sor.veilmatics.server.KitOrder;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import java.util.List;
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
    private int warning, docketNotice;
    private List<KitOrder> bill;
    private int docketX;

    BankScreen(Screen parent, int count, boolean boosted, boolean condense) {
        super(parent, word("bank"), 159, 36, GREEN);
        bank = new CrystalBank(new Setup(count, boosted, condense, false));
        bill = KitOrder.forEquipment(bank.equipment());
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
        bill = KitOrder.forEquipment(bank.equipment());
        docketNotice = 0;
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
        if (docketNotice != 0) docketNotice -= Integer.signum(docketNotice);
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
        int copyWidth = Math.min(44, (dock-11)/2);
        docketX = split + dock - copyWidth - 2;
        key(split, foot-49, docketX-split-3, 16, () -> word(parent instanceof ProductionPlanner board ?
                same(board) ? "kit.return" : "kit.revise" : "plan"), this::plan, () -> true);
        key(docketX, foot-49, copyWidth, 16, () -> word(copied() ? "kit.copied" : "kit.copy"),
                this::copy, this::copied);
    }

    private boolean copied() {
        return !bill.isEmpty() && bill.equals(ProductionPlanner.equipment());
    }

    private void copy() {
        docketNotice = !bill.isEmpty() && ProductionPlanner.pinEquipment(bank.equipment()) ? 45 : -45;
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
        boolean preview = g.mouseX() >= docketX && g.mouseX() < split+dock-2
                && g.mouseY() >= foot-49 && g.mouseY() < foot-33;
        if (preview) {
            manifest(g);
            return;
        }
        if (docketNotice != 0) {
            chip(g, frame.left()+5, frame.top()+5,
                    word(docketNotice > 0 ? "kit.at_bench" : "kit.no_link"), docketNotice > 0 ? GREEN : RED);
        } else if (warning > 0) {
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

    /// The full installation bill is independent of the cutaway being
    /// inspected. Only the player's local pockets are read here; the bench
    /// checks both pockets and stock again before reserving anything.
    private void manifest(GuiGraphicsExtractor g) {
        var player = Minecraft.getInstance().player;
        if (player == null || bill.isEmpty()) return;
        int width = Math.min(frame.width() - 8, 220);
        int line = Math.clamp((frame.height() - 49) / bill.size(), 9, 18);
        int height = 40 + line * bill.size();
        int left = frame.right() - width - 4;
        int right = left + width;
        int top = frame.top() + (frame.height()-height)/2;
        int bottom = top + height;
        g.fill(left+2, top+2, right+2, bottom+2, 0x88000000);
        g.fill(left, top, right, bottom, BASE);
        g.fill(left, top, right, top+16, RAISED);
        g.outline(left, top, width, height, RIM);
        var quantities = word("kit.header");
        var caption = word("kit.total", bank.parts().size());
        label(g, left+6, top+4, width-font.width(quantities)-16, caption, INK);
        g.text(font, quantities, right-5-font.width(quantities), top+4, WATER, false);
        int row = top + 17;
        int icon = Math.min(16, line-1);
        for (var order : bill) {
            int have = order.count(player.getInventory());
            int color = have < order.target() ? COPPER : GREEN;
            if (((row-top-17)/line & 1) == 1) g.fill(left+2, row, right-2, row+line, PANEL);
            g.fill(left+2, row+1, left+3, row+line-1, color);
            var iconStack = order.item().getDefaultInstance();
            g.pose().pushMatrix();
            try {
                g.pose().translate(left+6, row+(line-icon)/2);
                g.pose().scale(icon/16F);
                g.item(iconStack, 0, 0);
            } finally {
                g.pose().popMatrix();
            }
            var amount = have + " / " + order.target();
            int x = right-5-font.width(amount);
            int y = row+(line-8)/2;
            label(g, left+icon+10, y, x-left-icon-14, iconStack.getHoverName(), STEEL);
            g.text(font, amount, x, y, color, false);
            row += line;
        }
        g.fill(left+4, row+1, right-4, row+2, RIM);
        label(g, left+5, bottom-18, width-10,
                word(copied() ? "kit.at_bench" : "kit.commit"), GREEN);
        label(g, left+5, bottom-9, width-10, word("kit.excludes"), STEEL);
    }
}
