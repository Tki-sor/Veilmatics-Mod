package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.JigTableEntity;
import io.github.tki_sor.veilmatics.server.TwinOutfeedEntity;
import io.github.tki_sor.veilmatics.simulation.FittingMotion;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A matched pair of telescoping shoes. An occupied shoe stops at its
/// actual mouth. A diverted piece must physically cross to the free side.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class TwinOutfeedRenderer implements BlockEntityRenderer<TwinOutfeedEntity, TwinOutfeedRenderer.State> {
    private static final int DARK = 0xFF1B2832, STEEL = 0xFF4F6574, LIP = 0xFF8AA3A7;
    private static final int WARM = 0xFFE5A561, BRASS = 0xFFA76340, BROWN = 0xFF714233;
    private static final int COOL = 0xFF8BDDBE, PATINA = 0xFF409582;
    static final float REACH = 5.38F, TWIN_OFFSET = 2.35F;
    static final float LOAD_WIDTH = 3.54F, LOAD_HEIGHT = 1.8F, SEAT = .66F;
    private final DeckIcons icons;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.TWIN_WINGS.getId(),
                () -> (BlockEntityRendererProvider<TwinOutfeedEntity, State>) TwinOutfeedRenderer::new);
    }

    private TwinOutfeedRenderer(BlockEntityRendererProvider.Context context) {
        icons = new DeckIcons(context.itemModelResolver());
    }

    public static final class State extends BlockEntityRenderState {
        @org.jspecify.annotations.Nullable ItemStackRenderState icon;
        SolidView eye = SolidView.RELATIVE;
        boolean visible, near, coupled, crossing, upright, holdSecond;
        @org.jspecify.annotations.Nullable DieSlide firstDrop, secondDrop;
        Direction intake = Direction.SOUTH, left = Direction.WEST, right = Direction.EAST;
        int load, refused;
        float stroke, leftReturn, rightReturn;
        RunLight.Lens lamp, stop;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(TwinOutfeedEntity table, State state, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(table, state, partial, camera, overlay);
        state.icon = null;
        state.visible = false;
        state.holdSecond = false;
        state.firstDrop = state.secondDrop = null;
        var level = table.getLevel();
        var pos = table.getBlockPos();
        if (level == null || pos.getY() > WorkshopCutaway.ceiling()) return;
        double x = camera.x - pos.getX() - .5, y = camera.y - pos.getY() - .5, z = camera.z - pos.getZ() - .5;
        double distance = x*x + y*y + z*z;
        if (distance > 32 * 32) return;
        state.visible = true;
        state.near = distance < 16 * 16;
        state.eye = SolidView.facing(x, y, z, 0, -1);
        state.load = table.loadMask();
        state.intake = table.guide(0);
        state.left = table.guide(1);
        state.right = table.guide(2);
        state.coupled = table.coupled();
        state.refused = table.refusedMask();
        state.crossing = table.returning();
        long now = level.getGameTime();
        boolean reduced = WorkshopMotion.reduced();
        float progress = table.stalled() ? 1 : table.progress(now, partial);
        state.stroke = reduced ? 1 : progress;
        state.leftReturn = reduced ? 0 : table.recoil(1, now, partial);
        state.rightReturn = reduced ? 0 : table.recoil(2, now, partial);
        state.lamp = (table.braked() ? RunLight.OFF : progress < 1 ? RunLight.WORK : RunLight.IDLE).still();
        state.stop = state.refused == 0 ? null : RunLight.BLOCKED.at(now, partial, pos);
        if (state.load != 0 && table.icon() != Items.AIR)
            state.icon = icons.icon(table.icon(), level);
        if (state.icon == null) return;
        state.upright = CarriedPart.upright(table.icon(), state.icon.getModelBoundingBox());
        if (!state.near || reduced || progress >= 1 || state.crossing || state.intake.getAxis().isVertical()) return;
        var origin = pos.relative(state.intake);
        if (ChunkView.loaded(level, origin) && level.getBlockEntity(origin) instanceof JigTableEntity jig
                && jig.dispatchedAt() == table.receivedAt() && jig.outfeed() == state.intake.getOpposite()
                && jig.product() == table.icon())
            receive(state, jig, progress * TwinOutfeedEntity.STROKE);
    }

    /// A pair uses one narrow throat, not two superimposed trays. The
    /// second part leaves the stop once the first has cleared it.
    private static void receive(State s, JigTableEntity jig, float age) {
        boolean fresh = jig.stamp() == jig.dispatchedAt();
        float slide = fresh ? 2.65F : 0, landing = fresh ? 4.65F : 2.5F;
        float gap = s.load == 3 ? 1.6F : 0;
        float catchAt = landing - .65F;
        s.stroke = Math.max(0F, (age - catchAt) / (TwinOutfeedEntity.STROKE - catchAt));
        if ((s.load & 1) != 0 && age < landing)
            s.firstDrop = DieSlide.from(jig, s.intake, age, slide, landing);
        s.holdSecond = age < gap;
        if ((s.load & 2) != 0 && !s.holdSecond && age < landing + gap)
            s.secondDrop = DieSlide.from(jig, s.intake, age - gap, slide, landing);
    }

    private static void socket(Direction face, int shade, int rind, SolidView eye, PoseStack poses,
                               SubmitNodeCollector out, int light) {
        float x = 8 + face.getStepX() * 7.15F, z = 8 + face.getStepZ() * 7.15F;
        float y = face == Direction.UP ? 9.02F : face == Direction.DOWN ? .5F : 6.9F;
        float w = face.getStepX() == 0 ? 2.38F : .81F, d = face.getStepZ() == 0 ? 2.38F : .81F;
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, mesh) -> {
            LiquidMesh.solid(eye,pose,mesh,light,x-w,y-.48F,z-d,x+w,y+.43F,z+d,shade,rind,DARK);
            if (face.getAxis().isVertical())
                LiquidMesh.solid(eye,pose,mesh,light,x-1.63F,y+.43F,z-1.63F,
                        x+1.63F,y+.53F,z+1.63F,DARK,STEEL,DARK);
        });
    }

    /// At rest each shoe straddles the programmed feed port. The same
    /// offsets are used by the empty construction preview.
    static float homeX(Direction home, float hand) {
        return 4.32F * home.getStepX() + hand * 2.75F * (home.getStepY() != 0 ? 1 : home.getStepZ());
    }

    static float homeZ(Direction home, float hand) {
        return 4.32F * home.getStepZ() - hand * 2.75F * home.getStepX();
    }

    static float deckY(float rise) {
        return 7.46F + 3.42F * rise;
    }

    private static void shoe(State state, int bit, PoseStack poses, SubmitNodeCollector out) {
        boolean carrying = (state.load & bit) != 0;
        boolean first = bit == 1;
        var intake = state.intake;
        var home = intake;
        var guide = first ? state.left : state.right;
        float hand = first ? -1 : 1;
        float a = carrying ? state.stroke : first ? state.leftReturn : state.rightReturn;
        if (!carrying && state.crossing && state.load != 0 && a > 0)
            guide = first ? state.right : state.left;
        float t = a * a * (3 - 2 * a);
        boolean cross = carrying && state.crossing;
        if (cross) home = first ? state.right : state.left;
        float x0 = cross ? REACH * home.getStepX() : homeX(home, hand);
        float z0 = cross ? REACH * home.getStepZ() : homeZ(home, hand);
        float x1 = guide.getStepX() * REACH, z1 = guide.getStepZ() * REACH;
        if (guide.getStepY() != 0 || state.left == state.right) {
            x1 += TWIN_OFFSET * hand * (guide.getStepX() == 0 ? 1 : 0);
            z1 += TWIN_OFFSET * hand * (guide.getStepX() != 0 ? 1 : 0);
        }
        float x = 8 + x0 + (x1 - x0) * t, z = 8 + z0 + (z1 - z0) * t;
        float rise = (1 - t) * Math.max(0, home.getStepY()) + t * Math.max(0, guide.getStepY());
        float y = deckY(rise) + 3.7F * t * (1 - t);
        int light = state.lightCoords;
        var lens = (state.refused & bit) != 0 ? state.stop : carrying ? state.lamp : RunLight.OFF.still();
        int color = first ? 0xff6ca999 : 0xffbc844e;
        int mid = first ? 0xff3d736e : 0xff824d36;
        boolean sideways = guide.getAxis() == Direction.Axis.Z;
        var eye = state.eye;
        var near = state.near;
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, mesh) -> {
            if (near) {
                // Orthogonal slide with a real off-centre fulcrum.
                float pin = 8 + hand * 2.7F * (intake.getStepY() == 0 ? intake.getStepZ() : 1);
                float foot = 8 - hand * 2.7F * intake.getStepX();
                LiquidMesh.solid(eye,pose,mesh,light,pin-.44F,6.12F,Math.min(foot,z)-.5F,
                        pin+.44F,6.68F,Math.max(foot,z)+.5F,LIP,STEEL,DARK);
                LiquidMesh.solid(eye,pose,mesh,light,Math.min(pin,x)-.5F,6.68F,z-.47F,
                        Math.max(pin,x)+.5F,7.15F,z+.47F,WARM,BRASS,BROWN);
                LiquidMesh.solid(eye,pose,mesh,light,x-.56F,7.1F,z-.64F,x+.56F,y+.05F,z+.64F,STEEL,DARK,DARK);
            }
            LiquidMesh.solid(eye,pose,mesh,light,x-2.24F,y,z-2.24F,x+2.24F,y+.6F,z+2.24F,STEEL,DARK,DARK);
            if (sideways) {
                LiquidMesh.solid(eye,pose,mesh,light,x-2.17F,y+.6F,z-2.3F,x-1.53F,y+1.03F,z+2.3F,color,mid,DARK);
                LiquidMesh.solid(eye,pose,mesh,lens.light(light),x+1.53F,y+.6F,z-2.3F,x+2.17F,y+1.03F,z+2.3F,
                        lens.top(),lens.side(),lens.shade());
            } else {
                LiquidMesh.solid(eye,pose,mesh,light,x-2.3F,y+.6F,z-2.17F,x+2.3F,y+1.03F,z-1.53F,color,mid,DARK);
                LiquidMesh.solid(eye,pose,mesh,lens.light(light),x-2.3F,y+.6F,z+1.53F,x+2.3F,y+1.03F,z+2.17F,
                        lens.top(),lens.side(),lens.shade());
            }
        });
        if (!carrying || state.icon == null || !first && state.holdSecond) return;
        poses.pushPose();
        float leftAt = cross && home.getAxis().isHorizontal() ? -home.toYRot() : 0F;
        float heading = guide.getAxis().isHorizontal() ? -guide.toYRot() : 0F;
        float yaw = Mth.rotLerp(t, leftAt, heading), span = LOAD_WIDTH, height = LOAD_HEIGHT;
        var drop = first ? state.firstDrop : state.secondDrop;
        if (drop == null) poses.translate(x, y + SEAT, z);
        else {
            poses.translate(Mth.lerp(drop.reach(), drop.x(), x), Mth.lerp(drop.down(), drop.y(), y + SEAT),
                    Mth.lerp(drop.reach(), drop.z(), z));
            yaw = drop.bearing(yaw);
            span = Mth.lerp(drop.down(), FittingMotion.Lip.WIDTH, span);
            height = Mth.lerp(drop.down(), drop.height(), height);
        }
        poses.rotateDegrees(Axis.YP, yaw);
        CarriedPart.bed(state.icon, poses, out, light, span, height, state.upright);
        poses.popPose();
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.scale(.0625F,.0625F,.0625F);
        if (state.near) {
            socket(state.intake, LIP, STEEL, state.eye, poses, out, state.lightCoords);
            if (state.left != state.intake) socket(state.left, COOL, PATINA, state.eye, poses, out, state.lightCoords);
            if (state.right != state.intake && state.right != state.left)
                socket(state.right, WARM, BRASS, state.eye, poses, out, state.lightCoords);
        }
        shoe(state, 1, poses, out);
        shoe(state, 2, poses, out);
        if (state.coupled) {
            var eye = state.eye;
            int light = state.lightCoords;
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, mesh) ->
                    LiquidMesh.solid(eye,pose,mesh,light,4.45F,7.22F,7.4F,11.55F,7.62F,8.6F,
                            0xFFFFDA93,WARM,BROWN));
        }
        poses.popPose();
    }
}
