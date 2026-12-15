package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.HydraulicDrive;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.RidgeDrive;
import io.github.tki_sor.veilmatics.server.RidgeTurbineBlock;
import io.github.tki_sor.veilmatics.server.RiverPumpBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.WheelMotion;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Full mechanical strokes on the near bank, coarse radial silhouettes across the mill.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class HydroKinetics implements BlockEntityRenderer<EnergyBuffer, HydroKinetics.State> {
    private static final Direction[] FACES = Direction.values();

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.ENERGY_BUFFER.getId(),
                () -> (BlockEntityRendererProvider<EnergyBuffer, State>) context -> new HydroKinetics());
    }

    public static final class State extends BlockEntityRenderState {
        boolean wheel, wind, live, show, close, far;
        float yaw, pitch, turns, head, discharge;
        int lamp;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public boolean shouldRender(EnergyBuffer entity, Vec3 camera) {
        return (entity instanceof HydraulicDrive || entity instanceof RidgeDrive) && entity.getBlockPos().getY() <= WorkshopCutaway.ceiling()
                && BlockEntityRenderer.super.shouldRender(entity, camera);
    }

    @Override public void extractRenderState(EnergyBuffer entity, State state, float partial, Vec3 camera,
                                            ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partial, camera, overlay);
        state.show = false;
        var world = entity.getLevel();
        if (world == null) return;
        var pos = entity.getBlockPos();
        double distance = pos.distToCenterSqr(camera.x, camera.y, camera.z);
        state.close = distance < 24 * 24;
        state.far = distance > 45 * 45;
        state.yaw = state.pitch = 0;
        state.show = true;
        var block = entity.getBlockState();
        state.wheel = block.is(ContentRegistry.WATER_WHEEL.get());
        long now = world.getGameTime();
        state.wind = entity instanceof RidgeDrive;
        if (entity instanceof RidgeDrive hub) {
            state.yaw = yaw(block.getValue(RidgeTurbineBlock.FACING));
            state.turns = hub.rotor().turns(now, partial);
            state.live = hub.rotor().loaded(now);
            return;
        }
        if (!(entity instanceof HydraulicDrive drive)) {
            state.show = false;
            return;
        }
        if (state.wheel) {
            Direction.Axis axis = block.getValue(RotatedPillarBlock.AXIS);
            if (axis == Direction.Axis.X) state.yaw = 90;
            if (axis == Direction.Axis.Y) state.pitch = -90;
            var rim = drive.rim();
            if (rim.needsContact(now)) rim.sample(now, torque(world, pos, axis));
            state.turns = rim.turns(now, partial);
        } else {
            state.yaw = yaw(block.getValue(RiverPumpBlock.FACING));
            state.lamp = drive.mode();
            state.turns = drive.crank(now, partial);
            state.head = Math.clamp((float) drive.joules() / Electrical.PUMP_J, 0f, 1f);
            state.discharge = drive.discharge(now, partial);
        }
    }

    private static int yaw(Direction direction) {
        return switch (direction) {
            case EAST -> -90;
            case WEST -> 90;
            case SOUTH -> 180;
            default -> 0;
        };
    }

    /// Same contact test as MechanicalPressBlock.waterWheel. Do not cross an unloaded chunk border.
    private static int torque(Level level, BlockPos pos, Direction.Axis axis) {
        if (!axis.isHorizontal()) return 0;
        for (var side : FACES) {
            if (side.getAxis() == axis) continue;
            var point = pos.relative(side);
            if (!level.hasChunkAt(point)) continue;
            var flow = level.getFluidState(point);
            if (flow.getType() != Fluids.WATER || flow.isSource()) continue;
            // getFlow samples the adjacent horizontal cells. At the streamed edge
            // use the wet contact alone rather than ask for an unloaded neighbour.
            var velocity = level.hasChunkAt(point.north()) && level.hasChunkAt(point.south())
                    && level.hasChunkAt(point.east()) && level.hasChunkAt(point.west())
                    ? flow.getFlow(level, point) : Vec3.ZERO;
            return WheelMotion.impulse(axis == Direction.Axis.X, side.getStepX(), side.getStepY(), side.getStepZ(),
                    velocity.x, velocity.y, velocity.z);
        }
        return 0;
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (!state.show) return;
        poses.pushPose();
        poses.translate(.5f, .5f, .5f);
        if (state.yaw != 0) poses.last().rotateDegrees(Axis.YP, state.yaw);
        if (state.pitch != 0) poses.last().rotateDegrees(Axis.XP, state.pitch);
        poses.scale(1f/16, 1f/16, 1f/16);
        if (state.wind) {
            poses.last().rotateDegrees(Axis.ZP, 360 * state.turns);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> RidgeRotor.draw(p, sink, state));
        } else if (state.wheel) {
            poses.last().rotateDegrees(Axis.ZP, 360 * state.turns);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> wheel(p, sink, state));
        } else {
            poses.translate(-8, -8, -8);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> pump(p, sink, state));
        }
        poses.popPose();
    }

    private static void wheel(PoseStack.Pose pose, VertexConsumer sink, State s) {
        int light = s.lightCoords;
        var rotation = pose.copy();
        int count = s.far ? 6 : 12;
        for (int i = 0; i < count; i++) {
            // Twelve hardwood buckets carried by six spokes. The dark lip is on the trailing edge.
            if ((i & 1) == 0 || s.far) {
                LiquidMesh.volume(rotation, sink, light, -.82f, 2.15f, -1.1f, .82f, 7.1f, 1.1f,
                        0xffde9c5d, 0xffa26741, 0xff623a2b);
                if (s.close) {
                    LiquidMesh.volume(rotation, sink, light, -.55f, 2.6f, -1.4f, .55f, 4.6f, 1.4f,
                            0xffbdd4ce, 0xff708382, 0xff334657);
                    LiquidMesh.volume(rotation, sink, light, -.38f, 3.05f, -1.57f, .38f, 3.84f, 1.57f,
                            0xffffd48b, 0xffd48b4e, 0xff723c2b);
                }
            }
            float half = s.far ? 2.65f : 1.8f;
            LiquidMesh.volume(rotation, sink, light, -half, 6.37f, -2.8f, half, s.far ? 7.48f : 7.76f, 2.8f,
                    (i & 1) == 0 ? 0xffbc8458 : 0xffab6d45, 0xff82442d, 0xff482b22);
            if (!s.far) {
                // Keep one pale tally paddle: the rotation remains legible on a small screen.
                LiquidMesh.cap(rotation, sink, light, .96f, 7.79f, -2.8f, half, 2.8f,
                        i == 0 ? 0xffffde96 : 0xffd79e64);
            }
            if (s.close) {
                LiquidMesh.volume(rotation, sink, light, -1.72f, 6.67f, -3, -.72f, 7.78f, 3,
                        0xff5c9999, 0xff416e72, 0xff253f49);
                LiquidMesh.cap(rotation, sink, light, -1.72f, 7.81f, -3, -1.43f, 3, 0xff97c7bb);
                LiquidMesh.cap(rotation, sink, light, -1.46f, 7.84f, -2.45f, -.93f, -1.93f, 0xfff2ca87);
                LiquidMesh.cap(rotation, sink, light, -1.46f, 7.84f, 1.93f, -.93f, 2.45f, 0xfff2ca87);
                float grain = ((i * 5) % 7) * .12f - .47f;
                LiquidMesh.cap(rotation, sink, light, grain, 7.79f, -1.5f, grain+.37f, 1.91f, 0xff8c5838);
                LiquidMesh.volume(rotation, sink, light, -1.7f, 6.02f, -2.55f, 1.7f, 6.63f, 2.55f,
                        0xffcb824b, 0xff80452b, 0xff472919);
            }
            rotation.rotateDegrees(Axis.ZP, 360f / count);
        }
    }

    private static void pump(PoseStack.Pose pose, VertexConsumer sink, State s) {
        int light = s.lightCoords;
        var rotor = pose.copy();
        rotor.translate(5.7f, 9.75f, 8);
        rotor.rotateDegrees(Axis.ZP, 360 * s.turns);
        // Split flywheel. The off-centre brass weight is legible even with the interface hidden.
        int count = s.far ? 4 : 8;
        for (int i = 0; i < count; i++) {
            if ((i & 1) == 0 || s.far) {
                LiquidMesh.volume(rotor, sink, light, -.65f, .9f, -1.2f, .65f, 4.1f, 1.2f,
                        0xffa4cfc6, 0xff518087, 0xff263c48);
            }
            float span = s.far ? 2.6f : 1.88f;
            LiquidMesh.volume(rotor, sink, light, -span, 3.68f, -1.78f, span, 4.87f, 1.78f,
                    i == 0 ? 0xffffda82 : 0xffdc8952, i == 0 ? 0xffffbb54 : 0xff9d512b, 0xff4a2e26);
            if (s.close) {
                LiquidMesh.cap(rotor, sink, light, -span, 4.88f, .98f, span, 1.78f, 0xff994b2a);
                LiquidMesh.cap(rotor, sink, light, -span, 4.88f, -1.78f, span, -1.31f,
                        i == 0 ? 0xfffff3c1 : 0xffffc074);
                LiquidMesh.cap(rotor, sink, light, -1.55f, 4.9f, -.98f, -.98f, .81f, 0xff763821);
            }
            rotor.rotateDegrees(Axis.ZP, 360f / count);
        }
        // The piston pin follows the vertical component of the eccentric, not a separate animation.
        float angle = (float) (s.turns * Math.TAU);
        float pinX = 5.7f + 1.9f * (float)Math.cos(angle);
        float pinY = 9.75f + 1.9f * (float)Math.sin(angle);
        LiquidMesh.volume(pose, sink, light, 11.1f, 7.65f, 7, 12.9f, pinY + 1.52f, 9,
                0xffdae9dc, 0xff829992, 0xff425661);
        LiquidMesh.volume(pose, sink, light, 10.48f, pinY + .37f, 6.16f, 13.52f, pinY + 1.77f, 9.84f,
                0xffffdb8a, 0xffbc6734, 0xff663722);
        LiquidMesh.volume(pose, sink, light, 11.4f, pinY - .55f, 4.43f, 12.6f, pinY + .98f, 7,
                0xff9dbaae, 0xff5c7d84, 0xff263948);
        LiquidMesh.volume(pose, sink, light, pinX - .55f, pinY - .51f, 4.18f, 12.4f, pinY + .51f, 5.08f,
                0xffe5eacd, 0xff7d9392, 0xff435260);
        if (s.close) LiquidMesh.volume(pose, sink, light, pinX - .59f, pinY - .65f, 3.94f, pinX + .59f, pinY + .65f, 7,
                0xffffe29b, 0xffeb9f4c, 0xffad582d);
        float column = Math.max(s.head, s.discharge);
        if (column > .01f) LiquidMesh.volume(pose, sink, light, 10.41f, 2.9f, 6.32f, 13.59f, 2.9f + 4.6f * column, 9.68f,
                0xffa5f4f6, 0xff3fbad8, 0xff22728e);
        if (s.discharge > 0) LiquidMesh.volume(pose, sink, light, 6.72f, 6.72f, 1.18f, 9.28f, 9.28f, 3.9f,
                0xffcafbf9, 0xff76e0f3, 0xff275f95);
        int colour = switch (s.lamp) {
            case ProcessBuffer.RUNNING -> 0xff79efd0;
            case ProcessBuffer.DRY -> 0xff48a9ff;
            case ProcessBuffer.UNPOWERED -> 0xffffb041;
            case ProcessBuffer.JAMMED -> 0xffff6755;
            case ProcessBuffer.NO_STOCK -> 0xffc3a6fa;
            default -> 0xff4d6774;
        };
        int lamp = s.lamp == ProcessBuffer.RUNNING ? 0xf000f0 : light;
        LiquidMesh.volume(pose, sink, lamp, 1.95f, 3.57f, 1.96f, 4.78f, 4.37f, 3.48f,
                colour, colour, 0xff183944);
        if (s.close && s.lamp == ProcessBuffer.JAMMED)
            LiquidMesh.volume(pose, sink, light, 10.22f, 9.1f, 2.1f, 13.7f, 10.55f, 2.98f,
                    0xfffece9c, 0xffd05639, 0xff79321c);
    }
}
