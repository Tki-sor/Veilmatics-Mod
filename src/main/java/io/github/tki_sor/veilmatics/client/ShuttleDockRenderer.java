package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.DispatchMastBlock;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ShuttleDockEntity;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Moving buffer heads and a two-height gantry follow the signed delivery stamp.
/// The item is only a receipt from inside the completed, paid stroke.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class ShuttleDockRenderer implements BlockEntityRenderer<ShuttleDockEntity, ShuttleDockRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.SHUTTLE_DOCK_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<ShuttleDockEntity, State>) ShuttleDockRenderer::new);
    }

    private ShuttleDockRenderer(BlockEntityRendererProvider.Context context) {
        models = context.itemModelResolver();
    }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        int rotary,spillMaterial,spillSize,spillDepth,pitStock,pulse;float rotaryTick,spillAge;boolean detailed;
        float yaw, distance, height, size, latch;
        double cx, cy, cz;
        boolean active, loading, stroke, wayside, paired, flexible, tank;
        int flag, signal, span, aspect;
        float lift;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(ShuttleDockEntity station) {
        var d = station.face();
        var box = new AABB(station.getBlockPos()).expandTowards(d.getStepX()*2, 2, d.getStepZ()*2).inflate(1,1,1);
        return station.tippler.attached()?box.expandTowards(0,-station.tippler.spillDepth()-1,0):box;
    }

    @Override public void extractRenderState(ShuttleDockEntity station, State s, float sub,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(station, s, sub, camera, overlay);
        s.rotary=0;
        s.active = s.stroke = false;
        s.span = 0;
        s.lift = 0;
        s.item.clear();
        s.size = s.distance = s.height = s.latch = 0;
        var level = station.getLevel();
        if(level==null)return;
        double d=camera.distanceToSqr(Vec3.atCenterOf(station.getBlockPos()));
        if(d>(station.tippler.attached()?64*64:40*40))return;
        s.detailed=d<=24*24;
        s.active = true;
        s.yaw = -station.face().toYRot();
        s.rotary=station.tippler.attached()?station.tippler.sign():0;
        if(s.rotary!=0)TipplerRailRender.claim(station);
        s.rotaryTick=station.tippler.visualStep(level.getGameTime(),sub);
        s.spillAge=station.tippler.spillAge(level.getGameTime(),sub);
        s.pitStock=station.tippler.pitStock();s.pulse=station.tippler.lastBatch();s.spillMaterial=station.tippler.spillMaterial();s.spillSize=station.tippler.spillSize();s.spillDepth=station.tippler.spillDepth();
        s.signal = station.signal();
        s.flexible = station.flexible();
        s.tank = station.tankView();
        s.loading = station.limit() != 0;
        var cap = level.getBlockState(station.getBlockPos().above());
        if (cap.getBlock() instanceof DispatchMastBlock && cap.getValue(DispatchMastBlock.FACING) == station.face()) {
            s.span = 1 + cap.getValue(DispatchMastBlock.SPAN);
            s.aspect = cap.getValue(DispatchMastBlock.ASPECT);
        }
        s.wayside = cap.getBlock()
                instanceof io.github.tki_sor.veilmatics.server.WaysideLoaderBlock;
        s.paired = s.wayside && level.getBlockState(station.getBlockPos().above(2)).getBlock()
                instanceof io.github.tki_sor.veilmatics.server.LoadingYokeBlock;
        s.flag = switch (station.state()) {
            case FREE, WAIT, ARRIVAL -> 0xFF547284;
            case STROKE, DEPART, THROUGH -> 0xFF60DAC3;
            case HELD, LOW, STOCK, BRAKE, PARTIAL -> 0xFFF0B856;
            default -> 0xFFCB5535;
        };
        float time = station.stroke(level.getGameTime(), sub);
        if (time >= 1) return;
        if (station.state() == ShuttleDockEntity.State.DEPART || station.state() == ShuttleDockEntity.State.PARTIAL) {
            s.lift = (float)Math.sin(Math.PI * time);
            s.latch = 1.75f * (float)Math.sin(Math.PI * Math.min(time * 1.5, 1));
            return;
        }
        if (station.state() != ShuttleDockEntity.State.STROKE) return;
        // Extension covers the open track. Above a cart, raise the grab to clear the lid.
        stroke(s, time);
        boolean carry = station.outward() == (time <= .62f);
        if (s.tank || !carry || camera.distanceToSqr(Vec3.atCenterOf(station.getBlockPos())) > 28 * 28) return;
        var payload = station.badge();
        if (payload.isEmpty()) return;
        models.updateForTopItem(s.item, payload, ItemDisplayContext.FIXED, level, null, 0);
        if (s.item.isEmpty()) return;
        var box = s.item.getModelBoundingBox();
        double extent = Math.max(box.maxX - box.minX, Math.max(box.maxY - box.minY, box.maxZ - box.minZ));
        if (!Double.isFinite(extent) || extent <= .001) return;
        s.size = (float) (3.9 / extent);
        s.cx = -(box.minX + box.maxX) * .5;
        s.cy = -box.minY;
        s.cz = -(box.minZ + box.maxZ) * .5;
    }

    private static float ease(float f) { return f * f * (3 - 2 * f); }

    @Override public void submit(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        render(s, poses, out);
    }

    static void stroke(State s, float time) {
        s.stroke = true;
        float u = time < .62f ? time / .62f : (1 - time) / .38f;
        s.distance = 17 * ease(u);
        s.height = 7 * ease(Math.min(1, 5 * Math.min(u, 1 - u))) + ease(u);
    }

    static void wagonTub(PoseStack.Pose p, VertexConsumer mesh, int light, float x) {
        int steel = 0xFF677581, dark = 0xFF273843, trim = 0xFF94A0AC;
        // Rolling tub, four flanges and the cargo box ride as one.
        for (int i = -1; i <= 1; i += 2) {
            float axle = x + 5*i;
            box(p,mesh,light,axle-1,1,10,axle+1,3.3F,22,steel,dark);
        }
        box(p,mesh,light,x-7,2.4F,10,x+7,7.5F,22,steel,dark);
        box(p,mesh,light,x-7.5F,7,9.5F,x+7.5F,8,22.5F,trim,steel);
    }

    static void wagon(PoseStack.Pose p, VertexConsumer mesh, int light, float x) {
        wagonTub(p,mesh,light,x);
        box(p,mesh,light,x-5,8,11,x+5,12.8F,21,0xFFBE8756,0xFF824C34);
        box(p,mesh,light,x-1,9,20.8F,x+1,12,21.4F,0xFFEDD9BE,0xFFC1BAB1);
    }

    /// At danger the striped arm lies across the end of the line. The
    /// lamp records the reason for a hold; a release lifts the arm once.
    private static void mast(PoseStack poses, SubmitNodeCollector out, State state) {
        int lamp = switch (state.aspect) {
            case DispatchMastBlock.OCCUPIED -> 0xFFFF4F36;
            case DispatchMastBlock.BROKEN -> 0xFFFFB832;
            case DispatchMastBlock.CLEAR -> 0xFF68F7B4;
            default -> 0xFF435867;
        };
        int l = state.lightCoords, brass = 0xFFEBAC62, base = 0xFF414655;
        var metal = RenderTypes.entitySolid(LiquidMesh.SPRITE);
        out.submitCustomGeometry(poses, metal, (p, mesh) -> {
            for (int i = 0; i < state.span; ++i)
                box(p, mesh, l, .2f + i, 21, -1, .9f + i, 21.65f, 1, brass, base);
            box(p, mesh, l, -5.7f, 23.6f, 1.5f, -1.3f, 27f, 3.5f, base, 0xFF28323B);
            int lit = state.aspect == DispatchMastBlock.IDLE ? l : 0xF000F0;
            box(p, mesh, lit, -4.85f, 24, 3.5f, -2.15f, 26.3f, 4, lamp, lamp);
        });
        poses.pushPose();
        poses.translate(-3.5f, 27.5f, 4.5f);
        poses.rotateDegrees(Axis.ZP, 54 * state.lift);
        out.submitCustomGeometry(poses, metal, (p, mesh) -> {
            box(p, mesh, l, -1, -1.25f, -.5f, 10.5f, 1.25f, .5f, 0xFFDF472D, 0xFFA72F26);
            for (float x = 2.7f; x < 8; x += 4.6f)
                box(p, mesh, l, x, -1.28f, -.56f, x + 1.7f, 1.28f, .56f, 0xFFF6E4BA, 0xFFCFB384);
            box(p, mesh, l, -1.5f, -1.5f, -.5f, 1.5f, 1.5f, 1, brass, 0xFFA86D42);
            box(p, mesh, l, -.75f, -.75f, 1, .75f, .75f, 1.5f, base, 0xFF25313B);
        });
        poses.popPose();
    }

    static void render(State s, PoseStack poses, SubmitNodeCollector out) {
        if (!s.active) return;
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.rotateDegrees(Axis.YP, s.yaw);
        poses.scale(1/16F, 1/16F, 1/16F);
        if(s.rotary!=0){TipplerDisplay.draw(poses,out,s.lightCoords,s.rotary,s.rotaryTick,s.detailed,s.spillAge,s.spillMaterial,s.spillSize,s.spillDepth,s.pitStock,s.pulse);poses.popPose();return;}
        // Local +X points to the other side for the opposing dock. Keep
        // the two sliding claws on separate lanes underneath the crossbeam.
        if (s.span > 0) mast(poses, out, s);
        if (s.paired) lane(poses);
        var metal = RenderTypes.entitySolid(LiquidMesh.SPRITE);
        out.submitCustomGeometry(poses, metal, (p, mesh) -> {
            int light = s.lightCoords;
            if (s.wayside) {
                // The upper jaw slides over the cart, leaving the dock's
                // low, outward-kicking terminal latch retracted.
                int signal = s.flag;
                int arrow = s.loading ? 0xFFF5B867 : 0xFF67D9C1;
                arm(p, mesh, light, signal, arrow, s.stroke, s.distance, s.height, s.latch);
                return;
            }
            // A semaphore on the left cheek and a brass or teal direction key on the right.
            box(p,mesh,light, -6.7F, 15.6F, -5.5F, -3.3F, 16.25F, -3.8F, s.flag, 0xFF30485C);
            int key = s.loading ? 0xFFF3B467 : 0xFF69CBBF;
            float nose = s.loading ? 1.05F : -5.25F;
            box(p,mesh,light, 4.45F, 16.05F, -4, 5.55F, 16.45F, 1, key, 0xFF345364);
            box(p,mesh,light, 3.55F, 16.05F, nose, 6.45F, 16.45F, nose+1.1F, key, 0xFF345364);
            if (s.flexible) {
                // A second return hook across the top, distinct from the
                // direction key and from the live fill gauge at the nose.
                box(p,mesh,light, -1.7F,16.04F,-4, 1.7F,16.48F,-3,0xFFB4E6ED,0xFF345364);
                box(p,mesh,light, -.6F,16.04F,-3, .6F,16.48F,-.8F,0xFFB4E6ED,0xFF345364);
                box(p,mesh,light, -1.7F,16.04F,-.8F, .6F,16.48F,.2F,0xFFB4E6ED,0xFF345364);
            }
            if (s.signal > 0) box(p,mesh,light, -3.1F,10.05F,5.25F,-3.1F+.413F*s.signal,10.51F,6.5F,
                    s.signal == 15 ? 0xFF87E4CF : 0xFFF7C780,0xFF674533);
            if(s.tank && s.stroke){
                float run=Math.max(6.5f,s.distance);
                box(p,mesh,light,-1.22F,14.2F,-1.8F,1.22F,17.32F,run,0xFFAD8B67,0xFF695342);
                box(p,mesh,light,-1.75F,14.0F,run-1.4F,1.75F,17.5F,run+.4F,0xFF54818A,0xFF293E48);
                box(p,mesh,light,-.86F,11.3F,run-1.15F,.86F,15.7F,run-.02F,0xFF849899,0xFF455A62);
                return;
            }
            for (int i = -1; i <= 1; i+=2) {
                float x = i * 5;
                if (s.latch > 0) {
                    box(p,mesh,light,x-1.55F, 4, 7.9F, x+1.55F, 6, 8+s.latch, 0xFF6A8094, 0xFF344557);
                }
                if (!s.stroke) continue;
                float h = s.height, run = s.distance;
                box(p,mesh,light,x-.6F, 15.9F,-2,x+.6F,17+h,-.6F,0xFF899DAB,0xFF526882);
                box(p,mesh,light,x-.825F,16+h,-3,x+.825F,17.3F+h,run-1,0xFFF0BA71,0xFF995532);
                box(p,mesh,light,i*2.7F-.4F,12+h,run-2.2F,i*2.7F+.4F,16.5F+h,run-.8F,0xFFF7CB87,0xFFC37941);
            }
            if (s.stroke) {
                float z = s.distance;
                box(p,mesh,light, -5,16.8F+s.height,z-2.5F,5,18.2F+s.height,z-.5F,
                        0xFF668095,0xFF324D60);
                box(p,mesh,light,-1.65F,17.85F+s.height,z-2.55F,1.65F,18.45F+s.height,z-.45F,key,0xFF415469);
            }
        });
        if (s.size > 0) {
            if (s.paired) poses.scale(2, 1, 1);
            float y = s.wayside ? 14.95F + .34F * s.height : 11.9F + s.height;
            poses.translate(0, y, s.distance-1.5F);
            poses.scale(s.size, s.size, s.size);
            poses.translate(s.cx, s.cy, s.cz);
            s.item.submit(poses, out, s.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        }
        poses.popPose();
    }

    private static void arm(PoseStack.Pose p, VertexConsumer mesh, int light, int signal, int arrow,
                            boolean stroke, float distance, float height, float latch) {
        for (int i = -1; i <= 1; i += 2) {
            float x = i * 5;
            box(p,mesh,light,x-1.1F,25.5F,-1,x+1.1F,25.9F,1,signal,0xFF394857);
            float run = stroke ? 1 + distance : 2 + 2 * latch;
            box(p,mesh,light,x-.7F,24.9F,1,x+.7F,25.6F,2+run,0xFFB3C5CB,0xFF465D72);
            box(p,mesh,light,x-1,23.5F,run,x+1,25.9F,2+run,arrow,0xFF805135);
        }
        float run = stroke ? 1 + distance : 2 + 2 * latch;
        box(p,mesh,light,-4.3F,24,run+.2F,4.3F,25.2F,run+1.5F,0xFF8199A2,0xFF334557);
        if (stroke) {
            float dz = distance - 1.5F;
            float reach = 19 + height * .34f;
            box(p,mesh,light,-.75F,reach,dz-.45F,.75F,25,dz+3.4F,0xFFBFA26F,0xFF634933);
            for (int i = -1; i <= 1; i += 2) {
                float x = 2.45f * i;
                box(p,mesh,light,x-.35F,reach-2.8F,dz-.7F,x+.35F,reach,dz+.7F,arrow,0xFF904F30);
            }
            box(p,mesh,light,-3,reach-.5F,dz-.8F,3,reach+.45F,dz+.8F,0xFFA7C1CD,0xFF43596B);
        }
    }

    static float siding(io.github.tki_sor.veilmatics.client.processscene.BenchRenderer.Canvas canvas,
                        float cartX, float progress, boolean active, boolean serving, int light) {
        var pose = canvas.pose();
        float reach = active ? ease(progress < .62f ? progress / .62f : (1-progress) / .38f) : 0;
        pose.pushPose();
        pose.translate(0, -1, 0);
        pose.scale(1/16f, 1/16f, 1/16f);
        canvas.out().submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p, mesh) -> {
            wagon(p, mesh, light, 16 * cartX);
            int lamp = serving ? 0xFF79DBC4 : 0xFF577181;
            arm(p, mesh, light, lamp, 0xFF67D9C1, active, reach * 17, 8 * reach, 0);
        });
        pose.popPose();
        return reach;
    }

    private static void lane(PoseStack poses) {
        poses.translate(3.5F, 0, 0);
        poses.scale(.5F, 1, 1);
    }

    static void wagon(io.github.tki_sor.veilmatics.client.processscene.BenchRenderer.Canvas canvas,
                      float car, int light) {
        var pose = canvas.pose();
        pose.pushPose();
        pose.translate(0, -1, 0);
        pose.scale(1/16f, 1/16f, 1/16f);
        canvas.out().submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p, mesh) ->
                wagon(p, mesh, light, 16 * car));
        pose.popPose();
    }

    static void companion(io.github.tki_sor.veilmatics.client.processscene.BenchRenderer.Canvas canvas,
                          boolean second, boolean active, float reach, int light) {
        var pose = canvas.pose();
        pose.pushPose();
        pose.translate(0, -1, second ? 2 : 0);
        if (second) pose.rotateDegrees(Axis.YP, 180);
        pose.scale(1/16f, 1/16f, 1/16f);
        lane(pose);
        int trim = second ? 0xFFF5B867 : 0xFF67D9C1;
        canvas.out().submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p, mesh) ->
                arm(p, mesh, light, active ? trim : 0xFF577181, trim, active, reach * 17, 8 * reach, 0));
        pose.popPose();
    }

    private static void box(PoseStack.Pose p, VertexConsumer mesh, int light,
                            float x, float y, float z, float X, float Y, float Z, int cap, int face) {
        LiquidMesh.volume(p, mesh, light, x, y, z, X, Y, Z, cap, face, 0xFF263045);
    }
}
