package io.github.tki_sor.veilmatics.client;

import static com.mojang.blaze3d.platform.InputConstants.*;

import io.github.tki_sor.veilmatics.server.ValleyReading;
import io.github.tki_sor.veilmatics.server.ValleyReading.Cell;
import io.github.tki_sor.veilmatics.server.ValleyReading.State;
import io.github.tki_sor.veilmatics.server.ValleySession;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.SpurRatchet;
import io.github.tki_sor.veilmatics.simulation.press.PressStroke;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/// A live signalman's diagram, not another HUD. Reading the plate does not
/// suspend the integrated server, take camera control, or send any packets.
public final class ValleyJournal extends Screen implements WorkshopSurface {
    /// The optional recipe book supplies *actions*, never classes required by
    /// the base game. Each panel has one comparable schematic, not a list of uses.
    private static Map<String, Predicate<ValleyReading>> drawings = Map.of();

    public static void diagrams(Map<String, Predicate<ValleyReading>> links) {
        drawings = Map.copyOf(links);
    }

    private static final Identifier PLATE = Identifier.fromNamespaceAndPath("veilmatics", "textures/gui/route_signal.png");
    private static final int W = 308, H = 216;
    private static final int BRASS = 0xfff6b765, PAPER = 0xffffeac6, INK = 0xff0a131d;
    private static final int GREEN = 0xff82e6cc, STEEL = 0xffa9c4cd, RED = 0xffff8361, RUST = 0xffb86743;
    private static final int CYAN = 0xff74cce1, GRAPHITE = 0xff364e60, WHITE = 0xffe7fbfa;

    private enum Section {
        SPAN(8, 24, 72, 83), PRESS(84, 23, 66, 59), ARM(150, 23, 47, 59), JIG(197, 23, 40, 59),
        LIFT(240, 24, 60, 90), STORE(240, 114, 60, 29), EXPAND(8, 110, 72, 32),
        DIE(84, 84, 66, 59), HAND(150, 84, 47, 59), PAIR(197, 84, 40, 59);
        final int x, y, w, h;
        Section(int x, int y, int w, int h) { this.x = x; this.y = y; this.w = w; this.h = h; }
        boolean spare() { return ordinal() > EXPAND.ordinal(); }
        boolean contains(double u, double v) { return u >= x && u < x + w && v >= y && v < y + h; }
    }
    private record Ticket(Component head, Component warning, int ink, Component tally, Component tip) {}

    private final KeyMapping key;
    /// Sampled progress is a completed strike, not a spinning motor. Don't invent
    /// a strike on opening the chart, when replacing a machine or on a frozen trace.
    private static final class Ram {
        private int stroke = -1;
        private boolean fast, reversed;
        private long last;
        private float from;

        private float lift(long now) {
            if (stroke < 1 || now < last || now - last > 12) return 0;
            return PressStroke.extension(from, stroke, (float)(now - last) / PressStroke.duration(stroke, fast));
        }

        int sample(Cell site, long now) {
            var movement = site.movement();
            if (stroke == -1 || reversed != site.reversed() || !site.built()) {
                last = now - 13;
                from = 0;
            } else if (stroke != movement.ram()) {
                from = lift(now);
                last = now;
            }
            stroke = movement.ram();
            fast = movement.fast();
            reversed = site.reversed();
            return Math.round(5 * lift(now));
        }
    }

    private final Ram north = new Ram(), south = new Ram();
    private int x, y, next;
    private @Nullable ValleyReading route;
    private @Nullable Section pinned;
    private boolean waiting;
    private int revision;
    private @Nullable Section drawingDown;
    private Section following = Section.SPAN;
    private long heldUntil;

    private ValleyJournal(KeyMapping key) {
        super(msg("title"));
        this.key = key;
    }

    static boolean open(Minecraft mc, KeyMapping key) {
        if (mc.gui.screen() != null || mc.level == null || mc.player == null
                || mc.level.dimension() != Level.OVERWORLD || !ValleySession.active(mc.getSingleplayerServer())) return false;
        WorkshopMode.interrupt(mc);
        mc.gui.setScreen(new ValleyJournal(key));
        return true;
    }

    private static Component msg(String leaf, Object... args) {
        return Component.translatable("route.veilmatics." + leaf, args);
    }

