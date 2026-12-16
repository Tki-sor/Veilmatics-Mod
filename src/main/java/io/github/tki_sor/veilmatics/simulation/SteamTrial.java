package io.github.tki_sor.veilmatics.simulation;

import static io.github.tki_sor.veilmatics.simulation.Expansion.*;

/**
 * Small, immutable oscilloscope tape. Both engines share one boiler. They take
 * turns calling for a full cable window. Finish a hot fire first. The
 * drum can cover the initial demand alone, but its second valve only
 * opens if there is no boiler available.
 * Replay, inspection and a meter attached to a real plant all use the same
 * admission/guard and the same old-vs-expanded grade FIFO as the live blocks.
 */
public final class SteamTrial {
    public static final int PERIOD = PressureBank.RECOVERY_TICKS;
    public static final int PEAK_WINDOWS = BATCH_J / PowerWindow.LINE_J;
    public static final int PEAK_TICKS = PEAK_WINDOWS * PERIOD;
    public static final int BYPASS_TICKS = ADMISSIONS * PERIOD;
    public static final int PRESSED = 1, DRAWN = 2;
    private static final int WINDOW_J = PowerWindow.LINE_J;

    public record Trace(int boiler, PressureBank bank, int leftJ, int rightJ,
                        int aJ, int bJ, int valveA, int valveB, int deliveredJ) {
        public int watts() { return (int)Math.round(Electrical.watts(aJ+bJ,PERIOD)); }
        public int reserveJ() { return bank.energyJ(); }
        public int carriedJ() { return leftJ+rightJ; }
        public int remainingJ() { return boiler * EXPANDED_J + reserveJ() + carriedJ(); }
        public boolean live() { return valveA==PRESSED || valveB==PRESSED; }
        public boolean stored() { return valveA==DRAWN || valveB==DRAWN; }
    }

    private final Trace[] tape = new Trace[PEAK_WINDOWS + 1];
    private final int both;
    private final PressureBank start;
    private final boolean open;

    public static PressureBank initial(int slots) {
        return new PressureBank(slots,-1,PressureBank.NONE,PressureBank.NONE);
    }

    public SteamTrial(PressureBank bank, boolean open) {
        this.start=bank;
        this.open=open;
        // The stored charge was paid for before this interval. The drum
        // is in discharge mode. Restarting this local tape never fills it.
        int fire=ADMISSIONS, delivered=0, duration=0;
        int[] idle={0,0}, paid={0,0}, source={0,0};
        for (int t=0;t<PEAK_WINDOWS;t++) {
            boolean ready=true;
            int now=t*PERIOD;
            for (int i=0;i<2;i++) {
                int stroke=0;
                source[i]=0;
                if (idle[i]<WINDOW_J) {
                    boolean primary = open && bank.peek(now)>0 && !bank.secondValve(now);
                    if (ready && fire>0 && (fire<ADMISSIONS || !primary)) {
                        fire--;
                        ready=false;
                        stroke=EXPANDED_J;
                        source[i]=PRESSED;
                    } else if (open && bank.peek(now)>0) {
                        stroke=bank.peek(now);
                        bank=bank.release(now);
                        source[i]=DRAWN;
                    }
                }
                var result=Expansion.draw(idle[i],WINDOW_J,stroke,false);
                idle[i]=result.reserveJ();
                paid[i]=result.deliveredJ();
                delivered+=paid[i];
            }
            tape[t]=new Trace(fire,bank,idle[0],idle[1],paid[0],paid[1],source[0],source[1],delivered);
            if (paid[0]==WINDOW_J && paid[1]==WINDOW_J) duration++;
        }
        tape[PEAK_WINDOWS]=new Trace(fire,bank,idle[0],idle[1],0,0,0,0,delivered);
        both=duration;
    }

    public boolean fits(int packed, boolean open) { return start.packed()==packed && this.open==open; }
    public PressureBank start() { return start; }
    public int bothTicks() { return both * PERIOD; }
    public Trace at(double phase) { return trace((int)(phase*PEAK_WINDOWS)); }
    public Trace trace(int index) { return tape[Math.clamp(index,0,PEAK_WINDOWS)]; }
    public int totalJ() { return tape[PEAK_WINDOWS].deliveredJ(); }
}
