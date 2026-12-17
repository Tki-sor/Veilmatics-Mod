package io.github.tki_sor.veilmatics.client.jei;

import static com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
import static com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.GOLD;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.INK;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.MINT;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;

import io.github.tki_sor.veilmatics.client.jei.ProcessPreview.Switch;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.gui.inputs.IJeiGuiEventListener;
import mezz.jei.api.gui.inputs.RecipeSlotUnderMouse;
import mezz.jei.api.gui.widgets.ISlottedRecipeWidget;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/// One independent instrument per JEI layout. Even two instances of the same recipe can
/// be inspected side by side. Optional tooling belongs to the widget, not an invisible
/// hitbox laid on top of a normal recipe slot.
abstract class ProcessPlate implements ISlottedRecipeWidget, IJeiGuiEventListener {
    private static final ScreenPosition ORIGIN = new ScreenPosition(0, 0);
    private static final ScreenRectangle PAGE = new ScreenRectangle(0, 0, 204, 122);
    record Modes(Component basic, Component advanced) {
        Modes(String a, String b) { this(text("plate.mode." + a), text("plate.mode." + b)); }
    }
    record Ratings(Component power, Component energy, Component duration) {}
    interface Scrubber {
        boolean contains(double x, double y);
        double fraction(double x, double y);
    }
    record Track(int x, int y, int width) implements Scrubber {
        @Override public boolean contains(double u, double v) {
            return u >= x - 2 && u <= x + width + 2 && Math.abs(y - v) <= 5;
        }
        @Override public double fraction(double u, double v) {
            return Math.clamp((u - x) / width, 0, 1);
        }
    }
    record Dial(int x, int y, int radius) implements Scrubber {
        @Override public boolean contains(double u, double v) {
            double r = Math.hypot(u - x, v - y);
            return r >= 2 && r <= radius;
        }
        @Override public double fraction(double u, double v) {
            double turns = Math.atan2(u - x, y - v) / Math.TAU;
            return turns < 0 ? 1 + turns : turns;
        }
    }

    final MachineRecipe recipe;
    final ProcessStats stats;
    private final @Nullable Modes modes;
    private final Scrubber track;
    private ProcessPreview playback;
    private List<IRecipeSlotDrawable> optional = List.of();
    private List<IRecipeSlotDrawable> adjustable = List.of();
    private final Ratings basic, alternate;
    private Object hover = Switch.NONE, pressed = Switch.NONE;
    private enum Action { PAUSE, BASE, BOOST, SEEK, MEASURE, ADJUST, TITLE, COMPANION }

    ProcessPlate(MachineRecipe recipe, @Nullable Modes modes, Scrubber track) {
        this(recipe, modes, track, recipe.stats().fasterTicks());
    }

    ProcessPlate(MachineRecipe recipe, @Nullable Modes modes, Scrubber track, int alternateTicks) {
        this.recipe = recipe;
        this.modes = modes;
        this.track = track;
        this.stats = recipe.stats();
        int ticks = stats.previewTicks();
        playback = new ProcessPreview(ticks, alternateTicks, now());
        basic = rate(ticks);
        alternate = alternateTicks > 0 ? rate(alternateTicks) : basic;
    }

    private Ratings rate(int ticks) {
        var reading = stats.readAt(ticks);
        return new Ratings(Component.literal(reading.power()), Component.literal(reading.energy()),
                Component.literal(reading.duration()));
    }

    final void optional(List<IRecipeSlotDrawable> slots) { this.optional = List.copyOf(slots); }

