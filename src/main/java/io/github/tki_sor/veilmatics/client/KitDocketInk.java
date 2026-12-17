package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.planner.ProductionPlanner;
import io.github.tki_sor.veilmatics.server.KitDocketItem;
import io.github.tki_sor.veilmatics.server.DocketRun;
import io.github.tki_sor.veilmatics.server.KitOrder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

/// The same paper goes to both players. Its ink is permanent; the ticks along
/// the margin always reflect the *reader's* backpack, never the printer's.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class KitDocketInk {
    private KitDocketInk() {}

    @SubscribeEvent public static void receive(RegisterClientPayloadHandlersEvent event) {
        event.register(KitDocketItem.Read.TYPE, (job, context) -> ProductionPlanner.adopt(job.bill()));
    }

    @SubscribeEvent public static void register(RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(DocketRun.class, DocketSpread.Ink::new);
        event.register(KitDocketItem.Read.class, slip -> new Preview(slip.bill()));
    }

    private record Preview(KitDocketItem.Bill order) implements ClientTooltipComponent {
        @Override public int getWidth(Font font) { return 162; }
        private int lineHeight() {
            for (var row : order.rows()) if (row.tool() != 0) return 33;
            return 23;
        }

        @Override public int getHeight(Font font) { return 17 + lineHeight() * Math.ceilDiv(order.rows().size(), 2); }

        @Override public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor g) {
            int h = getHeight(font) - 3;
            g.fill(x, y, x + 162, y + h, 0xFF996E4E);
            g.fill(x + 1, y + 1, x + 161, y + h - 1, 0xFFF9DEAD);
            g.fill(x + 81, y + 13, x + 82, y + h - 1, 0xFFDCB981);
            g.fill(x + 3, y + 3, x + 159, y + 12, 0xFF273C40);
            WorkshopHud.text(g, Component.translatable("screen.veilmatics.kit.entries"), x + 6, y + 4, 149, 0xFFFDEBC7);
            var player = Minecraft.getInstance().player;
            int pitch = lineHeight();
            for (int i = 0; i < order.rows().size(); i++) {
                int a = x + 4 + 80 * (i & 1), b = y + 14 + pitch * (i / 2);
                var row = order.rows().get(i);
                int goal = row.target();
                int held = player == null ? 0 : row.count(player.getInventory());
                int done = Math.min(goal, held);
                int ink = done == goal ? 0xFF126454 : 0xFF8B4621;
                g.item(row.item().getDefaultInstance(), a, b + 1);
                if (row.tool() != 0) {
                    g.fill(a, b + 22, a + 2, b + 30, 0xFF996E4E);
                    WorkshopHud.text(g, KitOrder.drawingLabel(row.tool()), a + 4, b + 22, 69, 0xFF13584F);
                }
                g.fill(a, b + 19, a + 72, b + 20, 0xFFDDBD80);
                if (done != 0) g.fill(a, b + 19, a + Math.max(1, done * 72 / goal), b + 20, ink);
                WorkshopHud.text(g, Component.literal("× " + goal), a + 21, b, 51, 0xFF313D45);
                WorkshopHud.text(g, Component.literal(done == goal ? "✓" : "− " + (goal - done)),
                        a + 21, b + 9, 51, ink);
            }
        }
    }
}
