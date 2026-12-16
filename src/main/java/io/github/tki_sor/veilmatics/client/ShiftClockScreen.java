package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.ShiftClockMenu;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ShiftBook;
import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Turn the three thumbwheels to set quota. Drag the paper across a run
/// to read the exact pieces, strokes and energy inside that interval.
/// No projected /min values: an interrupted card stays visibly partial.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class ShiftClockScreen extends AbstractContainerScreen<ShiftClockMenu> implements WorkshopSurface {
    private static final Identifier CASE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "textures/gui/shift_clock.png");
    private static final int GO = 1, ALL = 2, REF = 3, PRINT = 4, DIAL = 5, INDEX = 6, LEGEND = 7, DATA = 8;
    private static final int WHEEL = 10, COLUMN = 20, BINS = ShiftBook.BINS;
    private static final int BRIGHT = 0xffffe6b0, MINT = 0xff81ecb9, MUTED = 0xff99aead;
    private static final int INK = 0xff523c30, BRICK = 0xffb13923, BLUE = 0xff163b58;
    private final ShiftPunches punches;
    private int focus, draft = 20, session = -1, knownGoal, action, order, from = -1, to = -1;
    private int hover, issue, lastItem = -1, lastStation = -1;
    private boolean compare = true, dragging;
    private long entered, received, armUntil;
    private ItemStack product = ItemStack.EMPTY, station = ItemStack.EMPTY;
    private Component productLabel = word("unset");

    public ShiftClockScreen(ShiftClockMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 278, 194);
        punches = new ShiftPunches(menu);
    }

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.MENU_SCREEN, Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "shift_clock"),
                () -> (MenuScreens.ScreenConstructor<ShiftClockMenu, ShiftClockScreen>) ShiftClockScreen::new);
    }

    @Override protected void init() {
        super.init();
        dragging = false;
        hover = action = 0;
    }

    private static Component word(String key, Object... args) {
        return Component.translatable("shift.veilmatics." + key, args);
    }

    private static Component label(int code) {
        return Component.translatable("status.veilmatics.shift_clock.mark." + code);
    }

    private int mark() { return menu.at(ShiftBook.MARK); }
    private boolean running() { return mark() == ShiftBook.RUN; }
    private boolean editable() { return menu.local() && !running() && menu.ticket() != 0; }
    private boolean paired() { return menu.before(ShiftBook.MARK) != ShiftBook.IDLE; }

    private void sync(long now) {
        int ticket = menu.ticket();
        int current = menu.at(ShiftBook.TARGET);
        if (current != knownGoal) {
            if (current != 0) draft = Math.clamp(current, 1, ShiftBook.MAX_GOAL);
            knownGoal = current;
        }
        if (ticket != session) {
            if (mark() == ShiftBook.RUN && session > 0 && menu.result() == 0) {
                from = to = -1;
                punches.clear();
            }
            session = ticket;
            issue = menu.result();
            received = now;
            armUntil = 0;
        }
        if (now - received > 2_500_000_000L) issue = 0;
        int id = menu.item();
        if (id != lastItem) {
            lastItem = id;
            product = id == 0 ? ItemStack.EMPTY : Item.byId(id).getDefaultInstance();
            productLabel = product.isEmpty() ? word("unset") : product.getHoverName();
        }
        int model = mark() == ShiftBook.IDLE ? menu.station() : menu.at(ShiftBook.MODEL);
        if (lastStation != model) {
            lastStation = model;
            station = switch (model) {
                case ShiftBook.PRESSED -> new ItemStack(ContentRegistry.MECHANICAL_PRESS_ITEM.get());
                case ShiftBook.ALLOY -> new ItemStack(ContentRegistry.ALLOY_FURNACE_ITEM.get());
                case ShiftBook.BATH -> new ItemStack(ContentRegistry.ELECTROLYSIS_CELL_ITEM.get());
                case ShiftBook.ASSEMBLY -> new ItemStack(ContentRegistry.ARCANE_ASSEMBLER_ITEM.get());
                default -> ItemStack.EMPTY;
            };
        }
    }

    private static int column(double x) { return Math.clamp((int) ((x - 100) / 13), 0, BINS - 1); }

    private int control(double x, double y) {
        if (x >= 86 && x < 271) {
            if (y >= 164 && y < 185) return x < 133 ? ALL : x < 202 ? REF : PRINT;
            if (y >= 48 && y < 124 && x >= 97 && x < 259) {
                int punch = ShiftPunches.region(x, y, compare && paired());
                return punch != 0 ? punch : COLUMN + column(x);
            }
            if (y >= 10 && y < 32) return INDEX;
            if (y >= 33 && y < 47) return LEGEND;
            if (y >= 125 && y < 158) return DATA;
        } else if (x >= 9 && x < 79) {
            if (y >= 134 && y < 162) return WHEEL + Math.clamp((int) ((x - 20) / 16), 0, 2);
            if (y >= 165 && y < 185) return GO;
            if (y >= 5 && y < 132) return DIAL;
        }
        return 0;
    }

    private void change(int wheel, int delta) {
        if (!editable()) return;
        draft = Math.clamp(draft + delta * (wheel == WHEEL ? 100 : wheel == WHEEL + 1 ? 10 : 1), 1, ShiftBook.MAX_GOAL);
        armUntil = 0;
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (!event.isLeftMouse() && !event.isRightMouse()) return super.mouseClicked(event, twice);
        int hot = control(event.x() - leftPos, event.y() - topPos);
        if (hot >= ShiftPunches.FIRST) {
            if (event.isRightMouse()) punches.clear(); else punches.pin(hot);
            from = to = -1;
        } else if (hot >= COLUMN) {
            punches.clear();
            if (event.isRightMouse()) from = to = -1;
            else {
                dragging = true;
                from = to = hot - COLUMN;
            }
        } else if (hot >= WHEEL) {
            change(hot, event.isRightMouse() ? -1 : 1);
        } else if (event.isLeftMouse() && hot >= GO && hot <= INDEX) {
            action = hot;
            order = menu.ticket();
        } else return super.mouseClicked(event, twice);
        if (hot != GO) armUntil = 0;
        entered = System.nanoTime();
        return true;
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (!dragging) return super.mouseDragged(event, dx, dy);
        to = column(event.x() - leftPos);
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (!event.isLeftMouse()) return super.mouseReleased(event);
        if (dragging) {
            to = column(event.x() - leftPos);
            dragging = false;
            entered = System.nanoTime();
            return true;
        }
        if (action == 0) return super.mouseReleased(event);
        int key = action;
        action = 0;
        if (key != control(event.x() - leftPos, event.y() - topPos)) return true;
        if (key == ALL) {
            punches.clear();
            from = to = -1;
        } else if (key == DIAL) {
            punches.seek();
            from = to = -1;
        }
        else if (key == REF && paired()) compare = !compare;
        else if (menu.local() && order == menu.ticket() && order != 0 && minecraft.gameMode != null) {
            int op;
            if (key == INDEX && punches.primaryPin()) op = punches.inspect();
            else if (key == PRINT && editable() && mark() != ShiftBook.IDLE) op = ShiftClockMenu.PRINT;
            else if (key == GO && (running() || menu.station() != 0)) {
                long now = System.nanoTime();
                if (mark() != ShiftBook.IDLE && now > armUntil) {
                    armUntil = now + 2_000_000_000L;
                    return true;
                }
                op = running() ? ShiftClockMenu.STOP : draft;
                punches.clear();
                from = to = -1;
            } else return true;
            armUntil = 0;
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, menu.command(op));
        }
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        int hot = control(x - leftPos, y - topPos);
        if (dy == 0 || hot < WHEEL || hot >= COLUMN || !editable()) return super.mouseScrolled(x, y, dx, dy);
        change(hot, dy > 0 ? 1 : -1);
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (dragging || action != 0) return super.keyPressed(event);
        if (event.key() == InputConstants.KEY_LEFT && punches.step(-1)
                || event.key() == InputConstants.KEY_RIGHT && punches.step(1)) return true;
        switch (event.key()) {
            case InputConstants.KEY_LEFT -> from = to = to < 0 ? BINS - 1 : Math.max(0, to - 1);
            case InputConstants.KEY_RIGHT -> from = to = to < 0 ? 0 : Math.min(BINS - 1, to + 1);
            case InputConstants.KEY_HOME -> {
                from = to = -1;
                punches.clear();
            }
            default -> { return super.keyPressed(event); }
        }
        return true;
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        long now = System.nanoTime();
        sync(now);
        int hot = control(g.mouseX() - leftPos, g.mouseY() - topPos);
        if (hover != hot) {
            hover = hot;
            entered = now;
        }
        int first = from < 0 ? -1 : Math.min(from, to), last = to < 0 ? -1 : Math.max(from, to);
        focus = punches.select(hot, compare && paired());
        if (focus >= ShiftPunches.FIRST) first = last = ShiftPunches.column(focus);
        else if (first < 0 && hot >= COLUMN) first = last = hot - COLUMN;
        var total = ShiftGraph.Slice.read(menu::at, 0, BINS - 1);
        var slice = first < 0 ? total : ShiftGraph.Slice.read(menu::at, first, last);
        g.pose().pushMatrix();
        g.pose().translate(leftPos, topPos);
        g.blit(GuiPipeline.TEXTURED, CASE, 0, 0, 0, 0, imageWidth, imageHeight, imageWidth, imageHeight);
        face(g, total, now);
        sheet(g, slice, first, last);
        keys(g);
        g.pose().popMatrix();
        if (hot != 0 && !dragging && action == 0 && now - entered > 450_000_000L) {
            var tip = hint(hot, slice, first, last);
            if (!tip.isEmpty()) g.setComponentTooltipForNextFrame(font, tip, g.mouseX(), g.mouseY());
        }
    }

    private static void needle(GuiGraphicsExtractor g, double angle, int length, int width, int color) {
        double dx = Math.sin(angle * Math.TAU), dy = -Math.cos(angle * Math.TAU);
        int x = Integer.MIN_VALUE, y = Integer.MIN_VALUE;
        for (int i = -5; i <= length; i++) {
            int u = 44 + (int) Math.round(dx * i);
            int v = 65 + (int) Math.round(dy * i);
            if (x == u && y == v) continue;
            int w = i > length - 2 ? 1 : width;
            g.fill(u, v, u + w, v + w, color);
            x = u;
            y = v;
        }
    }

    private void face(GuiGraphicsExtractor g, ShiftGraph.Slice total, long now) {
        if (!station.isEmpty()) g.item(station, 9, 7);
        ProcessArt.text(g, station.isEmpty() ? word("missing") : station.getHoverName(), 52, 11, 48, BRIGHT);
        needle(g, (double) total.end() / ShiftBook.PERIOD, 24, 2, BLUE);
        int goal = Math.max(1, knownGoal > 0 ? knownGoal : draft);
        needle(g, Math.min(1, (double) total.parts() / goal), 17, 2, BRICK);
        g.fill(42, 63, 47, 68, INK);
        g.fill(43, 64, 46, 67, 0xfff9bd5b);
        g.fill(43, 64, 45, 65, 0xfffff3be);
        ProcessArt.text(g, label(mark()), 44, 103, 69, switch (mark()) {
            case ShiftBook.MET -> MINT;
            case ShiftBook.LOST, ShiftBook.SHORT -> 0xffffa364;
            default -> BRIGHT;
        });
        ProcessArt.text(g, Component.literal(total.parts() + " / " + goal), 44, 118, 58, MINT);
        for (int k = 0; k < 3; k++) {
            int digit = (k == 0 ? draft / 100 : k == 1 ? draft / 10 : draft) % 10;
            if (hover == WHEEL + k && editable()) g.fill(22 + k * 16, 138, 34 + k * 16, 156, 0x656cadb8);
            ProcessArt.text(g, Component.literal(Integer.toString(digit)), 28 + k * 16, 143, 11, editable() ? BRIGHT : MUTED);
        }
        Component text = !menu.local() ? word("sealed") : now < armUntil ? word("confirm")
                : running() ? word("halt") : mark() == ShiftBook.IDLE ? word("begin") : word("renew");
        key(g, GO, text, 10, 68, menu.local() && (running() || menu.station() != 0));
    }

    private static String signed(int value) { return (value > 0 ? "+" : "") + value; }

    private void sheet(GuiGraphicsExtractor g, ShiftGraph.Slice slice, int first, int last) {
        if (!product.isEmpty()) g.item(product, 96, 12);
        ProcessArt.text(g, productLabel, 147, 16, 69, INK);
        boolean locate = menu.local() && punches.primaryPin();
        if (locate) {
            g.fill(188, 13, 258, 28, hover == INDEX ? 0xff153b4c : 0xff2b5860);
            ProcessArt.text(g, word("locate"), 223, 16, 64, BRIGHT);
        } else ProcessArt.text(g, word("pieces", slice.parts()), 222, 16, 74, ShiftGraph.PRODUCT);
        int start = Math.max(first, 0) * 5, end = (last < 0 ? BINS : last + 1) * 5;
        if (focus != 0) {
            ProcessArt.text(g, punches.timeLabel(focus), 151, 35, 110, BLUE);
            ProcessArt.text(g, word("pieces", slice.parts()), 234, 35, 48, ShiftGraph.PRODUCT);
        } else ProcessArt.text(g, first < 0 ? word("elapsed", slice.duration())
                : word("range", start, end), 139, 35, 84, INK);
        boolean echo = compare && paired();
        Component caption = word("five");
        if (echo) {
            var prev = ShiftGraph.Slice.read(menu::before, Math.max(0, first), last < 0 ? BINS - 1 : last);
            if (prev.end() != slice.end() || slice.start() == slice.end()) caption = word("span");
            else if (menu.item() == menu.otherItem() && menu.item() != 0) caption = word("difference", signed(slice.parts() - prev.parts()));
            else caption = word("mixed");
        }
        if (focus == 0) ProcessArt.text(g, caption, 222, 35, 74, echo ? BLUE : INK);
        ShiftGraph.bars(g, 100, 86, 13, 23, menu::at, menu::before, echo, first, last);
        punches.draw(g, focus, echo);
        if (running()) {
            int cursor = 100 + menu.at(ShiftBook.AGE) * 156 / ShiftBook.PERIOD;
            g.fill(cursor, 49, cursor + 1, 123, 0x9aaa301a);
            g.fill(cursor - 1, 49, cursor + 2, 51, BRICK);
        }
        boolean measured = slice.end() > slice.start();
        var none = Component.literal("·");
        ProcessArt.text(g, measured ? word("jobs", slice.jobs()) : none, 138, 129, 70, ShiftGraph.PRODUCT);
        ProcessArt.text(g, measured ? word("other", slice.other()) : none, 138, 144, 70, ShiftGraph.OTHER);
        ProcessArt.text(g, measured ? word("grid", slice.energy()) : none, 222, 129, 73, ShiftGraph.GRID);
        ProcessArt.text(g, measured ? word("avg", slice.power()) : none, 222, 144, 73, ShiftGraph.GHOST);
    }

    private void keys(GuiGraphicsExtractor g) {
        key(g, ALL, word("all"), 86, 46, true);
        key(g, REF, word(paired() && compare ? menu.pinned() ? "overlay" : "previous" : "pair"), 134, 67, paired());
        boolean ready = editable() && mark() != ShiftBook.IDLE;
        key(g, PRINT, issue == 0 ? word(menu.local() ? "print" : "read") : word("out." + issue), 203, 67, ready);
    }

    private void key(GuiGraphicsExtractor g, int id, Component text, int x, int w, boolean enabled) {
        boolean active = action == id && hover == id && enabled;
        if (enabled && hover == id) g.fill(x + 2, 168, x + w - 2, 180, active ? 0x8e131e28 : 0x36ffe1b5);
        int ink = !enabled ? MUTED : hover == id ? 0xffffc464 : id == REF && compare ? MINT : BRIGHT;
        ProcessArt.text(g, text, x + w / 2, active ? 171 : 170, w - 8, ink);
    }

    private List<Component> hint(int hot, ShiftGraph.Slice slice, int first, int last) {
        if (hot >= ShiftPunches.FIRST) return punches.tip(hot);
        if (hot >= COLUMN) {
            if (slice.end() == slice.start()) return List.of(word("pending"), word("drag"));
            return List.of(word("range", first * 5, (last + 1) * 5),
                    word("bin", slice.duration(), slice.jobs(), slice.parts(), slice.other()),
                    word("meter", slice.energy(), slice.power()), word("drag"));
        }
        if (hot >= WHEEL) return List.of(word("goal", draft), word(editable() ? "set" : "fixed"));
        return switch (hot) {
            case GO -> List.of(word(!menu.local() ? "readonly" : running() ? "stop_note" : "next"),
                    word("snap"));
            case PRINT -> List.of(word(!menu.local() ? "readonly" : "print_note"), word("carry"));
            case REF, LEGEND -> {
                if (hot == LEGEND && focus != 0) yield punches.tip(focus);
                if (!paired()) yield List.of(word("unpaired"), word("carry"));
                var prior = ShiftGraph.Slice.read(menu::before, Math.max(0, first), last < 0 ? BINS - 1 : last);
                var previous = menu.otherItem() == 0 ? word("unset") : Item.byId(menu.otherItem()).getDefaultInstance().getHoverName();
                yield List.of(word("prior", previous, label(menu.before(ShiftBook.MARK))),
                        word("bin", prior.duration(), prior.jobs(), prior.parts(), prior.other()),
                        word("meter", prior.energy(), prior.power()), word("ghost"));
            }
            case ALL -> List.of(word("drag"), word("clear"));
            case DIAL -> List.of(station.isEmpty() ? word("missing") : station.getHoverName(),
                    word("seek"), word("hands"), word("pins"));
            case INDEX -> menu.local() && punches.primaryPin()
                    ? List.of(productLabel, word("focus_note"), word("verify")) : List.of(productLabel, word("counting"));
            case DATA -> List.of(word("source"), word("grid_note"), word("sample_note"));
            default -> List.of();
        };
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {}
}
