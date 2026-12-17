package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.world.item.ItemStack;

import java.util.Objects;

/// Orbit and playback belong to one detail pane, independently of the research map.
public final class ResearchPreview {
    private ResearchScene scene;
    private String technology, choiceFor;
    private ItemStack choice = ItemStack.EMPTY;
    private boolean explicit;
    private float enter;
    private float yaw, pitch, zoom, target;
    private long last;
    private float ticks;

    /// Keep a choice local to this chart. Returning from JEI reuses this
    /// object, including the orbit and the precise instant in the operation.
    public void select(String techId, ItemStack stack) {
        if (stack.isEmpty() || selected(techId, stack)) return;
        choiceFor = techId;
        choice = stack.copyWithCount(1);
    }

    public boolean selected(String techId, ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (techId.equals(choiceFor)) return ItemStack.isSameItemSameComponents(choice, stack);
        if (!explicit && techId.equals(technology)) return scene.presents(stack);
        return ItemStack.isSameItemSameComponents(ResearchScene.specimen(techId, ItemStack.EMPTY), stack);
    }

    public void clearSelection() {
        choiceFor = null;
        choice = ItemStack.EMPTY;
    }

    public void render(GuiGraphicsExtractor g, String techId, ItemStack item,
                       int x, int y, int w, int h, float partialTick) {
        if (w < 2 || h < 2 || item.isEmpty()) return;
        boolean chosen = techId.equals(choiceFor);
        var subjectItem = chosen ? choice : item;
        if (scene == null || explicit != chosen || !Objects.equals(technology, techId) || !scene.displays(subjectItem)) {
            boolean switching = scene != null;
            explicit = chosen;
            scene = new ResearchScene(techId, subjectItem, explicit);
            technology = techId;
            ticks = scene.keyframe();
            last = System.nanoTime();
            reset();
            if (switching) enter = 1;
        }
        long now = System.nanoTime();
        float dt = Math.clamp((now - last) * 1e-9f, 0, .2f);
        last = now;
        boolean reduced = WorkshopMotion.reduced();
        if (!reduced) ticks += 20 * dt;
        zoom += (target - zoom) * (reduced ? 1 : (float) -Math.expm1(-18 * dt));
        // Seat the new object, rather than superimposing a second model.
        enter = reduced ? 0 : Math.max(0, enter - dt / .155f);
        float settle = enter * enter * enter;
        float spin = yaw - settle * 4;
        float scale = scene.layout().fit(w, h, spin, pitch) * zoom * (1 - .07f * settle);
        var subject = scene;
        float time = ticks;
        var area = new ScreenRectangle(x, y, w, h);
        ResearchBackdrop.draw(g, area);
        g.submitPictureInPictureRenderState(new BenchRenderer.View(area,
                spin, pitch, scale, canvas -> subject.draw(canvas, time)));
    }

    public boolean drag(double dx, double dy) {
        if (scene == null) return false;
        enter = 0;
        yaw = (float) ((yaw + dx * .94) % 360);
        pitch = (float) Math.clamp(pitch + dy * .82, -72, 86);
        return true;
    }

    public void zoom(double scroll) {
        enter = 0;
        if (scene != null) target = (float) Math.clamp(target * Math.exp(.15 * scroll), .55, 2.85);
    }

    public void reset() {
        if (scene == null) return;
        enter = 0;
        yaw = scene.layout().yaw();
        pitch = scene.layout().pitch();
        zoom = target = 1;
    }
}
