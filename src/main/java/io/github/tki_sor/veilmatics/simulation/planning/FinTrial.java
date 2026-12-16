package io.github.tki_sor.veilmatics.simulation.planning;

import static io.github.tki_sor.veilmatics.simulation.CondensingJacket.MAX_FINS;

/// Five possible shutters; the sixth side touches a boiler. A physical stack
/// is copied from the live machine. A trial stack can move without erasing
/// the shutter it temporarily covers or crowding out an installed stack.
public record FinTrial(int shutters, int installed, int measuredDucts, int socket, int sections) {
    private static final int ALL = 31;

    public FinTrial {
        if ((shutters & ~ALL) != 0 || (installed & ~ALL) != 0 || (shutters & installed) != 0
                || measuredDucts < 0 || measuredDucts > 2 * MAX_FINS * Integer.bitCount(installed)
                || socket < 0 || socket > 4 || sections < 0 || sections > MAX_FINS
                || sections > 0 && (installed & (1 << socket)) != 0)
            throw new IllegalArgumentException("Invalid tank fixture");
    }

    public static FinTrial fromMachine(int shutters, int installed, int measuredDucts) {
        int free = ~installed & ALL;
        return new FinTrial(shutters, installed, measuredDucts, free == 0 ? 0 : Integer.numberOfTrailingZeros(free), 0);
    }

    /// Compact local preview state; not sent to the server.
    public int pack() { return shutters | installed << 5 | measuredDucts << 10 | socket << 16 | sections << 19; }
    public static FinTrial unpack(int state) {
        return new FinTrial(state & ALL, state >>> 5 & ALL, state >>> 10 & 63, state >>> 16 & 7, state >>> 19);
    }

    public boolean pinned(int i) { return (installed & (1 << i)) != 0; }
    public boolean trial(int i) { return sections != 0 && socket == i; }
    public boolean canBuild() { return installed != ALL; }
    public int exposed() { return shutters & ~(sections == 0 ? 0 : 1 << socket); }
    public int openFaces() { return Integer.bitCount(exposed()); }
    public int roots() { return Integer.bitCount(installed) + (sections == 0 ? 0 : 1); }
    public int ducts() { return measuredDucts + 2 * sections; }

    public FinTrial stack(int height) {
        return canBuild() ? new FinTrial(shutters, installed, measuredDucts, socket, Math.clamp(height, 0, MAX_FINS)) : this;
    }

    public FinTrial move(int face) {
        return pinned(face) ? this : new FinTrial(shutters, installed, measuredDucts, face, Math.max(sections, 1));
    }

    public FinTrial toggle(int face) {
        if (pinned(face)) return this;
        if (trial(face)) return stack(0);
        return new FinTrial(shutters ^ (1 << face), installed, measuredDucts, socket, sections);
    }

    public CondenserDuty plan(int waterMb, int heatJ) {
        return new CondenserDuty(waterMb, openFaces(), heatJ, roots(), ducts());
    }
}
