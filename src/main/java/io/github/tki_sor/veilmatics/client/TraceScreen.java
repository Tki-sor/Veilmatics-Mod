package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.TraceMenu;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.RollCursor;
import io.github.tki_sor.veilmatics.simulation.TraceRoll;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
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

/// The chart is already sealed. Silver follows the selected sample; copper
/// stays at the reference. Neither cursor sends edits to the recording block.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class TraceScreen extends AbstractContainerScreen<TraceMenu> implements WorkshopSurface {
    private static final Identifier SHEET = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "textures/gui/trace_roll.png");
    private static final int LEFT = 36, RIGHT = 228, WIDTH = RIGHT - LEFT;
    private static final int TOP = 38, PITCH = 23, END = TOP + 4 * PITCH;
    private static final int PAPER = 0xfff0dec1, GOLD = 0xffffbd68, TINT = 0xffadc3bc;
    private static final int PREV = 1, NEXT = 2, OUT = 3, IN = 4, RULER = 5, STATS = 6, INDEX = 7;
    private static final int TRACK = 10, READOUT = 14;
    private static final int[] KEYS = {16, 38, 63, 85};
    private static final Component[] POLES = IntStream.range(0, 4)
            .mapToObj(i -> word("pin." + i)).toArray(Component[]::new);
    private static final Component[] LEVELS = IntStream.rangeClosed(0, 15)
            .mapToObj(i -> Component.literal(Integer.toString(i))).toArray(Component[]::new);
    private final TraceRoll tape;
    private final RollCursor cursor;
    private final Component endLabel;
    private TraceInk ink;
    private int dragging, held, hovered, selectedTick = -1, referenceTick = -1, selectedLane = -1;
    private long hoverAt;
    private TraceRoll.Span span;
    private Component absolute, delta, statistics;
    private List<Graduation> divisions = List.of();
    private record Graduation(int x, Component tag) {}

    private static final boolean JEI = net.neoforged.fml.ModList.get().isLoaded("jei");
    public int point() { return cursor.point(); }
    public int markTime() { return cursor.time(); }

    public TraceScreen(TraceMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 264, 172);
        tape = menu.sheet();
        cursor = new RollCursor(tape);
        endLabel = word("span", word("end." + tape.end().name().toLowerCase(Locale.ROOT)), duration(tape.ticks()));
    }

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.MENU_SCREEN, Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "trace_roll"),
                () -> (MenuScreens.ScreenConstructor<TraceMenu, TraceScreen>) TraceScreen::new);
    }

    @Override protected void init() {
        super.init();
        dragging = held = hovered = 0;
    }

    private static Component word(String key, Object... args) {
        return Component.translatable("chart.veilmatics." + key, args);
    }

    private static String duration(int ticks) {
        return EngineeringUnits.duration(Electrical.seconds(ticks));
    }

    private int toX(int tick) { return LEFT + Math.round((tick - cursor.zero()) * (float) WIDTH / cursor.span()); }

    private int tickAt(double x) {
        return cursor.zero() + Math.clamp(Math.round((x - LEFT) * cursor.span() / WIDTH), 0, cursor.span());
    }

    private int overview(double x) {
        return Math.clamp(Math.round((x - LEFT) * cursor.duration() / WIDTH), 0, cursor.duration());
    }

    private int target(double x, double y) {
        if (y >= TOP && y < END) {
            int lane = (int) ((y - TOP) / PITCH);
            if (x >= 5 && x < 27 || x >= 237 && x < 260) return READOUT + lane;
            if (x >= 27 && x < 237) return TRACK + lane;
        }
        if (x >= 26 && x < 238 && y >= END && y <= 142) return INDEX;
        if (y >= 143 && y <= 164) {
            for (int i = 0; i < KEYS.length; i++) if (x >= KEYS[i] && x < KEYS[i] + 21) return PREV + i;
            if (x >= 111 && x <= 178) return RULER;
            if (x >= 180 && x <= 248) return STATS;
        }
        return 0;
    }

    private void move(double x) {
        if (dragging == INDEX) {
            int sample = overview(x);
            cursor.centre(sample);
            cursor.select(sample);
        } else if (dragging == 1) cursor.select(tickAt(x));
        else if (dragging == 2) cursor.mark(tickAt(x));
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        double x = event.x() - leftPos, y = event.y() - topPos;
        int key = target(x, y);
        if (key == 0 || !event.isLeftMouse() && !event.isRightMouse()) return super.mouseClicked(event, twice);
        if (key >= READOUT) cursor.channel(key - READOUT);
        else if (key >= TRACK) {
            cursor.channel(key - TRACK);
            dragging = event.isRightMouse() ? 2 : 1;
            move(x);
        } else if (key == INDEX) {
            dragging = INDEX;
            move(x);
        } else if (event.isLeftMouse()) held = key;
        hoverAt = System.nanoTime();
        return true;
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging == 0) return super.mouseDragged(event, dx, dy);
        move(event.x() - leftPos);
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != 0) {
            move(event.x() - leftPos);
            dragging = 0;
            hoverAt = System.nanoTime();
            return true;
        }
        if (held == 0) return super.mouseReleased(event);
        int key = held;
        held = 0;
        if (event.isLeftMouse() && key == target(event.x() - leftPos, event.y() - topPos)) {
            switch (key) {
                case PREV, NEXT -> cursor.edge(key == NEXT);
                case OUT, IN -> {
                    if (!cursor.visible(cursor.time())) cursor.centre(cursor.time());
                    cursor.zoom(key == IN, cursor.time());
                }
                case RULER -> cursor.mark(cursor.time());
                case STATS -> cursor.channel((cursor.channel() + 1) & 3);
            }
        }
        hoverAt = System.nanoTime();
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        int key = target(x - leftPos, y - topPos);
        if (dy == 0 || key < TRACK || key >= READOUT) return super.mouseScrolled(x, y, dx, dy);
        cursor.zoom(dy > 0, tickAt(x - leftPos));
        hoverAt = System.nanoTime();
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        switch (event.key()) {
            case InputConstants.KEY_LEFT -> cursor.edge(false);
            case InputConstants.KEY_RIGHT -> cursor.edge(true);
            case InputConstants.KEY_UP -> cursor.channel((cursor.channel() + 3) & 3);
            case InputConstants.KEY_DOWN -> cursor.channel((cursor.channel() + 1) & 3);
            case InputConstants.KEY_SPACE -> cursor.mark(cursor.time());
            default -> { return super.keyPressed(event); }
        }
        return true;
    }

    private void prepare() {
        if (ink == null || ink.start != cursor.zero() || ink.length != cursor.span()) {
            ink = new TraceInk(tape, cursor.zero(), cursor.span(), WIDTH + 1, PITCH, 15);
            int step = cursor.division(), start = Math.ceilDiv(cursor.zero(), step) * step;
            divisions = IntStream.iterate(start, i -> i <= cursor.end(), i -> i + step)
                    .mapToObj(t -> new Graduation(toX(t), Component.literal(duration(t)))).toList();
        }
        if (cursor.channel() != selectedLane || cursor.time() != selectedTick || cursor.reference() != referenceTick) {
            selectedLane = cursor.channel();
            selectedTick = cursor.time();
            referenceTick = cursor.reference();
            span = tape.measure(selectedLane, referenceTick, selectedTick);
            absolute = Component.literal(duration(selectedTick));
            delta = Component.literal("Δ " + duration(Math.abs(selectedTick - referenceTick)));
            statistics = word("rises", POLES[selectedLane], span.rises());
        }
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        prepare();
        int hot = target(g.mouseX() - leftPos, g.mouseY() - topPos);
        if (hot != hovered) {
            hovered = hot;
            hoverAt = System.nanoTime();
        }
        g.pose().pushMatrix();
        g.pose().translate(leftPos, topPos);
        g.blit(GuiPipeline.TEXTURED, SHEET, 0, 0, 0, 0, 264, 172, 264, 172);
        WorkshopHud.text(g, title, 18, 8, JEI ? 65 : 77, PAPER);
        if (JEI && !tape.blank()) {
            int edge = g.mouseX() - leftPos, height = g.mouseY() - topPos;
            int tint = edge >= 9 && edge < 95 && height >= 4 && height < 19 ? PAPER : GOLD;
            for (int i = 0; i < 3; i++) {
                g.fill(87 + i, 9 + i, 88 + i, 14 - i, tint);
                g.fill(91 + i, 9 + i, 92 + i, 14 - i, tint);
            }
        }
        ProcessArt.text(g, endLabel, 141, 8, 91, TINT);
        ProcessArt.text(g, absolute, 218, 8, 58, GOLD);
        drawRoll(g);
        controls(g);
        g.pose().popMatrix();
        if (dragging == 0 && held == 0 && hot != 0 && System.nanoTime() - hoverAt > 400_000_000L)
            g.setComponentTooltipForNextFrame(font, tip(hot), g.mouseX(), g.mouseY());
    }

    private void drawRoll(GuiGraphicsExtractor g) {
        int a = toX(cursor.reference()), b = toX(cursor.time());
        int start = Math.max(LEFT, Math.min(a,b)), end = Math.min(RIGHT, Math.max(a,b));
        if (start < end) g.fill(start, TOP, end, END - 2, 0x1432757b);
        g.fill(7, TOP + selectedLane * PITCH + 16, 22, TOP + selectedLane * PITCH + 17, TraceInk.light(selectedLane));
        for (var mark : divisions) {
            g.fill(mark.x, TOP - 2, mark.x + 1, END - 2, 0x45603c2f);
            ProcessArt.text(g, mark.tag, Math.clamp(mark.x, 47, 217), 27, 34, 0xff5c4533);
        }
        ink.draw(g, LEFT, TOP + 3, selectedLane);
        for (int i = 0; i < 4; i++) {
            int y = TOP + PITCH * i + 6;
            int colour = i == selectedLane || hovered == READOUT + i ? PAPER : TraceInk.light(i);
            ProcessArt.text(g, POLES[i], 16, y, 11, colour);
            int level = tape.level(cursor.point(), i);
            ProcessArt.text(g, LEVELS[level], 249, y, 16, level > 0 ? TraceInk.light(i) : TINT);
        }
        if (cursor.visible(referenceTick)) {
            g.fill(a, TOP, a + 1, END, 0xb88c4b18);
            g.fill(a - 3, TOP, a + 4, TOP + 2, 0xffa86127);
        }
        if (cursor.visible(selectedTick)) {
            g.fill(b, TOP, b + 1, END, 0xdf18313a);
            g.fill(b - 3, END - 2, b + 4, END, 0xff142934);
            int y = TOP + PITCH * selectedLane + 18 - tape.level(cursor.point(), selectedLane);
            g.fill(b - 2, y - 2, b + 3, y + 3, 0xff19343b);
            g.fill(b - 1, y - 1, b + 2, y + 2, TraceInk.light(selectedLane));
        }
        int l = LEFT + WIDTH * cursor.zero() / cursor.duration();
        int r = LEFT + WIDTH * cursor.end() / cursor.duration();
        g.fill(l, 133, r + 1, 139, hovered == INDEX ? 0xff9da69b : 0xff627b79);
        g.fill(l, 133, r + 1, 134, hovered == INDEX ? PAPER : TINT);
        int ref = LEFT + WIDTH * referenceTick / cursor.duration();
        int pos = LEFT + WIDTH * selectedTick / cursor.duration();
        g.fill(ref - 1, 132, ref + 2, 138, GOLD);
        g.fill(pos - 1, 134, pos + 2, 140, PAPER);
    }

    private void controls(GuiGraphicsExtractor g) {
        for (int i = 0; i < KEYS.length; i++) {
            int key = PREV + i, x = KEYS[i] + 10, y = held == key ? 153 : 152;
            int ink = hovered == key ? GOLD : PAPER;
            if (key == PREV || key == NEXT) {
                int d = key == PREV ? 1 : -1;
                for (int q = -3; q <= 3; q++) {
                    int u = x + d * q;
                    int h = (q + 3) / 2;
                    g.fill(u, y - h, u + 1, y + 1 + h, ink);
                }
                g.fill(x - 5*d, y - 3, x - 5*d + 1, y + 4, ink);
            } else {
                g.fill(x - 4, y, x + 5, y + 1, ink);
                if (key == IN) g.fill(x, y - 4, x + 1, y + 5, ink);
            }
        }
        ProcessArt.text(g, delta, 144, 149, 60, hovered == RULER ? PAPER : GOLD);
        ProcessArt.text(g, statistics, 214, 149, 60, hovered == STATS ? PAPER : TraceInk.light(selectedLane));
    }

    private List<Component> tip(int key) {
        return switch (key) {
            case PREV, NEXT -> List.of(word("step", cursor.point(), tape.changes()), word("short"));
            case OUT, IN -> List.of(word("zoom", duration(cursor.span())));
            case RULER -> List.of(word("mark", duration(referenceTick)), word("bounds"));
            case INDEX -> List.of(word("pull"));
            case STATS -> List.of(word("peak", POLES[selectedLane], span.peak()),
                    word("high", duration(span.high()), span.rises()), word("lane"));
            default -> {
                int lane = key >= READOUT ? key - READOUT : key - TRACK;
                var reading = word("level", POLES[lane], tape.level(cursor.point(), lane), absolute);
                yield key >= READOUT ? List.of(reading, word("choose"))
                        : List.of(reading, word("drag"), word("bounds"));
            }
        };
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {}
}
