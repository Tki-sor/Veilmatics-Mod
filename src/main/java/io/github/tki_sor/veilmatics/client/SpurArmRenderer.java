package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.SpurArmBlock;
import io.github.tki_sor.veilmatics.server.SpurArmEntity;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import net.minecraft.client.core.registries.ClientRegistries;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The split is decided at the lip, not while an item is still incoming.
/// A short square motion slides the grip towards the blue prongs; the
/// straight stroke lifts it. No accepted transfer means no stroke.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class SpurArmRenderer implements BlockEntityRenderer<SpurArmEntity, SpurArmRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.SPUR_ARM_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<SpurArmEntity, State>) context -> new SpurArmRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        SolidView eye = SolidView.RELATIVE;
        float front, reach, lift;
        int tooth;
        boolean draw, near, ready, forkStop, samples;
        int throughStop;
        RunLight.Lens cap = RunLight.IDLE.still(), stop = RunLight.OFF.still();
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(SpurArmEntity head) {
        return new AABB(head.getBlockPos()).expandTowards(0, -.56, 0);
    }

    /// Follow the receiving belt's motion, then let it take over. Match the
    /// velocity at release and ease the empty carriage back before the next load.
    static float travel(float t, boolean intoPocket) {
        if (t <= 0 || t >= 1) return 0;
        float reach = 16 * (.5F + ConveyorMotion.position(Math.min(t, .25F), true, intoPocket));
        if (t <= .25F) return reach;
        float run = Math.min(1, (t - .25F) / .1F);
        reach += (intoPocket ? 2.4F : 2.8F) * run * (1 - .5F * run);
        return reach * (1 - CellMotion.eased(t, .35F, .92F));
    }

    @Override public void extractRenderState(SpurArmEntity head, State s, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(head, s, partial, camera, overlay);
        var pos = head.getBlockPos();
        var level = head.getLevel();
        s.draw = level != null && pos.getY() <= WorkshopCutaway.ceiling();
        if (!s.draw) return;
        s.near = pos.closerToCenterThan(camera, 22);
        var face = head.getBlockState().getValue(SpurArmBlock.FACING);
        s.front = 180 - face.toYRot();
        s.eye = SolidView.facing(camera.x() - pos.getX() - .5, camera.y() - pos.getY() - .5,
                camera.z() - pos.getZ() - .5, face.getStepX(), face.getStepZ());
        s.tooth = head.teeth();
        s.samples = SpurArmBlock.sampling(head.getBlockState());
        s.ready = s.samples ? head.extended() : head.branchDue();
        long now = level.getGameTime();
        float t = head.strokeAt() == Long.MIN_VALUE ? 1F
                : Math.clamp((now - head.strokeAt() + partial) / head.duration(), 0F, 1F);
        stroke(s, t, head.extended(), head.intoPocket());
        s.forkStop = false;
        s.throughStop = 0;
        var held = head.heldLine(now);
        if (held != null) {
            s.forkStop = head.sideStopped();
            if (head.mainStopped()) s.throughStop = held == face.getClockWise() ? 1 : -1;
            s.stop = RunLight.BLOCKED.at(now, partial, pos);
        }
    }

    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!s.draw) return;
        draw(s, pose, collector, s.eye, s.lightCoords);
    }

    private static void stroke(State s, float t, boolean divert, boolean pocket) {
        s.reach = divert ? travel(t, pocket) : 0;
        s.lift = divert ? 0 : 1.6F * (CellMotion.eased(t, 0, .25F) - CellMotion.eased(t, .36F, .88F));
        s.cap = (t < 1 ? RunLight.WORK : RunLight.IDLE).still();
    }

    /// The turntable preview can turn freely. Its moving faces must be
    /// visible from both sides, not culled against the player's world eye.
    static void sample(PoseStack pose, SubmitNodeCollector collector, int light, Direction facing,
                       float t, boolean divert) {
        var s = new State();
        s.front = 180 - facing.toYRot();
        s.samples = s.near = true;
        s.ready = divert;
        stroke(s, t, divert, false);
        draw(s, pose, collector, null, light);
    }

    private static void solid(@Nullable SolidView eye, PoseStack.Pose m, VertexConsumer out, int light,
                              float x, float y, float z, float u, float v, float w, int top, int wall, int rim) {
        if (eye == null) LiquidMesh.volume(m,out,light,x,y,z,u,v,w,top,wall,rim);
        else LiquidMesh.solid(eye,m,out,light,x,y,z,u,v,w,top,wall,rim);
    }

    private static void draw(State s, PoseStack pose, SubmitNodeCollector collector, @Nullable SolidView eye, int light) {
        pose.pushPose();
        pose.translate(.5F, 0, .5F);
        pose.rotateDegrees(Axis.YP, s.front);
        pose.scale(.0625F, .0625F, .0625F);
        pose.translate(-8F, 0, -8F);
        float z = 12.56F - s.reach, y = -8.82F + s.lift, mark = 3.36F + s.tooth * 2F;
        int ink = s.ready ? 0xFF79B8AE : 0xFFBD8B5F;
        boolean near = s.near;
        collector.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            solid(eye,m,out,light, 5.63F,y+1.18F,z-1,10.37F,1.22F,z+1,
                    0xFF789DA1,0xFF486074,0xFF263041);
            solid(eye,m,out,light, 3.62F,y,z-.99F,12.38F,y+1.7F,z+1.37F,
                    0xFFD18D53,0xFF925032,0xFF5E3631);
            solid(eye,m,out,light, 5.98F,4.46F,z-1.27F,10.02F,5.8F,z+1.27F,
                    0xFFF4B963,0xFFAA6341,0xFF643631);
            if (s.forkStop)
                solid(eye,m,out,s.stop.light(light), 5.93F,3.72F,.81F,10.07F,4.7F,1.95F,
                        s.stop.top(),s.stop.side(),s.stop.shade());
            if (s.throughStop != 0) {
                float x = 8 + 5 * s.throughStop;
                solid(eye,m,out,s.stop.light(light), x-1.1F,6,11.17F,x+1.1F,6.51F,13.12F,
                        s.stop.top(),s.stop.side(),s.stop.shade());
            }
            solid(eye,m,out,s.cap.light(light), 7.09F,5.8F,z-.85F,8.91F,6.12F,z+.85F,
                    s.cap.top(),s.cap.side(),s.cap.shade());
            if (!near) return;
            solid(eye,m,out,light, 4.06F,y+.33F,z-1.1F,11.94F,y+1.34F,z-.97F,
                    0xFF84D9C5,0xFF56A299,0xFF225A62);
            if (s.samples) {
                // Two shutter windows follow the actual exit, not the
                // configured ratio of a mechanical divider.
                float x = s.ready ? 11.96F : 1.96F;
                solid(eye,m,out,s.cap.light(light), x,7.04F,11.47F,x+2.08F,7.28F,13.12F,
                        s.cap.top(),s.cap.side(),s.cap.shade());
            } else solid(eye,m,out,light, mark,5.16F,14.83F,mark+1.33F,5.57F,15.87F,
                    ink,ink,0xFF324054);
        });
        pose.popPose();
    }
}