    /// A changing order still uses JEI's real item slot and tooltip. Only
    /// its published display stack changes; the indexed recipe remains intact.
    boolean adjustable(IRecipeSlotDrawable slot) { return false; }
    final void adjustableSlots(List<IRecipeSlotDrawable> slots) { adjustable = List.copyOf(slots); }
    boolean visible(IRecipeSlotDrawable slot) { return true; }
    void displayOrder(IRecipeSlotDrawable slot) {}
    static long now() { return System.nanoTime() / 1_000_000; }
    final ProcessPreview preview() { return playback; }
    final void restore(ProcessPreview held) { playback = held; }
    final boolean upgraded() { return playback.upgraded(); }
    final boolean perMinute() { return playback.perMinute(); }
    final boolean latched() { return playback.latched(); }
    final boolean dry() { return playback.dry(); }
    final int portions() { return playback.portions(); }
    final boolean overRegulator() { return hover == Action.ADJUST; }
    final boolean adjusting() { return pressed == Action.ADJUST; }
    final boolean highlighting(Switch key) { return hover == key; }
    final Ratings rates() { return upgraded() ? alternate : basic; }
    int loadPercent() { return playback.loadPercent(); }
    boolean stalled() { return playback.stalled(); }
    int supplies() { return playback.supplies(); }
    void selectSupplies(int bits) { playback.selectSupplies(bits); }
    void selectUpgrade(boolean advanced) { if (modes != null) playback.select(advanced, now()); }
    int focusStep() {
        List<CycleSection> parts = sections();
        if (stalled() || !playback.paused() || parts.isEmpty()) return -1;
        return CycleSection.at(parts, playback.frame(now()).phase()).sceneStep;
    }

