package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.thermal.AlloyFurnaceRule;
import io.github.tki_sor.veilmatics.simulation.Electrical;

public final class AlloyFurnaceRuleTest {
    private AlloyFurnaceRuleTest() {}

    public static void main(String[] args) {
        check(AlloyFurnaceRule.STEPS * AlloyFurnaceRule.STEP_TICKS == 80, "钢板节拍应为 80 刻");
        check(AlloyFurnaceRule.PLATES_PER_FUEL == 4, "每份燃料应能冶炼四张钢板");
        for (int progress = 0; progress < 8; progress++) {
            for (int heat = 0; heat <= 4; heat++) {
                for (int flags = 0; flags < 8; flags++) {
                    transition(progress, heat, (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0);
                }
            }
        }
        invalid(-1, 0);
        invalid(8, 0);
        invalid(0, -1);
        invalid(0, 5);
        fivePlates();
        electrical();
        System.out.println("AlloyFurnaceRuleTest OK: 320 transitions, 4 invalid states, 5 plates across two fuels, 4096 quench/power transitions.");
    }

    private static void electrical() {
        for (int choices = 0; choices < 4096; ++choices) {
            var batch = new AlloyFurnaceRule(0, 0);
            int paid = 0;
            int ticks = 0;
            while (ticks < 320) {
                boolean wet = ticks < 80 && (choices & (1 << (ticks / 10))) != 0;
                int available = ticks < 40 && (choices & (256 << (ticks / 10))) != 0 ? 225
                        : Electrical.HEATING_J * AlloyFurnaceRule.STEP_TICKS / batch.electricTicks(wet);
                if (paid < batch.thresholdJ(wet)) paid = Math.min(Electrical.HEATING_J, paid + available);
                var next = batch.electric(paid, wet);
                ticks += AlloyFurnaceRule.STEP_TICKS;
                if (next != batch && next.progress() == 0) {
                    check(paid == Electrical.HEATING_J, "Premature dispatch: " + choices);
                    check(batch.progress() == 7 || batch.progress() == 3 && wet, "Missing cooling: " + choices);
                    if (choices == 0) check(ticks == 80, "Air cooling should use eight 500 J draws");
                    if (choices == 255) check(ticks == 40, "Water cooling should use four 1 kJ draws");
                    break;
                }
                check(next.heat() == 0, "No spare free coal from electrical work");
                batch = new AlloyFurnaceRule(next.progress(), next.heat());
            }
            check(ticks < 320, "A reloaded plate must eventually ship: " + choices);
        }
    }

    private static void transition(int progress, int heat, boolean enabled, boolean plate, boolean fuel) {
        var batch = new AlloyFurnaceRule(progress, heat);
        var next = batch.next(enabled, plate, fuel);
        if (!enabled || (progress == 0 && !plate) || (heat == 0 && !fuel)) {
            check(next.equals(batch), "停机时进度或燃料发生变化 " + batch);
            return;
        }
        check(next.progress() == (progress + 1) % 8, "未按节拍推进 " + batch);
        check(next.heat() + (progress == 7 ? 1 : 0) == (heat == 0 ? 4 : heat), "余热不守恒 " + batch);
    }

    private static void fivePlates() {
        var cold = new Line(5, 1, 0, new AlloyFurnaceRule(0, 0));
        check(cold.run(20, false).equals(cold), "堵塞时不能点火");
        var pending = cold.run(7, true);
        check(pending.equals(new Line(4, 0, 0, new AlloyFurnaceRule(7, 4))), "交付前应持有一张铁板和整份炉热");
        check(pending.run(20, false).equals(pending), "临近交付时暂停应保留原料和热量");
        var restored = new Line(pending.plates, pending.fuel, pending.steel,
                new AlloyFurnaceRule(pending.batch.progress(), pending.batch.heat()));
        var waiting = restored.run(25, true);
        check(waiting.equals(new Line(1, 0, 4, new AlloyFurnaceRule(0, 0))), "一份煤应恰好产出四张钢板");
        check(waiting.run(100, true).equals(waiting), "燃料耗尽后不能吃第五张铁板");
        var supplied = new Line(waiting.plates, 2, waiting.steel, waiting.batch);
        var finished = supplied.run(8, true);
        check(finished.equals(new Line(0, 1, 5, new AlloyFurnaceRule(0, 3))), "续燃后应只加工余下的一张铁板");
        check(finished.run(100, true).equals(finished), "空炉不能继续耗热或消耗备用燃料");
    }

    private record Line(int plates, int fuel, int steel, AlloyFurnaceRule batch) {
        Line run(int pulses, boolean enabled) {
            Line line = this;
            for (int i = 0; i < pulses; i++) {
                var current = line.batch;
                var next = current.next(enabled, line.plates > 0, line.fuel > 0);
                if (next.equals(current)) continue;
                line = new Line(line.plates - (current.needsPlate() ? 1 : 0), line.fuel - (current.needsFuel() ? 1 : 0),
                        line.steel + (next.progress() == 0 ? 1 : 0), next);
                check(line.plates + line.steel + (next.needsPlate() ? 0 : 1) == 5, "铁板不守恒 " + line);
                check(line.fuel >= 0 && line.plates >= 0, "透支物料 " + line);
            }
            return line;
        }
    }

    private static void invalid(int progress, int heat) {
        try {
            new AlloyFurnaceRule(progress, heat);
            throw new AssertionError("接受了越界炉况 " + progress + "/" + heat);
        } catch (IllegalArgumentException expected) {
            return;
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
