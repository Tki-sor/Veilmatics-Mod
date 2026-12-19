package io.github.tki_sor.veilmatics.client.jei;

import io.github.tki_sor.veilmatics.client.planner.ProductionPlanner;
import io.github.tki_sor.veilmatics.client.processscene.ProcessSceneScreen;
import io.github.tki_sor.veilmatics.client.processscene.MetalworkBench;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.buttons.IButtonState;
import mezz.jei.api.gui.buttons.IIconButtonController;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.inputs.IJeiUserInput;
import mezz.jei.api.recipe.advanced.IRecipeButtonControllerFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

/// Let JEI assign rail space, including on narrow screens, rather than capturing
/// mouse events in a second overlay. Only the actual, currently visible trial
/// travels with an instrument request.
enum ProcessTool implements IRecipeButtonControllerFactory, IDrawable {
    PLAN("plan"), SCENE("scene");

    private final String key;

    ProcessTool(String key) {
        this.key = "desk." + key;
    }

    @Override
    public <T> @Nullable IIconButtonController createButtonController(IRecipeLayoutDrawable<T> layout) {
        var plate = MachineRecipeCategory.plate(layout);
        if (plate == null) return null;
        if (this == PLAN) ProcessJournal.revisit(plate);
        var id = plate.recipe.id();
        boolean allowed = this == PLAN ? ProductionPlanner.supports(id) : ProcessSceneScreen.supports(id) || MetalworkBench.supports(id);
        return allowed ? new Instrument(this, plate) : null;
    }

    private record Instrument(ProcessTool tool, ProcessPlate plate) implements IIconButtonController {
        @Override public void initState(IButtonState state) { state.setIcon(tool); }
        @Override public void getTooltips(ITooltipBuilder tip) { tip.add(MachineRecipe.text(tool.key)); }

        @Override public boolean onPress(IJeiUserInput input) {
            var mc = Minecraft.getInstance();
            var parent = mc.gui.screen();
            if (parent == null || mc.level == null) return false;
            if (input.isSimulate()) return true;
            var id = plate.recipe.id();
            if (tool == SCENE && MetalworkBench.supports(id)) mc.gui.setScreen(MetalworkBench.create(parent,id));
            else if (tool == SCENE) ProcessSceneScreen.open(parent, id, plate.upgraded(), plate.loadPercent(),
                    plate.supplies(), plate.focusStep());
            else if (plate instanceof CoolingPlate jacket)
                ProductionPlanner.openCooling(parent, jacket.duty());
            else if (plate instanceof SurgePlate tank) ProductionPlanner.openReserve(parent, tank.floorBuckets());
            else ProductionPlanner.open(parent, id, plate.upgraded(), plate.loadPercent());
            return true;
        }
    }

    @Override public int getWidth() { return 11; }
    @Override public int getHeight() { return 11; }

    @Override public void draw(GuiGraphicsExtractor g, int x, int y) {
        if (this == PLAN) {
            g.fill(x, y + 9, x + 11, y + 11, 0xFF27202A);
            for (int i = 0; i < 3; i++) {
                int left = x + 4 * i, top = y + 6 - 3 * i;
                g.fill(left, top, left + 3, y + 10, 0xFF252531);
                g.fill(left, top + 1, left + 2, y + 9, 0xFFBA683A);
                g.fill(left, top, left + 3, top + 1, 0xFFFFD080);
            }
        } else {
            for (int i = 0; i < 5; i++) {
                int left = x + i, right = x + 10 - i, top = y + 2 - i / 2;
                g.fill(left, top, left + 1, top + 7 + i, 0xFF17323E);
                g.fill(right, top, right + 1, top + 7 + i, 0xFF17323E);
                if (i != 0) {
                    if (i > 1) g.fill(left, top + 1, left + 1, y + 2 + i / 2, 0xFFC7F8DD);
                    if (i > 1) g.fill(right, top + 1, right + 1, y + 2 + i / 2, 0xFFC7F8DD);
                    g.fill(left, y + 3 + i / 2, left + 1, y + 8 + i / 2, 0xFF57B9B3);
                    g.fill(right, y + 3 + i / 2, right + 1, y + 8 + i / 2, 0xFF31818C);
                }
            }
            g.fill(x + 5, y, x + 6, y + 11, 0xFF17323E);
            g.fill(x + 5, y + 1, x + 6, y + 4, 0xFFC7F8DD);
        }
    }
}
