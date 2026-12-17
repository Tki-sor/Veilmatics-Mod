package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FreightDispatcherBlock;
import io.github.tki_sor.veilmatics.server.FreightDispatcherEntity;
import io.github.tki_sor.veilmatics.simulation.CableFeed;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// The station owns the one real parcel from the moment the source is
/// debited. The dispatcher supplies the carriage, never a second item.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class FreightDispatcherRenderer implements BlockEntityRenderer<FreightDispatcherEntity, FreightDispatcherRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.FREIGHT_DISPATCHER_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<FreightDispatcherEntity, State>) context -> new FreightDispatcherRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        SolidView eye = SolidView.RELATIVE;
        Direction facing = Direction.NORTH;
        RunLight.Lens lens = RunLight.IDLE.still();
        boolean visible, detail;
        int dial;
        float push, load;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(FreightDispatcherEntity table, State s, float partial,
            Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(table, s, partial, camera, overlay);
        var level = table.getLevel();
        var pos = table.getBlockPos();
        double x = camera.x - pos.getX() - .5, y = camera.y - pos.getY() - .5, z = camera.z - pos.getZ() - .5;
        double d = x*x + y*y + z*z;
        s.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling() && d <= 38*38;
        if (!s.visible) return;
        s.facing = table.face();
        s.eye = SolidView.facing(x,y,z,s.facing.getStepX(),s.facing.getStepZ());
        s.detail = d <= 23*23;
        s.dial = table.getBlockState().getValue(FreightDispatcherBlock.LOT);
        long now = level.getGameTime(), elapsed = now - table.issued();
        float t = !WorkshopMotion.reduced() && elapsed >= 0 ? CableFeed.slide(elapsed,partial) : 1;
        s.load = table.units() * (1 - t);
        s.push = stroke(t);
        s.lens = switch (table.phase()) {
            case WAIT -> RunLight.BLOCKED.at(now,partial,pos);
            case SAMPLE, KIT -> elapsed >= 0 && elapsed <= 9 ? RunLight.WORK.still() : RunLight.IDLE.still();
            case IDLE -> RunLight.IDLE.still();
            default -> RunLight.OFF.still();
        };
    }

    private static float stroke(float progress) {
        return Math.min(progress * 2.65F, (1-progress) * 1.6F);
    }

    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (s.visible) draw(s, pose, out, s.lightCoords, s.eye);
    }

    static void sample(PoseStack pose, SubmitNodeCollector out, int light, Direction facing, float t, boolean lab) {
        var s = new State();
        s.facing = facing;
        s.dial = 2;
        s.detail = true;
        s.load = (lab ? 4 : 2) * (1 - t);
        s.push = stroke(t);
        s.lens = t < 1 ? RunLight.WORK.still() : RunLight.IDLE.still();
        draw(s, pose, out, light, null);
    }

    private static void draw(State s, PoseStack pose, SubmitNodeCollector out, int light, @Nullable SolidView eye) {
        pose.pushPose();
        pose.translate(.5F,0,.5F);
        pose.rotateDegrees(Axis.YP, 180 - s.facing.toYRot());
        pose.scale(.0625F,.0625F,.0625F);
        pose.translate(-8,0,-8);
        out.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p,m) -> {
            var lamp = s.lens;
            bar(eye,p,m,lamp.light(light),1.77F,10.72F,13.12F,4.03F,11.01F,14.68F,
                    lamp.top(),lamp.side(),lamp.shade());
            float y = CableFeed.pan(s.load);
            final int edge = 0xff9db7b9, metal = 0xff547683, base = 0xff25373e;
            final int gold = 0xfff6c887, copper = 0xffbd7442, shade = 0xff713f30;
            bar(eye,p,m,light,3.51F,y-.62F,1.8F,12.49F,y,12.38F,edge,metal,base);
            float z = 12.45F - s.push * 4.65F;
            bar(eye,p,m,light,3.63F,y-.16F,z-.02F,12.37F,y+1.24F,z+.89F,gold,copper,shade);
            float dial = 5.57F + s.dial*1.75F;
            bar(eye,p,m,light,dial-.65F,10,12.63F,dial+.65F,10.69F,15.29F,edge,metal,base);
            if (!s.detail) return;
            bar(eye,p,m,light,6.94F,y+.16F,z+.88F,9.06F,y+.92F,13.64F,edge,metal,base);
            bar(eye,p,m,light,5.25F,4.88F,4.38F,10.75F,Math.max(y-.62F,4.89F),10.09F,copper,shade,base);
            LiquidMesh.cap(p,m,light,5.32F,y+.012F,3.25F,10.68F,11.48F,0xff4b636b);
            LiquidMesh.cap(p,m,light,dial-.36F,10.7F,13.26F,dial+.36F,14.66F,0xffbee2d3);
        });
        pose.popPose();
    }

    private static void bar(@Nullable SolidView eye, PoseStack.Pose p, VertexConsumer m, int light,
            float x, float y, float z, float a, float b, float c, int top, int side, int shade) {
        if (eye == null) LiquidMesh.volume(p,m,light,x,y,z,a,b,c,top,side,shade);
        else LiquidMesh.solid(eye,p,m,light,x,y,z,a,b,c,top,side,shade);
    }
}
