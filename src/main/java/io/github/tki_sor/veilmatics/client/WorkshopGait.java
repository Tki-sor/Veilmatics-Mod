package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;

/// A keyboard intent has two independent consumers: physics must take
/// the new course on this tick, but the rendered joints can turn into it.
/// Neither stage writes the camera, cursor or any construction direction.
public final class WorkshopGait {
    private WorkshopGait() {}

    public static boolean hasDirection(Vec2 keys) {
        return keys.lengthSquared() > 1e-6f;
    }

    /// Vanilla's axes are screen-left (+x) and screen-forward (+y).
    /// A clockwise turn in world yaw therefore subtracts the left angle.
    public static float bearing(float screenYaw, Vec2 keys) {
        return Mth.wrapDegrees(screenYaw - (float) Math.toDegrees(Math.atan2(keys.x, keys.y)));
    }

    /// Input packets describe local movement, not physical key labels.
    /// After steering an S press is a forward stride, not a backpedal.
    public static Input localKeys(Input keys) {
        if (keys.forward() && !keys.backward() && !keys.left() && !keys.right()) return keys;
        return new Input(true, false, false, false, keys.jump(), keys.shift(), keys.sprint());
    }

    static float step(float from, float target) {
        float gap = Mth.wrapDegrees(target - from);
        // Canonicalise the exact half-turn, including half a float of
        // quantisation at an arbitrary camera angle.
        if (Math.abs(gap) >= 179.9999f) gap = -180;
        float speed = Math.min(54, 8 + .56f * Math.abs(gap));
        return from + Math.clamp(gap, -speed, speed);
    }

    static void settle() {
        if (!CameraController.walkFacing()) return;
        var player = Minecraft.getInstance().player;
        if (player == null || player.isPassenger() || !(player.input instanceof KeyboardInput)) return;
        // Player.aiStep aligns the head to YRot, then vanilla derives body
        // bearing from velocity. At a reversal that velocity still points
        // backwards. Blend only the two rendering joints, using last
        // tick's pose so frame rate, pauses and key repeat cannot steer.
        float yaw = player.getYRot();
        float body = step(player.yBodyRotO, yaw);
        player.setYBodyRot(body);
        player.setYHeadRot(body + Math.clamp(Mth.wrapDegrees(yaw - body), -14, 14));
    }
}
