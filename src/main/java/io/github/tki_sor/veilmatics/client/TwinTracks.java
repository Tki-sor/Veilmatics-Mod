package io.github.tki_sor.veilmatics.client;

import net.minecraft.core.Direction;
import net.minecraft.util.Mth;

/// Match the two real outlets to the nearer slides. A rewired outlet
/// changes the track, never which article the server sent to that side.
record TwinTracks(Rail first, Rail second) {
    private static final TwinTracks[] SHAPES = bake();

    static TwinTracks at(Direction feed, Direction first, Direction second) {
        return SHAPES[index(feed, first, second)];
    }

    private static int index(Direction feed, Direction first, Direction second) {
        return (feed.ordinal() * 6 + first.ordinal()) * 6 + second.ordinal();
    }

    private static TwinTracks[] bake() {
        Direction[] faces = Direction.values();
        var layouts = new TwinTracks[6 * 6 * 6];
        for (var feed : faces) for (var a : faces) for (var b : faces) {
            var right = feed.getAxis().isHorizontal() ? feed.getCounterClockWise()
                    : a == b && a.getAxis() == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
            var left = outlet(a, b, right, -1);
            var other = outlet(b, a, right, 1);
            float order = other.along(right) - left.along(right);
            // Two elbows on the same flank: the outer shoe passes behind the inner one.
            if (order == 0) order = other.along(right) * other.along(feed);
            var side = order < 0 ? right.getOpposite() : right;
            layouts[index(feed, a, b)] = new TwinTracks(
                    new Rail(feed, side.getOpposite(), left, a == feed), new Rail(feed, side, other, b == feed));
        }
        return layouts;
    }

    private static End outlet(Direction side, Direction other, Direction right, int hand) {
        if (side.getAxis().isHorizontal()) {
            float shift = side == other ? hand * TwinOutfeedRenderer.TWIN_OFFSET : 0;
            return new End(TwinOutfeedRenderer.REACH * side.getStepX() + (side.getStepX() == 0 ? shift : 0),
                    TwinOutfeedRenderer.REACH * side.getStepZ() + (side.getStepZ() == 0 ? shift : 0));
        }
        int lane = other == right ? -1 : other == right.getOpposite() ? 1 : hand;
        float shift = lane * TwinOutfeedRenderer.TWIN_OFFSET;
        return new End(shift * right.getStepX(), shift * right.getStepZ());
    }

    private record End(float x, float z) {
        float along(Direction axis) { return x * axis.getStepX() + z * axis.getStepZ(); }
    }

    record Rail(Direction feed, Direction hand, End end, boolean parked) {
        float homeX() { return 8 + 4.32F * feed.getStepX() + 2.75F * hand.getStepX(); }
        float homeZ() { return 8 + 4.32F * feed.getStepZ() + 2.75F * hand.getStepZ(); }
        float x(float t) { return Mth.lerp(travel(t, hand.getStepX()), homeX(), 8 + end.x()); }
        float z(float t) { return Mth.lerp(travel(t, hand.getStepZ()), homeZ(), 8 + end.z()); }

        /// Keep both guides clear even if one lane is held while the other returns.
        private float travel(float t, int across) {
            if (parked) return 0;
            if (end.along(hand) <= 0) t = Math.clamp((t - (across == 0 ? 0 : .4F)) / .6F, 0F, 1F);
            return t * t * (3 - 2 * t);
        }
    }
}
