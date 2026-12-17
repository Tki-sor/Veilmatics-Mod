package io.github.tki_sor.veilmatics.simulation;

public final class HotBlastTest {
    public static void main(String[] args) {
        launder();
        induction();
        int n = 0;
        for (int height = 0; height <= 4; ++height) {
            for (int low = 0; low < 2; ++low) {
                var furnace = new HotBlast(height, low == 1);
                for (int credit = 0; credit <= 11; ++credit) {
                    for (int flags = 0; flags < 16; ++flags) {
                        int metal = (flags >> 2) * HotBlast.IRON;
                        int word = furnace.pack(credit, metal, (flags & 1) != 0, (flags & 2) != 0);
                        check(word < 4096 && HotBlast.read(word).equals(furnace));
                        check((word & HotBlast.METAL) == metal && HotBlast.credit(word) == credit);
                        check(((word & HotBlast.POURED) != 0) == ((flags & 1) != 0));
                        check(((word & HotBlast.DROP) != 0) == ((flags & 2) != 0));
                        ++n;
                    }
                }
                if (height == 0 || height > 3) {
                    check(!furnace.ready() && furnace.watts() == 0 && furnace.perMinute() == 0);
                    continue;
                }
                for (int count = 0; count <= 4 * height; ++count) checkBatch(furnace, count);
                int speed = low == 1 ? 1 : 1 << height - 1;
                check(furnace.ticks() == 40 / speed && furnace.perMinute() == 30 * speed);
                check(furnace.watts() == speed * 500 && furnace.watts() * furnace.ticks() / 20 == HotBlast.WORK_J);
                for (int next = 1; next <= 3; ++next) {
                    var changed = new HotBlast(next, low == 0);
                    int paid = furnace.afterCast(0);
                    check(paid == 5 + 2 * height);
                    for (int i = 1; i < furnace.castsPerFuel(); ++i) paid = changed.afterCast(paid);
                    check(paid == 0);
                    check(changed.afterCast(paid) == changed.castsPerFuel() - 1);
                }
            }
        }
        var steel = new HotBlast.Load(new HotBlast(2, false), 3, HotBlast.STEEL);
        check(steel.output() == 4 && steel.waterMb() == 500 && steel.coal(11) == 1 && steel.workJ() == 7200);
        var full = new HotBlast.Load(new HotBlast(3, false), 12, HotBlast.STEEL);
        check(full.output() == 13 && full.coal(0) == 4 && full.watts() == 7800 && full.waterMb() == 1625);
        check(steel.coolantPerMinute() == 6_666 && full.coolantPerMinute() == 32_500);
        var ore = new HotBlast.Load(new HotBlast(3, false), 12, HotBlast.IRON | HotBlast.CRUSHED);
        check(ore.coolantPerMinute() == 52_500 && ore.output() == 16);
        check(new HotBlast.Load(HotBlast.COLD, 0, HotBlast.IRON).coolantPerMinute() == 0);
        System.out.printf("HotBlast: %d display states; all 18 live height changes preserve fuel credit%n", n);
    }

    /// A full set of four-by-three side mounts crosses the menu's 16-bit
    /// boundary. Read every legal count and every possible stored heat credit.
    private static void induction() {
        int checked = 0;
        for (int height = 1; height <= 3; height++) for (boolean slow : new boolean[]{true, false}) {
            var column = new HotBlast(height, slow);
            for (int stoves = 0; stoves < height * 4; stoves++) {
                int mask = (1 << stoves) - 1;
                for (int turns = 1; turns <= height * 4 - stoves; turns++) {
                    int rack = mask | ((1 << turns) - 1) << (12 + stoves);
                    for (int saved = 0; saved <= HotBlast.MAX_CREDIT; ++saved) {
                        int code = column.pack(saved, HotBlast.COPPER | HotBlast.CRUSHED, false, true)
                                | HotBlast.equipment(rack);
                        var load = HotBlast.load(code);
                        check(load.column().equals(column) && load.coils() == turns && load.stoves() == stoves);
                        check(HotBlast.banks(code) == mask && load.prepaid() == saved && load.rich());
                        check(load.inductive() && load.coal(saved) == 0 && load.size() == stoves + 1);
                        check(load.after(saved) == Math.max(0, saved - load.heat()));
                        check(load.makeUpJ() == Math.max(0, load.heat() - saved) * (2040 - turns * 40));
                        check(load.ticks() > 0 && load.ticks() % 10 == 0 && load.watts() <= 8000);
                        if (load.makeUpJ() > 0) check(load.watts() <= load.ceilingW());
                        check(load.pulseJ() * (load.ticks() / 10 - 1) < load.workJ());
                        check(load.pulseJ() * (load.ticks() / 10) >= load.workJ());
                        if (stoves >= 3) {
                            var steel = new HotBlast.Load(column, stoves, HotBlast.STEEL, turns, saved);
                            check(!steel.inductive() && steel.after(saved) == saved && steel.makeUpJ() == 0);
                            check(steel.coal(saved) == Math.ceilDiv(steel.size(), 4));
                        }
                        ++checked;
                    }
                }
            }
        }
        System.out.println("Induction: " + checked + " mixed mounts, power windows and carbon charges");
    }

