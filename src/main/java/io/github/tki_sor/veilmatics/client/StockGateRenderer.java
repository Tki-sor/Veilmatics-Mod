package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.StockGateEntity;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// A brass intake shoe, two banks of four sight glasses, one stamped sample.
/// The release jaw moves only when the server has debited the physical store.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class StockGateRenderer implements BlockEntityRenderer<StockGateEntity, StockGateRenderer.State> {
    private final DeckIcons icons;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.STOCK_GATE_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<StockGateEntity, State>) StockGateRenderer::new);
    }

    private StockGateRenderer(BlockEntityRendererProvider.Context context) {
        icons = new DeckIcons(context.itemModelResolver());
    }

    public static final class State extends BlockEntityRenderState {
        @Nullable ItemStackRenderState sample;
        Direction outlet;
        StockGateEntity.Phase phase;
        int marks, notch;
        boolean visible, close, upright;
        RunLight.Lens lens = RunLight.IDLE.still();
        SolidView eye = SolidView.RELATIVE;
        float stroke;
    }

    @Override
    public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(StockGateEntity gate, State state, float partialTicks,
                                   Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(gate, state, partialTicks, camera, overlay);
        state.outlet = gate.outlet();
        state.phase = gate.phase();
        state.marks = gate.marks();
        state.notch = Math.max(0, Integer.numberOfTrailingZeros(gate.lot()) - 1);
        state.stroke = 0;
        var pos = gate.getBlockPos();
        var level = gate.getLevel();
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling();
        if (!state.visible) return;
        state.close = pos.distToCenterSqr(camera) < 24 * 24;
        state.eye = new SolidView(16 * (camera.x - pos.getX()), 16 * (camera.y - pos.getY()),
                16 * (camera.z - pos.getZ()));
        state.sample = state.close && state.eye.y() > 12 && gate.sample() != Items.AIR
                ? icons.icon(gate.sample(), level) : null;
        state.upright = CarriedPart.upright(gate.sample(), state.sample);
        // READY only promises a lot. The jaw and its telltales need a real debit.
        long start = gate.lastDispatch(), now = level.getGameTime();
        boolean paid = gate.sample() != Items.AIR && start != Long.MIN_VALUE && start <= now && now - start < 7;
        if (paid) {
            float age = now - start + partialTicks;
            float t = Math.clamp(Math.min(age / 2, (7 - age) / 5), 0F, 1F);
            state.stroke = t * t * (3 - 2 * t);
        }
        state.lens = (paid ? RunLight.WORK : switch (state.phase) {
            case PAUSED, UNLINKED -> RunLight.OFF;
            default -> RunLight.IDLE;
        }).still();
    }

    @Override
    public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        int light = state.lightCoords;
        var lamp = state.lens;
        var eye = state.eye;
        poses.pushPose();
        poses.scale(1F / 16, 1F / 16, 1F / 16);
        if (state.sample != null) {
            poses.pushPose();
            poses.translate(8, 12.03F, 8);
            CarriedPart.bed(state.sample, poses, collector, light, 5.9F, .55F, state.upright);
            poses.popPose();
        }
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, out) -> {
            // Twin lamps, seen from either end of a conveyor.
            LiquidMesh.solid(eye, pose, out, lamp.light(light), 1.74F, 8, 5, 2.91F, 8.32F, 11,
                    lamp.top(), lamp.side(), lamp.shade());
            LiquidMesh.solid(eye, pose, out, lamp.light(light), 13.09F, 8, 5, 14.26F, 8.32F, 11,
                    lamp.top(), lamp.side(), lamp.shade());
            if (state.stroke > 0) release(state, pose, out);
            if (!state.close) return;
            for (int i = 0; i < state.marks; i++) {
                float x = 3 + i * 1.125F + (i >= 4 ? 1 : 0);
                LiquidMesh.solid(eye, pose, out, light, x, 8, 1.1F, x + .88F, 8.28F, 2.85F,
                        i < 4 ? 0xFFBC8151 : 0xFF70B5AF, 0xFF584239, 0xFF192432);
            }
            // Selector travels across six mechanical stops; not a fabricated production rate.
            if (state.phase != StockGateEntity.Phase.BLANK) {
                float x = 3.25F + state.notch * 1.625F;
                LiquidMesh.solid(eye, pose, out, light, x, 8, 13.1F, x + 1.35F, 8.5F, 14.9F,
                        0xFFD6A461, 0xFFA46942, 0xFF56332C);
            }
        });
        poses.popPose();
    }

    /// The intake clasp belongs to the chunk. A paid release extends the opposite
    /// colour over the selected edge, never through the casing or sample plate.
    private static void release(State state, PoseStack.Pose pose, VertexConsumer out) {
        var face = state.outlet;
        float travel = state.stroke;
        var eye = state.eye;
        int light = state.lightCoords;
        if (face == Direction.UP) {
            float y = 11 + travel * 4.95F;
            float base = Math.max(11, y - .92F);
            if (base > 11) {
                for (float x = 5; x < 10; x += 4.75F)
                    LiquidMesh.solid(eye, pose, out, light, x, 11, 3.05F, x+1.25F, base, 3.95F,
                            0xFF759099, 0xFF4C6A74, 0xFF233D48);
            }
            LiquidMesh.solid(eye, pose, out, light, 4.75F, base, 3.05F, 11.25F, y, 3.95F, state.lens);
        } else if (face == Direction.DOWN) {
            LiquidMesh.solid(eye, pose, out, light, 6.68F, 10.98F - 2.33F*travel, 13,
                    9.32F, 11.03F, 13 + .69F*travel, state.lens);
        } else {
            float d = .48F * travel;
            float x = 8 + face.getStepX() * (7 + d);
            float z = 8 + face.getStepZ() * (7 + d);
            float w = face.getStepX() == 0 ? 3.25F : d;
            float h = face.getStepZ() == 0 ? 3.25F : d;
            LiquidMesh.solid(eye, pose, out, light, x-w, 7, z-h, x+w, 8.15F, z+h, state.lens);
        }
    }
}
