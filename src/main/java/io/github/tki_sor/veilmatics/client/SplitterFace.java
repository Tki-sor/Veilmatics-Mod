package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity.SplitGuide;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// Each guide has two edges, one at the through track and one at the side throat.
/// The filter selects the edges. Only the receiving lane moves the actual ram.
record SplitterFace(Direction front, SplitGuide guide, RunLight.Lens lens, float lift, boolean close) {
    static @Nullable SplitterFace capture(TransportBlockEntity hub, Vec3 camera,
                                         long now, float partial, float age) {
        var at = hub.getBlockPos();
        double range = at.distToCenterSqr(camera);
        if (range > 36 * 36) return null;
        var guide = hub.splitGuide();
        if (guide == SplitGuide.CLOSED) return null;
        int duration = hub.travelTicks();
        var world = hub.getLevel();
        boolean moving = age < duration;
        if (!moving && (world == null || !ChunkView.loaded(world, at, 2))) return null;
        var lens = moving ? RunLight.WORK.still() : BeltContact.pressure(now, partial, at, age, duration);
        float lift = ConveyorMotion.rollerLift(age, duration);
        return new SplitterFace(TransportBlock.output(hub.getBlockState()), guide, lens, lift, range < 18 * 18);
    }

    /// The four bronze weights are baked. Only the lever that actually
    /// released a piece has a short outbound stroke, then returns to neutral.
    record CoalLever(Direction exit, float extension) {
        static @Nullable CoalLever capture(TransportBlockEntity hub, Vec3 camera, long now, float partial) {
            var hand = hub.fuelStroke();
            if (hand == null || hand.side() == null) return null;
            long age = now - hand.at();
            if (age < 0 || age >= 8 || !hub.getBlockPos().closerToCenterThan(camera, 32)) return null;
            var level = hub.getLevel();
            var mount = hub.getBlockPos().above();
            if (level == null || mount.getY() > WorkshopCutaway.ceiling()
                    || !level.getBlockState(mount).is(io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.FUEL_BALANCER.get()))
                return null;
            float t = (age + partial) / 8F;
            return new CoalLever(hand.side(), WorkshopMotion.reduced() ? 1F : Math.min(1F, Math.min(t * 4F, (1F - t) * 3F)));
        }

        void draw(PoseStack poses, SubmitNodeCollector collector, int light) {
            poses.pushPose();
            poses.translate(.5F, 1, .5F);
            poses.rotateDegrees(Axis.YP, 180 - exit.toYRot());
            poses.scale(.0625F, .0625F, .0625F);
            collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, out) -> {
                float end = -2F - 3.2F * extension;
                LiquidMesh.volume(pose, out, light, -.69F, 3.24F, end, .69F, 3.85F, -1.96F,
                        0xffe8ac67, 0xff955835, 0xff482d27);
                var rim = RunLight.WORK.still();
                LiquidMesh.volume(pose, out, rim.light(light), -1.65F, 3.25F, end - .60F, 1.65F, 4.06F, end + .37F,
                        rim.top(), 0xff56bcb9, 0xff28434d);
            });
            poses.popPose();
        }
    }

    void draw(PoseStack poses, SubmitNodeCollector collector, int light) {
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.rotateDegrees(Axis.YP, 180 - front.toYRot());
        poses.scale(.0625F, .0625F, .0625F);
        poses.translate(-8, 0, -8);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, out) -> {
            if (guide == SplitGuide.FRONT || guide == SplitGuide.ANY) {
                shoe(pose, out, light, 2F, .75F, 4.5F, 2.25F);
                shoe(pose, out, light, 11.5F, .75F, 14F, 2.25F);
            }
            if (guide == SplitGuide.LEFT || guide == SplitGuide.SIDES || guide == SplitGuide.ANY)
                shoe(pose, out, light, .375F, 4F, 1.875F, 6.5F);
            if (guide == SplitGuide.RIGHT || guide == SplitGuide.SIDES || guide == SplitGuide.ANY)
                shoe(pose, out, light, 14.125F, 4F, 15.625F, 6.5F);
        });
        poses.popPose();
    }

    private void shoe(PoseStack.Pose pose, VertexConsumer out, int light,
                      float x, float z, float right, float back) {
        float top = 7.25F + 1.75F * lift;
        if (close || lift > 0)
            LiquidMesh.volume(pose, out, light, x, 7F, z, right, top, back,
                    0xff715342, 0xff975b3a, 0xff332c29);
        float rim = close ? .25F : .0625F;
        LiquidMesh.cap(pose, out, lens.light(light), x + rim, top + .035F, z + rim, right - rim, back - rim,
                lens.top());
    }
}
