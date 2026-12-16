package io.github.tki_sor.veilmatics.simulation.press;

/** M1 冷压状态机。每次调用至多推进一步，进度同时表示物料归属。 */
public final class PressRule {
    public static final int EMPTY = 0;
    public static final int READY = 9;
    public static final int STEP_TICKS = 5;
    public static final int HOT_FIRST_STROKE = 5;
    public static final int MAX_SHAFTS = 8;

    private PressRule() {}

    /// A normal stroke takes five ticks. The upgraded eccentric alternates
    /// two and three ticks; READY is a real discharge beat, not free motion.
    public static int stepTicks(int previous, boolean upgraded) {
        return upgraded ? STEP_TICKS / 2 + (previous & 1) : STEP_TICKS;
    }

    public static int cycleTicks(boolean upgraded) {
        return cycleTicks(READY, upgraded);
    }

    public static int cycleTicks(int strokes, boolean upgraded) {
        if (strokes < 1 || strokes > READY) throw new IllegalArgumentException("Invalid press strokes: " + strokes);
        int ticks = stepTicks(EMPTY, upgraded);
        for (int position = READY - strokes + 1; position <= READY; position++)
            ticks += stepTicks(position, upgraded);
        return ticks;
    }

    /**
     * 仅从空闲进入加工时消耗一枚铁锭，仅从待出返回空闲时交付一张铁板。
     * 断轴时保留在制品；已完成的铁板不需要动力即可出料。
     */
    public static int next(int progress, boolean powered, boolean hasInput, boolean outputSpace) {
        if (progress < EMPTY || progress > READY) {
            throw new IllegalArgumentException("Invalid press progress: " + progress);
        }
        if (progress == READY) {
            return outputSpace ? EMPTY : READY;
        }
        if (!powered || (progress == EMPTY && !hasInput)) {
            return progress;
        }
        return progress + 1;
    }
}
