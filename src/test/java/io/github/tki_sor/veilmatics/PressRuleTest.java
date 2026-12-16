package io.github.tki_sor.veilmatics;

import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import io.github.tki_sor.veilmatics.simulation.press.PressStroke;

/** M1 纯规则测试。只模拟物料计数和进度，不依赖游戏进程或 JVM 的 -ea 参数。 */
public final class PressRuleTest {
    private PressRuleTest() {}

    public static void main(String[] args) {
        pressMotion();
        check(PressRule.cycleTicks(false) == 50 && PressRule.cycleTicks(true) == 25, "交货也占一拍");
        int hotStrokes = PressRule.READY + 1 - PressRule.HOT_FIRST_STROKE;
        check(PressRule.cycleTicks(hotStrokes, false) == 30
                && PressRule.cycleTicks(hotStrokes, true) == 15, "热坯从第五冲计到出料");
        for (boolean fast : new boolean[]{true, false}) {
            int observed = PressRule.stepTicks(PressRule.READY, fast);
            for (int at = 1; at <= PressRule.READY; at++) observed += PressStroke.duration(at, fast);
            check(observed == PressRule.cycleTicks(fast), "现场冲次、动画与规划须同拍");
        }
        check(PressRule.EMPTY == 0 && PressRule.READY == 9, "方块状态和掉落表依赖进度 0 至 9");
        for (int flags = 0; flags < 8; flags++) {
            checkTransitions((flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0);
        }
        for (int invalid : new int[]{Integer.MIN_VALUE, -1, 10, Integer.MAX_VALUE}) {
            try {
                PressRule.next(invalid, true, true, true);
                throw new AssertionError("未拒绝非法进度 " + invalid);
            } catch (IllegalArgumentException expected) {
                // 不能让损坏的进度被当成空闲或已完成。
            }
        }
        runEightIngots();
        System.out.println("PressRuleTest OK: 80 transitions, 4 invalid states, 8 ingots -> 8 plates.");
    }

    private static void checkTransitions(boolean powered, boolean input, boolean space) {
        for (int step = 0; step <= 9; step++) {
            int expected = switch (step) {
                case 0 -> powered && input ? 1 : 0;
                case 9 -> space ? 0 : 9;
                default -> powered ? step + 1 : step;
            };
            int actual = PressRule.next(step, powered, input, space);
            check(actual == expected, "进度 %d，动力 %b，进料 %b，出口空间 %b，期望 %d 实得 %d"
                    .formatted(step, powered, input, space, expected, actual));
        }
    }

    /** 进度是机器占用一件物料的唯一凭据。 */
    private record Line(int ingots, int progress, int plates) {
        Line run(int steps, boolean powered, boolean space) {
            Line line = this;
            for (int i = 0; i < steps; i++) {
                int next = PressRule.next(line.progress, powered, line.ingots > 0, space);
                int taken = line.progress == 0 && next == 1 ? 1 : 0;
                int delivered = line.progress == 9 && next == 0 ? 1 : 0;
                line = new Line(line.ingots - taken, next, line.plates + delivered);
                int inPress = next == 0 ? 0 : 1;
                check(line.ingots >= 0 && line.ingots + inPress + line.plates == 8, "物料不守恒 " + line);
            }
            return line;
        }
    }

    private static void runEightIngots() {
        Line paused = new Line(8, 0, 0).run(24, true, true);
        check(paused.equals(new Line(5, 4, 2)), "中途断轴前进度错误");
        check(paused.run(50, false, true).equals(paused), "断轴时仍在加工");

        // 仅从记录的两个库存计数和方块进度重建，不补算离线时长。
        Line restored = new Line(paused.ingots, paused.progress, paused.plates);
        Line blocked = restored.run(50, true, false);
        check(blocked.equals(new Line(5, 9, 2)), "出口满时应保留一张成品并停止进料");
        Line cleared = blocked.run(1, false, true);
        check(cleared.equals(new Line(5, 0, 3)), "清空出口后应只交付已有的一张成品");
        Line finished = cleared.run(50, true, true);
        check(finished.equals(new Line(0, 0, 8)), "八锭未能产出八板");
        check(finished.run(50, true, true).equals(finished), "空料后出现重复产出");
    }

    private static void pressMotion() {
        for (boolean fast : new boolean[]{false, true}) {
            float height = 0;
            int total = 0;
            for (int step = 1; step <= PressRule.READY; step++) {
                int duration = PressStroke.duration(step, fast);
                total += duration;
                check(duration == (fast ? 2 + (step - 1) % 2 : 5), "行程必须跟随实际服务端计划刻");
                float next = PressStroke.extension(height, step, 1);
                check(PressStroke.extension(height, step, 0) == height, "切拍时压头不能闪回原点");
                check(step <= PressRule.HOT_FIRST_STROKE ? next > height : next < height, "压头只能往复一次");
                for (int n = 0; n <= 128; n++) {
                    float x = n / 64f;
                    float depth = PressStroke.extension(height, step, x);
                    check(depth >= 0 && depth <= 1, "压头越过下模或上止点");
                    float pilot = PressStroke.pilot(step, 0, depth, x);
                    if (x <= 1) check(pilot == depth, "有动力时顶针必须跟随压头");
                    if (x >= 1) check(pilot >= next && pilot <= 1, "失压时顶针落回内芯");
                    if (x == 2) check(pilot == 1, "停机后不应露出空井");
                    if (step > 1 && x == 0) check(PressStroke.pilot(step, 1, 0, x) == 1, "恢复时顶针从内芯升起");
                    float top = PressStroke.stockTop(step);
                    float cap = PressStroke.crown(step, depth, x < 1);
                    check(PressStroke.dieY(depth) >= top + cap, "压头穿过铁坯");
                    check(cap >= 0 && (x < 1 || cap == 0), "回弹不能增厚坯料");
                    if (step == PressRule.HOT_FIRST_STROKE && x >= PressStroke.CONTACT_PHASE && x <= 1
                            || step == PressRule.HOT_FIRST_STROKE + 1 && x <= .125f)
                        check(depth == 1 && cap == 0, "压板接触下模后应短暂停留，再回弹");
                    if (step >= 2 && step <= 5 && x == 1)
                        check(PressStroke.dieY(depth) - top < .02f, "压头未触料，铁坯已经变形");
                    if (step >= 3 && step <= 5 && x == 0)
                        check(Math.abs(top + cap - PressStroke.stockTop(step - 1)) < .001f, "切拍时坯料跳变");
                    float pin = PressStroke.wedgeTip(depth);
                    check(pin >= PressStroke.WEDGE_SEAT && pin <= 5.401f, "顶楔不能越过支座或侵入压头井");
                    check(depth != 0 || pin == PressStroke.WEDGE_SEAT, "停机复位时不能遗留出楔");
                    check(depth < .99f || pin >= 5.37f, "压至最低时两侧顶楔应到达导槽内端");
                    if (x >= 1) check(depth <= next + .0001f, "失去动力后不得追加冲程");
                }
                check(PressStroke.extension(height, step, 2) == 0, "停转须复位");
                height = next;
            }
            check(total == (fast ? 22 : 45) && height == 0, "等待接货时仍在冲压");
        }
        check(PressStroke.crown(PressRule.HOT_FIRST_STROKE, 0, false) == 0, "热坯直送不重演冷轧");
        check(PressStroke.extension(0, PressRule.HOT_FIRST_STROKE, 1) == 1, "预热坯首步成形");
        check(PressStroke.extension(1, PressRule.EMPTY, .5f) == 0, "清空设备立即停止");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
