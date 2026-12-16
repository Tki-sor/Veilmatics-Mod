package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.core.registries.BuiltInRegistries;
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

/// A visual skin only. The standard crafting container, slots, recipe book,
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

    private Item lastResult = Items.AIR;
    private int lastBatch, lastSets;
    private Component count = Component.empty();
    private Component ticket = Component.empty();

    private KitScreen(CraftingMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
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
        WorkshopHud.text(g, title, 30, 5, 100, PAPER);
        WorkshopHud.text(g, TRAY, 9, 74, 67, 0xFFB6CBD0);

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
        if (result.isEmpty()) {
            WorkshopHud.text(g, EMPTY, 97, 14, 67, 0xFFB2CCD1);
            if (squares == 0) WorkshopHud.text(g, BOOK, 79, 74, 90, MINT);
        } else {
            int batch = result.getCount();
            if (sets == Integer.MAX_VALUE || !BuiltInRegistries.ITEM.getKey(result.getItem())
                    .getNamespace().equals(Veilmatics.MOD_ID)) sets = 1;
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

    @Override protected void extractLabels(GuiGraphicsExtractor g) {
        if (imageWidth != 176 || imageHeight != 166) super.extractLabels(g);
    }
}
