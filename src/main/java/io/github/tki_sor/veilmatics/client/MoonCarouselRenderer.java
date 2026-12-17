package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import io.github.tki_sor.veilmatics.server.MoonCarouselBlock.Rotor;
import io.github.tki_sor.veilmatics.simulation.PhaseWheel;

/// North is pocket zero at rest. Server seats are already in their final
/// positions; unwind the last quarter turn while the ratchet catches up.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class MoonCarouselRenderer implements BlockEntityRenderer<Rotor, MoonCarouselRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.MOON_ROTOR.getId(),
                () -> (BlockEntityRendererProvider<Rotor, State>) context -> new MoonCarouselRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        final SolidView[] eye = new SolidView[PhaseWheel.SEATS];
        int seats;
        float angle, lift;
        boolean close;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public boolean shouldRender(Rotor rotor, Vec3 camera) {
        return rotor.getBlockPos().getY() <= WorkshopCutaway.ceiling()
                && BlockEntityRenderer.super.shouldRender(rotor, camera);
    }

    @Override public void extractRenderState(Rotor rotor, State s, float partial, Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(rotor, s, partial, camera, overlay);
        var level = rotor.getLevel();
        var pos = rotor.getBlockPos();
        s.seats = rotor.seats();
        float f = level == null ? 1 : rotor.progress(level.getGameTime(), partial);
        s.close = pos.distToCenterSqr(camera) < 20 * 20;
        pose(s, f, camera, pos);
    }

    static void pose(State s, float f, Vec3 camera, BlockPos pos) {
        s.lift = 2.2f * f * (1 - f);
        s.angle = (1 - f * f * (3 - 2 * f)) * 90;
        double sin = f >= 1 ? 0 : Math.sin(Math.toRadians(s.angle));
        double cos = f >= 1 ? 1 : Math.cos(Math.toRadians(s.angle));
        double dx = 16 * (camera.x - pos.getX() - .5), dz = 16 * (camera.z - pos.getZ() - .5);
        double x = dx * cos - dz * sin, y = 16 * (camera.y - pos.getY()) - s.lift, z = dx * sin + dz * cos;
        for (int i = 0; i < s.eye.length; i++) {
            s.eye[i] = new SolidView(x, y, z);
            double tmp = x;
            x = -z;
            z = tmp;
        }
    }

    @Override public void submit(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        draw(s, poses, out);
    }

    static void draw(State s, PoseStack poses, SubmitNodeCollector out) {
        poses.pushPose();
        poses.translate(.5f, s.lift/16, .5f);
        poses.scale(1f/16, 1f/16, 1f/16);
        if (s.angle != 0) poses.rotateDegrees(Axis.YP, s.angle);
        var solid = RenderTypes.entitySolid(LiquidMesh.SPRITE);
        for (int i = 0; i < PhaseWheel.SEATS; i++) {
            int seat = i;
            out.submitCustomGeometry(poses, solid, (p, v) -> shoe(p, v, s, seat));
            poses.rotateDegrees(Axis.YP, -90);
        }
        poses.popPose();
    }

    private static void shoe(PoseStack.Pose p, VertexConsumer v, State s, int seat) {
        int l = s.lightCoords;
        var eye = s.eye[seat];
        if (seat == 0) {
            LiquidMesh.solid(eye,p,v,l,-2,7,-2,2,11.8f,2,0xFFFFD87D,0xFF985539,0xFF58383B);
            LiquidMesh.solid(eye,p,v,l,-1.4f,11.8f,-1.4f,1.4f,14.1f,1.4f,0xFF9BBFB7,0xFF46706C,0xFF263A4D);
            LiquidMesh.solid(eye,p,v,l,-.66f,14.1f,-.66f,.66f,14.57f,.66f,0xFFFFEDAB,0xFFAF673C,0xFF53323C);
            if (s.close)
                LiquidMesh.cap(p,v,l,-.19f,14.59f,-.61f,.19f,.61f,0xFF714044);
        }

        // Open saddles read as a dark fork. Even an empty cartridge has a
        // nickel cap: the player can see the difference from a free space.
        LiquidMesh.solid(eye,p,v,l,-2.38f,7,-7.08f,2.38f,8.9f,-2,0xFF576973,0xFF334C5C,0xFF1B2740);
        if (s.close) {
            LiquidMesh.cap(p,v,l,-1.79f,8.92f,-6.6f,1.79f,-2.34f,0xFF1E1A32);
            LiquidMesh.solid(eye,p,v,l,-1.1f,7.72f,-7.5f,1.1f,8.68f,-7.08f,0xFFDC984D,0xFF93503B,0xFF463546);
        }
        for (int side = 0; side < 2; side++) {
            float x = side == 0 ? -2.29f : 1.75f;
            LiquidMesh.solid(eye,p,v,l,x,8.9f,-6.25f,x+.54f,10.68f,-3.85f,0xFFEAB66B,0xFF915036,0xFF543342);
        }
        if (!PhaseWheel.occupied(s.seats, seat)) return;
        boolean full = PhaseWheel.full(s.seats, seat);
        int a = full ? LightCoordsUtil.lightCoordsWithEmission(l, 13) : l;
        int highlight = full ? 0xFFFCF2FE : 0xFFA2B9B2;
        int glass = full ? 0xFFB694FF : 0xFF496075;
        int ink = full ? 0xFF594494 : 0xFF2D324F;
        LiquidMesh.solid(eye,p,v,l,-1.67f,8.93f,-6.38f,1.67f,9.88f,-3.36f,
                0xFFBE854F,0xFF77394B,0xFF372834);
        LiquidMesh.solid(eye,p,v,a,-1.45f,9.88f,-6.21f,1.45f,12.63f,-3.55f,highlight,glass,ink);
        LiquidMesh.solid(eye,p,v,l,-1.68f,12.63f,-6.37f,1.68f,13.38f,-3.37f,
                full ? 0xFFFFD784 : 0xFF849C9C,0xFF785238,0xFF473542);
        LiquidMesh.solid(eye,p,v,a,-.96f,13.38f,-5.79f,.96f,full ? 14.66f : 13.64f,-3.97f,
                highlight,glass,ink);
        if (!s.close) return;
        LiquidMesh.solid(eye,p,v,a,-1.26f,10.14f,-6.26f,-.76f,12.44f,-6.21f,highlight,highlight,glass);
        LiquidMesh.cap(p,v,a,-.58f,full ? 14.69f : 13.67f,-5.24f,.58f,-4.51f,full ? 0xFFE2BEFF : ink);
    }
}
