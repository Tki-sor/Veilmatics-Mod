package io.github.tki_sor.veilmatics.client.jei;

import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;
import static mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// A cutaway of the work surface. The block render and the square JEI slots are native items.
final class MachineSchematic {
    static final int WIDTH = 178, HEIGHT = 128;
    private static final int BLACK = 0xFF0D1924, STEEL = 0xFF132838, PLATE = 0xFF1B3547;
    private static final int GRID = 0xFF244252, INK = 0xFFE7F3F5, PALE = 0xFFB5CED5;
    private static final int COPPER = 0xFFD79463, TEAL = 0xFF77D9CE, SILVER = 0xFFCBB6E3;
    private static final Identifier COPPER_TEXTURE = texture("workshop_copper");
    private static final Identifier STEEL_TEXTURE = texture("workshop_steel");
    private static final Identifier BOILER_FRONT = texture("steam_generator_front");
    private static final Identifier FULL_HEAT_BRIDGE = texture("heat_bridge_top_4");

    private final MachineRecipe.Machine machine;
    private final ItemStack machineItem;

    MachineSchematic(MachineRecipe.Machine machine) {
        this.machine = machine;
        this.machineItem = new ItemStack(machine.blockItem());
    }

    static boolean supports(MachineRecipe.Machine machine) {
        return switch (machine) {
            case ELECTROLYSIS, PRESS, ASSEMBLY, ALLOYING, WASHING, STEAM_POWER -> true;
            default -> false;
        };
    }

    int height() {
        return switch (machine) {
            case WASHING -> 143;
            case ALLOYING, STEAM_POWER -> 136;
            default -> HEIGHT;
        };
    }

    private int detailY() {
        return height() - 32;
    }

