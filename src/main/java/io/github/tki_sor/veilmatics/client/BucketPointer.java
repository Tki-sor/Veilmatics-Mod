package io.github.tki_sor.veilmatics.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/// The overhead camera and the player's eyes do not share a ray. Empty
/// buckets must stop on the water itself. Use-on-block keeps first refusal
/// (cauldrons, machine ports); only the vanilla fallback needs an eye turn.
public final class BucketPointer {
    private BucketPointer() {}

    private static boolean active(Player player) {
        return CameraController.walkFacing() && !WorkshopMode.combat()
                && !player.isPassenger() && !player.isSpectator();
    }

    /// Match the fluid policy of each vanilla eye ray. A bottle or lily pad
    /// sees the still surface, a hull can touch flowing water, and a full
    /// bucket needs the actual block against which it will be emptied.
    private static ClipContext.Fluid fluid(ItemStack stack) {
        if (stack.is(Items.BUCKET) || stack.is(Items.GLASS_BOTTLE) || stack.is(Items.LILY_PAD))
            return ClipContext.Fluid.SOURCE_ONLY;
        if (stack.getItem() instanceof BoatItem) return ClipContext.Fluid.ANY;
        return ClipContext.Fluid.NONE;
    }

    private static ItemStack primary(Player player) {
        var main = player.getMainHandItem();
        return main.isEmpty() ? player.getOffhandItem() : main;
    }

    static ClipContext.Fluid cursor(Player player) {
        return active(player) ? fluid(primary(player)) : ClipContext.Fluid.NONE;
    }

    /// Ordinary selection boxes outline solid shapes, not a free surface.
    /// Bracket the actual liquid plane without drawing through other blocks.
    static void mark(Minecraft mc, BlockPos pos) {
        var player = mc.player;
        if (player == null || mc.level == null || cursor(player) != ClipContext.Fluid.SOURCE_ONLY) return;
        var fluid = mc.level.getFluidState(pos);
        if (!fluid.isSource()) return;
        var stack = primary(player);
        boolean down = stack.is(Items.LILY_PAD);
        boolean water = fluid.is(FluidTags.WATER);
        if (!water && !(stack.is(Items.BUCKET) && fluid.is(FluidTags.LAVA))) return;
        boolean clear = WorkshopPicking.reachable() && (!down || mc.level.isEmptyBlock(pos.above()));
        int ink = !clear ? 0xffff916c : water ? 0xff91ffed : 0xffffcc7e;
        var center = Vec3.atBottomCenterOf(pos).add(0, fluid.getHeight(mc.level, pos) + 0.022, 0);
        for (int i = 0; i < 4; i++) {
            int x = (i & 1) == 0 ? 1 : -1, z = (i & 2) == 0 ? 1 : -1;
            var tip = center.add(.39 * x, 0, .39 * z);
            mark(tip, tip.add(-.19 * x, 0, 0), ink);
            mark(tip, tip.add(0, 0, -.19 * z), ink);
        }
        if (!clear) {
            mark(center.add(-.12, 0, -.12), center.add(.12, 0, .12), ink);
            mark(center.add(-.12, 0, .12), center.add(.12, 0, -.12), ink);
        }
    }

    private static void mark(Vec3 start, Vec3 end, int ink) {
        Gizmos.line(start, end, 0xdf142c38, 5f);
        Gizmos.line(start, end, ink, 2.5f);
    }

    public static InteractionResult use(Player player, InteractionHand hand, Operation<InteractionResult> vanilla) {
        var held = player.getItemInHand(hand);
        var fluid = fluid(held);
        if (!(player instanceof LocalPlayer local) || !active(player)
                || !(fluid != ClipContext.Fluid.NONE || held.is(Items.WATER_BUCKET)
                || held.is(Items.LAVA_BUCKET) || held.getItem() instanceof MobBucketItem))
            return vanilla.call(player, hand);
        // Collecting breath is a proximity action, not a water ray.
        if (held.is(Items.GLASS_BOTTLE) && !local.level().getEntitiesOfClass(AreaEffectCloud.class,
                local.getBoundingBox().inflate(2), cloud -> cloud.isAlive() && cloud.getOwner() instanceof EnderDragon).isEmpty())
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
            var hit = Item.getPlayerPOVHitResult(local.level(), local, fluid);
            if (hit.getType() != HitResult.Type.BLOCK || hit.isInside()
                    || !click.getBlockPos().equals(hit.getBlockPos())
                    || (fluid == ClipContext.Fluid.NONE && click.getDirection() != hit.getDirection()))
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
