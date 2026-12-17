package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

/// A broad cool pool of light on the sweep behind the machine. The falloff
/// is sampled once. It needs neither a generated texture nor another pass.
record ResearchBackdrop(Matrix3x2fc pose, ScreenRectangle bounds,
                        ScreenRectangle scissorArea) implements GuiElementRenderState {
    private static final int X = 10, Y = 6;
    private static final int[] TONES = tones();

    private static int[] tones() {
        int[] grid = new int[(X + 1) * (Y + 1)];
        for (int j = 0; j <= Y; j++) for (int i = 0; i <= X; i++) {
            double x = i * 1.0 / X - .49, y = j * 1.0 / Y - .42;
            double v = Math.exp(-10 * x * x - 5 * y * y);
            double low = (double) j / Y;
            int r = (int) (12 + low * 7 + 18 * v);
            int g = (int) (30 + low * 9 + 30 * v);
            int b = (int) (40 + low * 8 + 31 * v);
            grid[j * (X + 1) + i] = 0xff000000 | r << 16 | g << 8 | b;
        }
        return grid;
    }

    static void draw(GuiGraphicsExtractor g, ScreenRectangle area) {
        g.submitGuiElementRenderState(new ResearchBackdrop(new Matrix3x2f(g.pose()), area, area));
    }

    @Override public GuiPipeline pipeline() { return GuiPipeline.DEFAULT; }
    @Override public TextureSetup textureSetup() { return TextureSetup.noTexture(); }

    @Override public void buildVertices(VertexConsumer out) {
        for (int j = 0; j < Y; j++) for (int i = 0; i < X; i++) {
            point(out, i, j);
            point(out, i, j + 1);
            point(out, i + 1, j + 1);
            point(out, i + 1, j);
        }
    }

    private void point(VertexConsumer out, int i, int j) {
        out.addVertexWith2DPose(pose, bounds.left() + (float) bounds.width() * i / X,
                bounds.top() + (float) bounds.height() * j / Y).setColor(TONES[j * (X + 1) + i]);
    }
}