    private static Identifier texture(String path) {
        return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "textures/block/" + path + ".png");
    }

    record Socket(MachineRecipe.Stack stack, RecipeIngredientRole role, int x, int y) {}

    List<Socket> sockets(MachineRecipe recipe) {
        var sockets = new ArrayList<Socket>(6);
        if (machine == MachineRecipe.Machine.STEAM_POWER) {
            for (var input : recipe.inputs()) sockets.add(input.port() == MachineRecipe.Port.TOP
                    ? new Socket(input, INPUT, 80, 35) : new Socket(input, INPUT, 16, 49));
            for (var output : recipe.outputs()) sockets.add(new Socket(output, OUTPUT, 16, 74));
            return sockets;
        }
        if (machine == MachineRecipe.Machine.WASHING) {
            int width = recipe.inputs().size();
            for (int i = 0; i < width; i++)
                sockets.add(new Socket(recipe.inputs().get(i), INPUT, width == 1 ? 81 : 65 + 32 * i, 33));
            for (var output : recipe.outputs()) sockets.add(new Socket(output, OUTPUT, 81, 87));
            return sockets;
        }
        boolean singleRow = machine == MachineRecipe.Machine.PRESS
                || machine == MachineRecipe.Machine.ALLOYING && recipe.outputs().size() == 1;
        long topCount = recipe.inputs().stream().filter(item -> item.port() == MachineRecipe.Port.TOP).count();
        int topIndex = 0;
        for (var input : recipe.inputs()) {
            sockets.add(switch (input.port()) {
                case TOP -> topCount > 1 ? new Socket(input, INPUT, 40 + 21 * topIndex, topIndex++ == 0 ? 34 : 32)
                        : new Socket(input, INPUT, 43, 33);
                case LEFT -> new Socket(input, INPUT, 13, 34);
                case BOTTOM -> new Socket(input, INPUT, 40, 76);
                default -> new Socket(input, INPUT, 17, singleRow ? 53 : 62);
            });
        }
        for (int i = 0; i < recipe.outputs().size(); i++) {
            var output = recipe.outputs().get(i);
            sockets.add(new Socket(output, OUTPUT, 142, singleRow ? 53 : i == 0 ? 45 : 73));
        }
        for (var kept : recipe.kept()) sockets.add(kept.port() == MachineRecipe.Port.BOTTOM
                ? new Socket(kept, CRAFTING_STATION, 108, 77) : new Socket(kept, CRAFTING_STATION, 113, 32));
        return sockets;
    }

    static IDrawable well(RecipeIngredientRole role) {
        return switch (role) {
            case OUTPUT -> OUTPUT_WELL;
            case CRAFTING_STATION -> RETAINED_WELL;
            default -> INPUT_WELL;
        };
    }

    private static final IDrawable INPUT_WELL = new Well(COPPER);
    private static final IDrawable OUTPUT_WELL = new Well(TEAL);
    private static final IDrawable RETAINED_WELL = new Well(SILVER);

    private record Well(int rim) implements IDrawable {
        @Override public int getWidth() { return 18; }
        @Override public int getHeight() { return 18; }

        @Override
        public void draw(GuiGraphicsExtractor g, int x, int y) {
            g.fill(x, y, x + 18, y + 18, BLACK);
            g.fill(x, y, x + 18, y + 1, rim);
            g.fill(x, y, x + 1, y + 16, rim);
            g.fill(x + 4, y + 17, x + 18, y + 18, 0xFF3D5260);
            g.fill(x + 17, y + 4, x + 18, y + 18, 0xFF3D5260);
        }
    }

    void draw(MachineRecipe recipe, GuiGraphicsExtractor g) {
        Font font = Minecraft.getInstance().font;
        drawPlate(g);
        g.text(font, recipe.title(), 13, 7, INK, false);

        var sockets = sockets(recipe);
        if (machine == MachineRecipe.Machine.WASHING) {
            washDiagram(g, sockets);
            drawWater(g, 8, detailY() + 1);
        } else if (machine == MachineRecipe.Machine.STEAM_POWER) {
            boilerDiagram(g, font, sockets);
            drawPulse(g, 8, detailY() + 1);
        } else {
            workshopDiagram(g, font, recipe, sockets);
        }
        for (var socket : sockets) label(g, font, socket);

        var lines = noteLines(font, recipe);
        int visible = visibleNotes(font);
        for (int i = 0; i < Math.min(visible, lines.size()); i++)
            g.text(font, lines.get(i), 20, detailY() + i * (font.lineHeight + 1), INK, false);
        if (lines.size() > visible) g.text(font, "…", WIDTH - 11, height() - 10, PALE, false);
    }

    private void workshopDiagram(GuiGraphicsExtractor g, Font font, MachineRecipe recipe, List<Socket> sockets) {
        boolean cell = machine == MachineRecipe.Machine.ELECTROLYSIS;
        boolean press = machine == MachineRecipe.Machine.PRESS;
        boolean assembly = machine == MachineRecipe.Machine.ASSEMBLY;
        boolean isolatedCell = assembly && recipe.inputs().stream()
                .anyMatch(socket -> socket.port() == MachineRecipe.Port.LEFT);
        for (var socket : sockets) connect(g, socket);
        if (cell || assembly && !isolatedCell || machine == MachineRecipe.Machine.ALLOYING
                && recipe.id().getPath().endsWith("/electric_heat")) {
            var lead = cell ? MachineRecipe.Port.LEFT.label() : MachineRecipe.text("port.side");
            g.text(font, lead, 82 - font.width(lead), 26, PALE, false);
            g.fill(88, 33, 89, 47, 0xFF846848);
            drawPulse(g, 85, 26);
        } else if (press) {
            var side = MachineRecipe.text("port.side");
            g.text(font, side, 82 - font.width(side), 29, PALE, false);
            drawShaft(g, 85, 29);
            vert(g, 88, 35, 47, COPPER);
        }
        drawMachine(g, 68, assembly ? 42 : 38, 2.5F);
        if (cell) {
            drawWater(g, 86, 80);
            drawPulse(g, 8, detailY() + 1);
        } else if (press) {
            drawShaft(g, 8, detailY() + 1);
            if (recipe.inputs().stream().anyMatch(input -> input.alternatives().contains(Items.RAW_IRON))) {
                // The bridge is on the other side from the shown shaft.
                vert(g, 89, 75, 80, 0xFFFFBC70);
                g.blit(GuiPipeline.TEXTURED, FULL_HEAT_BRIDGE, 82, 79, 0, 4, 16, 10, 16, 16);
            }
        } else {
            strip(g, COPPER_TEXTURE, 8, detailY() + 1, 6, 5);
        }
    }

    private void boilerDiagram(GuiGraphicsExtractor g, Font font, List<Socket> sockets) {
        final int tank = 0xFF76B6D3, brass = 0xFFDDA56A;
        // Both bucket wells belong to the same rear tank. Opposed arrows show the exchange.
        g.fill(10, 45, 39, 94, BLACK);
        g.fill(11, 46, 38, 93, 0xFF203944);
        g.fill(11, 47, 12, 92, tank);
        strip(g, STEEL_TEXTURE, 12, 92, 16, 2);
        var rear = MachineRecipe.Port.REAR.label();
        g.text(font, rear, 24 - font.width(rear) / 2, 35, PALE, false);

        for (var socket : sockets) {
            int y = socket.y + 8;
            if (socket.stack.port() == MachineRecipe.Port.TOP) {
                vert(g, socket.x + 8, socket.y + 16, 59, COPPER);
                downArrow(g, socket.x + 8, 57, COPPER);
            } else if (socket.role == INPUT) {
                horiz(g, socket.x + 16, 69, y, tank);
                arrow(g, 69, y, tank);
            } else {
                horiz(g, 33, 72, y, TEAL);
                vert(g, 72, 73, y, TEAL);
                leftArrow(g, 33, y, TEAL);
            }
        }

        var front = MachineRecipe.Port.FRONT.label();
        var pulses = MachineRecipe.text("steam.output", SteamGeneratorBlock.PULSES_PER_BATCH);
        g.text(font, front, 145 - font.width(front) / 2, 50, PALE, false);
        g.text(font, pulses, 145 - font.width(pulses) / 2, 74, INK, false);
        horiz(g, 110, 139, 64, brass);
        arrow(g, 139, 64, brass);
        g.fill(142, 59, 151, 69, BLACK);
        drawPulse(g, 143, 60);

        strip(g, BOILER_FRONT, 69, 91, 16, 5);
        strip(g, BOILER_FRONT, 85, 91, 16, 5);
        strip(g, BOILER_FRONT, 101, 91, 16, 5);
        drawMachine(g, 64, 45, 3.1F);
    }

    private void washDiagram(GuiGraphicsExtractor g, List<Socket> sockets) {
        for (var socket : sockets) {
            int x = socket.x + 8;
            if (socket.role == INPUT) {
                vert(g, x, socket.y + 16, 52, COPPER);
                horiz(g, Math.min(x, 89), Math.max(x, 89), 52, COPPER);
            }
        }
        vert(g, 89, 52, 58, COPPER);
        downArrow(g, 89, 55, COPPER);
        vert(g, 89, 73, 86, TEAL);
        downArrow(g, 89, 85, TEAL);
        // The side flow washes material in the pan; its icon is not a recipe slot.
        drawWater(g, 122, 63);
        horiz(g, 103, 121, 67, 0xFF63ADCC);
        drawMachine(g, 73, 53, 2.0F);
    }

    private void drawMachine(GuiGraphicsExtractor g, int x, int y, float scale) {
        // Actual Veilmatics block model, not a substitute machine icon or a clickable fake slot.
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale);
        g.item(machineItem, 0, 0);
        g.pose().popMatrix();
    }

    private void drawPlate(GuiGraphicsExtractor g) {
        g.fill(0, 0, WIDTH, height(), BLACK);
        g.fill(2, 2, WIDTH - 2, height() - 2, STEEL);
        g.fill(3, 3, WIDTH - 3, 20, PLATE);
        strip(g, COPPER_TEXTURE, 3, 3, 6, 16);
        strip(g, COPPER_TEXTURE, WIDTH - 20, 3, 16, 3);
        g.fill(3, 21, WIDTH - 3, 22, 0xFF405969);
        // A work mark behind the machine, not a grid over the whole card.
        for (int x = 66; x <= 114; x += 8) g.fill(x, 29, x + 1, 86, GRID);
        for (int y = 29; y <= 86; y += 8) g.fill(66, y, 115, y + 1, GRID);
        if (machine != MachineRecipe.Machine.WASHING && machine != MachineRecipe.Machine.STEAM_POWER) {
            strip(g, STEEL_TEXTURE, 68, 84, 16, 4);
            strip(g, COPPER_TEXTURE, 84, 84, 16, 4);
            strip(g, STEEL_TEXTURE, 100, 84, 16, 4);
        }
        int footer = detailY() - 6;
        g.fill(3, footer, WIDTH - 3, height() - 2, BLACK);
        g.fill(3, footer, WIDTH - 3, footer + 1, 0xFF5B4E41);
        strip(g, COPPER_TEXTURE, 3, height() - 4, 16, 2);
        strip(g, COPPER_TEXTURE, WIDTH - 19, height() - 4, 16, 2);
    }

    private static void strip(GuiGraphicsExtractor g, Identifier texture, int x, int y, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, texture, x, y, 0, 0, w, h, 16, 16);
    }

    private static void connect(GuiGraphicsExtractor g, Socket socket) {
        int y = socket.y + 8;
        if (socket.role == CRAFTING_STATION) {
            // Dashed bracket: the permanent insert does not travel along the input line.
            if (socket.stack.port() == MachineRecipe.Port.BOTTOM) {
                for (int i = 0; i < 3; i++) g.fill(99 + i * 3, 85, 101 + i * 3, 86, SILVER);
            } else {
                for (int i = 0; i < 3; i++) g.fill(109 + i * 3, 50, 111 + i * 3, 51, SILVER);
                g.fill(120, 47, 121, 51, SILVER);
            }
        } else if (socket.role == INPUT) {
            switch (socket.stack.port()) {
                case TOP -> {
                    int x = socket.x + 8;
                    vert(g, x, socket.y + 16, 53, COPPER);
                    horiz(g, x, 72, 53, COPPER);
                    arrow(g, 70, 53, COPPER);
                }
                case LEFT -> {
                    // Go around the rear port caption, not through it.
                    horiz(g, socket.x + 16, 34, y, COPPER);
                    vert(g, 34, y, 59, COPPER);
                    horiz(g, 34, 71, 59, COPPER);
                    arrow(g, 69, 59, COPPER);
                }
                case BOTTOM -> {
                    horiz(g, socket.x + 16, 84, y, COPPER);
                    arrow(g, 82, y, COPPER);
                }
                default -> {
                    horiz(g, 32, 69, y, COPPER);
                    arrow(g, 67, y, COPPER);
                }
            }
        } else if (socket.stack.port() == MachineRecipe.Port.RIGHT || socket.stack.port() == MachineRecipe.Port.BOTTOM) {
            int start = socket.stack.port() == MachineRecipe.Port.BOTTOM ? 74 : 68;
            horiz(g, 107, 128, start, TEAL);
            vert(g, 128, start, y, TEAL);
            horiz(g, 128, 141, y, TEAL);
            arrow(g, 140, y, TEAL);
        } else {
            horiz(g, 104, 141, y, TEAL);
            arrow(g, 140, y, TEAL);
        }
    }

    private static void horiz(GuiGraphicsExtractor g, int start, int end, int y, int color) {
        g.fill(start, y - 1, end + 1, y + 2, BLACK);
        g.fill(start, y, end + 1, y + 1, color);
    }

    private static void vert(GuiGraphicsExtractor g, int x, int start, int end, int color) {
        g.fill(x - 1, start, x + 2, end + 1, BLACK);
        g.fill(x, start, x + 1, end + 1, color);
    }

    private static void arrow(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x - 5, y - 2, x - 4, y + 3, color);
        g.fill(x - 4, y - 1, x - 2, y + 2, color);
        g.fill(x - 2, y, x + 1, y + 1, color);
    }

    private static void leftArrow(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x + 4, y - 2, x + 5, y + 3, color);
        g.fill(x + 2, y - 1, x + 4, y + 2, color);
        g.fill(x, y, x + 2, y + 1, color);
    }

    private static void downArrow(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x - 2, y - 4, x + 3, y - 3, color);
        g.fill(x - 1, y - 3, x + 2, y - 1, color);
        g.fill(x, y - 1, x + 1, y + 1, color);
    }

    private void label(GuiGraphicsExtractor g, Font font, Socket socket) {
        if (machine == MachineRecipe.Machine.STEAM_POWER && socket.stack.port() == MachineRecipe.Port.REAR) return;
        var caption = socket.role == CRAFTING_STATION
                ? MachineRecipe.text("insert", socket.stack.port().label()) : socket.stack.port().label();
        int x = socket.x + (16 - font.width(caption)) / 2;
        int y = socket.y - 11;
        if (machine == MachineRecipe.Machine.WASHING && socket.role == OUTPUT) {
            x = socket.x + 20;
            y = socket.y + 4;
        } else if (socket.role == INPUT && socket.stack.port() == MachineRecipe.Port.BOTTOM) {
            x = socket.x - font.width(caption) - 4;
            y = socket.y + 4;
        } else if (socket.role == CRAFTING_STATION && socket.stack.port() == MachineRecipe.Port.BOTTOM) {
            y = socket.y - 13;
        }
        int color = socket.role == OUTPUT ? TEAL : socket.role == CRAFTING_STATION ? SILVER : COPPER;
        g.text(font, caption, x, y, color, false);
    }

    private static void drawWater(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x + 3, y, x + 4, y + 2, 0xFF73CDEB);
        g.fill(x + 2, y + 2, x + 5, y + 3, 0xFF73CDEB);
        g.fill(x + 1, y + 3, x + 6, y + 6, 0xFF4594C2);
        g.fill(x + 2, y + 6, x + 5, y + 7, 0xFF4594C2);
        g.fill(x + 2, y + 3, x + 3, y + 5, INK);
    }

    private static void drawPulse(GuiGraphicsExtractor g, int x, int y) {
        int contact = 0xFFFFC576;
        g.fill(x + 4, y, x + 6, y + 2, contact);
        g.fill(x + 3, y + 2, x + 5, y + 3, contact);
        g.fill(x + 2, y + 3, x + 6, y + 4, contact);
        g.fill(x + 3, y + 4, x + 5, y + 5, contact);
        g.fill(x + 2, y + 5, x + 4, y + 7, contact);
    }

    private static void drawShaft(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x + 2, y, x + 5, y + 7, COPPER);
        g.fill(x, y + 2, x + 7, y + 5, COPPER);
        g.fill(x + 1, y + 1, x + 6, y + 6, COPPER);
        g.fill(x + 2, y + 2, x + 5, y + 5, BLACK);
    }

    boolean hasMoreNotes(MachineRecipe recipe, double y) {
        Font font = Minecraft.getInstance().font;
        return y >= detailY() - 4 && noteLines(font, recipe).size() > visibleNotes(font);
    }

    private int visibleNotes(Font font) {
        return (height() - detailY() - 2) / (font.lineHeight + 1);
    }

    private List<FormattedCharSequence> noteLines(Font font, MachineRecipe recipe) {
        int available = machine == MachineRecipe.Machine.ELECTROLYSIS ? 80 : WIDTH - 26;
        return recipe.conditions().stream().flatMap(line -> font.split(line, available).stream()).toList();
    }
}
