package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.text;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.volume;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FloatSwitchMenu;
import io.github.tki_sor.veilmatics.simulation.FloatContact;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// Release once to commit. No motion or current goes to the server mid-drag.
/// The collars share their locations and colours with the instrument in-world.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class FloatSwitchScreen extends AbstractContainerScreen<FloatSwitchMenu> implements WorkshopSurface {
    private static final int STEEL = 0xff35535e, SHELL = 0xff121d22, CAP = 0xff233941, RIM = 0xff506971;
    private static final int PIT = 0xff08151b, INK = 0xfff5e5be, GREY = 0xffa4b7b9, MINT = 0xff62dcc6;
    private static final int COOL = 0xff60d2e1, HOT = 0xffffaa56, LIVE = 0xffff7457;
    private static final int WIDTH = 228, HEIGHT = 170, AXIS = WIDTH / 2;
    private static final int BASE = 139, STEP = 6, TOP = BASE - STEP * FloatContact.STOPS;
    private final List<Lever> levers = new ArrayList<>();
    private final ItemStack icon = new ItemStack(ContentRegistry.FLOAT_SWITCH_ITEM.get());
    private @Nullable FloatContact preview;
    private int stamp;
    private boolean raised;

    public FloatSwitchScreen(FloatSwitchMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, WIDTH, HEIGHT);
    }

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.MENU_SCREEN, FloatSwitchMenu.ID,
                () -> (MenuScreens.ScreenConstructor<FloatSwitchMenu, FloatSwitchScreen>) FloatSwitchScreen::new);
    }

    private static Component word(String key, Object... args) {
        return Component.translatable("float_switch.veilmatics." + key, args);
    }

    @Override protected void init() {
        super.init();
        levers.clear();
        preview = null;
        for (int side = 0; side < 2; side++) {
            int x = side == 0 ? 6 : WIDTH - 24;
            for (int delta : new int[]{-1, 1}) {
                levers.add(addRenderableWidget(new Lever(x, delta > 0 ? 37 : BASE - 10, 18, 18,
                        side == 1 ? Kind.HIGH : Kind.LOW, delta)));
            }
        }
        levers.add(addRenderableWidget(new Lever(126, 3, 55, 18, Kind.TRIGGER, 0)));
        levers.add(addRenderableWidget(new Lever(181, 3, 42, 18, Kind.MEDIUM, 0)));
        update();
    }

    private void update() {
        if (stamp != menu.request(menu.setting()) || !menu.editable()) preview = null;
        for (var lever : levers) lever.refresh();
    }

    @Override protected void containerTick() {
        super.containerTick();
        update();
    }

    private static int mark(double y) {
        return Math.clamp((int)Math.round((BASE - y) / STEP), 0, FloatContact.STOPS);
    }

    private static boolean inRail(double x, double y) {
        return x >= 25 && x < WIDTH - 25 && y >= TOP - 8 && y <= BASE + 8;
    }

    private void send(FloatContact next) {
        if (!menu.editable() || next.equals(menu.setting()) || minecraft.gameMode == null) return;
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, menu.request(next));
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        double x = event.x() - leftPos, y = event.y() - topPos;
        if (event.isLeftMouse() && menu.editable() && inRail(x, y)) {
            var base = menu.setting();
            stamp = menu.request(base);
            raised = x >= AXIS;
            preview = base.stop(raised, mark(y));
            return true;
        }
        return super.mouseClicked(event, twice);
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (preview == null || !event.isLeftMouse()) return super.mouseDragged(event, dx, dy);
        preview = menu.setting().stop(raised, mark(event.y() - topPos));
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (preview == null || !event.isLeftMouse()) return super.mouseReleased(event);
        preview = null;
        double x = event.x() - leftPos, y = event.y() - topPos;
        if (menu.request(menu.setting()) == stamp && inRail(x, y)) send(menu.setting().stop(raised, mark(y)));
        return true;
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {}

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        int x = leftPos, y = topPos, cx = x + AXIS;
        int mx = g.mouseX() - x, my = g.mouseY() - y;
        int c = menu.capacity();
        var setting = preview == null ? menu.setting() : preview;
        g.fill(x+2,y+3,x+WIDTH+2,y+HEIGHT+3,0x66000000);
        g.fill(x,y,x+WIDTH,y+HEIGHT,SHELL);
        g.outline(x,y,WIDTH,HEIGHT,RIM);
        g.fill(x+1,y+1,x+WIDTH-1,y+23,CAP);
        g.fill(x+2,y+23,x+WIDTH-2,y+24,PIT);
        g.item(icon,x+6,y+4);
        text(g, title, x+74, y+8, 98, INK);
        var value = c <= 0 ? word("missing") : Component.literal(volume(menu.amount()) + "  /  " + volume(c));
        text(g, value, cx, y+27, 135, c <= 0 ? GREY : setting.hot() ? HOT : COOL);

        // A cast-metal gauge and a narrow raised float. The moving liquid reads
        // from the exact server amount, never from where the cursor happens to be.
        int top = y+TOP, bottom = y+BASE;
        g.fill(cx-17,top-3,cx+17,bottom+5,PIT);
        g.fill(cx-13,top,cx+13,bottom+1,0xff132a32);
        g.fill(cx-16,top,cx-13,bottom+1,RIM);
        g.fill(cx+13,top,cx+16,bottom+1,STEEL);
        if (c > 0) {
            int level = bottom - (int)Math.ceil((bottom-top) * (double)menu.amount() / c);
            if (level < bottom) {
                g.fill(cx-12,level,cx+12,bottom+1,setting.hot() ? 0xffc9592e : 0xff257d9e);
                g.fill(cx-12,level,cx+12,level+1,setting.hot() ? 0xffffce79 : COOL);
                g.fill(cx-11,level+1,cx-7,bottom+1,0x3498ffff);
            }
            g.fill(cx-9,level-2,cx+9,level+3,0xff874835);
            g.fill(cx-10,level-1,cx+10,level+2,0xffd58a49);
            g.fill(cx-10,level-2,cx+10,level-1,INK);
            g.fill(cx-3,level-1,cx+3,level+2,INK);
        }
        for (int i = 0; i <= 16; i++) {
            int d = i % 4 == 0 ? 6 : 3;
            int ty = bottom - i * STEP;
            g.fill(cx-16, ty, cx-16+d, ty+1, 0xff81a5ad);
            g.fill(cx+16-d, ty, cx+16, ty+1, 0xff81a5ad);
        }
        for (int end : new int[]{top-4,bottom+3}) {
            g.fill(cx-17, end, cx+17, end+3, STEEL);
            g.fill(cx-17, end, cx+17, end+1, RIM);
        }

        dog(g, setting, false, mx, my);
        dog(g, setting, true, mx, my);
        // Redstone terminals: the blade closes only on a real server trip.
        int py = y+156;
        text(g, word(menu.powered() ? "on" : "off"), cx+12, py-3, 90, menu.powered() ? LIVE : GREY);
        int bx = cx-51;
        g.fill(bx-1,py-1,bx+4,py+4,HOT);
        g.fill(bx+11,py-1,bx+16,py+4,HOT);
        if (menu.powered()) g.fill(bx+2,py,bx+14,py+2,LIVE);
        else for (int i=0; i<4; i++) g.fill(bx+1+i*2,py-i,bx+4+i*2,py-i+2,GREY);

        if (preview == null && inRail(mx, my) && (mx < AXIS-17 || mx > AXIS+17)) {
            g.setComponentTooltipForNextFrame(font, List.of(word(!menu.editable() ? "lock" : "drag")),g.mouseX(),g.mouseY());
        } else if (my >= 150 && my <= 165 && mx >= AXIS-54 && mx <= AXIS+52) {
            g.setComponentTooltipForNextFrame(font, List.of(word("output")),g.mouseX(),g.mouseY());
        }
    }

    private void dog(GuiGraphicsExtractor g, FloatContact pen, boolean upper, int mx, int my) {
        int amount = upper ? pen.high() : pen.low(), sign = upper ? 1 : -1;
        int at = leftPos + AXIS + sign*54, y = topPos + BASE - amount * STEP;
        int cx = leftPos + AXIS;
        int mb = upper ? pen.highMb(menu.capacity()) : pen.lowMb(menu.capacity());
        boolean grip = preview != null ? raised == upper : inRail(mx,my) && (mx >= AXIS) == upper;
        boolean trip = upper != pen.inverted();
        int tint = upper ? HOT : COOL;
        int shadow = upper ? 0xff8e5031 : 0xff27687b;
        g.fill(at-1,topPos+TOP,at+1,topPos+BASE+1,CAP);
        g.fill(at-32,y-12,at+32,y+13,grip ? CAP : SHELL);
        g.fill(Math.min(at+sign*31,cx+sign*14),y-1,Math.max(at+sign*31,cx+sign*14),y+2,shadow);
        g.fill(at-30,y-1,at+30,y+2,grip ? INK : tint);
        g.fill(Math.min(cx+sign*11,cx+sign*21),y-2,Math.max(cx+sign*11,cx+sign*21),y+3,tint);
        g.fill(Math.min(cx+sign*12,cx+sign*19),y-1,Math.max(cx+sign*12,cx+sign*19),y+1,PIT);
        text(g, word(trip ? "trip" : "reset"), at, y-11, 59, tint);
        text(g, menu.capacity() == 0 ? word("limit",amount,16) : Component.literal(volume(mb)), at, y+3, 61, INK);
    }

    private enum Kind { HIGH, LOW, TRIGGER, MEDIUM }

    private final class Lever extends Button.Plain {
        private final Kind kind;
        private final int delta;
        Lever(int x, int y, int w, int h, Kind kind, int delta) {
            super(FloatSwitchScreen.this.leftPos + x, FloatSwitchScreen.this.topPos + y, w, h, Component.empty(),
                    button -> send(((Lever)button).next()), DEFAULT_NARRATION);
            this.kind = kind;
            this.delta = delta;
        }

        private FloatContact next() {
            var value = menu.setting();
            return switch (kind) {
                case HIGH -> value.stop(true, value.high()+delta);
                case LOW -> value.stop(false, value.low()+delta);
                case TRIGGER -> value.reverse();
                case MEDIUM -> value.swap();
            };
        }

        private void refresh() {
            var value = menu.setting();
            visible = kind != Kind.MEDIUM || menu.twin() || value.hot();
            active = visible && menu.editable() && !next().equals(value);
            setMessage(switch (kind) {
                case HIGH -> word(delta > 0 ? "high.up" : "high.down");
                case LOW -> word(delta > 0 ? "low.up" : "low.down");
                case TRIGGER -> word(value.inverted() ? "edge.low" : "edge.high");
                case MEDIUM -> word(value.hot() ? "lava" : "water");
            });
        }

        @Override protected void extractContents(GuiGraphicsExtractor g) {
            boolean lit = isHovered() || isFocused();
            int x = getX(), y = getY(), cx = x + getWidth()/2, cy = y + getHeight()/2;
            var setting = menu.setting();
            int dye = switch (kind) {
                case HIGH -> HOT;
                case LOW -> COOL;
                case MEDIUM -> setting.hot() ? HOT : COOL;
                case TRIGGER -> setting.inverted() ? COOL : HOT;
            };
            if (lit && active) g.fill(x,y,x+getWidth(),y+getHeight(),STEEL);
            if (delta == 0) {
                text(g,getMessage(),cx,cy-4,getWidth()-4,active ? dye : GREY);
                g.fill(x+4,y+getHeight()-1,x+getWidth()-4,y+getHeight(),dye);
            } else {
                g.fill(cx-5,cy-1,cx+5,cy+1,active ? dye : RIM);
                if (delta > 0) g.fill(cx-1,cy-5,cx+1,cy+5,active ? dye : RIM);
            }
            if (!lit) return;
            int c = menu.capacity();
            var line = getMessage();
            if (!menu.editable()) line = word("lock");
            else if (kind == Kind.MEDIUM) line = word("channel");
            else if (kind == Kind.TRIGGER && c > 0) {
                var high = volume(setting.highMb(c));
                var low = volume(setting.lowMb(c));
                line = setting.inverted() ? word("explain.low", low, high) : word("explain.high", high, low);
            }
            g.setComponentTooltipForNextFrame(font,List.of(line),g.mouseX(),g.mouseY());
        }
    }
}
