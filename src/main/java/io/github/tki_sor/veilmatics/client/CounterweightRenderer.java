package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.Counterweight;
import io.github.tki_sor.veilmatics.simulation.GravityRule;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

import static io.github.tki_sor.veilmatics.client.KineticSkin.box;
import static io.github.tki_sor.veilmatics.client.KineticSkin.cut;

/// A single moving mass for the entire shaft. No per-guide tickers and no
/// free-running texture loop: the four witness bands travel with the two ropes.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class CounterweightRenderer implements BlockEntityRenderer<Counterweight, CounterweightRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.COUNTERWEIGHT.getId(),
                () -> (BlockEntityRendererProvider<Counterweight, State>) ignored -> new CounterweightRenderer());
    }


    private static final Identifier SWATCH = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/block/weight_mass.png");
    private static final KineticSkin TOP = cut(8,0,16,4), STEEL = cut(8,4,16,8), SHADE = cut(0,8,8,12),
            STRIPE = cut(0,4,8,8), CROWN = cut(0,0,8,4), EYE = cut(0,12,8,16),
            CABLE = cut(8,0,11,4), STOP = cut(8,12,16,16), CHALK = cut(8,8,16,12);

    public static final class State extends BlockEntityRenderState {
        SolidView eye = SolidView.RELATIVE;
        float lift;
        float roof;
        boolean brake;
        KineticSkin tab;
        int tabLight;
        boolean details;

        private void shoe(KineticSkin finish, RunLight lamp) {
            tab = finish;
            tabLight = lamp.still().light(lightCoords);
        }
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(Counterweight unit) {
        return new AABB(unit.getBlockPos()).expandTowards(0, GravityRule.LEVELS, 0);
    }

    @Override public void extractRenderState(Counterweight unit, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(unit, state, partial, eye, overlay);
        state.lift = -1;
        var pos = unit.getBlockPos();
        var level = unit.getLevel();
        int ceiling = WorkshopCutaway.ceiling();
        if (level == null || pos.getY() > ceiling) return;
        int mark = unit.marker();
        int frame = GravityRule.height(mark);
        float lift = 16 * unit.height(level.getGameTime(), partial);
        int visible = Math.min(ceiling, pos.getY() + frame) - pos.getY();
        if (lift + 12.5f > (visible + 1) * 16) return;
        state.lift = lift;
        state.roof = frame == 0 ? 0 : visible == frame ? frame * 16 + 13.125f : (visible + 1) * 16;
        state.brake = GravityRule.braked(mark);
        double x = eye.x - pos.getX(), y = eye.y - pos.getY(), z = eye.z - pos.getZ();
        state.eye = new SolidView(16 * x, 16 * y, 16 * z);
        state.details = x * x + y * y + z * z < 24 * 24;
        int cell = (int)((lift + 9) / 16);
        if (cell > 0) state.lightCoords = LightCoordsUtil.getLightCoords(level, pos.above(cell));
        if (state.brake) state.shoe(STOP, RunLight.FULL);
        else if (lift != 16 * GravityRule.blocks(mark)) state.shoe(CHALK, RunLight.WORK);
        else if (lift == 0) state.shoe(STEEL, RunLight.OFF);
        else if (lift == 16 * GravityRule.latch(mark)) state.shoe(EYE, RunLight.FULL);
        else if (lift == 16 * frame) state.shoe(CROWN, RunLight.FULL);
        else state.shoe(TOP, RunLight.IDLE);
    }

    @Override public void submit(State s, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (s.lift < 0) return;
        poses.pushPose();
        poses.scale(1f/16, 1f/16, 1f/16);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(SWATCH), (p, out) -> weight(p, out, s));
        poses.popPose();
    }

    private static void weight(PoseStack.Pose p, VertexConsumer out, State s) {
        int light = s.lightCoords;
        var eye = s.eye;
        float y = s.lift;
        if (s.details) {
            box(p,out,light,eye,3.5f,y+5.5f,3.5f,12.5f,y+7.125f,12.5f,TOP,STEEL);
            box(p,out,light,eye,3.875f,y+7.125f,3.875f,12.125f,y+9.5f,12.125f,SHADE,SHADE);
            box(p,out,light,eye,3.5f,y+7.5f,3.5f,12.5f,y+9.125f,12.5f,TOP,STEEL);
        } else box(p,out,light,eye,3.5f,y+5.5f,3.5f,12.5f,y+9.5f,12.5f,TOP,STEEL);
        var stripe = s.brake ? STOP : STRIPE;
        box(p,out,light,eye,3.25f,y+9.5f,3.25f,12.75f,y+11.5f,12.75f,s.brake ? STOP : CROWN,stripe);
        var tab = s.tab;
        int lens = s.tabLight;
        box(p,out,lens,eye,4,y+11.5f,6.5f,12,y+12.5f,9.5f,tab,EYE);
        /// The witness shoes remain readable even behind a horizontal tie.
        float low = y + 7.125f, high = y + 9.625f;
        if (eye.x() < 0) box(p,out,lens,eye,.02f,low,13.375f,.625f,high,15.625f,tab,tab);
        if (eye.x() > 16) box(p,out,lens,eye,15.375f,low,.375f,15.98f,high,2.625f,tab,tab);
        if (eye.z() < 0) box(p,out,lens,eye,.375f,low,.02f,2.625f,high,.625f,tab,tab);
        if (eye.z() > 16) box(p,out,lens,eye,13.375f,low,15.375f,15.625f,high,15.98f,tab,tab);
        if (s.roof <= y + 12.5f) return;
        for (int x=6; x<=10; x+=4) {
            box(p,out,light,eye,x-.375f,y+12.5f,7.625f,x+.375f,s.roof,8.375f,CABLE,CABLE);
            if (!s.details) continue;
            for (float knot = y + 16; knot + 1.5f < s.roof; knot += 32)
                box(p,out,light,eye,x-.5f,knot,7.5f,x+.5f,knot+1.5f,8.5f,TOP,x==6 ? CHALK : EYE);
        }
    }
}
