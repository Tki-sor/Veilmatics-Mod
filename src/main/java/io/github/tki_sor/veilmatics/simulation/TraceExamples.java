package io.github.tki_sor.veilmatics.simulation;

/// The demonstration rolls are readings from the two neighbouring interlock
/// exercises, not random oscillators and not reports on the player's factory.
public final class TraceExamples {
    public static final TraceRoll WATER = water();
    public static final TraceRoll BELT = belt();

    private TraceExamples() {}

    private static int levels(boolean north, boolean east, boolean south, int comparator) {
        return (north ? 15 : 0) | (east ? 240 : 0) | (south ? 3840 : 0) | (comparator << 12);
    }

    private static TraceRoll water() {
        var rig = new InterlockTrace(CamScore.SHUTTLE, true, true, false);
        var tape = new TraceRoll.Writer(0, waterPins(rig.tick(0)));
        for (int i = 1; i < InterlockTrace.TICKS; i++) tape.sample(i, waterPins(rig.tick(i)));
        return tape.tear(InterlockTrace.TICKS, TraceRoll.End.SAMPLE);
    }

    private static int waterPins(InterlockTrace.Sample s) {
        return levels(s.clock(), (s.pins() & CamScore.LEFT) != 0, (s.pins() & CamScore.RIGHT) != 0, s.step() + 1);
    }

    private static TraceRoll belt() {
        var rig = new BellDrill(BellDrill.Cause.JAM, BellDrill.Limit.LEARN, false, BellDrill.Answers.NONE);
        var tape = new TraceRoll.Writer(0, beltPins(rig.at(0)));
        for (int i = 1; i < BellDrill.TICKS; i++) tape.sample(i, beltPins(rig.at((i + .5) / BellDrill.TICKS)));
        return tape.tear(BellDrill.TICKS, TraceRoll.End.SAMPLE);
    }

    private static int beltPins(BellDrill.Frame s) {
        return levels(s.count(), s.source(), s.alarm(), s.board().call());
    }
}