    private static void checkBatch(HotBlast furnace, int count) {
        for (int material : new int[]{HotBlast.IRON, HotBlast.COPPER, HotBlast.IRON | HotBlast.CRUSHED,
                HotBlast.COPPER | HotBlast.CRUSHED, HotBlast.STEEL}) {
            if (material == HotBlast.STEEL && count < 3) continue;
            for (int credit = 0; credit <= HotBlast.MAX_CREDIT; ++credit) {
                int word = furnace.pack(credit, material, false, false)
                        | ((1 << count) - 1) << HotBlast.BANK_SHIFT;
                var load = HotBlast.load(word);
                check(load.column().equals(furnace) && load.stoves() == count && load.size() == count + 1);
                check(load.output() == load.size() + (load.rich() ? load.size() / 4 : 0));
                check(load.watts() > 0 && load.watts() <= 8000 && load.watts() * load.ticks() == 20 * load.workJ());
                check(load.workJ() * 10 % load.ticks() == 0 && load.waterMb() <= 4000);
                check(load.after(credit) >= 0 && load.after(credit) <= HotBlast.MAX_CREDIT);
                if (load.alloy()) check(load.after(credit) == credit && load.coal(credit) == Math.ceilDiv(load.size(), 4));
                else check(load.after(credit) + load.heat() == credit + load.coal(credit) * furnace.castsPerFuel());
            }
        }
    }

    /// Vary roll count, thermal credit, and steel/copper alternation independently.
    private static void launder() {
        long time = 1L << 33;
        int available = CastingRun.INTAKE;
        long full = CastingRun.receive(0, time, available + 8);
        check(CastingRun.warm(full, time) == available);
        check(CastingRun.warm(full, time + 99) == available);
        check(CastingRun.warm(full, time + 100) == available - 1);
        check(CastingRun.warm(full, time + 1_600) == 0);
        for (int i = 1; i <= 4; ++i) for (int h = 0; h <= i; ++h) {
            for (int material = 1; material <= 3; ++material) for (int c = 0; c < 4; ++c) {
                var run = new CastingRun(material, i, h, c);
                check(run.watts() <= 8_000 && run.joules() * 20 == run.watts() * run.ticks());
                check(run.water() == i * (material == CastingRun.STEEL ? 250 : 125));
                long state = CastingRun.latch(CastingRun.receive(c, time, h), i);
                check(CastingRun.latched(state) == i && CastingRun.warm(state, time) == h);
                // Another hot ingot during the stroke must not widen an already paid pour.
                state = CastingRun.receive(state, time + 1, 1);
                check(CastingRun.latched(state) == i);
                var done = run.settle(state, time + 2);
                check(CastingRun.latched(done) == 0 && CastingRun.warm(done, time + 2) == 1);
                check(CastingRun.fuelLeft(done) == c + run.fuel() * 4
                        - (material == CastingRun.STEEL ? i : 0));
                int program = run.program(0xaf4, run.joules() / 2, false, c);
                check(CastingRun.count(program) == i && CastingRun.rack(program) == 0xaf4
                        && CastingRun.material(program) == material && CastingRun.start(program) == 50
                        && CastingRun.warmCount(program) == h && CastingRun.paidCarbon(program) == c);
            }
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