    List<CycleSection> sections() { return List.of(); }
    List<ServiceTag> tags() { return List.of(); }
    void follow(ServiceTag tag) { MachineBook.open(tag.route().target, tag.onOpen()); }
    /// A plate may expose indexed physical keys, e.g. the sixteen pegs of a drum.
    /// Like service tags these only commit on release over the same key.
    int keyAt(double x, double y) { return -1; }
    void pressKey(int key) {}
    final boolean overKey(int key) { return hover instanceof Integer i && i == key; }
    Switch switchAt(double x, double y) { return Switch.NONE; }
    boolean readout(double x, double y) { return false; }
    boolean regulator(double x, double y) { return false; }
    void beginAdjust(double x, double y) { adjust(x, y); }
    void adjust(double x, double y) {}
    void operate(Switch key) { playback.flip(key, now()); }
    Component displayTitle() { return recipe.title(); }
    Component inspectionLabel(double phase) { return Component.literal(playback.clockAt(phase)); }
    Component stage(double phase) { return text("plate.step." + step(phase)); }
    void describePosition(ITooltipBuilder tip, double phase) {}
    String step(double phase) {
        return sections().isEmpty() ? "run" : CycleSection.at(sections(), phase).key;
    }
    abstract void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame);
    abstract void describeProcess(ITooltipBuilder tip, double x, double y);
    void describeMode(ITooltipBuilder tip, boolean fast, Ratings readings) {
        tip.add(readings.duration());
    }
    void describeMeasure(ITooltipBuilder tip) { tip.add(text("plate.measure")); }
    void describeSection(ITooltipBuilder tip, CycleSection part) {
        tip.add(stage(part.stop));
        tip.add(text("plate.inspect"));
    }
    @Override public final ScreenPosition getPosition() { return ORIGIN; }
    @Override public final ScreenRectangle getScreenRectangle() { return PAGE; }
    @Override public final ScreenRectangle getArea() { return PAGE; }

    @Override public final Optional<RecipeSlotUnderMouse> getSlotUnderMouse(double x, double y) {
        for (var slot : adjustable)
            if (visible(slot) && slot.isMouseOver(x, y)) return Optional.of(new RecipeSlotUnderMouse(slot, 0, 0));
        if (upgraded()) for (var slot : optional)
            if (slot.isMouseOver(x, y)) return Optional.of(new RecipeSlotUnderMouse(slot, 0, 0));
        return Optional.empty();
    }

    private static boolean inside(double x, double y) {
        return x >= 0 && y >= 0 && x < PAGE.width() && y < PAGE.height();
    }

    private Object hit(double x, double y) {
        if (!inside(x, y)) return Switch.NONE;
        if (y < 19) {
            if (x >= 181) return Action.PAUSE;
            if (x >= 103 && modes != null) return x < 141 ? Action.BASE : Action.BOOST;
            return Action.TITLE;
        }
        if (getSlotUnderMouse(x, y).isPresent()) return Switch.NONE;
        for (var tag : tags()) if (tag.contains(x, y)) return tag;
        int code = keyAt(x, y);
        if (code >= 0) return code;
        Switch key = switchAt(x, y);
        if (key != Switch.NONE) return key;
        if (regulator(x, y)) return Action.ADJUST;
        if (readout(x, y)) return Action.MEASURE;
        if (track.contains(x, y)) return Action.SEEK;
        for (var part : sections()) if (part.covers(x, y)) return part;
        return Switch.NONE;
    }

    /// JEI clips release and drag events to the recipe bounds. Drawing still
    /// receives the pointer when it leaves. Keep the last preview position,
    /// but never apply a later, unrelated release to this gesture.
    @Override public final void mouseMoved(double x, double y) {
        if (!inside(x, y)) pressed = Switch.NONE;
    }

    @Override public final void drawWidget(GuiGraphicsExtractor g, double x, double y) {
        mouseMoved(x, y);
        hover = hit(x, y);
        var frame = playback.frame(now());
        drawProcess(g, frame);
        for (var slot : adjustable) {
            if (!visible(slot)) continue;
            displayOrder(slot);
            slot.draw(g, false);
        }
        if (upgraded()) for (var slot : optional) slot.draw(g, false);
        for (var tag : tags()) tag.draw(g, tag.equals(hover), tag.equals(pressed));
        if (!stalled() && hover instanceof CycleSection section) {
            for (var part : section.parts) {
                int left = part.x(), top = part.y(), right = left + part.width(), bottom = top + part.height();
                g.fill(left, top, left + 5, top + 1, GOLD);
                g.fill(left, top, left + 1, top + 5, GOLD);
                g.fill(right - 5, bottom - 1, right, bottom, GOLD);
                g.fill(right - 1, bottom - 5, right, bottom, GOLD);
            }
        }
        header(g, frame);
    }

    private void header(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        g.fill(0, 0, 204, 19, 0xFF192B31);
        g.fill(0, 18, 204, 19, 0xFF42606A);
        int right = modes == null ? 178 : 102;
        boolean inspected = playback.paused() && !stalled();
        var chapter = TechnologyAtlas.chapter(recipe);
        if (chapter != null) TechnologyAtlas.badge(g, chapter, hover == Action.TITLE);
        if (inspected) {
            int inset = chapter == null ? 0 : 18;
            ProcessArt.text(g, stage(frame.phase()), (right + inset - 27) / 2, 5, right - 35 - inset, PAPER);
            ProcessArt.text(g, inspectionLabel(frame.phase()), right - 16, 5, 29, GOLD);
        } else {
            boolean note = !recipe.conditions().isEmpty();
            if (note && chapter == null) ProcessArt.sprite(g, 4, 5, 0, 0, 9, 9);
            int start = chapter != null ? 19 : note ? 16 : 5;
            ProcessArt.text(g, displayTitle(), (right + start) / 2, 5, right - start - 3,
                    chapter != null && hover == Action.TITLE ? GOLD : PAPER);
        }
        if (modes != null) {
            tab(g, 103, modes.basic, !upgraded(), hover == Action.BASE);
            tab(g, 141, modes.advanced, upgraded(), hover == Action.BOOST);
        }
        int ink = stalled() ? 0xFF69838C : hover == Action.PAUSE || inspected ? GOLD : PAPER;
        g.fill(182, 2, 201, 16, INK);
        if (inspected) {
            for (int i = 0; i < 5; i++) g.fill(189 + i, 5 + i, 190 + i, 14 - i, ink);
        } else {
            g.fill(188, 5, 190, 13, ink);
            g.fill(193, 5, 195, 13, ink);
        }
    }

    private static void tab(GuiGraphicsExtractor g, int x, Component name, boolean selected, boolean hot) {
        g.fill(x, 2, x + 37, 16, selected ? 0xFF23504D : hot ? 0xFF2D4149 : INK);
        if (selected) g.fill(x + 1, 16, x + 36, 17, MINT);
        ProcessArt.text(g, name, x + 18, 5, 33, hot ? GOLD : selected ? MINT : SILVER);
    }

    @Override public final void getTooltip(ITooltipBuilder tip, double x, double y) {
        Object target = hit(x, y);
        if (target == Action.TITLE) {
            var chapter = TechnologyAtlas.chapter(recipe);
            // The branch mark is a navigation target, not an instruction sheet.
            // Keep long operating notes on the drawing's own title.
            if (chapter != null && x < 19) {
                TechnologyAtlas.describe(tip, chapter);
                if (TechnologyAtlas.companion(recipe) != null)
                    tip.add(text(this instanceof AnalysisPlate ? "analysis.process" : "analysis.bill"));
            } else {
                tip.add(displayTitle());
                tip.addAll(recipe.conditions());
            }
        } else if (target == Action.BASE || target == Action.BOOST) {
            boolean boost = target == Action.BOOST;
            if (modes != null) tip.add(boost ? modes.advanced : modes.basic);
            describeMode(tip, boost, boost ? alternate : basic);
        } else if (target == Action.PAUSE) {
            tip.add(text(stalled() ? "plate.stopped" : playback.paused() ? "plate.play" : "plate.pause"));
        } else if (target instanceof ServiceTag tag) {
            tip.add(tag.route().hint);
            if (tag.detail() != null) tip.add(tag.detail());
        } else if (target == Action.SEEK) {
            if (!stalled()) {
                double phase = track.fraction(x, y);
                tip.add(text("plate.locate", stage(phase), inspectionLabel(phase)));
                describePosition(tip, phase);
                tip.add(text("plate.seek"));
            } else tip.add(text("plate.stopped"));
        } else if (target == Action.MEASURE) describeMeasure(tip);
        else if (target instanceof CycleSection part && !stalled()) describeSection(tip, part);
        else describeProcess(tip, x, y);
    }

    @Override public final boolean mouseClicked(double x, double y, int button) {
        if (button == MOUSE_BUTTON_RIGHT) {
            if (hit(x, y) != Action.TITLE || TechnologyAtlas.companion(recipe) == null) return false;
            pressed = Action.COMPANION;
            return true;
        }
        if (button != MOUSE_BUTTON_LEFT) return false;
        // A new press can arrive before the first frame after focus returns.
        pressed = Switch.NONE;
        Object target = hit(x, y);
        if (target == Switch.NONE || target == Action.TITLE && TechnologyAtlas.chapter(recipe) == null) return false;
        if (stalled() && (target == Action.PAUSE || target == Action.SEEK || target instanceof CycleSection))
            return false;
        pressed = target;
        if (pressed == Action.SEEK) playback.seek(track.fraction(x, y), now());
        if (pressed == Action.ADJUST) beginAdjust(x, y);
        return true;
    }

    @Override public final boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button != MOUSE_BUTTON_LEFT || pressed == Switch.NONE) return false;
        if (pressed == Action.SEEK) playback.seek(track.fraction(x, y), now());
        if (pressed == Action.ADJUST) adjust(x, y);
        return true;
    }

    @Override public final boolean mouseReleased(double x, double y, int button) {
        if (pressed == Action.COMPANION) {
            if (button != MOUSE_BUTTON_RIGHT) return false;
            pressed = Switch.NONE;
            var next = TechnologyAtlas.companion(recipe);
            if (next != null && hit(x, y) == Action.TITLE) MachineBook.open(next);
            return true;
        }
        if (button != MOUSE_BUTTON_LEFT || pressed == Switch.NONE) return false;
        Object action = pressed;
        pressed = Switch.NONE;
        if (action == Action.SEEK) playback.seek(track.fraction(x, y), now());
        else if (action == Action.ADJUST) adjust(x, y);
        else if (action.equals(hit(x, y))) {
            if (action == Action.TITLE) TechnologyAtlas.follow(recipe);
            else if (action == Action.PAUSE) playback.togglePause(now());
            else if (action == Action.BASE || action == Action.BOOST) selectUpgrade(action == Action.BOOST);
            else if (action == Action.MEASURE) playback.toggleMeasure();
            else if (action instanceof Switch key) operate(key);
            else if (action instanceof Integer code) pressKey(code);
            else if (action instanceof CycleSection section) playback.seek(section.stop, now());
            else if (action instanceof ServiceTag tag) follow(tag);
        }
        return true;
    }
}
