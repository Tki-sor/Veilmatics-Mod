package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.client.DispatchSurvey;
import io.github.tki_sor.veilmatics.client.StockSurvey;
import io.github.tki_sor.veilmatics.server.ShiftCardItem;
import io.github.tki_sor.veilmatics.simulation.CanopyTrial;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.OutfeedTrial;
import io.github.tki_sor.veilmatics.simulation.SpurTrial;
import io.github.tki_sor.veilmatics.simulation.TraceRoll;
import io.github.tki_sor.veilmatics.simulation.DemandTrial;
import org.jspecify.annotations.Nullable;

/// A local, reversible workshop trial. No inventory, world time or source recipe is ever edited.
/// Keep the phase, not a frame counter: a faster shaft must not jump when the operator changes gear.
final class ProcessPreview {
    TraceRoll chart = TraceRoll.BLANK;
    io.github.tki_sor.veilmatics.simulation.@Nullable FlowChart hydraulic;
    @Nullable DemandTrial demand;
    @Nullable OutfeedTrial outfeed;
    @Nullable SpurTrial diverter;
    DispatchSurvey.@Nullable Run freight;
    StockSurvey.@Nullable Count order;
    // Preserve the opening survey across JEI back/forward independently
    // of the operator's disposable plan.
    CanopyTrial.@Nullable Settings roofAtOpen, rainPlan;
    ShiftCardItem.@Nullable Card report;

    enum Switch { NONE, CELL_BUCKET, STEAM_BUCKET, CELL_GATE, PIPE_JOIN, BELT_BACKUP, FLUME, CORE,
        SURGE_FEED, SURGE_LOCK, COVER, TWIN, FLOOR, GRID, BYPASS, GRADE, STORE, TUNED }

    record Frame(float phase) {
        float ramp(float from, float to) { return Math.clamp((phase - from) / (to - from), 0, 1); }
        float ramp(double from, double to) { return (float) Math.clamp((phase - from) / (to - from), 0, 1); }
        int sprite(int turns, int count) { return (int) (phase * turns * count) % count; }
        float pulse(int turns) { return (float) (.5 - .5 * Math.cos(phase * turns * Math.TAU)); }
    }

    private final int baseTicks, alternateTicks;
    private long anchor;
    private double position;
    private boolean singlePass;
    private boolean paused, upgraded, perMinute, latched, covered;
    private int loadPercent = 100, strokeTicks, portions = -1, supplies;
    private boolean recirculation;
    // Independent page-specific controls travel with the native JEI history entry.
    private final int[] settings = {-1, -1, -1, -1, -1};
    int setting(int key, int fallback) { return settings[key] < 0 ? fallback : settings[key]; }
    void settingAt(int key, int value) { settings[key] = value; }

    ProcessPreview(int baseTicks, int alternateTicks, long now) {
        if (baseTicks <= 0) throw new IllegalArgumentException("A process needs a positive duration");
        this.baseTicks = baseTicks;
        this.alternateTicks = alternateTicks;
        this.anchor = now;
    }

    /// A limited receiving bay must hold its last load instead of silently
    /// emptying itself at the loop boundary. Seeking still inspects any point.
    void singlePass() { singlePass = true; }

    private void advance(long now) {
        long delta = Math.max(0, now - anchor);
        anchor = now;
        if (delta == 0 || stalled() || paused) return;
        double next = position + delta / millis();
        if (singlePass && next >= 1) {
            position = 1;
            paused = true;
            return;
        }
        int finished = (int) Math.floor(next);
        if (portions >= 0 && !(recirculation && upgraded)) {
            portions = Math.max(0, portions - finished);
        }
        position = dry() ? 0 : next - Math.floor(next);
    }

    double millis() {
        if (strokeTicks > 0) return strokeTicks * 1000.0 / Electrical.TICKS_PER_SECOND;
        int ticks = upgraded && alternateTicks > 0 ? alternateTicks : baseTicks;
        int demand = loadPercent == 0 ? 100 : loadPercent;
        return ticks * 100000.0 / (Electrical.TICKS_PER_SECOND * demand);
    }

    Frame frame(long now) {
        advance(now);
        return new Frame((float) position);
    }

    Frame inspect(double target) { return new Frame((float) Math.clamp(target, 0, 1)); }

    String clockAt(double target) {
        return EngineeringUnits.duration(millis() * target / 1000.0);
    }

    void seek(double target, long now) {
        advance(now);
        if (stalled()) return;
        position = Math.clamp(target, 0, 1);
        paused = true;
    }

    void togglePause(long now) {
        advance(now);
        if (stalled()) return;
        if (singlePass && paused && position == 1) position = 0;
        paused = !paused;
    }

    void toggleMeasure() { perMinute = !perMinute; }

    void select(boolean alternate, long now) {
        advance(now);
        upgraded = alternate;
    }

    /// Change the distance of a trial without quantizing it to a percentage
    /// of some other stroke. Preserve the playhead fraction and paused state.
    void cycleTicks(int ticks, long now) {
        if (ticks <= 0) throw new IllegalArgumentException("Empty cycle");
        regulate(100, ticks, now);
    }

    void load(int percent, long now) { regulate(percent, 0, now); }

    /// A part stroke moves proportionally less water. A part-loaded generator takes longer
    /// to deliver the same energy. Do not exchange these two clocks.
    void stroke(int percent, long now) {
        regulate(percent, baseTicks * percent / 100, now);
    }

    private void regulate(int percent, int ticks, long now) {
        if (percent < 0 || percent > 100) throw new IllegalArgumentException("Load outside 0–100%");
        advance(now);
        loadPercent = percent;
        strokeTicks = ticks;
    }

    void flip(Switch key, long now) {
        advance(now);
        switch (key) {
            case NONE -> { }
            case STEAM_BUCKET, CELL_BUCKET -> {
                recirculation = key == Switch.STEAM_BUCKET;
                int dose = recirculation ? ProcessWater.STEAM_MB : ProcessWater.ELECTROLYSIS_MB;
                portions = portions < 0 ? ProcessWater.BUCKET_MB / dose : -1;
                position = 0;
            }
            case CELL_GATE -> loadPercent = loadPercent == 0 ? 100 : 0;
            case CORE -> supplies ^= 2;
            case FLUME -> supplies ^= 1;
            case COVER -> covered = !covered;
            case BELT_BACKUP, PIPE_JOIN -> { latched = !latched; position = 0; }
            default -> latched = !latched;
        }
    }

    void selectSupplies(int bits) { supplies = bits & 3; }
    boolean stalled() { return loadPercent == 0 || dry(); }
    int portions() { return portions; }
    boolean dry() { return portions == 0; }
    int supplies() { return supplies; }
    int loadPercent() { return loadPercent; }
    boolean covered() { return covered; }
    boolean paused() { return paused; }
    boolean upgraded() { return upgraded; }
    boolean latched() { return latched; }
    boolean perMinute() { return perMinute; }
}
