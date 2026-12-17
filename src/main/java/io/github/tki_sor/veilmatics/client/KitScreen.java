package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.planner.ProductionPlanner;
import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.research.Technology;
import io.github.tki_sor.veilmatics.server.KitOrder;
import io.github.tki_sor.veilmatics.server.Manufacturing;
import io.github.tki_sor.veilmatics.server.KitQuote;
import io.github.tki_sor.veilmatics.server.KitDocketItem;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import io.github.tki_sor.veilmatics.server.KitShort;
import io.github.tki_sor.veilmatics.server.StudyIssue;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.inventory.RecipeBookType;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

/// An optional ticket in the margin. The standard crafting container, slots, recipe book,
/// focus traversal and JEI integration stay with Minecraft's original menu.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class KitScreen extends CraftingScreen implements WorkshopSurface {
    private static final Identifier PANEL =
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "textures/gui/kitting.png");
    private static final Component BOOK = Component.translatable("screen.veilmatics.kit.book");
    private static final Component EMPTY = Component.translatable("screen.veilmatics.kit.empty");
    private static final Component TRAY = Component.translatable("container.inventory");
    private static final int PAPER = 0xFFF5E7C5;
    private static final int MINT = 0xFF8FDFC5;

    private static final String KIT = "screen.veilmatics.kit.";
    private List<KitOrder> bill = ProductionPlanner.equipment();
    private final Inventory pack;
    private int selected, pressed, pending, stamp;
    private @Nullable KitShort slip;

    private Item lastResult = Items.AIR;
    private int lastBatch, lastSets;
    private Component count = Component.empty();
    private Component ticket = Component.empty();

    private KitScreen(CraftingMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        pack = inventory;
        firstDue();
    }

    // A requisition may list future machinery. Only preparing a new craft
    // needs the technology; picking up or shipping finished stock never does.
    static @Nullable Technology missing(Item product) {
        var player = Minecraft.getInstance().player;
        if (player == null || player.hasInfiniteMaterials()) return null;
        var tech = TechTree.forItem(product);
        return tech != null && !ResearchClient.view().known(tech.id()) ? tech : null;
    }

    static Component requirement(Technology tech) {
        var line = Manufacturing.requires(tech).copy().withColor(0xFFBB77);
        int done = TechnologyPlot.portion(ResearchClient.view(), tech.id(), 100);
        if (done > 0) line.append("  " + done + "%");
        return line;
    }

    private void firstDue() {
        selected = 0;
        for (int i = 0; i < bill.size(); i++) if (bill.get(i).needed(pack) > 0) {
            selected = i;
            break;
        }
    }

    boolean atBench() {
        var player = minecraft.player;
        return player != null && player.isAlive() && player.containerMenu == menu;
    }

    void file(List<KitOrder> next) {
        if (!atBench() || !idle() || next.isEmpty()) return;
        var order = new KitDocketItem.Bill(next);
        ProductionPlanner.adopt(order);
        bill = order.rows();
        pending = stamp = pressed = 0;
        slip = null;
        firstDue();
    }

    public record Endorsement(boolean ready, Component note) {}

    /// The JEI preview is a dry run. Accepting it only edits this local
    /// requisition; no crafting, paper or personal items change hands.
    public Endorsement endorse(KitOrder drawing, boolean apply) {
        if (!atBench() || !idle() || pending != 0)
            return new Endorsement(false, Component.translatable(KIT + "dieBusy"));
        int at = 0;
        while (at < bill.size() && bill.get(at).catalogIndex() < drawing.catalogIndex()) ++at;
        var old = at < bill.size() && bill.get(at).item() == drawing.item() ? bill.get(at) : null;
        if (old == null && bill.size() >= KitOrder.LINES)
            return new Endorsement(false, Component.translatable(KIT + "dieFull", KitOrder.LINES));
        var row = old == null ? drawing : drawing.resize(old.target());
        if (apply) {
            if (!row.equals(old)) {
                var next = new java.util.ArrayList<>(bill);
                if (old == null) next.add(at, row);
                else next.set(at, row);
                file(next);
            }
            selected = at;
        }
        var name = row.item().getDefaultInstance().getHoverName();
        if (row.tool() != 0) name = Component.translatable(KIT + "dieProduct", name, KitOrder.drawingLabel(row.tool()));
        var mode = old == null ? "dieAdd" : row.equals(old) ? "dieFocus" : "dieSwap";
        return new Endorsement(true, Component.translatable(KIT + mode, name, row.target()));
    }

    @SubscribeEvent public static void opened(ScreenEvent.Opening event) {
        if (!(event.getNewScreen() instanceof CraftingScreen view) || view.getClass() != CraftingScreen.class
                || !(view.getTitle().getContents() instanceof TranslatableContents text)
                || !text.getKey().equals("block.veilmatics.picking_bench")) return;
        var worker = Minecraft.getInstance().player;
        if (worker != null) event.setNewScreen(new KitScreen(view.getMenu(), worker.getInventory(), view.getTitle()));
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        if (imageWidth != 176 || imageHeight != 166) return;
        g.pose().pushMatrix();
        g.pose().translate(leftPos, topPos);
        g.blit(GuiPipeline.TEXTURED, PANEL, 0, 0, 0, 0, 176, 166, 176, 166);
        WorkshopHud.text(g, title, 30, 5, canRequest() ? 56 : 100, PAPER);
        if (sampling()) samples(g);
        else WorkshopHud.text(g, TRAY, 9, 74, 67, 0xFFB6CBD0);

        int squares = 0, sets = Integer.MAX_VALUE;
        for (int i = 0; i < 9; i++) {
            var stack = menu.getSlot(1 + i).getItem();
            if (stack.isEmpty()) continue;
            int x = 35 + (i % 3) * 18;
            int y = 31 + (i / 3) * 18;
            g.fill(x, y, x + 6, y + 1, 0xFFE7AF71);
            sets = Math.min(sets, stack.getCount());
            squares++;
        }
        var result = menu.getResultSlot().getItem();
        if (squares == 0 && canRequest()) {
            drawOrder(g);
        } else if (result.isEmpty()) {
            WorkshopHud.text(g, EMPTY, 97, 14, 67, 0xFFB2CCD1);
            if (squares == 0 && idle()) edit(g, null);
        } else {
            int batch = result.getCount();
            if (sets == Integer.MAX_VALUE || !KitOrder.workshopItem(result.getItem())) sets = 1;
            if (lastResult != result.getItem() || lastBatch != batch || lastSets != sets) {
                lastResult = result.getItem();
                lastBatch = batch;
                lastSets = sets;
                // A batch preview, never a promise of available inventory space.
                ticket = Component.literal(batch + " × " + sets);
                count = Component.literal("× " + (batch * sets));
            }
            for (int i = 0; i < 3; i++) {
                int color = i < sets ? MINT : 0xFF478577;
                int x = 94 + i * 6;
                for (int d = -3; d <= 3; d++)
                    g.fill(x - Math.abs(d), 43 + d, x - Math.abs(d) + 2, 44 + d, color);
            }
            for (int i = 0; i < Math.min(sets, 4); i++)
                g.fill(154, 52 - i * 7, 163, 54 - i * 7, i == 3 ? PAPER : MINT);
            g.text(font, ticket, 130 - font.width(ticket) / 2, 14, MINT, false);
            g.text(font, count, 132 - font.width(count) / 2, 61, PAPER, false);
            WorkshopHud.text(g, result.getHoverName(), 80, 74, 88, MINT);
        }
        g.pose().popMatrix();
    }


    @SubscribeEvent public static void slips(RegisterClientPayloadHandlersEvent event) {
        event.register(StudyIssue.TYPE, (parcel, context) -> {
            if (Minecraft.getInstance().gui.screen() instanceof SampleSlip sample) sample.accept(parcel);
        });
        event.register(KitQuote.TYPE, (quote, context) -> {
            if (Minecraft.getInstance().gui.screen() instanceof DocketDesk editor) editor.accept(quote);
        });
        event.register(KitShort.TYPE, (card, context) -> {
            if (Minecraft.getInstance().gui.screen() instanceof KitScreen desk && desk.menu.containerId == card.menuId()
                    && desk.pending == card.button() && desk.canRequest()) {
                desk.pending = 0;
                desk.slip = card;
            }
        });
    }

    private boolean canRequest() {
        return !bill.isEmpty() && idle();
    }

    private boolean idle() {
        return imageWidth == 176 && imageHeight == 166
                && !(width < 379 && minecraft.player != null
                && minecraft.player.getRecipeBook().isOpen(RecipeBookType.CRAFTING))
                && menu.getCarried().isEmpty() && gridEmpty();
    }

    private boolean gridEmpty() {
        for (int i = 1; i <= 9; i++) if (menu.getSlot(i).hasItem()) return false;
        return true;
    }

    private boolean sampling() {
        var state = ResearchClient.view();
        return idle() && !state.paused() && !state.project().isEmpty();
    }

    private void samples(GuiGraphicsExtractor g) {
        boolean over = action(g.mouseX() - leftPos, g.mouseY() - topPos) == 7;
        g.fill(5, 72, 76, 83, over ? 0xFF375252 : 0xFF132830);
        g.fill(5, 72, 7, 83, over ? PAPER : 0xFFE19E68);
        WorkshopHud.text(g, SampleSlip.tr("title"), 10, 74 + (over && pressed == 7 ? 1 : 0), 55, over ? PAPER : MINT);
        for (int i = -2; i <= 2; i++)
            g.fill(70 - Math.abs(i), 77 + i, 72 - Math.abs(i), 78 + i, over ? PAPER : MINT);
        if (over) g.setComponentTooltipForNextFrame(font, List.of(SampleSlip.tr("title"), SampleSlip.tr("open")),
                g.mouseX(), g.mouseY());
    }

    private int action(double x, double y) {
        if (x >= 5 && x < 76 && y >= 72 && y < 84 && sampling()) return 7;
        if (x >= 78 && x < 169 && y >= 72 && y < 84 && idle()) return 5;
        if (!canRequest()) return 0;
        if (x >= 146 && x < 173 && y >= 28 && y < 53 && ModulePackScreen.batch(bill) > 0) return 6;
        if (x >= 90 && x < 165 && y >= 55 && y < 71) return 4;
        if (x < 88 || x >= 173 || y < 4 || y >= 24) return 0;
        if (x < 101) return bill.size() == 1 ? 0 : 1;
        if (x >= 160) return bill.size() == 1 ? 0 : 3;
        return 2;
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (event.isLeftMouse() && (pressed = action(event.x() - leftPos, event.y() - topPos)) != 0)
            return true;
        slip = null;
        pending = 0;
        return super.mouseClicked(event, twice);
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (!event.isLeftMouse() || pressed == 0) return super.mouseReleased(event);
        int key = pressed;
        pressed = 0;
        if (key != action(event.x() - leftPos, event.y() - topPos)) return true;
        if (key == 7) {
            minecraft.gui.pushScreenLayer(new SampleSlip(this));
            return true;
        }
        if (key == 6) {
            ModulePackScreen.open(this,bill);
            return true;
        }
        if (key == 5) {
            minecraft.gui.pushScreenLayer(new DocketDesk(this, pack, bill));
            return true;
        }
        if (key == 4) {
            if (stamp == 0 && minecraft.player != null && KitDocketItem.hasSheet(minecraft.player)
                    && KitDocketItem.fits(minecraft.player)) {
                ClientPacketDistributor.sendToServer(new KitDocketItem.Print(menu.containerId, new KitDocketItem.Bill(bill)));
                stamp = 9;
            }
            return true;
        }
        pending = 0;
        slip = null;
        if (key != 2) {
            selected = Math.floorMod(selected + key - 2, bill.size());
        } else if (minecraft.gameMode != null && bill.get(selected).needed(pack) > 0) {
            var tech = missing(bill.get(selected).item());
            if (tech != null) {
                if (minecraft.player != null) minecraft.player.sendOverlayMessage(requirement(tech));
                return true;
            }
            pending = bill.get(selected).button();
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, pending);
        }
        return true;
    }

    @Override public void containerTick() {
        super.containerTick();
        if (stamp > 0) stamp--;
        if ((slip != null || pending != 0) && !canRequest()) {
            slip = null;
            pending = 0;
        }
    }

    private void stamp(GuiGraphicsExtractor g, boolean hover) {
        boolean down = stamp > 4 || hover && pressed == 4;
        int y = down ? 57 : 55;
        int edge = hover ? 0xFFE9AE72 : 0xFF557174;
        g.fill(90, y + 1, 165, 71, 0xFF091619);
        g.fill(91, y, 164, 69, hover ? 0xFF415357 : 0xFF2B3F44);
        g.fill(91, y, 164, y + 1, edge);
        g.fill(154, y + 4, 161, y + 5, edge);
        g.fill(154, y + 7, 161, y + 8, edge);
        g.item(ContentRegistry.SITE_DOCKET.get().getDefaultInstance(), 95, y - 1);
        WorkshopHud.text(g, Component.translatable(KIT + "stamp"), 115, y + 3, 36, hover ? PAPER : MINT);
        if (hover && minecraft.player != null) {
            String need = !KitDocketItem.hasSheet(minecraft.player) ? "paper"
                    : !KitDocketItem.fits(minecraft.player) ? "space" : "cost";
            g.setComponentTooltipForNextFrame(font, List.of(Component.translatable(KIT + "sheet", bill.size()),
                    Component.translatable(KIT + need)), g.mouseX(), g.mouseY());
        }
    }

    private void edit(GuiGraphicsExtractor g, @Nullable Component warning) {
        boolean over = action(g.mouseX() - leftPos, g.mouseY() - topPos) == 5;
        int tint = warning != null && !over ? 0xFFFF9F6A : over ? PAPER : MINT;
        g.fill(78, 72, 169, 83, over ? 0xFF375252 : 0xFF132830);
        g.fill(78, 72, 80, 83, over ? PAPER : 0xFF548983);
        int dy = pressed == 5 && over ? 1 : 0;
        WorkshopHud.text(g, warning != null && !over ? warning : Component.translatable(KIT + "draft"),
                83, 74 + dy, 74, tint);
        // The small pencil is deliberately clear of the recipe grid and the first pack slot.
        for (int i = 0; i < 6; i++) g.fill(159 + i, 79 - i + dy, 161 + i, 81 - i + dy, i < 2 ? PAPER : tint);
        if (over) g.setComponentTooltipForNextFrame(font, List.of(Component.translatable(KIT + "unbound"), BOOK),
                g.mouseX(), g.mouseY());
    }

    private void drawOrder(GuiGraphicsExtractor g) {
        var entry = bill.get(selected);
        int need = entry.needed(pack);
        int x = g.mouseX() - leftPos, y = g.mouseY() - topPos;
        int hover = action(x, y);
        var blocked = need == 0 ? null : missing(entry.item());
        int ink = need == 0 ? MINT : blocked != null || slip != null ? 0xFFFF9F6A : PAPER;
        // The index tabs occupy the ticket window, outside all vanilla slots.
        g.fill(88, 4, 173, 24, 0xFF091619);
        g.fill(101, 5, 160, 23, hover == 2 ? 0xFF375252 : 0xFF1D3338);
        g.fill(102, 22, 159, 23, 0xFF3B5657);
        g.fill(102 + 57 * selected / bill.size(), 22, 102 + 57 * (selected + 1) / bill.size(), 23, ink);
        if (bill.size() > 1) {
            for (int i = -3; i <= 3; i++) {
                int d = Math.abs(i);
                g.fill(92 + d, 14 + i, 94 + d, 15 + i, hover == 1 ? PAPER : MINT);
                g.fill(167 - d, 14 + i, 169 - d, 15 + i, hover == 3 ? PAPER : MINT);
            }
        }
        g.item(entry.item().getDefaultInstance(), 104, 6);
        WorkshopHud.text(g, need == 0 ? Component.translatable(KIT + "ready") : Component.literal("×" + need),
                124, 10, 32, ink);
        stamp(g, hover == 4);
        int copies = ModulePackScreen.batch(bill);
        if (copies > 0) {
            // This narrow stack is to the right of the vanilla result slot.
            int dy = hover == 6 && pressed == 6 ? 1 : 0;
            g.fill(146,28,173,53,hover == 6 ? 0xff375252 : 0xff142a31);
            g.fill(151,31+dy,165,33+dy,MINT);
            g.fill(154,34+dy,168,36+dy,PAPER);
            String count = "×"+copies;
            g.text(font,count,159-font.width(count)/2,40+dy,PAPER,false);
            if (hover == 6) g.setComponentTooltipForNextFrame(font,
                    List.of(ModulePlanner.text("kit.reopen",copies),ModulePlanner.text("kit.reopen_tip")),
                    g.mouseX(),g.mouseY());
        }
        if (hover > 0 && hover < 4) {
            int i = Math.floorMod(selected + hover - 2, bill.size());
            var target = bill.get(i);
            var name = target.item().getDefaultInstance().getHoverName();
            if (target.tool() != 0) name = Component.translatable(KIT + "dieProduct", name, KitOrder.drawingLabel(target.tool()));
            var title = Component.translatable(KIT + "line", i + 1, bill.size(), name);
            var supply = Component.translatable(KIT + "stock", target.target(), target.count(pack));
            Component tap = Component.translatable(KIT + (hover != 2 ? "turn" : need == 0 ? "complete" : "tap"),
                    target.needed(pack));
            var tech = hover == 2 ? blocked : target.needed(pack) == 0 ? null : missing(target.item());
            var lines = tech == null ? List.of(title, supply, tap)
                    : hover == 2 ? List.of(title, supply, requirement(tech))
                    : List.of(title, supply, requirement(tech), tap);
            g.setComponentTooltipForNextFrame(font, lines, g.mouseX(), g.mouseY());
        }
        var card = slip;
        if (card == null) {
            edit(g, null);
            return;
        }
        for (int i = 0; i < 9; i++) {
            var material = card.recipe().get(i);
            if (material == Items.AIR) continue;
            int a = 30 + 18 * (i % 3), b = 17 + 18 * (i / 3);
            boolean shortOn = (card.shortMask() & (1 << i)) != 0;
            int color = shortOn ? 0xFFFF9161 : 0xFF609C88;
            var stack = material.getDefaultInstance();
            g.item(stack, a, b);
            g.fill(a, b, a + 16, b + 16, shortOn ? 0x4F522314 : 0xAE102728);
            g.fill(a + 2, b + 14, a + 14, b + 16, color);
            if (x >= a && x < a + 16 && y >= b && y < b + 16)
                g.setComponentTooltipForNextFrame(font, List.of(stack.getHoverName(),
                        Component.translatable(KIT + (shortOn ? "miss" : "available"), card.sets())),
                        g.mouseX(), g.mouseY());
        }
        edit(g, Component.translatable(KIT + (card.shortMask() == 0 ? "mismatch" : "short")));
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        if (imageWidth != 176 || imageHeight != 166) super.extractLabels(g);
    }
}
