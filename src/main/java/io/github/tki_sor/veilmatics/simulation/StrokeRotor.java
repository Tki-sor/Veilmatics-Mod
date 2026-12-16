package io.github.tki_sor.veilmatics.simulation;

/// Display interpolation for a positive-displacement shaft. Average the *paid*
/// path over the last two ticks. A fresh stroke starts at zero speed; adjacent
/// equal strokes stay linear across packet boundaries. The last stroke reaches
/// its exact stop after two ticks instead of coasting through fictitious work.
public final class StrokeRotor {
    private int stop, stride, prior;
    private long start;

    public float turns(int end, int step, int units, int window, long stamp, long now, float partial) {
        if (step > 0 && (stamp != start || end != stop || step != stride)) {
            // A missing receipt, a newly visible rotor or a phase correction
            // must not extrapolate work from an old direction or an old save.
            prior = stamp == start + window && Math.floorMod(stop + step, units) == end ? stride : 0;
            start = stamp;
            stride = step;
            stop = end;
        }
        if (stride == 0 || end != stop) return end / (float) units;
        float t = Math.max(0, now - start + partial);
        if (t >= window + 2) return end / (float) units;
        float lag = t < 2 ? window - t * t * .25f
                : t < window ? window + 1 - t : square(window + 2 - t) * .25f;
        float tail = t < 2 ? prior * square(2 - t) * .25f : 0;
        return (end - (lag * stride + tail) / window) / units;
    }

    private static float square(float value) { return value * value; }
}
