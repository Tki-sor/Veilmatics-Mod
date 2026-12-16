package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.server.SiteCaseItem.KEY;
import static io.github.tki_sor.veilmatics.server.SiteCaseItem.LIMIT;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.KitOrder;
import io.github.tki_sor.veilmatics.server.SiteCaseItem;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

/// The upper tray is the actual held case. The lower rail is the user's real
/// hotbar. No ghost inventory is created when opening or closing this view.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class SiteCaseScreen extends Screen implements WorkshopSurface {
    private static final int WIDTH = 236, HEIGHT = 150;
    private static final int PAPER = 0xFFF4E6C1, AQUA = 0xFF77E3C3, RUST = 0xFFE49C66;
    private static final int STEEL = 0xFF506774, SHADE = 0xFF0F1D2A, BLUE = 0xFF23394A;
    private static final int CROSS = 99, DRAWER = 32;
    private final int slot;
    private int pressed = -1;
    private SiteCaseItem.@Nullable Pick hold;

    @SubscribeEvent public static void receive(RegisterClientPayloadHandlersEvent event) {
        event.register(SiteCaseItem.Open.TYPE, (request, context) -> {
            var mc = Minecraft.getInstance();
            if (mc.player != null && mc.gui.screen() == null
                    && mc.player.getInventory().getSelectedSlot() == request.handSlot()
                    && SiteCaseItem.units(mc.player.getMainHandItem()) > 0)
                mc.gui.setScreen(new SiteCaseScreen(request.handSlot()));
        });
    }

    @SubscribeEvent public static void register(RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(SiteCaseItem.Contents.class, Preview::new);
    }

    private record Preview(SiteCaseItem.Contents stock) implements ClientTooltipComponent {
        @Override public int getWidth(Font font) { return 146; }
        @Override public int getHeight(Font font) { return 16 + 22 * Math.ceilDiv(stock.stock().rows().size(), 4); }
        @Override public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor g) {
            g.fill(x, y, x + 146, y + getHeight(font) - 2, BLUE);
            g.fill(x, y, x + 146, y + 1, STEEL);
            gauge(g, x + 5, y + 5, stock.size());
            WorkshopHud.text(g, count(stock.size()), x + 102, y + 3, 41, PAPER);
            int i = 0;
            for (var order : stock.stock().rows()) {
                int l = x + 2 + 36 * (i % 4), t = y + 13 + 22 * (i / 4);
                g.fill(l, t, l + 34, t + 20, SHADE);
                g.item(order.item().getDefaultInstance(), l + 1, t + 2);
                WorkshopHud.text(g, Component.literal(Integer.toString(order.target())), l + 19, t + 6, 14, AQUA);
                i++;
            }
        }
    }

    private SiteCaseScreen(int slot) {
        super(Component.translatable("item.veilmatics.site_case"));
        this.slot = slot;
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (!open()) onClose();
    }

    private boolean open() {
        var player = Minecraft.getInstance().player;
        return player != null && player.isAlive() && !player.isSpectator()
                && player.getInventory().getSelectedSlot() == slot && player.containerMenu == player.inventoryMenu
                && SiteCaseItem.units(player.getMainHandItem()) > 0;
    }

    private static Component count(int n) {
        return Component.literal(n + "/" + LIMIT);
    }

    private static void gauge(GuiGraphicsExtractor g, int x, int y, int n) {
        g.fill(x - 1, y - 1, x + 96, y + 6, SHADE);
        for (int i = 0; i < 8; i++) {
            int at = x + i * 12, full = Math.clamp(n - 8 * i, 0, 8);
            g.fill(at, y, at + 11, y + 5, STEEL);
            if (full > 0) g.fill(at, y, at + Math.ceilDiv(11 * full, 8), y + 5, n == LIMIT ? RUST : AQUA);
        }
    }

    private int hit(double mouseX, double mouseY) {
        double x = mouseX - (width - WIDTH) / 2, y = mouseY - (height - HEIGHT) / 2;
        if (x >= 214 && x < 231 && y >= 5 && y < 21) return CROSS;
        x -= 10;
        if (x >= 0 && x < 216) {
            if (y >= 27 && y < 83) return (int)x / 36 + 6 * ((int)(y - 27) / 28);
            if (y >= 116 && y < 140) return DRAWER + (int)x / 24;
        }
        return -1;
    }

    /// Retain the fixed compartments of old cases and put extended products
    /// into the first unused slots. The selected code is rechecked on release.
    private static KitOrder[] tray(List<KitOrder> rows) {
        var tray = new KitOrder[KitOrder.LINES];
        int next = 0;
        // Rows are sorted by catalogue id, so original slots are reserved first.
        for (var row : rows) {
            int id = row.catalogIndex();
            if (id < tray.length) tray[id] = row;
            else {
                while (tray[next] != null) next++;
                tray[next++] = row;
            }
        }
        return tray;
    }

    private SiteCaseItem.@Nullable Pick request(int pick) {
        if (!open()) return null;
        var player = Minecraft.getInstance().player;
        var inventory = player.getInventory();
        var box = player.getMainHandItem();
        if (pick >= DRAWER && pick < DRAWER + Inventory.getSelectionSize() && SiteCaseItem.filled(box) < LIMIT) {
            int target = pick - DRAWER;
            int token = SiteCaseItem.token(inventory.getItem(target));
            if (token > 0 && SiteCaseItem.hasRow(box, inventory.getItem(target).getItem()))
                return new SiteCaseItem.Pick(slot, target, token);
        }
        if (pick < 0 || pick >= KitOrder.LINES) return null;
        var order = tray(SiteCaseItem.rows(box))[pick];
        if (order == null || SiteCaseItem.bay(inventory, order.item()) < 0) return null;
        return new SiteCaseItem.Pick(slot, -1, order.button());
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (!event.isLeftMouse()) return super.mouseClicked(event, twice);
        int hit = hit(event.x(), event.y());
        if (hit < 0) return super.mouseClicked(event, twice);
        pressed = hit;
        hold = request(hit);
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (!event.isLeftMouse() || pressed < 0) return super.mouseReleased(event);
        int was = pressed;
        var old = hold;
        pressed = -1;
        hold = null;
        if (hit(event.x(), event.y()) != was) return true;
        if (was == CROSS) onClose();
        else if (old != null && old.equals(request(was))) ClientPacketDistributor.sendToServer(old);
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (Minecraft.getInstance().options.keyInventory.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        if (!open()) return;
        var player = Minecraft.getInstance().player;
        var inv = player.getInventory();
        var box = player.getMainHandItem();
        var rows = SiteCaseItem.rows(box);
        int n = SiteCaseItem.filled(box);
        int x = (width - WIDTH) / 2, y = (height - HEIGHT) / 2;
        int over = hit(g.mouseX(), g.mouseY());
        int pulse = over == pressed ? 0xFFFFFFFF : AQUA;
        g.fill(0, 0, width, height, 0x75060E17);

        // Upper lid: clipped steel corners, recessed trays and the spring scale.
        g.fill(x + 2, y + 8, x + WIDTH + 3, y + 95, 0x90070F17);
        g.fill(x + 4, y, x + WIDTH - 4, y + 93, SHADE);
        g.fill(x, y + 4, x + WIDTH, y + 90, SHADE);
        g.fill(x + 3, y + 3, x + WIDTH - 3, y + 90, BLUE);
        g.fill(x + 6, y + 2, x + WIDTH - 6, y + 3, STEEL);
        g.fill(x + 8, y + 25, x + WIDTH - 8, y + 85, 0xFF111E29);
        WorkshopHud.text(g, title, x + 12, y + 9, 57, PAPER);
        gauge(g, x + 73, y + 11, n);
        WorkshopHud.text(g, count(n), x + 174, y + 9, 38, PAPER);
        if (over == CROSS) g.fill(x + 214, y + 5, x + 231, y + 21, STEEL);
        WorkshopHud.text(g, Component.literal("×"), x + 220, y + 9, 9, over == CROSS ? pulse : RUST);
        Component hint = Component.translatable(KEY + (rows.isEmpty() ? "hold" : "pick"));
        Component name = null;
        var tray = tray(rows);
        for (int i = 0; i < tray.length; i++) {
            int a = x + 11 + 36 * (i % 6), b = y + 28 + 28 * (i / 6);
            var entry = tray[i];
            g.fill(a, b, a + 34, b + 26, i == over ? pulse : entry == null ? 0xFF293D4F : STEEL);
            g.fill(a + 1, b + 1, a + 33, b + 24, entry == null ? 0xFF172632 : 0xFF0D1823);
            if (entry == null) {
                g.fill(a + 12, b + 12, a + 22, b + 13, 0xFF31404D);
                g.fill(a + 15, b + 11, a + 19, b + 14, 0xFF31404D);
                if (over == i) hint = Component.translatable(KEY + "vacant");
                continue;
            }
            var product = entry.item();
            g.item(product.getDefaultInstance(), a + 1, b + 4);
            WorkshopHud.text(g, Component.literal(Integer.toString(entry.target())), a + 19, b + 8, 14, PAPER);
            g.fill(a + 3, b + 22, a + 3 + Math.ceilDiv(28 * entry.target(), LIMIT), b + 23, RUST);
            if (over == i) {
                int pos = SiteCaseItem.bay(inv, product);
                hint = pos < 0 ? Component.translatable(KEY + "room") : Component.translatable(KEY + "out", pos + 1);
                name = product.getDefaultInstance().getHoverName();
            }
        }

        // A pair of hinges crosses the open seam, clear of the two hit areas.
        g.fill(x + 2, y + 97, x + WIDTH + 2, y + HEIGHT + 2, 0xA00B1019);
        g.fill(x, y + 96, x + WIDTH, y + HEIGHT, SHADE);
        g.fill(x + 3, y + 98, x + WIDTH - 3, y + HEIGHT - 3, BLUE);
        for (int h = 19; h < 200; h += 178) {
            g.fill(x + h, y + 86, x + h + 20, y + 100, 0xFF945137);
            g.fill(x + h, y + 92, x + h + 20, y + 95, 0xFFFFC97F);
            g.fill(x + h + 8, y + 87, x + h + 11, y + 99, 0xFF6D4236);
        }
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            var stack = inv.getItem(i);
            int a = x + 10 + i * 24, b = y + 116;
            boolean here = over == DRAWER + i;
            boolean component = SiteCaseItem.token(stack) > 0;
            boolean allowed = component && SiteCaseItem.hasRow(box, stack.getItem());
            g.fill(a, b, a + 23, b + 24, here && allowed ? pulse : i == slot ? RUST : STEEL);
            g.fill(a + 1, b + 1, a + 22, b + 23, SHADE);
            if (stack.isEmpty()) {
                WorkshopHud.text(g, Component.literal(Integer.toString(i + 1)), a + 8, b + 8, 9, STEEL);
            } else {
                g.item(stack, a + 3, b + 4);
                if (stack.getCount() > 1) g.itemDecorations(font, stack, a + 3, b + 4);
                if (here) {
                    name = stack.getHoverName();
                    if (component) hint = Component.translatable(KEY + (n == LIMIT ? "full" : allowed ? "in" : "kinds"));
                }
            }
        }
        WorkshopHud.text(g, Component.translatable(KEY + "strip"), x + 10, y + 104, 52, PAPER);
        int left = Math.max(63, WIDTH - 11 - font.width(hint));
        WorkshopHud.text(g, hint, x + left, y + 104, WIDTH - 10 - left, AQUA);
        if (name != null) g.setTooltipForNextFrame(name, g.mouseX(), g.mouseY());
        super.extractRenderState(g);
    }
}
