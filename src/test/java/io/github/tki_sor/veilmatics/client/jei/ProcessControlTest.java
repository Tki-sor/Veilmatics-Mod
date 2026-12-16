package io.github.tki_sor.veilmatics.client.jei;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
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
        return fixture("test/bench", true);
    }

    private static ProcessPlate fixture(String path, boolean toggled) {
        var recipe = new MachineRecipe(Identifier.fromNamespaceAndPath("veilmatics", path),
                Component.literal("Bench"), List.of(), List.of(), List.of(), List.of(),
                new ProcessStats(ProcessStats.Power.GRID_IN, 4000, 40, 20), List.of());
        return new ProcessPlate(recipe, toggled ? new ProcessPlate.Modes("regular","fast") : null, new ProcessPlate.Track(10,90,100)) {
            @Override boolean regulator(double x, double y) { return x >= 140 && y >= 60; }
            @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {}
            @Override void describeProcess(ITooltipBuilder tip, double x, double y) {}
        };
    }

    private static void check(boolean pass, String message) {
        if (!pass) throw new AssertionError(message);
    }

    private static void quantities(int left) {
        var page = new WeighPlate(fixture("warehousing/check_rail", true).recipe);
        page.preset(4);
        var tape = page.preview();
        check(tape.frame(ProcessPlate.now() + 900_000).phase() == 1 && tape.paused(),
                "full pan silently emptied while off screen");
        check(page.mouseClicked(18, 80, left) && page.mouseReleased(18, 80, left)
                && tape.setting(0, 0) == 4, "moving the stop destroyed three receipts");
        check(page.mouseClicked(120, 44, left) && page.mouseReleased(120, 44, left)
                && tape.setting(1, 0) == 4 && !tape.paused(), "pan did not collect and restart");
        check(page.mouseClicked(32, 80, left) && page.mouseDragged(144, 82, left, 112, 2)
                && page.mouseReleased(144, 82, left) && tape.setting(0, 0) == 64,
                "last engraved tick cannot be selected");
        check(page.mouseClicked(151, 9, left) && page.mouseReleased(151, 9, left)
                && page.upgraded() && tape.setting(1, 0) == 4,
                "changing the belt revised an earlier receipt");
        check(tape.frame(ProcessPlate.now() + 900_000).phase() == 1 && tape.paused(),
                "an empty crate should end the run");
        check(page.mouseClicked(120, 44, left) && page.mouseReleased(120, 44, left)
                && tape.setting(1, 0) == 64 && tape.paused(), "last pickup refilled the crate");
        check(page.mouseClicked(21, 44, left) && page.mouseReleased(21, 44, left)
                && tape.setting(1, -1) == 0 && !tape.paused(), "refill lost the start control");
    }

    private static void lostRelease(int left) {
        var plate = fixture();
        check(plate.mouseClicked(35,90,left), "seek not armed");
        plate.mouseMoved(-.01,90);  // JEI no longer dispatches a release here.
        check(!plate.mouseDragged(85,90,left,50,0)
                && plate.preview().frame(ProcessPlate.now()).phase() == .25f, "scrub leaked off the left edge");
        check(plate.mouseClicked(150,9,left), "boost not armed");
        plate.mouseMoved(150,-.01);
        check(!plate.mouseReleased(150,9,left) && !plate.upgraded(), "release from another gesture switched mode");
        check(plate.mouseClicked(162,67,left) && plate.adjusting(), "regulator not armed");
        plate.mouseMoved(203.99,121.99);
        check(plate.adjusting(), "regulator lost capture inside page");
        plate.mouseMoved(204,121.99);
        check(!plate.adjusting(), "regulator stuck past right edge");
        check(plate.mouseClicked(162,67,left), "regulator did not rearm");
        plate.mouseMoved(170,122);
        check(!plate.adjusting(), "regulator stuck past bottom edge");
        check(plate.mouseClicked(35,90,left) && !plate.mouseClicked(40,8,left), "title swallowed a press");
        check(!plate.mouseDragged(85,90,left,45,82), "stale press captured a new drag");
    }

    private static void history() {
        var machine = new Object();
        var secondLookup = new Object();
        var base = fixture();
        var later = fixture("test/bench_flux", true);
        var fixed = fixture("test/bench_cell", false);
        var ids = List.of(base.recipe.id(), later.recipe.id(), fixed.recipe.id());
        ProcessJournal.fromMachine(ids, () -> {
            ProcessJournal.turn(machine);
            ProcessJournal.revisit(base);
        });
        check(base.upgraded(), "first page lost the machine speed");
        ProcessJournal.revisit(later);
        ProcessJournal.revisit(fixed);
        check(later.upgraded() && !fixed.upgraded(), "deferred variant speed or fixed gearing");
        later.selectUpgrade(false);
        later.preview().seek(.75, ProcessPlate.now());

        ProcessJournal.turn(secondLookup);
        var fresh = fixture("test/bench_flux", true);
        ProcessJournal.revisit(fresh);
        check(!fresh.upgraded() && !fresh.preview().paused(), "machine preselection leaked into R/U");
        fresh.preview().seek(.25, ProcessPlate.now());
        ProcessJournal.turn(machine);
        var back = fixture("test/bench_flux", true);
        ProcessJournal.revisit(back);
        check(!back.upgraded() && back.preview().frame(ProcessPlate.now()).phase() == .75f,
                "return to machine overwrote a manual trial");
        ProcessJournal.turn(secondLookup);
        var forward = fixture("test/bench_flux", true);
        ProcessJournal.revisit(forward);
        check(forward.preview().frame(ProcessPlate.now()).phase() == .25f, "two lookups shared trials");
        ProcessJournal.close();

        ProcessJournal.fromMachine(ids, () -> {});  // filtered out by JEI
        ProcessJournal.turn(machine);
        var plain = fixture();
        ProcessJournal.revisit(plain);
        check(!plain.upgraded(), "cleared or rejected query leaked into a later search");
        ProcessJournal.close();
    }

    public static void main(String[] args) {
        check(MachineLookup.infusionVariants(0).isEmpty(), "unknown charge mistaken for a production job");
        check(MachineLookup.infusionVariants(MoonInfuserBlock.FILL_CELL).equals(List.of("moonlight_cell")),
                "empty-cell charger offered a steel recipe");
        check(MachineLookup.infusionVariants(MoonInfuserBlock.DRAW_CELL).equals(List.of("cell_steel")),
                "charged-cell exchange offered the empty-cell recipe");
        check(MachineLookup.infusionVariants(MoonInfuserBlock.MAKE_STEEL).equals(List.of("moonlight_steel", "cell_steel")),
                "ambiguous charge source falsely narrowed to a single steel recipe");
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
        lostRelease(left);
        quantities(left);
        history();
        System.out.println("JEI: controls, four edges, late variants, history and rejected lookups verified");
    }
}
