package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.world.item.ItemStack;

import java.util.Objects;

/// Orbit and playback belong to one detail pane, independently of the research map.
public final class ResearchPreview {
    private ResearchScene scene;
    private String technology;
    private float yaw, pitch, zoom, target;
    private long last;
    private float ticks;

    public void render(GuiGraphicsExtractor g, String techId, ItemStack item,
                       int x, int y, int w, int h, float partialTick) {
        if (w < 2 || h < 2 || item.isEmpty()) return;
        if (scene == null || !Objects.equals(technology, techId) || !scene.displays(item)) {
            scene = new ResearchScene(techId, item);
            technology = techId;
            ticks = scene.keyframe();
            last = System.nanoTime();
            reset();
        }
        long now = System.nanoTime();
        float dt = Math.clamp((now - last) * 1e-9f, 0, .2f);
        last = now;
        boolean reduced = WorkshopMotion.reduced();
        if (!reduced) ticks += 20 * dt;
        zoom += (target - zoom) * (reduced ? 1 : (float) -Math.expm1(-18 * dt));
        float scale = scene.layout().fit(w, h, yaw, pitch) * zoom;
        var subject = scene;
        float time = ticks;
        g.submitPictureInPictureRenderState(new BenchRenderer.View(new ScreenRectangle(x, y, w, h),
                yaw, pitch, scale, canvas -> subject.draw(canvas, time)));
    }

    public boolean drag(double dx, double dy) {
        if (scene == null) return false;
        yaw = (float) ((yaw + dx * .94) % 360);
        pitch = (float) Math.clamp(pitch + dy * .82, -72, 86);
        return true;
    }

    public void zoom(double scroll) {
        if (scene != null) target = (float) Math.clamp(target * Math.exp(.15 * scroll), .55, 2.85);
    }

    public void reset() {
        if (scene == null) return;
        yaw = scene.layout().yaw();
        pitch = scene.layout().pitch();
        zoom = target = 1;
    }
}
