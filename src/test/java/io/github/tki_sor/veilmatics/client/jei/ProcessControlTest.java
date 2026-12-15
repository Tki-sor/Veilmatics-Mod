package io.github.tki_sor.veilmatics.client.jei;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.inputs.IJeiGuiEventListener;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/// A real recipe listener without a world, a registry lookup or a renderer.
/// JEI dispatches the mouse key value, not the old zero-based GLFW index.
public final class ProcessControlTest {
    private ProcessControlTest() {}

    static ProcessPlate fixture() {
        var recipe = new MachineRecipe(Identifier.fromNamespaceAndPath("veilmatics","test/bench"),
                Component.literal("Bench"), List.of(), List.of(), List.of(), List.of(),
                new ProcessStats(ProcessStats.Power.GRID_IN, 4000, 40, 20), List.of());
        return new ProcessPlate(recipe, new ProcessPlate.Modes("regular","fast"), new ProcessPlate.Track(10,90,100)) {
            @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {}
            @Override void describeProcess(ITooltipBuilder tip, double x, double y) {}
        };
    }

    private static void check(boolean pass, String message) {
        if (!pass) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        var plate = fixture();
        IJeiGuiEventListener listener = plate;
        var event = new MouseButtonEvent(150, 9, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT,0));
        check(event.isLeftMouse(), "wrong physical button");
        int left = event.input(), right = InputConstants.MOUSE_BUTTON_RIGHT;
        check(!listener.mouseClicked(150,9,right) && !listener.mouseClicked(150,9,InputConstants.MOUSE_BUTTON_MIDDLE),
                "stole non-primary button");
        check(listener.mouseClicked(150,9,left) && !plate.upgraded(), "press not armed");
        check(listener.mouseReleased(119,9,left) && !plate.upgraded(), "drag out should cancel switching mode");
        check(listener.mouseClicked(150,9,left) && listener.mouseReleased(150,9,left)
                && plate.upgraded(), "upgrade not applied on release");
        check(listener.mouseClicked(35,90,left) && plate.preview().paused(), "scrub did not capture");
        check(!listener.mouseDragged(95,90,right,60,0)
                && plate.preview().frame(ProcessPlate.now()).phase() == .25f, "secondary button advanced time");
        check(listener.mouseDragged(85,90,left,50,0)
                && plate.preview().frame(ProcessPlate.now()).phase() == .75f, "drag missed requested phase");
        check(listener.mouseReleased(60,90,left) && plate.preview().frame(ProcessPlate.now()).phase() == .50f,
                "release missed requested phase");
        check(!listener.mouseDragged(85,90,left,25,0), "capture continued past release");
        check(listener.mouseClicked(190,9,left) && listener.mouseReleased(190,9,left)
                && !plate.preview().paused(), "resume failed");
        System.out.println("JEI: mouse mode, cancel, drag, release and resume verified");
    }
}
