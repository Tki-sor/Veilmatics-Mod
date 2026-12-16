package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.TraceRollItem;
import io.github.tki_sor.veilmatics.simulation.TraceRoll;
import io.github.tki_sor.veilmatics.simulation.Playback;
import java.util.function.IntUnaryOperator;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;

/// A 127-edge burst remains bounded. Emit ink only at actual contact
/// changes, not a separate quad per tick, pixel or frame. The player's
/// inventory thumbnail and the full desk read the same event sequence.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class TraceInk {
    private static final int[] INK = {0xff106363, 0xffa15417, 0xff783c7a, 0xffa12d2b};
    private static final int[] LIT = {0xff81e9cd, 0xffffc36e, 0xffe4ace5, 0xffff9071};

    private record Stroke(int a, int top, int b, int bottom, int lane) {}
    private final List<Stroke> strokes;
    final int start, length;

    TraceInk(TraceRoll tape, int start, int length, int width, int stride, int rise) {
        this(tape, tape::time, start, length, width, stride, rise);
    }

    /// The playback head may stretch same-tick transitions. Its chart must
    /// use the exact same per-contact schedule as the physical reproducer.
    public TraceInk(Playback deck, int width, int stride, int rise) {
        this(deck.sheet(), deck::at, 0, Math.max(1, deck.ticks()), width, stride, rise);
    }

    private TraceInk(TraceRoll tape, IntUnaryOperator timing, int start, int length, int width, int stride, int rise) {
        this.start = start;
        this.length = length;
        var pen = new ArrayList<Stroke>();
        int first = start == 0 ? 0 : tape.indexAt(start - 1);
        for (int side = 0; side < TraceRoll.CHANNELS; side++) {
            int base = side * stride + rise;
            int x = 0, y = base - rise * tape.level(first, side) / 15;
            for (int i = first + 1; i <= tape.changes(); i++) {
                if (!tape.moved(i, side)) continue;
                int time = timing.applyAsInt(i);
                if (time > start + length) break;
                int next = Math.clamp(Math.round((time - start) * (width - 1f) / length), 0, width - 1);
                int level = base - rise * tape.level(i, side) / 15;
                if (level == y) continue;
                if (x < next) pen.add(new Stroke(x, y, next, y + 1, side));
                pen.add(new Stroke(next, Math.min(y, level), next + 1, Math.max(y, level) + 1, side));
                x = next;
                y = level;
            }
            pen.add(new Stroke(x, y, width, y + 1, side));
        }
        strokes = List.copyOf(pen);
    }

    public static int light(int pin) { return LIT[pin]; }

    public void draw(GuiGraphicsExtractor g, int x, int y, int focus) {
        for (int i = 0; i < strokes.size(); i++) {
            var s = strokes.get(i);
            int mark = INK[s.lane];
            if (focus >= 0 && focus != s.lane) mark = (mark & 0xffffff) | 0xca000000;
            g.fill(x + s.a, y + s.top, x + s.b, y + s.bottom, mark);
        }
    }

    @SubscribeEvent public static void register(RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(TraceRollItem.Proof.class, sheet -> new Preview(sheet.roll()));
    }

    private static final class Preview implements ClientTooltipComponent {
        private final TraceInk chart;

        Preview(TraceRoll roll) {
            chart = new TraceInk(roll, 0, Math.max(1, roll.ticks()), 124, 8, 5);
        }

        @Override public int getWidth(Font font) { return 140; }
        @Override public int getHeight(Font font) { return 39; }
        @Override public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor g) {
            g.fill(x, y, x + 140, y + 36, 0xffb28c60);
            g.fill(x + 1, y + 1, x + 139, y + 35, 0xffffe7b1);
            for (int i = 0; i < 4; i++) {
                g.fill(x + 2, y + 5 + 8 * i, x + 5, y + 8 + 8 * i, INK[i]);
                g.fill(x + 135, y + 5 + 8 * i, x + 138, y + 8 + 8 * i, 0xff583f2b);
            }
            for (int p = 8; p < 132; p += 16) g.fill(x + p, y + 2, x + p + 1, y + 34, 0x30a67e3c);
            chart.draw(g, x + 8, y + 3, -1);
        }
    }
}
