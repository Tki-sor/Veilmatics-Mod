package io.github.tki_sor.veilmatics.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/// The overhead camera and the player's eyes do not share a ray. Empty
/// buckets must stop on the water itself. Use-on-block keeps first refusal
/// (cauldrons, machine ports); only the vanilla fallback needs an eye turn.
public final class BucketPointer {
    private BucketPointer() {}

    private static boolean active(Player player) {
        return CameraController.walkFacing() && !WorkshopMode.combat()
                && !player.isPassenger() && !player.isSpectator();
    }

    static ClipContext.Fluid cursor(Player player) {
        var hand = player.getMainHandItem();
        return (hand.is(Items.BUCKET) || hand.isEmpty() && player.getOffhandItem().is(Items.BUCKET))
                && active(player) ? ClipContext.Fluid.SOURCE_ONLY : ClipContext.Fluid.NONE;
    }

    public static InteractionResult use(Player player, InteractionHand hand, Operation<InteractionResult> vanilla) {
        var held = player.getItemInHand(hand);
        boolean drawing = held.is(Items.BUCKET);
        if (!(player instanceof LocalPlayer local)
                || !(drawing || held.is(Items.WATER_BUCKET) || held.is(Items.LAVA_BUCKET)) || !active(player))
            return vanilla.call(player, hand);
        var mc = Minecraft.getInstance();
        if (local != mc.player || !CameraController.worldPointer() || !WorkshopPicking.reachable()
                || !(mc.hitResult instanceof BlockHitResult click) || click.getType() != HitResult.Type.BLOCK
                || click.isInside() || local.getCooldowns().isOnCooldown(held))
            return InteractionResult.PASS;

        var eye = local.getEyePosition();
        var vector = click.getLocation().subtract(eye);
        if (vector.lengthSqr() < 1.0e-9 || !WorkshopPicking.inReach(eye, click.getLocation(), local.blockInteractionRange()))
            return InteractionResult.PASS;
        float yaw = local.getYRot(), pitch = local.getXRot();
        float aim = (float) Math.toDegrees(Math.atan2(-vector.x, vector.z));
        float rise = (float) -Math.toDegrees(Math.atan2(vector.y, vector.horizontalDistance()));
        boolean used = false;
        try {
            local.setYRot(Mth.wrapDegrees(aim));
            local.setXRot(rise);
            // Follow the very same eye ray as Item.use, including its vanilla
            // reach, source-fluid policy and collision with glass or masonry.
            var hit = Item.getPlayerPOVHitResult(local.level(), local,
                    drawing ? ClipContext.Fluid.SOURCE_ONLY : ClipContext.Fluid.NONE);
            if (hit.getType() != HitResult.Type.BLOCK || hit.isInside()
                    || !click.getBlockPos().equals(hit.getBlockPos())
                    || (!drawing && click.getDirection() != hit.getDirection()))
                return InteractionResult.PASS;
            used = true;
            return vanilla.call(player, hand);
        } finally {
            local.setYRot(yaw);
            local.setXRot(pitch);
            // The standard use packet carries an angle, never a trusted block
            // position. Restore the server's last idle bearing in the same
            // ordered exchange without moving or steering the workshop camera.
            if (used && mc.player == local && mc.getConnection() == local.connection)
                local.connection.send(new ServerboundMovePlayerPacket.Rot(yaw, pitch, local.onGround(), local.horizontalCollision));
        }
    }
}
