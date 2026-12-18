package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import static io.github.tki_sor.veilmatics.client.WorkshopDock.Tool;

/** Original pixel silhouettes on a 13 × 13 grid. A contiguous run is one GUI quad. */
final class WorkshopGlyph {
    private WorkshopGlyph() {}

    private static final int[] MODE = {64,224,496,952,1820,3598,7175,3598,1820,952,496,224,64};
    private static final int[] TURN = {0,256,768,2032,4088,1548,774,262,6,12,56,240,0};
    private static final int[] ASSEMBLY={
        0b0000011000000,0b0001100110000,0b0110001001100,0b1101011010110,
        0b1000100100011,0b1000100111101,0b1001100011001,0b1000011110001,
        0b1001100001110,0b1110001001100,0b0110000110000,0b0001111000000,0b0000011000000
    };
    private static final int[] LAYER = {64,224,496,952,796,64,224,952,3598,6147,3598,952,224};
    private static final int[] EXIT = {0,4064,4064,3072,3080,3084,3582,3582,3084,3080,3072,4064,4064};
    private static final int[] PIN = {496,1016,1820,1548,1644,1548,1820,1016,496,224,224,64,64};
    private static final int[] ARCH = {0,0,496,1016,1548,3078,6371,160,160,160,224,0,0};
    private static final int[] BEND = {0,0,28,4088,4092,3100,3080,3072,3072,7680,7680,7680,0};
    private static final int[] SPACING = {0,0,0,0,6243,6243,7167,7167,6243,6243,0,0,0};
    private static final int[] CASE = {
        0b0000111110000,
        0b0001100011000,
        0b0001100011000,
        0b0111111111110,
        0b1100000000011,
        0b1100011100011,
        0b1111111111111,
        0b1100011100011,
        0b1100000000011,
        0b1100000000011,
        0b1100000000011,
        0b0111111111110,
        0
    };
    private static final int[] CHECK = {0,0,3,7,14,28,6200,7280,3808,1984,896,256,0};
    private static final int[] BIN = {496,496,4094,4094,0,1756,1756,1756,1756,1756,1548,2044,1016};

    private static final int[] HAMMER = {
        0b0000110000000,
        0b0001111000000,
        0b0011111100110,
        0b0001111111110,
        0b0000111111100,
        0b0000011111000,
        0b0000111111100,
        0b0001110011110,
        0b0011100001100,
        0b0111000000000,
        0b1110000000000,
        0b1100000000000,
        0
    };
    private static final int[] SWORD = {
        0b0000000000111,
        0b0000000001111,
        0b0000000011111,
        0b0000000111110,
        0b0000001111100,
        0b0000011111000,
        0b0110111110000,
        0b0011111100000,
        0b0001111000000,
        0b0011110000000,
        0b0110011000000,
        0b1110000000000,
        0b1100000000000
    };

    private static final int[] FLIP = {
        0b0000000000000,
        0b0000000011000,
        0b0000000001100,
        0b1111111111110,
        0b1111111111111,
        0b0000000001100,
        0b0000000000000,
        0b0011000000000,
        0b1111111111111,
        0b0111111111111,
        0b0011000000000,
        0b0001100000000,
        0b0000000000000
    };
    private static final int[] LATCH = {
        0b0000111110000,
        0b0001111111000,
        0b0011000001100,
        0b0011000001100,
        0b0011000001100,
        0b0111111111110,
        0b1111111111111,
        0b1111100011111,
        0b1111100011111,
        0b1111110111111,
        0b1111110111111,
        0b1111111111111,
        0b0111111111110
    };

    static void draw(GuiGraphicsExtractor g, Tool tool, int x, int y, int ink) {
        if ((tool == Tool.LESS || tool == Tool.MORE) && WorkshopPlan.loom()) {
            for (int i = -4; i <= 4; i++) {
                int u = x + 5 + (tool == Tool.LESS ? 1 : -1) * (Math.abs(i) - 2);
                g.fill(u, y+6+i, u+3, y+7+i, ink);
            }
            return;
        }
        int[] rows = switch (tool) {
            case STANCE -> WorkshopMode.combat() ? SWORD : HAMMER;
            case ASSEMBLY -> ASSEMBLY;
            case MODE -> MODE;
            case BACK -> TURN;
            case UP, DOWN -> LAYER;
            case EXIT -> EXIT;
            case PIN -> PIN;
            case BEND -> WorkshopPlan.bridgeKey() ? ARCH : BEND;
            case MORE, LESS -> SPACING;
            case FLIP -> FLIP;
            case LATCH -> LATCH;
            case BUILD -> WorkshopPlan.trayAmount() > 0 ? CASE : CHECK;
            case CANCEL -> BIN;
            default -> throw new IllegalArgumentException(tool.name());
        };
        for (int i = 0; i < 13; i++) {
            int bits = rows[tool == Tool.DOWN ? 12-i : i];
            if (tool == Tool.LESS && i != 6 && i != 7) bits &= ~96;
            if (rows == BEND && !WorkshopPlan.xFirst())
                bits = Integer.reverse(bits) >>> 19;
            while (bits != 0) {
                int end = 13-Integer.numberOfTrailingZeros(bits);
                bits |= bits-1;
                int start = 13-Integer.numberOfTrailingZeros(~bits);
                g.fill(x+start,y+i,x+end,y+i+1,ink);
                bits &= bits+1;
            }
        }
    }
}
