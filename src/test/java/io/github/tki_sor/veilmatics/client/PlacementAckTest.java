package io.github.tki_sor.veilmatics.client;

import net.minecraft.core.BlockPos;

/** 直接验证生产代码的回执跟踪，世界仅用于身份比较，时间以纳秒传入。 */
public final class PlacementAckTest {
    private PlacementAckTest() {}

    public static void main(String[] args) {
        var tracker = new PlacementAck.Tracker<Object>();
        var world = new Object();
        var other = new Object();
        var pos = new BlockPos(1, 2, 3);
        var cursor = pos.mutable();
        long start = 42L;
        long deadline = start + 5_000_000_000L;
        tracker.track(world, pos, 8, 8, start);
        check(tracker.position(world) == null, "未发起预测时无需等待");
        tracker.track(world, cursor, 8, 10, start);
        cursor.set(4, 5, 6);
        tracker.acknowledged(world, 9);
        tracker.acknowledged(other, 10);
        check(pos.equals(tracker.position(world)), "旧序号或其他世界的回执不能解除等待");
        check(!tracker.timedOut(world, deadline - 1), "提前超时");
        check(tracker.timedOut(world, deadline), "五秒边界应超时");
        check(pos.equals(tracker.position(world)), "超时仍须等待服务端回执");
        tracker.acknowledged(world, 10);
        check(tracker.position(world) == null && !tracker.timedOut(world, deadline + 1), "迟到的回执解除等待");

        tracker.track(world, pos, 10, 11, deadline);
        tracker.acknowledged(world, 10);
        check(pos.equals(tracker.position(world)), "重复回执不能解除新请求");
        tracker.acknowledged(world, 12);
        check(tracker.position(world) == null, "累计回执包含较早请求");

        tracker.track(world, pos, 12, 13, deadline);
        check(tracker.position(other) == null && tracker.position(world) == null, "切换世界清空等待");
        tracker.track(other, pos, 0, 1, deadline);
        check(tracker.position(null) == null && tracker.position(other) == null, "断开连接清空等待");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