    @Override protected void init() {
        // A lookup may have left us with an in-flight sample on the hidden
        // screen. It must neither overwrite the new sample nor block it.
        revision++;
        waiting = false;
        drawingDown = null;
        x = (width - W) / 2;
        y = (height - H) / 2;
        refresh();
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (--next <= 0) refresh();
    }

    private void refresh() {
        var mc = minecraft;
        var server = mc.getSingleplayerServer();
        if (waiting || server == null || mc.player == null) return;
        var owner = mc.player.getUUID();
        waiting = true;
        int request = revision;
        next = 2;
        server.execute(() -> {
            var sample = ValleyReading.sample(server, owner);
            mc.execute(() -> {
                if (request != revision || mc.gui.screen() != this || server != mc.getSingleplayerServer()) return;
                waiting = false;
                if (sample == null) onClose();
                else {
                    var focus = firstAdvice(sample);
                    if (route == null || sample.time() >= heldUntil && focus != following) {
                        following = focus;
                        heldUntil = sample.time() + 28;
                    }
                    route = sample;
                }
            });
        });
    }

    private static @Nullable Predicate<ValleyReading> drawing(Section part, ValleyReading read) {
        return drawings.get(switch (part) {
            case SPAN -> "warehousing/ropeway";
            case PRESS, DIE -> "press/iron_ingot";
            case ARM, HAND -> "warehousing/swing_picker";
            case JIG, PAIR -> "warehousing/paired_die";
            case LIFT -> "warehousing/replenishment";
            case STORE -> read.store().limit() > 0 ? "warehousing/check_rail" : "warehousing/replenishment";
            case EXPAND -> read.feed().path() == ValleyReading.Path.EAST ? "" : "warehousing/belt_spur";
        });
    }

    private boolean inspect(Section part, ValleyReading read) {
        var show = drawing(part, read);
        if (show == null) return false;
        if (!show.test(read)) return false;
        pinned = part;
        return true;
    }

    private static boolean drawingAt(double u, double v) {
        return u >= 123 && u < 193 && v >= 149 && v < 165;
    }

    private static Section firstAdvice(ValleyReading read) {
        if (read.store().state() == State.FULL || read.trolley().state() == State.FULL) return Section.STORE;
        if (read.trolley().pieces() > 0) return Section.LIFT;
        if (read.first().fit() == State.FULL || read.pickup().state() == State.FULL) return Section.JIG;
        var spare = read.second();
        if (spare.built() && (spare.fit() == State.FULL || read.branch().state() == State.FULL)) return Section.PAIR;
        if (read.feed().fork()) {
            var spur = read.feed();
            if (spur.state() == State.MISSING || spur.state() == State.STOPPED || spur.state() == State.FULL)
                return Section.EXPAND;
            if (!spur.belt().isEmpty() && spare.press().state() != State.WORK) return Section.EXPAND;
        }
        if (read.rope().pieces() > 0) return Section.SPAN;
        if (read.first().press().state() == State.WORK || read.landing().pieces() > 0) return Section.PRESS;
        if (read.first().fit() == State.WORK || read.first().jig().items() > 0) return Section.JIG;
        if (spare.built() && (spare.fit() == State.WORK || spare.jig().items() > 0)) return Section.PAIR;
        if (spare.built() && spare.press().state() == State.WORK) return Section.DIE;
        if (!read.first().belt().isEmpty()) return Section.ARM;
        if (spare.built() && !spare.belt().isEmpty()) return Section.HAND;
        return read.store().pieces() > 0 ? Section.STORE : Section.SPAN;
    }

    private @Nullable Section hit(double u, double v) {
        if (route != null && route.feed().fork() && u - x >= 78 && u - x < 85
                && v - y >= 55 && v - y < 121) return Section.EXPAND;
        for (var part : Section.values()) if (part.contains(u - x, v - y)) {
            return part.spare() && (route == null || !route.second().built()) ? Section.EXPAND : part;
        }
        return null;
    }

    private Section selected(ValleyReading current) {
        return pinned == null ? following : pinned.spare() && !current.second().built() ? Section.EXPAND : pinned;
    }

