package io.github.tki_sor.veilmatics.client.jei;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterPictureInPictureRenderersEvent;

/// A local, inspectable workbench. It never adds blocks to the player's world.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class ElectrolysisScene extends Screen {
    private final Screen previous;
    private ScreenRectangle area = ScreenRectangle.empty();
    private float yaw = 36, pitch = 26;
    private boolean rotating;

    ElectrolysisScene(Screen previous) {
        super(Component.translatable("jei.veilmatics.scene.setup"));
        this.previous = previous;
    }

    @SubscribeEvent
    public static void registerRenderer(RegisterPictureInPictureRenderersEvent event) {
        event.register(State.class, Renderer::new);
    }

    @Override
    protected void init() {
        int stageWidth = Math.min(width - 24, 352);
        area = new ScreenRectangle((width - stageWidth) / 2, 30, stageWidth, Math.max(1, height - 82));
        int x = width / 2;
        addRenderableWidget(Button.builder(Component.literal("↶"), button -> rotate(-45, 0))
                .bounds(x - 91, height - 24, 20, 18).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, button -> onClose())
                .bounds(x - 64, height - 24, 128, 18).build());
        addRenderableWidget(Button.builder(Component.literal("↷"), button -> rotate(45, 0))
                .bounds(x + 71, height - 24, 20, 18).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        g.fill(0, 0, width, height, 0xFF101D29);
        g.fill(area.left(), area.top(), area.right(), area.bottom(), 0xFF1C3342);
        g.centeredText(font, getTitle(), width / 2, 11, 0xFFE7EFF2);
        g.submitPictureInPictureRenderState(new State(area, yaw, pitch));
        g.centeredText(font, Component.translatable("jei.veilmatics.scene.drag"), width / 2, height - 42, 0xFFC7D7DD);
        super.extractRenderState(g);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0 && area.containsPoint((int) event.x(), (int) event.y())) {
            rotating = true;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double x, double y) {
        if (rotating && event.button() == 0) {
            rotate((float) x * 0.7F, (float) y * 0.7F);
            return true;
        }
        return super.mouseDragged(event, x, y);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == 0 && rotating) {
            rotating = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    private void rotate(float dx, float dy) {
        yaw = (yaw + dx) % 360;
        pitch = Math.clamp(pitch + dy, -25, 70);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { Minecraft.getInstance().gui.setScreen(previous); }

    private record State(ScreenRectangle frame, float yaw, float pitch) implements PictureInPictureRenderState {
        @Override public int x0() { return frame.left(); }
        @Override public int x1() { return frame.right(); }
        @Override public int y0() { return frame.top(); }
        @Override public int y1() { return frame.bottom(); }
        @Override public float scale() { return 1; }
        @Override public ScreenRectangle scissorArea() { return frame; }
        @Override public ScreenRectangle bounds() { return frame; }
    }

    private static final class Renderer extends PictureInPictureRenderer<State> {
        private static final Identifier WATER = Identifier.withDefaultNamespace("textures/block/water_still.png");
        private static final float[][] WATER_FACES = {
                {0, 1, 0,   0, 1, 1,   1, 1, 1,   1, 1, 0},
                {0, 0, 0,   0, 1, 0,   1, 1, 0,   1, 0, 0},
                {1, 0, 1,   1, 1, 1,   0, 1, 1,   0, 0, 1},
                {0, 0, 1,   0, 1, 1,   0, 1, 0,   0, 0, 0},
                {1, 0, 0,   1, 1, 0,   1, 1, 1,   1, 0, 1}
        };
        private static final float[][] NORMALS = {{0,1,0}, {0,0,-1}, {0,0,1}, {-1,0,0}, {1,0,0}};

        @Override public Class<State> getRenderStateClass() { return State.class; }
        @Override protected String getTextureLabel() { return "Veilmatics electrolysis setup"; }
        @Override protected float getTranslateY(int textureHeight, int guiScale) { return textureHeight / 2F; }

        @Override
        protected void renderToTexture(State state, PoseStack pose, SubmitNodeCollector out) {
            float size = Math.min(state.frame.width(), state.frame.height()) * 0.19F;
            pose.scale(size, -size, size);
            pose.rotateDegrees(Axis.XP, state.pitch);
            pose.rotateDegrees(Axis.YP, state.yaw);
            pose.translate(-0.5F, -0.5F, -0.5F);
            var barrel = Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP);
            block(pose, out, ContentRegistry.ELECTROLYSIS_CELL.get().defaultBlockState(), 0, 0, 0);
            block(pose, out, barrel, 0, 1, 0);
            block(pose, out, barrel, 0, 0, 1);
            block(pose, out, barrel, 0, 0, -1);
            block(pose, out, barrel, 1, 0, 0);
            block(pose, out, ContentRegistry.POWER_CABLE.get().defaultBlockState()
                    .setValue(BlockStateProperties.EAST, true), -1, 0, 0);
            water(pose, out);
        }

        private static void block(PoseStack pose, SubmitNodeCollector out, BlockState block, int x, int y, int z) {
            pose.pushPose();
            pose.translate(x, y, z);
            var model = new BlockModelRenderState();
            Minecraft.getInstance().getBlockModelResolver().update(model, block, BlockDisplayContext.create());
            model.submit(pose, out, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }

        private static void water(PoseStack pose, SubmitNodeCollector out) {
            pose.pushPose();
            pose.translate(0, -1F, 0);
            out.submitCustomGeometry(pose, RenderTypes.entityTranslucent(WATER), (transform, buffer) -> {
                for (int f = 0; f < WATER_FACES.length; f++) {
                    float[] face = WATER_FACES[f], normal = NORMALS[f];
                    for (int i = 0; i < 4; i++) {
                        buffer.addVertex(transform, face[3*i], face[3*i + 1] * .94F, face[3*i + 2])
                                .setColor(0xCE3788D3)
                                .setUv(i < 2 ? 0F : 1F, i == 0 || i == 3 ? 0F : 1F / 32F)
                                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT)
                                .setNormal(transform, normal[0], normal[1], normal[2]);
                    }
                }
            });
            pose.popPose();
        }
    }
}
