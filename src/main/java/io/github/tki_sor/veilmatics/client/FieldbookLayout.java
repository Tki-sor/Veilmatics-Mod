package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

/// Two aligned floors of the compact cell loop. The assembler is (0,0,0); north is up.
final class FieldbookLayout {
    private static final String[][] FLOORS={
            {".....v<<<<", "....xvx.M^", "...SAoRONo", "...#~#..I.", "....#....."},
            {"..........", "...xxxx...", ".bGxP.P.#.", "...xEn....", "....C....."}
    };
    private static final int OUTLET=0xffffc567, BARREL=0xffbd8956, WATER=0xff3d91dc;

    private FieldbookLayout() {}

    static void draw(GuiGraphicsExtractor g,int floor,int x,int y) {
        String[] rows=FLOORS[floor];
        for (int row=0;row<rows.length;row++) {
            for (int col=0;col<rows[row].length();col++) {
                char c=rows[row].charAt(col);
                int left=x+col*18,top=y+row*18;
                tile(g,c,left,top);
                if (c=='.' || g.mouseX()<left || g.mouseX()>=left+18
                        || g.mouseY()<top || g.mouseY()>=top+18) continue;
                var hint=Component.literal("("+(col-4)+", "+floor+", "+(row-2)+")  ");
                if (barrel(c)) hint.append(Component.translatable("block.minecraft.barrel")).append(" · ");
                hint.append(c=='~' ? Component.translatable("block.minecraft.water") : item(c).getDefaultInstance().getHoverName());
                Direction dir=direction(c);
                if (dir!=null) hint.append(" · ").append(Component.translatable("hud.veilmatics."+dir.getName()));
                g.setTooltipForNextFrame(hint,g.mouseX(),g.mouseY());
                g.outline(left,top,18,18,0xffffffff);
            }
        }
        int key=x+190;
        g.text(Minecraft.getInstance().font,Component.translatable("frontier.veilmatics.layout.compass"),
                key,y+3,0xffecf5ff,false);
        legend(g,key,y+17,'B',"block.minecraft.barrel");
        legend(g,key,y+35,'A',"frontier.veilmatics.layout.front");
        legend(g,key,y+53,'<',"frontier.veilmatics.layout.belt");
        legend(g,key,y+71,'~',"block.minecraft.water");
    }

    private static void legend(GuiGraphicsExtractor g,int x,int y,char c,String label) {
        tile(g,c,x,y);
        g.text(Minecraft.getInstance().font,Component.translatable(label),x+22,y+5,0xffaccbd9,false);
    }

    private static boolean barrel(char c) { return "BSIoOMbPnC".indexOf(c)>=0; }

    private static Direction direction(char c) {
        return switch (c) {
            case '^','N','E' -> Direction.NORTH;
            case 'A','R','G' -> Direction.EAST;
            case 'v' -> Direction.SOUTH;
            case '<' -> Direction.WEST;
            default -> null;
        };
    }

    private static void tile(GuiGraphicsExtractor g,char c,int x,int y) {
        g.fill(x,y,x+17,y+17,c=='.' ? 0xff172e40 : c=='~' ? WATER : 0xff234257);
        if (c=='.' || c=='~') return;
        Direction dir=direction(c);
        if (c=='^' || c=='<' || c=='v') {
            FieldbookDiagrams.arrow(g,x+8,y+8,dir.getStepX(),dir.getStepZ());
            return;
        }
        g.item(item(c).getDefaultInstance(),x+1,y+1);
        if (barrel(c)) g.outline(x,y,18,18,BARREL);
        if (dir==Direction.NORTH) g.fill(x+2,y,x+16,y+2,OUTLET);
        if (dir==Direction.EAST) g.fill(x+16,y+2,x+18,y+16,OUTLET);
    }

    private static Item item(char c) {
        return switch (c) {
            case 'A' -> ARCANE_ASSEMBLER_ITEM.get();
            case 'R' -> MOON_RESONATOR_ITEM.get();
            case 'N' -> MOON_INFUSER_ITEM.get();
            case 'G' -> STEAM_GENERATOR_ITEM.get();
            case 'E' -> ELECTROLYSIS_CELL_ITEM.get();
            case 'x' -> POWER_CABLE_ITEM.get();
            case '^','<','v' -> BELT_ITEM.get();
            case 'S' -> STEEL_PLATE.get();
            case 'I' -> IRON_PLATE.get();
            case 'M' -> MOON_STEEL.get();
            case 'o' -> MOON_CELL.get();
            case 'O' -> CHARGED_MOON_CELL.get();
            case 'P' -> ETCHED_CRYSTAL.get();
            case 'C' -> Items.COPPER_INGOT;
            case 'n' -> Items.COPPER_NUGGET;
            case 'b' -> Items.WATER_BUCKET;
            case 'B' -> Items.BARREL;
            case '#' -> Items.STONE;
            default -> throw new IllegalArgumentException("Unknown layout symbol "+c);
        };
    }
}
