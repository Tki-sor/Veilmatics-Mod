package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.TapeDeckBlock;
import io.github.tki_sor.veilmatics.server.TapeDeckEntity;
import io.github.tki_sor.veilmatics.simulation.Playback;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Running gear, four contacts and a physical speed slider. Only sealed
/// strips have a spool; there is no idle animation or decorative signal.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class TapeDeckRenderer implements BlockEntityRenderer<TapeDeckEntity, TapeDeckRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.TAPE_DRIVE.getId(),
                () -> (BlockEntityRendererProvider<TapeDeckEntity, State>) ignored -> new TapeDeckRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        boolean visible, loaded, running;
        float phase;
        int drive, anchor, gear;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(TapeDeckEntity unit, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(unit, state, partial, eye, overlay);
        var pos = unit.getBlockPos();
        var level = unit.getLevel();
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling()
                && pos.distToCenterSqr(eye) <= 26 * 26 && eye.y - pos.getY() > .28;
        if (!state.visible) return;
        int mode = unit.getBlockState().getValue(TapeDeckBlock.MODE);
        state.loaded = mode != TapeDeckBlock.BARE;
        state.running = mode == TapeDeckBlock.RUNNING;
        state.anchor = unit.getBlockState().getValue(TapeDeckBlock.GREEN);
        state.gear = unit.scale();
        state.drive = state.running ? unit.outputs() : 0;
        long elapsed = level.getGameTime() - unit.stroke();
        state.phase = state.running ? (Math.floorMod(elapsed, 144 * state.gear) + partial) / (24f * state.gear) : 0;
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.scale(1f / 16, 1f / 16, 1f / 16);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (origin, out) -> drive(origin, out, state));
        poses.popPose();
    }

    private static final int[] LIGHT = {0xffa4eddb, 0xffffd182, 0xffedc2ff, 0xffff987c};
    private static final int[] STAIN = {0xff1a756e, 0xffa55a24, 0xff7c477d, 0xffa12f2e};

    private static void drive(PoseStack.Pose pose, VertexConsumer out, State s) {
        int light = s.lightCoords;
        float index = Integer.numberOfTrailingZeros(s.gear);
        for (int i = 0; i < 3; i++) {
            float x = 9.47f + i * .56f;
            LiquidMesh.cap(pose, out, light, x, 6.37f, 12.62f, x + .41f, 13.29f, 0xff232635);
        }
        float peg = 9.43f + index * .56f;
        LiquidMesh.volume(pose, out, light, peg, 6.37f, 12.57f, peg + .49f, 6.84f, 13.35f,
                0xffffdd90, 0xffbd692d, 0xff68432c);
        if (!s.loaded) return;
        rotor(pose, out, light, 4.74f, s.phase + .1f);
        rotor(pose, out, light, 11.26f, s.phase * (5f / 6f) + .6f);
        if (!s.running) return;
        float tape = s.phase * 4 % 1;
        for (int mark = 0; mark < 5; mark++) {
            float x = 2.55f + 2.2f * mark + 2.2f * tape;
            if (x > 6.82f && x < 9.14f) continue;
            LiquidMesh.cap(pose, out, light, x, 7.58f, 10.69f, x + .32f, 11.15f, 0xff966634);
        }
        for (int side = 0; side < 4; side++) {
            int v = Playback.strength(s.drive, side);
            if (v == 0) continue;
            int pin = (side - s.anchor) & 3;
            float half = .41f + 1.03f * v / 15;
            float x = side == 1 ? 14.93f : side == 3 ? 1.07f : 8;
            float z = side == 0 ? 1.07f : side == 2 ? 14.93f : 8;
            float w = side % 2 == 0 ? half : .34f;
            float d = side % 2 == 1 ? half : .34f;
            LiquidMesh.volume(pose, out, 0xf000f0, x - w, 5.68f, z - d, x + w, 5.94f, z + d,
                    LIGHT[pin], STAIN[pin], 0xff342821);
        }
    }

    private static void rotor(PoseStack.Pose pose, VertexConsumer out, int light, float centre, float turns) {
        double angle = turns * (Math.PI * 2);
        float dx = 1.66f * (float) Math.cos(angle);
        float dz = 1.66f * (float) Math.sin(angle);
        float x = centre + dx, z = 6.27f + dz;
        LiquidMesh.volume(pose, out, light, x - .37f, 8.35f, z - .37f, x + .37f, 8.65f, z + .37f,
                0xffffe0a3, 0xffd7773b, 0xff86352a);
        x = centre - dx; z = 6.27f - dz;
        LiquidMesh.cap(pose, out, light, x - .58f, 8.37f, z - .58f, x + .58f, z + .58f, 0xff334657);
        LiquidMesh.cap(pose, out, light, x - .38f, 8.4f, z - .38f, x + .38f, z + .38f, 0xff151d29);
    }
}
