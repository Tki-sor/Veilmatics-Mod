package io.github.tki_sor.veilmatics.simulation;

/// Independent delivery oracle: derive the active phase at each complete stroke
/// from the total previously metered amount, not the preview's contact state.
public final class ShuttleTrialTest {
    public static void main(String[] args) {
        int trials = 0;
        for (RelayGear gear : RelayGear.values()) for (var dose : DoseRegister.Scale.values()) {
            for (int mask = 0; mask < 256; mask += 5) for (int swap = 0; swap <= 1; swap++) {
                boolean reversed = swap != 0;
                var tape = new ShuttleTrial(gear, dose, mask, reversed);
                int a = 0, b = 0;
                for (int tick = 0; tick <= tape.ticks(); tick++) {
                    var state = tape.tick(tick);
                    if (tick > 0 && tick <= tape.stop() && tick % RelayGear.TICKS == 0) {
                        int n = (a + b) / dose.millibuckets;
                        boolean shifted = n > 0 && ((mask >> ((n - 1) % 8)) & 1) != 0;
                        if (state.shifted() != shifted) throw new AssertionError("Valve moved before the pulse");
                        int amount = Math.min(gear.packetMb, ShuttleTrial.STOCK - a - b);
                        if (shifted == reversed) a += amount;
                        else b += amount;
                    }
                    if (state.firstMb() != a || state.secondMb() != b ||
                            state.stockMb() != ProcessWater.RESERVE_MB - a - b ||
                            state.remainder() != (a + b) % dose.millibuckets ||
                            state.workJ() != (a + b) * RelayGear.J_PER_MB ||
                            tape.at((float)tape.phase(tick)) != state) throw new AssertionError("Drift at " + tick);
                }
                if (a + b != ShuttleTrial.STOCK ||
                        tape.at(1).beats() != (a + b) / dose.millibuckets) throw new AssertionError("Final delivery");
                trials++;
            }
        }
        var pair = new ShuttleTrial(RelayGear.BOOST, DoseRegister.Scale.BUCKET, 0x55, false);
        if (pair.nextEdge(0) != 23 || pair.nextEdge(23) != 43 || pair.nextEdge(253) != 23 ||
                pair.tick(20).contact() || !pair.tick(21).contact() || pair.tick(21).pilot() ||
                !pair.tick(22).pilot() || pair.tick(22).shifted() || !pair.tick(23).shifted() ||
                pair.tick(24).contact() || pair.at(1).firstMb() != 6_000 || pair.at(1).secondMb() != 6_000 ||
                pair.at(1).workJ() != 24_000) throw new AssertionError("One-bucket commission");
        var alias = new ShuttleTrial(RelayGear.BOOST, DoseRegister.Scale.QUARTER, 0x55, false);
        if (alias.nextEdge(0) != 13 || alias.nextEdge(13) != 17 || alias.at(1).beats() != 48 ||
                alias.at(1).secondMb() != 0) throw new AssertionError("The valve returned before the next packet");
        System.out.println("ShuttleTrial: " + trials + " reversible clocks; 1 B alternating and 250 mB double-beat checked.");
    }
}
