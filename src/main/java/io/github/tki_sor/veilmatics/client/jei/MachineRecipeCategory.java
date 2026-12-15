package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;

import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

final class MachineRecipeCategory implements IRecipeCategory<MachineRecipe> {
    private static final int WIDTH = 160;
    private static final int HEIGHT = 112;
    private static final int LEFT = 7, RIGHT = 112, SLOT_SPACING = 24;
    private static final int FIRST_ROW = 19, KEPT_ROW = 44;
    private static final int TITLE_INK = 0xFF36271F, BODY_INK = 0xFF464038, RULE = 0x51796050;

    private final MachineRecipe.Machine machine;
    private final Component title;
    private final IDrawable icon;
    private final MachineSchematic schematic;

    MachineRecipeCategory(MachineRecipe.Machine machine, IGuiHelper gui) {
        this.machine = machine;
        this.title = new ItemStack(machine.blockItem()).getHoverName();
        this.icon = gui.createDrawableItemLike(machine.blockItem());
        this.schematic = MachineSchematic.supports(machine) ? new MachineSchematic(machine) : null;
    }

    @Override public IRecipeType<MachineRecipe> getRecipeType() { return machine.type; }
    @Override public Component getTitle() { return title; }
    @Override public int getWidth() { return schematic == null ? WIDTH : MachineSchematic.WIDTH; }
    @Override public int getHeight() { return schematic == null ? HEIGHT : schematic.height(); }
    @Override public IDrawable getIcon() { return icon; }
    @Override public Identifier getIdentifier(MachineRecipe recipe) { return recipe.id(); }

    @Override
    public List<Identifier> getSourceRecipeIds(MachineRecipe recipe) {
        // This ID bookmarks an in-code process. It does not name a Minecraft datapack recipe.
        return List.of();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, MachineRecipe recipe, IFocusGroup focuses) {
        if (schematic != null) {
            for (var socket : schematic.sockets(recipe)) {
                var slot = builder.addSlot(socket.role(), socket.x(), socket.y())
                        .setBackground(MachineSchematic.well(socket.role()), -1, -1);
                fillSlot(slot, socket.stack(), socket.role());
            }
            return;
        }
        slots(builder, recipe.inputs(), RecipeIngredientRole.INPUT, centered(LEFT, 3, recipe.inputs()), FIRST_ROW);
        slots(builder, recipe.outputs(), RecipeIngredientRole.OUTPUT, centered(RIGHT, 2, recipe.outputs()), FIRST_ROW);
        // Retained items can be found with U, but are neither consumed nor output.
        slots(builder, recipe.kept(), RecipeIngredientRole.CRAFTING_STATION, LEFT, KEPT_ROW);
    }

    private static int centered(int x, int capacity, List<MachineRecipe.Stack> stacks) {
        return x + Math.max(0, capacity - stacks.size()) * SLOT_SPACING / 2;
    }

    private static void slots(IRecipeLayoutBuilder builder, List<MachineRecipe.Stack> stacks,
                              RecipeIngredientRole role, int x, int y) {
        for (int index = 0; index < stacks.size(); ++index) {
            MachineRecipe.Stack stack = stacks.get(index);
            var slot = builder.addSlot(role, x + SLOT_SPACING * index, y).setStandardSlotBackground();
            fillSlot(slot, stack, role);
        }
    }

    private static void fillSlot(IRecipeSlotBuilder slot, MachineRecipe.Stack stack,
                                 RecipeIngredientRole role) {
        slot.addItemStacks(stack.displayStacks());
        slot.addRichTooltipCallback((view, tip) -> tip.add(text(switch (role) {
            case INPUT -> "slot.input";
            case OUTPUT -> "slot.output";
            default -> "slot.kept";
        }, stack.port().label())));
    }

    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder extras, MachineRecipe recipe, IFocusGroup focuses) {
        if (schematic == null) extras.addRecipeArrowWidget().setPosition(79, FIRST_ROW);
        if (machine == MachineRecipe.Machine.ELECTROLYSIS) {
            extras.addButton(66, 16, () -> {
                var minecraft = Minecraft.getInstance();
                minecraft.gui.setScreen(new ElectrolysisScene(minecraft.gui.screen()));
            }).setMessage(text("scene.setup")).setPosition(105, schematic.height() - 30);
        }
    }

    @Override
    public void draw(MachineRecipe recipe, IRecipeSlotsView slots, GuiGraphicsExtractor graphics, double mouseX,
                     double mouseY) {
        if (schematic != null) {
            schematic.draw(recipe, graphics);
            return;
        }
        Font font = Minecraft.getInstance().font;
        graphics.text(font, recipe.title(), LEFT, 2, TITLE_INK, false);
        if (!recipe.kept().isEmpty())
            graphics.text(font, text("kept"), LEFT + SLOT_SPACING * recipe.kept().size(), KEPT_ROW + 4, BODY_INK, false);

        int y = detailsTop(recipe);
        graphics.fill(LEFT, y - 4, WIDTH - 4, y - 3, RULE);
        var lines = conditionLines(font, recipe);
        int visible = visibleLines(font, recipe);
        for (int i = 0; i < Math.min(visible, lines.size()); ++i) {
            graphics.text(font, lines.get(i), LEFT, y, BODY_INK, false);
            y += font.lineHeight + 1;
        }
        if (lines.size() > visible)
            graphics.text(font, "…", WIDTH - 12, HEIGHT - font.lineHeight, TITLE_INK, false);
    }

    private static int detailsTop(MachineRecipe recipe) {
        return recipe.kept().isEmpty() ? 44 : 69;
    }

    private static int visibleLines(Font font, MachineRecipe recipe) {
        return (HEIGHT - detailsTop(recipe)) / (font.lineHeight + 1);
    }

    private static List<FormattedCharSequence> conditionLines(Font font, MachineRecipe recipe) {
        return recipe.conditions().stream().flatMap(condition -> font.split(condition, WIDTH - 13).stream()).toList();
    }

    @Override
    public void getTooltip(ITooltipBuilder tooltip, MachineRecipe recipe, IRecipeSlotsView slots, double mouseX,
                           double mouseY) {
        if (schematic != null) {
            if (schematic.hasMoreNotes(recipe, mouseY)) tooltip.addAll(recipe.conditions());
            return;
        }
        Font font = Minecraft.getInstance().font;
        if (mouseY >= detailsTop(recipe) - 4 && conditionLines(font, recipe).size() > visibleLines(font, recipe))
            tooltip.addAll(recipe.conditions());
    }
}
