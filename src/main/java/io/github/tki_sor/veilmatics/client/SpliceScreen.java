package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.SpliceMenu;
import io.github.tki_sor.veilmatics.server.TapeSplicerBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.Splice;
import io.github.tki_sor.veilmatics.simulation.Playback;
import io.github.tki_sor.veilmatics.simulation.TraceRoll;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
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

/// Two striped trim rulers, a contact-by-contact jog wheel and one pressure lever.
/// No network activity while moving a grip, trying a mix or listening to a seam.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class SpliceScreen extends AbstractContainerScreen<SpliceMenu> implements WorkshopSurface {
    private static final boolean JEI = net.neoforged.fml.ModList.get().isLoaded("jei");
    private static final Identifier SKIN =
            Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "textures/gui/splice_bed.png");
    private static final int VIEW = 276, HEIGHT = 200;
    private static final int PAPER = 0xffffe0a1, STEEL = 0xff9daea6, JADE = 0xff8de7ca, GOLD = 0xffffb965,
            RED = 0xffff9169, DARK = 0xff14262b, INK = 0xff754828;
    private static final int ARRANGE = 1, REST = 2, RESET = 3, SCRUB = 4, PLAY = 5, PRINT = 6,
            LEFT = 16, RIGHT = 32, POWER = 0, REVERSE = 1, TURN = 2, MINUS = 3, PLUS = 4,
            TOP = 6, BOTTOM = 7;
    private static final int X = 40, SPAN = 166, FINAL = 13, LIVE = 214;
    private static final Component[] PINS = {pin(0), pin(1), pin(2), pin(3)};
    private static final Component A = Component.literal("A"), B = Component.literal("B");

    private final TraceInk[] papers = new TraceInk[2];
    private final boolean[] trailing = {false, false};
    private final ArrayDeque<Splice> past = new ArrayDeque<>(), future = new ArrayDeque<>();
    private Splice beforeGrip;
    private boolean recalling;
    private Splice plan;
    private Splice.Cut output;
    private TraceInk result;
    private Component totals;
    private boolean second, paused;
    private int held, drag, hot, cursor;
    private long marked, moved;

    public SpliceScreen(SpliceMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, VIEW, HEIGHT);
        for (int i = 0; i < 2; i++) {
            var deck = menu.reel(i == 1);
            if (!deck.empty()) papers[i] = new TraceInk(deck, SPAN, 8, 6);
        }
        reset();
    }

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.MENU_SCREEN, Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "tape_splicer"),
                () -> (MenuScreens.ScreenConstructor<SpliceMenu, SpliceScreen>) SpliceScreen::new);
    }

    @Override protected void init() {
        super.init();
        held = drag = hot = 0;
    }

    private static Component label(String key, Object... values) { return TapeSplicerBlock.word(key, values); }
    private static Component pin(int i) { return Component.translatable("chart.veilmatics.pin." + i); }
    private static String time(int ticks) { return EngineeringUnits.duration(Electrical.seconds(ticks)); }
    private static int y(boolean right) { return right ? 74 : 25; }
    private Splice.Trim cut(boolean right) { return right ? plan.b() : plan.a(); }

    private void reset() {
        second = menu.reel(false).empty();
        trailing[0] = trailing[1] = paused = false;
        update(Splice.initial(menu.reel(false).sheet(), menu.reel(true).sheet()));
    }

    private void remember(Splice value) {
        if (past.size() == 32) past.removeFirst();
        past.addLast(value);
        future.clear();
    }

    private void restore(boolean redo) {
        var source = redo ? future : past;
        if (source.isEmpty()) return;
        (redo ? past : future).addLast(plan);
        recalling = true;
        try { update(source.removeLast()); }
        finally { recalling = false; }
    }

    private void update(Splice next) {
        if (next.equals(plan) && output != null) return;
        if (!recalling && plan != null && drag == 0) remember(plan);
        plan = next;
        output = plan.cut(menu.reel(false), menu.reel(true));
        result = output.ready() ? new TraceInk(new Playback(output.roll(), 1), LIVE, 8, 6) : null;
        totals = label("paper", time(output.ticks()), output.points(), TraceRoll.CAPACITY);
        cursor = 0;
        marked = System.nanoTime();
    }

    public TraceRoll trial() { return output.roll(); }
    public int trialTime() { return playhead(); }

    private int playhead() {
        if (paused || !output.ready()) return cursor;
        long elapsed = (System.nanoTime() - marked) / 50_000_000L;
        return (int)((cursor + elapsed) % output.ticks());
    }

    private void stopOrRoll() {
        cursor = playhead();
        marked = System.nanoTime();
        paused = !paused;
    }

    private int target(double x, double row) {
        if (x < 7 || x >= 269) return 0;
        if (row >= 4 && row < 22) {
            if (x >= 227) return RESET;
            if (!plan.paired()) return 0;
            if (x >= 96 && x < 156) return ARRANGE;
            if (x >= 158 && x < 225) return REST;
        }
        if (row >= 126 && row < 167 && output.ready()) {
            if (x >= 235) return PLAY;
            if (x >= FINAL - 2 && x < FINAL + LIVE + 2) return SCRUB;
        }
        if (row >= 172 && row < 195 && x >= 202) return PRINT;
        boolean right = row >= 73;
        double dy = row - y(right);
        if (dy < 0 || dy >= 45 || menu.reel(right).empty()) return 0;
        int base = right ? RIGHT : LEFT;
        if (x < 29) return base + POWER;
        if (x < 39) {
            if (dy < 6 || dy >= 38) return 0;
            return base + 8 + (int)(dy - 6) / 8;
        }
        if (x < 209) return base + (dy < 22 ? TOP : BOTTOM);
        if (x < 211) return 0;
        if (dy < 21) return base + (x < 240 ? REVERSE : TURN);
        if (dy >= 23) return base + (x < 240 ? MINUS : PLUS);
        return 0;
    }

    private void feed(double x) {
        if (drag == SCRUB) {
            paused = true;
            cursor = Math.clamp((int)Math.round((x - FINAL) * output.ticks() / (LIVE - 1)), 0, output.ticks() - 1);
            return;
        }
        var source = menu.reel(second);
        var trim = cut(second);
        boolean end = trailing[second ? 1 : 0];
        int at = Math.clamp((int)Math.round((x - X) * source.ticks() / (SPAN - 1)) - (end ? 1 : 0),
                0, source.ticks() - 1);
        update(plan.set(second, trim.clip(end, source.indexAt(at), source.length() - 1)));
    }

    private void jog(int d) {
        var trim = cut(second);
        boolean end = trailing[second ? 1 : 0];
        update(plan.set(second, trim.clip(end, (end ? trim.last() : trim.first()) + d,
                menu.reel(second).length() - 1)));
    }

    private void command(int key) {
        switch (key) {
            case RESET -> restore(false);
            case ARRANGE -> update(plan.arrange());
            case REST -> update(plan.delay(1));
            case PLAY -> stopOrRoll();
            case PRINT -> {
                if (output.ready()) ClientPacketDistributor.sendToServer(menu.print(plan));
            }
            default -> {
                second = key >= RIGHT;
                var value = cut(second);
                int action = key & 15;
                switch (action) {
                    case POWER -> update(plan.set(second, value.press()));
                    case REVERSE -> update(plan.set(second, value.rewind()));
                    case TURN -> update(plan.set(second, value.route()));
                    case MINUS, PLUS -> jog(action == PLUS ? 1 : -1);
                    default -> {
                        if (action >= 8 && action < 12) update(plan.set(second, value.mute(action - 8)));
                    }
                }
            }
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        double x = event.x() - leftPos;
        int key = target(x, event.y() - topPos);
        if (drag != 0 || held != 0) return true;
        if (key == RESET && event.isRightMouse()) {
            reset();
            return true;
        }
        if (key == 0 || !event.isLeftMouse()) return super.mouseClicked(event, twice);
        if (key >= LEFT && ((key & 15) == TOP || (key & 15) == BOTTOM)) {
            beforeGrip = plan;
            drag = key;
            second = key >= RIGHT;
            boolean end = (key & 15) == BOTTOM;
            trailing[second ? 1 : 0] = end;
            var trim = cut(second);
            if (!trim.active()) update(plan.set(second, trim.press()));
            if (Math.abs(x - grip(menu.reel(second), trim, end)) > 2) feed(x);
        } else if (key == SCRUB) {
            drag = SCRUB;
            feed(x);
        } else held = key;
        moved = System.nanoTime();
        return true;
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (drag == 0) return super.mouseDragged(event, dx, dy);
        feed(event.x() - leftPos);
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (held == 0 && drag == 0) return super.mouseReleased(event);
        if (!event.isLeftMouse()) return true;
        if (held != 0 && held == target(event.x() - leftPos, event.y() - topPos)) {
            if (held == RESET && event.hasShiftDown()) restore(true);
            else command(held);
        }
        if (drag >= LEFT && beforeGrip != null && !beforeGrip.equals(plan)) remember(beforeGrip);
        beforeGrip = null;
        drag = held = 0;
        moved = System.nanoTime();
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        int key = target(x - leftPos, y - topPos);
        if (dy == 0 || drag != 0 || held != 0) return false;
        if (key == REST) update(plan.delay(dy > 0 ? 1 : -1));
        else if (key >= LEFT && ((key & 15) == TOP || (key & 15) == BOTTOM)) {
            second = key >= RIGHT;
            trailing[second ? 1 : 0] = (key & 15) == BOTTOM;
            jog(dy > 0 ? 1 : -1);
        } else return super.mouseScrolled(x, y, dx, dy);
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (drag != 0 || held != 0) return super.keyPressed(event);
        switch (event.key()) {
            case InputConstants.KEY_LEFT -> jog(-1);
            case InputConstants.KEY_RIGHT -> jog(1);
            case InputConstants.KEY_UP -> trailing[second ? 1 : 0] = false;
            case InputConstants.KEY_DOWN -> trailing[second ? 1 : 0] = true;
            case InputConstants.KEY_SPACE -> stopOrRoll();
            case InputConstants.KEY_BACKSPACE -> restore(event.hasShiftDown());
            default -> { return super.keyPressed(event); }
        }
        return true;
    }

    private static int grip(Playback deck, Splice.Trim cut, boolean end) {
        int tick = deck.at(end ? cut.last() + 1 : cut.first());
        return X + Math.round((SPAN - 1f) * tick / deck.ticks());
    }

    private void text(GuiGraphicsExtractor g, Component tag, int cx, int y, int room, int color, int key) {
        if (key != 0 && hot == key) color = PAPER;
        ProcessArt.text(g, tag, cx, y + (key != 0 && held == key ? 1 : 0), room, color);
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        int key = target(g.mouseX() - leftPos, g.mouseY() - topPos);
        if (key != hot) {
            hot = key;
            moved = System.nanoTime();
        }
        g.pose().pushMatrix();
        g.pose().translate(leftPos, topPos);
        g.blit(GuiPipeline.TEXTURED, SKIN, 0, 0, 0, 0, VIEW, HEIGHT, VIEW, HEIGHT);
        boolean trial = JEI && output.ready();
        WorkshopHud.text(g, title, 13, 9, trial ? 69 : 79, PAPER);
        if (trial) {
            int mouse = g.mouseX() - leftPos, row = g.mouseY() - topPos;
            int tint = mouse >= 9 && mouse < 95 && row >= 4 && row < 19 ? PAPER : GOLD;
            for (int i = 0; i < 3; i++) {
                g.fill(85 + i, 11 + i, 86 + i, 16 - i, tint);
                g.fill(89 + i, 11 + i, 90 + i, 16 - i, tint);
            }
        }
        boolean pair = plan.paired();
        var order = pair ? label("order." + plan.order().name().toLowerCase(Locale.ROOT))
                : !plan.a().active() && !plan.b().active() ? Component.literal("–") : plan.a().active() ? A : B;
        text(g, order, 126, 9, 52, pair ? JADE : STEEL, ARRANGE);
        text(g, pair ? label(plan.order() == Splice.Order.MIX ? "lag" : "gap", time(plan.rest()))
                : Component.literal("–"), 191, 9, 59, pair ? GOLD : STEEL, REST);
        text(g, label("reset"), 248, 9, 34, past.isEmpty() ? 0xff54666a : JADE, RESET);
        source(g, false);
        source(g, true);
        product(g);
        g.pose().popMatrix();
        if (held == 0 && drag == 0 && hot != 0 && System.nanoTime() - moved > 380_000_000L)
            g.setComponentTooltipForNextFrame(font, List.of(hint(hot)), g.mouseX(), g.mouseY());
    }

    private void source(GuiGraphicsExtractor g, boolean right) {
        int which = right ? 1 : 0, row = y(right), base = right ? RIGHT : LEFT;
        var paper = papers[which];
        int tint = right ? GOLD : JADE;
        var trim = cut(right);
        if (paper == null) {
            g.fill(7, row, 269, row + 44, 0xe5101c25);
            text(g, label("mount"), 138, row + 18, 235, STEEL, 0);
            return;
        }
        var deck = menu.reel(right);
        text(g, right ? B : A, 18, row + 17, 11, trim.active() ? tint : STEEL, base + POWER);
        if (second == right) g.fill(10, row + 39, 25, row + 40, tint);
        if (!trim.active()) g.fill(10, row + 21, 26, row + 22, RED);
        int lane = hot - base - 8;
        paper.draw(g, X, row + 6, lane >= 0 && lane < 4 ? lane : -1);
        for (int i = 0; i < 4; i++) {
            int y = row + 6 + i * 8;
            boolean armed = trim.active() && (trim.lanes() & (1 << i)) != 0;
            int ink = armed ? TraceInk.light(i) : STEEL;
            g.fill(30, y + 2, 36, y + 5, hot == base + 8 + i ? PAPER : ink);
            g.fill(31, y + 2, 35, y + 3, armed ? PAPER : DARK);
            if (!armed) {
                g.fill(X, y, X + SPAN, y + 8, 0xa7dec493);
                g.fill(32, y + 1, 34, y + 6, DARK);
            }
        }
        int a = grip(deck, trim, false), b = grip(deck, trim, true);
        g.fill(X, row + 4, a, row + 40, 0x9526363c);
        g.fill(b + 1, row + 4, X + SPAN, row + 40, 0x9526363c);
        boolean selected = second == right;
        blade(g, a, row, false, selected && !trailing[which], tint);
        blade(g, b, row, true, selected && trailing[which], tint);
        text(g, label(trim.reverse() ? "back" : "forward"), 225, row + 6, 23, trim.reverse() ? RED : STEEL, base + REVERSE);
        text(g, PINS[trim.turn()], 255, row + 6, 18, tint, base + TURN);
        text(g, Component.literal("–"), 225, row + 29, 12, STEEL, base + MINUS);
        text(g, Component.literal("+"), 255, row + 29, 12, STEEL, base + PLUS);
        if (!trim.active()) g.fill(39, row, 268, row + 44, 0x6b15242e);
    }

    private static void blade(GuiGraphicsExtractor g, int x, int y, boolean end, boolean active, int tint) {
        int foot = end ? y + 38 : y;
        g.fill(x, y + 4, x + 1, y + 40, end ? 0xff935125 : 0xff12695e);
        g.fill(x - 3, foot, x + 4, foot + 6, DARK);
        g.fill(x - 2, foot + 1, x + 3, foot + 5, active ? tint : STEEL);
        g.fill(x, foot + 1, x + 1, foot + 5, active ? PAPER : DARK);
    }

    private int position(int at) {
        return FINAL + Math.round((LIVE - 1f) * at / Math.max(output.ticks(), 1));
    }

    private void product(GuiGraphicsExtractor g) {
        if (result != null) {
            result.draw(g, FINAL, 131, -1);
            if (plan.paired()) {
                int x = position(output.firstEnd()), y = position(output.secondStart());
                int from = Math.min(x, y), to = Math.max(x, y);
                if (from < to) g.fill(from, 129, to, 163, x < y ? 0x26503922 : 0x38188885);
                for (int i = 130; i < 164; i += 3) {
                    g.fill(x, i, x + 1, i + 2, INK);
                    if (x != y) g.fill(y, i, y + 1, i + 2, INK);
                }
                if (output.tied() != 0) g.fill(x - 3, 126, x + 4, 129, 0xffba5330);
            }
            int now = playhead();
            int at = position(now), point = output.roll().indexAt(now);
            g.fill(at, 128, at + 1, 165, 0xff452820);
            g.fill(at - 2, 126, at + 3, 129, 0xff903611);
            for (int i = 0; i < 4; i++) {
                int y = 137 + 8 * i - output.roll().level(point, i) * 6 / 15;
                g.fill(at - 1, y - 1, at + 2, y + 2, DARK);
                g.fill(at, y, at + 1, y + 1, TraceInk.light(i));
            }
            int color = hot == PLAY ? PAPER : paused ? STEEL : JADE;
            if (paused) {
                for (int i = 0; i < 5; i++) g.fill(249 + i, 142 + i, 250 + i, 151 - i, color);
            } else {
                g.fill(248,142,250,151,color);
                g.fill(252,142,254,151,color);
            }
        } else {
            g.fill(11, 128, 229, 165, 0x90f5dca3);
            text(g, label("error." + output.error().name().toLowerCase(Locale.ROOT)), 120, 142, 200, 0xff84341c, 0);
        }
        int notice = menu.notice();
        int status = output.ready() && notice == SpliceMenu.OK ? STEEL : RED;
        var note = switch (notice) {
            case SpliceMenu.PAPER -> label("supply");
            case SpliceMenu.SPACE -> label("space");
            case SpliceMenu.BUSY -> label("busy");
            default -> totals;
        };
        if (drag >= LEFT) {
            var trim = cut(second);
            note = label("crop", trim.first() + 1, trim.last() + 1,
                    time(menu.reel(second).at(trim.last() + 1) - menu.reel(second).at(trim.first())));
        } else if (drag == SCRUB || paused && output.ready()) note = label("watch", time(playhead()), time(output.ticks()));
        text(g, note, 104, 179, 177, status, 0);
        text(g, label("print"), 235, 179, 56, output.ready() ? JADE : STEEL, PRINT);
        if (!output.ready()) g.fill(202, 173, 268, 194, 0x72231b1a);
    }

    private Component hint(int key) {
        if (key == ARRANGE) return label("arrange");
        if (key == REST) return label(plan.order() == Splice.Order.MIX ? "offset" : "pause");
        if (key == RESET) return label("undo");
        if (key == SCRUB) return label(output.tied() != 0 ? "tie" : "review");
        if (key == PLAY) return label("listen");
        if (key == PRINT) return label("cost");
        boolean right = key >= RIGHT;
        var trim = cut(right);
        int action = key & 15;
        return switch (action) {
            case POWER -> label("enabled");
            case REVERSE -> label("rewind");
            case TURN -> label("route", PINS[trim.turn()]);
            case PLUS, MINUS -> label("jog");
            case TOP, BOTTOM -> label(action == TOP ? "head" : "tail",
                    trim.first() + 1, trim.last() + 1, menu.reel(right).length());
            default -> label("mute", PINS[action - 8], PINS[(action - 8 + trim.turn()) & 3]);
        };
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {}
}