    private void shift(int direction) {
        var current = route;
        if (current == null) return;
        int count = current.second().built() ? Section.values().length : Section.EXPAND.ordinal() + 1;
        pinned = Section.values()[Math.floorMod(selected(current).ordinal() + direction, count)];
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (key.matches(event)) {
            if (!event.repeat()) onClose();
            return true;
        }
        switch (event.input()) {
            case KEY_LEFT, KEY_UP -> shift(-1);
            case KEY_RIGHT, KEY_DOWN -> shift(1);
            case KEY_TAB -> shift(event.hasShiftDown() ? -1 : 1);
            case KEY_HOME, KEY_SPACE -> pinned = null;
            default -> {
                if (event.isConfirmation() && !event.repeat() && route != null && inspect(selected(route), route))
                    return true;
                return super.keyPressed(event);
            }
        }
        return true;
    }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        if (e.isLeftMouse()) {
            drawingDown = null;
            if (route != null && drawingAt(e.x() - x, e.y() - y)) {
                var part = selected(route);
                if (drawing(part, route) != null) {
                    drawingDown = part;
                    return true;
                }
            }
            if (e.x() >= x + 265 && e.x() < x + 298 && e.y() >= y + 4 && e.y() < y + 20) {
                onClose();
                return true;
            }
            var part = hit(e.x(), e.y());
            if (part != null) {
                pinned = part == pinned ? null : part;
                return true;
            }
        }
        return super.mouseClicked(e, twice);
    }

    @Override public boolean mouseReleased(MouseButtonEvent e) {
        if (e.isLeftMouse() && drawingDown != null) {
            var part = drawingDown;
            drawingDown = null;
            if (route != null && part == selected(route) && drawingAt(e.x() - x, e.y() - y)) inspect(part, route);
            return true;
        }
        return super.mouseReleased(e);
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
        if (dy == 0) return false;
        shift(dy < 0 ? 1 : -1);
        return true;
    }

    private static int color(State state) {
        return switch (state) {
            case WORK -> GREEN;
            case POWER, DRIVE, FULL -> RED;
            case STOPPED, MISSING -> BRASS;
            case OFFLINE -> STEEL;
            default -> PAPER;
        };
    }

    private static Component name(State state) {
        return msg("state." + state.name().toLowerCase(Locale.ROOT));
    }

    private Ticket forkTicket(ValleyReading read) {
        var spur = read.feed();
        var state = spur.state();
        var ink = color(state);
        if (state == State.OFFLINE)
            return new Ticket(msg("fork"), name(state), ink, msg("approach_visit"), msg("tip.offline"));
        var ratio = Component.translatable("status.veilmatics.spur_arm.cam" + spur.cam());
        var meter = msg("attendant", ratio, spur.belt().size(), spur.queued());
        var tip = switch (spur.path()) {
            case BED -> msg("tip.bed");
            case BACKWARDS -> msg("tip.reverse");
            case TURN -> msg("tip.section", spur.broken(), spur.broken() - 6);
            case END -> msg("tip.end");
            default -> state == State.STOPPED ? msg("tip.bypass") : !read.second().built()
                    ? msg("tip.bay") : state == State.FULL ? msg("tip.overflow")
                    : spur.cam() == SpurRatchet.PAIRS ? msg("tip.pairs", spur.sideDue() ? "B" : "A", 2 - spur.tooth() % 2)
                    : msg("tip.due", spur.sideDue() ? "B" : "A");
        };
        return new Ticket(msg("fork"), name(state), ink, meter, tip);
    }

    private Ticket advice(ValleyReading read, Section part) {
        if (part == Section.EXPAND && read.feed().fork()) return forkTicket(read);
        var mill = part.spare() ? read.second() : read.first();
        var state = switch (part) {
            case SPAN -> read.rope().state();
            case PRESS, DIE -> mill.press().state();
            case ARM, HAND -> mill.arm().state();
            case JIG, PAIR -> mill.fit();
            case LIFT -> read.trolley().state();
            case STORE -> read.store().state();
            case EXPAND -> read.second().built() ? read.second().fit() : State.READY;
        };
        var head = msg(switch (part) {
            case PRESS, DIE -> "press";
            case ARM, HAND -> "arm";
            case JIG, PAIR -> "jig";
            default -> part.name().toLowerCase(Locale.ROOT);
        });
        Component tally;
        String detail;
        switch (part) {
            case SPAN -> {
                tally = msg("loads", stock(read.quay()), read.rope().pieces(), stock(read.landing()));
                detail = switch (state) {
                    case FULL -> "magnify";
                    case POWER -> "boiler";
                    case MISSING, STOPPED -> "span_fix";
                    default -> read.quay().pieces() == 0 && read.rope().pieces() == 0 ? "load" : "land";
                };
            }
            case LIFT -> {
                tally = read.second().built()
                        ? msg("hooks", stock(read.pickup()), stock(read.branch()), read.trolley().pieces())
                        : msg("solo", stock(read.pickup()), read.trolley().pieces());
                detail = state == State.FULL ? "release" : state == State.POWER ? "gain" : switch (read.collector()) {
                    case READY -> "shared";
                    case OFFLINE -> "visit";
                    case STOPPED -> "silenced";
                    case EMPTY -> "mismatch";
                    default -> "gate";
                };
            }
            case STORE -> {
                var store = read.store();
                if (store.limit() > 0) {
                    tally = msg("scale", store.pieces(), store.limit(), read.trolley().pieces());
                    detail = store.state() == State.FULL && store.pieces() == 0 ? "wrong" : "scale";
                } else {
                    tally = msg("arrival", stock(store), read.trolley().pieces());
                    detail = state == State.FULL ? "release" : "collect";
                }
            }
            case EXPAND -> {
                var inlet = read.feed().inlet();
                if (read.second().built() && inlet.state() != State.MISSING) {
                    state = inlet.state();
                    tally = msg(read.second().reversed() ? "east_feed" : "local_feed", stock(inlet));
                } else tally = msg("limits", ClientEntry.MODULE.getTranslatedKeyMessage());
                detail = read.second().built() ? read.second().reversed() ? "east" : "south" : "rotate";
            }
            default -> {
                tally = msg("window", part.spare() ? "B" : "A", EngineeringUnits.power(mill.watts()),
                        mill.press().items(), mill.jig().items());
                detail = switch (state) {
                    case FULL -> "clear";
                    case POWER -> part.spare() && mill.reversed() ? "east_power" : part == Section.DIE ? "sun" : "gain";
                    case DRIVE -> "shaft";
                    case STOPPED -> "stop";
                    default -> switch (part) {
                        case ARM, HAND -> "grab";
                        case PRESS -> "hit";
                        case DIE -> mill.reversed() ? "east" : "south";
                        default -> "fit";
                    };
                };
            }
        }
        Component tip = msg("tip." + detail);
        if (state == State.OFFLINE) tip = msg("tip.offline");
        else if ((part == Section.JIG || part == Section.PAIR) && state == State.EMPTY && mill.missing() > 0) {
            tip = msg("tip.need", Item.byId(mill.missing()).getDefaultInstance().getHoverName());
        } else if (part != Section.EXPAND && part != Section.LIFT && part != Section.STORE && part != Section.SPAN
                && mill.gaps() != 0 && state != State.POWER && state != State.FULL) tip = msg("tip.gap");
        return new Ticket(head, name(state), color(state), tally, tip);
    }

    private static String stock(ValleyReading.Bin bin) {
        return switch (bin.state()) {
            case OFFLINE, MISSING, STOPPED -> "·";
            default -> Integer.toString(bin.pieces());
        };
    }

    @Override public Component getNarrationMessage() {
        var read = route;
        if (read == null) return title;
        var label = advice(read, selected(read));
        var speech = title.copy().append(". ").append(label.head()).append(". ").append(label.warning())
                .append(". ").append(label.tally()).append(". ").append(label.tip());
        if (drawing(selected(read), read) != null) speech.append(". ").append(msg("enter"));
        return speech;
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        g.blit(GuiPipeline.TEXTURED, PLATE, x, y, 0, 0, W, H, W, H);
        line(g, title, 35, 8, 164, PAPER);
        int u = g.mouseX() - x, v = g.mouseY() - y;
        boolean end = u >= 265 && u < 298 && v >= 4 && v < 20;
        right(g, key.isUnbound() ? "Esc" : key.getTranslatedKeyMessage().getString() + " ×", 291, 8, 28,
                end ? BRASS : STEEL);
        var read = route;
        if (read == null) {
            line(g, name(State.OFFLINE), 16, 171, 278, STEEL);
            return;
        }

        var focus = selected(read);
        var hover = hit(g.mouseX(), g.mouseY());
        chart(g, read);
        if (hover != null && hover != focus) bracket(g, hover, STEEL);
        bracket(g, focus, pinned == null ? BRASS : GREEN);
        right(g, msg(pinned == null ? "live" : "pin").getString(), 257, 8, 65, pinned == null ? BRASS : GREEN);
        var ticket = advice(read, focus);
        boolean inspect = drawing(focus, read) != null;
        line(g, ticket.head(), 20, 153, inspect ? 101 : 166, PAPER);
        if (inspect) {
            boolean hot = drawingAt(u, v);
            int ink = hot || drawingDown == focus ? BRASS : GREEN;
            rect(g, 123, 149, 70, 16, INK);
            rect(g, 124, 150, 68, 14, hot ? 0xff2a4147 : 0xff1b303c);
            // A return key with a folded edge, made at native GUI scale.
            rect(g, 130, 157, 8, 1, ink);
            rect(g, 137, 153, 1, 4, ink);
            for (int i = 0; i < 3; i++) {
                rect(g, 130 + i, 157 - i, 1, 1, ink);
                rect(g, 130 + i, 157 + i, 1, 1, ink);
            }
            mid(g, msg("drawing").getString(), 165, 153, 49, ink);
        }
        right(g, ticket.warning().getString(), 292, 153, 96, ticket.ink());
        line(g, ticket.tally(), 15, 172, 278, PAPER);
        if (font.width(ticket.tip()) <= 274) line(g, ticket.tip(), 22, 194, 274, GREEN);
        else {
            // Dynamic item names can be longer than the translated line.
            // Let the second line borrow the old horizontal separator.
            rect(g, 12, 184, 284, 22, INK);
            rect(g, 14, 186, 2, 18, 0xff297278);
            var rows = font.split(ticket.tip(), 274);
            for (int i = 0; i < Math.min(rows.size(), 2); i++)
                g.text(font, rows.get(i), x + 22, y + 186 + 10 * i, GREEN, false);
            if (rows.size() > 2 && u >= 12 && u < 296 && v >= 184 && v < 206)
                g.setTooltipForNextFrame(ticket.tip(), g.mouseX(), g.mouseY());
        }
    }

    private void line(GuiGraphicsExtractor g, Component value, int left, int top, int max, int color) {
        String row = value.getString();
        if (font.width(row) > max) {
            row = font.plainSubstrByWidth(row, max - font.width("…")) + "…";
            if (g.mouseX() >= x + left && g.mouseX() < x + left + max
                    && g.mouseY() >= y + top && g.mouseY() < y + top + 10)
                g.setTooltipForNextFrame(value, g.mouseX(), g.mouseY());
        }
        g.text(font, row, x + left, y + top, color, false);
    }

    private void right(GuiGraphicsExtractor g, String value, int edge, int top, int max, int color) {
        var label = font.plainSubstrByWidth(value, max);
        g.text(font, label, x + edge - font.width(label), y + top, color, false);
    }

    private void mid(GuiGraphicsExtractor g, String value, int u, int v, int max, int color) {
        var label = font.plainSubstrByWidth(value, max);
        g.text(font, label, x + u - font.width(label) / 2, y + v, color, false);
    }

    private void rect(GuiGraphicsExtractor g, int u, int v, int dx, int dy, int color) {
        g.fill(x + u, y + v, x + u + dx, y + v + dy, color);
    }

    private void bracket(GuiGraphicsExtractor g, Section region, int color) {
        int l = region.x, t = region.y, r = l + region.w - 1, b = t + region.h - 1;
        for (int j = 0; j < 4; j++) {
            int u = j % 2 == 0 ? l : r - 5;
            int v = j / 2 == 0 ? t : b - 4;
            rect(g, u, j / 2 == 0 ? t : b, 6, 1, color);
            rect(g, j % 2 == 0 ? l : r, v, 1, 5, color);
        }
    }

    private void chart(GuiGraphicsExtractor g, ValleyReading read) {
        var rope = read.rope();
        if (rope.pieces() > 0) {
            float t = rope.position();
            int u = 18 + Math.round(52 * t);
            int v = 68 - Math.round(28 * t - 16 * t * (1 - t));
            rect(g, u - 2, v - 1, 5, 3, INK);
            rect(g, u, v, 1, 5, PAPER);
            rect(g, u - 5, v + 4, 11, 7, INK);
            rect(g, u - 3, v + 5, 7, 3, WHITE);
            rect(g, u - 4, v + 7, 9, 3, RUST);
            rect(g, u - 4, v + 7, 9, 1, BRASS);
        }
        mid(g, stock(read.quay()), 20, 96, 19, PAPER);
        mid(g, Integer.toString(rope.pieces()), 44, 96, 20, color(rope.state()));
        mid(g, stock(read.landing()), 68, 96, 19, PAPER);
        for (int u : new int[]{31, 55}) rect(g, u, 98, 2, 4, GRAPHITE);
        rig(g, read.first(), 23, "A", north.sample(read.first(), read.time()));
        int second = south.sample(read.second(), read.time());
        if (read.second().built()) rig(g, read.second(), 84, "B", second);
        else {
            // A future bay is a dimensioned outline, never a live zero-output meter.
            rect(g, 84, 84, 153, 42, 0xa3102132);
            rect(g, 85, 126, 151, 16, 0xff0d1b28);
            for (int j = 0; j < 25; j++) rect(g, 87 + j * 6, 125, 3, 1, 0xff527384);
            for (int j = 0; j < 19; j++) rect(g, 88 + j * 8, 124, 1, j % 6 == 0 ? 5 : 2, STEEL);
            mid(g, "B", 96, 130, 15, BRASS);
            mid(g, msg("reserve").getString(), 168, 130, 125, STEEL);
        }
        if (read.feed().fork()) drawFork(g, read.feed());
        else {
            var local = read.feed().inlet();
            if (read.second().built() && local.state() != State.MISSING)
                mid(g, msg("feeder", stock(local)).getString(), 44, 114, 59, color(local.state()));
            else mid(g, ClientEntry.MODULE.getTranslatedKeyMessage().getString(), 44, 114, 59, BRASS);
            mid(g, msg(read.second().built() ? read.second().reversed() ? "inland" : "northern" : "duplicate").getString(),
                    44, 128, 64, PAPER);
        }

        var hook = read.trolley();
        int drop = 50 + Math.round(hook.position() * 81);
        rect(g, 247, drop - 5, 20, 11, INK);
        rect(g, 248, drop - 4, 18, 2, BRASS);
        rect(g, 248, drop - 2, 18, 5, GRAPHITE);
        rect(g, 249, drop + 3, 16, 2, RUST);
        int hue = hook.pieces() == 0 ? STEEL : color(hook.state());
        rect(g, 253, drop - 2, 8, 5, INK);
        rect(g, 254, drop - 1, 6, 3, hue);
        if (hook.pieces() > 0) rect(g, 255, drop, 4, 1, WHITE);
        mid(g, stock(read.pickup()), 283, 34, 25, GREEN);
        mid(g, stock(read.branch()), 283, 93, 25, GREEN);
        mid(g, stock(read.store()), 281, 125, 23, color(read.store().state()));
        mid(g, msg("hook").getString(), 283, 58, 25, STEEL);
        mid(g, Integer.toString(hook.pieces()), 283, 70, 24, hue);
    }

    /// The seven marks are a magnified end elevation of the actual link.
    /// Only measured cargo moves. A broken or flipped bed leaves a red notch.
    private void drawFork(GuiGraphicsExtractor g, ValleyReading.Approach feed) {
        boolean visible = feed.state() != State.OFFLINE;
        boolean ready = visible && feed.state() != State.STOPPED
                && feed.path() != ValleyReading.Path.BACKWARDS && feed.path() != ValleyReading.Path.BED;
        int bridge = visible ? ready ? CYAN : BRASS : GRAPHITE;
        mid(g, "A", 20, 114, 10, ready && feed.sideDue() ? STEEL : BRASS);
        mid(g, "B", 68, 114, 10, ready && feed.sideDue() ? GREEN : STEEL);
        String cut = switch (feed.cam()) {
            case SpurRatchet.PAIRS -> "2+2";
            case SpurRatchet.THROUGH -> "A>B";
            default -> (1 << feed.cam()) + ":1";
        };
        mid(g, cut, 44, 114, 33, visible ? PAPER : STEEL);
        rect(g, 14, 126, 60, 11, INK);
        rect(g, 80, 55, 4, 64, INK);
        for (int i = 0; i < 7; i++) {
            int u = 16 + 8 * i, v = 59 + 8 * i;
            boolean broken = (feed.gaps() & 1 << i) != 0;
            if (!visible || broken) {
                int notch = visible ? RED : GRAPHITE;
                rect(g, u + 2, 130, 3, 2, notch);
                rect(g, 81, v + 2, 2, 2, notch);
            } else {
                rect(g, u, 127, 7, 9, GRAPHITE);
                rect(g, u, 128, 7, 6, 0xff1a303e);
                rect(g, u + 1, 135, 5, 1, bridge);
                rect(g, 81, v, 2, 7, bridge);
            }
        }
        if (visible) for (var flight : feed.belt()) {
            int at = (flight.n() - 1) * 8 + (flight.eighths() + 1) / 2;
            int hue = flight.waiting() ? RED : WHITE;
            rect(g, 16 + at, 129, 4, 4, INK);
            rect(g, 16 + at, 129, 4, 2, hue);
            rect(g, 17 + at, 131, 2, 1, flight.waiting() ? BRASS : STEEL);
            rect(g, 80, 59 + at, 4, 3, hue);
        }
        rect(g, 80, 54, 5, 3, bridge);
        rect(g, 80, 117, 5, 3, bridge);
    }

    private void rig(GuiGraphicsExtractor g, Cell site, int top, String id, int travel) {
        mid(g, id, 96, top + 47, 16, PAPER);
        // At most one actual part per belt cell. Mark a part waiting beyond
        // the end of its travel in copper, never a free-running marquee.
        for (int i = -6; i <= 7; i++) if (i != 0 && (site.gaps() & 1 << (i + 6)) != 0) {
            int u = i < 0 ? 88 + (i + 6) * 5 : 140 + (i - 1) * 5;
            rect(g, u, top + 31, 4, 7, INK);
        }
        for (var part : site.belt()) {
            int u = part.n() < 0 ? 88 + (part.n() + 6) * 5 : 140 + (part.n() - 1) * 5;
            u += Math.round(3 * part.eighths() / 8f);
            rect(g, u - 1, top + 26, 5, 4, INK);
            rect(g, u, top + 27, 4, part.n() < 0 ? 3 : 2, part.waiting() ? RED : WHITE);
        }
        // Press pull rod, picker knuckle and pair lamps are powered by
        // observed work phases. No generic clock keeps them alive at rest.
        var motion = site.movement();
        rect(g, 125, top + 18, 5, 4 + travel, GRAPHITE);
        rect(g, 126, top + 18, 1, 4 + travel, STEEL);
        rect(g, 122, top + 21 + travel, 11, 3, RUST);
        rect(g, 122, top + 21 + travel, 11, 1, BRASS);
        rect(g, 122, top + 23 + travel, 11, 1, color(site.press().state()));
        // Project the real jaw position on the press-to-jig axis. A westbound
        // copy uses the same reading direction as the original.
        int center = 186 + Math.clamp(Math.round(motion.reach() * .77f), -12, 13);
        int high = Math.clamp(Math.round(motion.height() * .7f), 3, 13);
        for (int t = 0; t <= 12; t++) {
            int u = 186 + (center - 186) * t / 12;
            int v = top + 24 - Math.round(high * t / 12f) - (t < 6 ? t : 12 - t);
            rect(g, u - 1, v, 4, 4, GRAPHITE);
            rect(g, u, v, 2, 2, BRASS);
        }
        int wrist = top + 24 - high;
        int span = motion.grasping() ? 3 : 4;
        rect(g, center - 4, wrist, 9, 3, RUST);
        rect(g, center - 4, wrist, 9, 1, BRASS);
        rect(g, center - span, wrist + 2, 2, 5, STEEL);
        rect(g, center + span - 1, wrist + 2, 2, 5, STEEL);
        if (motion.grasping()) rect(g, center - 2, wrist + 5, 5, 2, WHITE);
        rect(g, 184, top + 23, 5, 5, INK);
        rect(g, 185, top + 24, 3, 3, color(site.arm().state()));
        int grip = Math.round(3 * motion.clamps());
        rect(g, 199 + grip, top + 14, 2, 4, BRASS);
        rect(g, 210 - grip, top + 14, 2, 4, BRASS);
        int lower = Math.round(5 * motion.stamp());
        rect(g, 223, top + 12, 5, lower + 1, GRAPHITE);
        rect(g, 224, top + 12, 1, lower + 1, STEEL);
        rect(g, 220, top + 13 + lower, 11, 2, RUST);
        rect(g, 220, top + 13 + lower, 11, 1, BRASS);
        rect(g, 202, top + 19, 7, 2, color(site.locator().state()));
        rect(g, 222, top + 19, 7, 2, color(site.jig().state()));
        mid(g, EngineeringUnits.power(site.watts()), 142, top + 46, 46, PAPER);
        mid(g, site.jig().items() + " / 4 s", 209, top + 46, 45, GREEN);
    }
}
