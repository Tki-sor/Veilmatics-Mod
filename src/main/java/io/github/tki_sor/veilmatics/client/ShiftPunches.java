package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.ShiftClockMenu;
import io.github.tki_sor.veilmatics.server.ShiftWatch;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ShiftBook;
import io.github.tki_sor.veilmatics.simulation.ShiftStrip;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// At 13 pixels per bar there is room for the ten actual observations.
/// The lower row belongs to the comparison card only. Gaps are not zeros.
public final class ShiftPunches {
    static final int FIRST = 100, PREV = FIRST + ShiftStrip.SIZE;
    private static final int NO_INK = 0xffb8a47c;
    private final ShiftClockMenu menu;
    private int pinned, latest = -1;

    ShiftPunches(ShiftClockMenu menu) { this.menu = menu; }

    static int region(double x, double y, boolean paired) {
        int base = y >= 49 && y < 59 ? FIRST : y >= 112 && y < 123 && paired ? PREV : 0;
        if (base == 0) return 0;
        int local = Math.clamp((int) (x - 100), 0, 155);
        return base + (local / 13) * ShiftStrip.PER_BIN + Math.clamp(local % 13 - 2, 0, 9);
    }

    private static int sample(int key) { return key - (key >= PREV ? PREV : FIRST); }
    private int read(int key) { return menu.stamp(sample(key), key >= PREV); }

    void pin(int key) { pinned = key; }
    void clear() { pinned = 0; latest = -1; }
    boolean primaryPin() { return pinned >= FIRST && pinned < PREV && ShiftWatch.pin(read(pinned)) != null; }

    int inspect() { return ShiftClockMenu.LOCATE + sample(pinned); }

    int select(int hot, boolean compare) {
        if (pinned >= PREV && !compare) clear();
        return hot >= FIRST ? hot : pinned;
    }

    static int column(int key) { return sample(key) / ShiftStrip.PER_BIN; }

    /// Skip repeats, so one long blockage does not occupy every click.
    void seek() {
        for (int offset = 1; offset <= ShiftStrip.SIZE; offset++) {
            int i = (latest + offset) % ShiftStrip.SIZE;
            int observed = menu.stamp(i, false);
            if (ShiftStrip.alert(observed) && observed != menu.stamp(i - 1, false)) {
                latest = i;
                pinned = FIRST + i;
                return;
            }
        }
        clear();
    }

    boolean step(int delta) {
        if (pinned == 0) return false;
        int base = pinned >= PREV ? PREV : FIRST;
        pinned = base + Math.clamp(pinned - base + delta, 0, ShiftStrip.SIZE - 1);
        return true;
    }

    private static int x(int sample) {
        return 102 + (sample / ShiftStrip.PER_BIN) * 13 + sample % ShiftStrip.PER_BIN;
    }

    public static int color(int mark) {
        return switch (ShiftStrip.flag(mark)) {
            case ShiftStrip.RUN -> 0xff227456;
            case ShiftStrip.MATERIAL -> 0xffa76e24;
            case ShiftStrip.DRY -> 0xff1872a4;
            case ShiftStrip.POWER -> 0xff824786;
            case ShiftStrip.JAM -> 0xffab3726;
            case ShiftStrip.HELD -> 0xff26394c;
            case ShiftStrip.IDLE -> 0xff88846a;
            case ShiftStrip.BILLET -> 0xff8b522a;
            case ShiftStrip.FORMED -> 0xff4d9196;
            default -> NO_INK;
        };
    }

    void draw(GuiGraphicsExtractor g, int focus, boolean compare) {
        row(g, 52, false);
        if (compare) row(g, 116, true);
        if (focus < FIRST) return;
        int at = x(sample(focus));
        int y = focus >= PREV ? 116 : 52;
        g.fill(at, 49, at + 1, 123, 0xb2172c38);
        g.fill(at - 2, y - 2, at + 3, y + 6, 0xff412f28);
        g.fill(at - 1, y - 1, at + 2, y + 5, 0xfffff2c1);
        g.fill(at, y, at + 1, y + 4, color(read(focus)));
    }

    private void row(GuiGraphicsExtractor g, int y, boolean before) {
        for (int i = 0; i < ShiftStrip.SIZE;) {
            int first = i;
            int target = menu.stamp(i, before);
            int end = (i / ShiftStrip.PER_BIN + 1) * ShiftStrip.PER_BIN;
            do i++; while (i < end && menu.stamp(i, before) == target);
            int ink = color(target);
            int h = target == 0 ? 1 : ShiftStrip.alert(target) ? 5 : 3;
            int top = y + (4 - h) / 2;
            g.fill(x(first), top, x(i - 1) + 1, top + h, ink);
        }
    }

    private static String time(int key) {
        return EngineeringUnits.duration(Electrical.seconds(ShiftStrip.point(sample(key))));
    }

    private static Component text(String id, Object... args) {
        return Component.translatable("shift.veilmatics." + id, args);
    }

    private int model(int key) {
        return key >= PREV ? menu.before(ShiftBook.MODEL) : menu.at(ShiftBook.MODEL);
    }

    private Component state(int key) { return state(model(key), read(key)); }

    public static Component state(int model, int value) {
        return switch (ShiftStrip.flag(value)) {
            case 0 -> text("unknown");
            case ShiftStrip.BILLET -> text("billet");
            case ShiftStrip.FORMED -> text("formed");
            default -> MachineRoleLabels.status(ShiftWatch.family(model), ShiftStrip.flag(value) - 1,
                    ShiftWatch.pin(value));
        };
    }

    private Component port(int key) { return port(model(key), read(key)); }

    public static Component port(int model, int word) {
        var role = ShiftWatch.pin(word);
        var side = ShiftWatch.face(word);
        if (role == null || side == null) return text("snapshot");
        var point = Component.translatable("machine_ports.veilmatics.world." + side.getName());
        var label = MachineRoleLabels.name(ShiftWatch.family(model), role, ShiftStrip.recipe(word));
        return text("port", point, label);
    }

    Component timeLabel(int key) {
        return text(key >= PREV ? "ghost_time" : "stamp_time", time(key), state(key));
    }

    List<Component> tip(int key) {
        var contact = ShiftWatch.pin(read(key)) == null || key >= PREV || !menu.local()
                ? text("sample_note") : text("focus_note");
        return List.of(timeLabel(key), port(key), contact);
    }
}
