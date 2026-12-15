package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

/** Client-side illustrations. Rows correspond to the shipped crafting-table recipes. */
final class FieldbookDiagrams {
    private FieldbookDiagrams() {}

    private static void icon(GuiGraphicsExtractor g,int x,int y,Item item) {
        boolean hover=item!=Items.AIR && g.mouseX()>=x && g.mouseX()<x+18 && g.mouseY()>=y && g.mouseY()<y+18;
        g.fill(x,y,x+17,y+17,hover ? 0xff436676 : 0xff223e50);
        if (item==Items.AIR) return;
        var stack=item.getDefaultInstance();
        g.item(stack,x+1,y+1);
        if (hover) g.setTooltipForNextFrame(stack.getHoverName(),g.mouseX(),g.mouseY());
    }

    private static Item ingredient(char symbol) {
        return switch (symbol) {
            case 'P' -> Items.OAK_PLANKS;
            case 'L' -> Items.OAK_SLAB;
            case 'W' -> Items.OAK_LOG;
            case 'B' -> Items.BARREL;
            case 'S' -> SHAFT_ITEM.get();
            case 'C' -> Items.COPPER_INGOT;
            case 'I' -> Items.IRON_INGOT;
            case 'R' -> Items.COBBLESTONE;
            case 'A' -> Items.AMETHYST_SHARD;
            case 'F' -> Items.FURNACE;
            case 'T' -> IRON_PLATE.get();
            case 'M' -> MOON_STEEL.get();
            case 'D' -> STEEL_PLATE.get();
            case 'E' -> ETCHED_CRYSTAL.get();
            case 'V' -> MOON_DRIVE.get();
            case ' ' -> Items.AIR;
            default -> throw new IllegalArgumentException("Unknown ingredient "+symbol);
        };
    }

    private static void recipe(GuiGraphicsExtractor g,int x,int y,String slots,Item result,int amount) {
        for (int i=0;i<9;i++) icon(g,x+i%3*18,y+i/3*18,ingredient(slots.charAt(i)));
        g.fill(x+57,y+17,x+76,y+36,0xffcd965e);
        icon(g,x+58,y+18,result);
        g.centeredText(net.minecraft.client.Minecraft.getInstance().font,"×"+amount,x+66,y+40,0xffffbf88);
    }

    private static void barrel(GuiGraphicsExtractor g,int x,int y) {
        recipe(g,x,y,"PLPP PPLP",Items.BARREL,1);
    }

    static void arrow(GuiGraphicsExtractor g,int x,int y,int dx,int dy) {
        int color=0xff71efce;
        if (dx!=0) g.fill(x-4,y,x+5,y+1,color);
        else g.fill(x,y-4,x+1,y+5,color);
        for (int k=1;k<=3;k++) {
            int ax=x+(4-k)*dx, ay=y+(4-k)*dy;
            if (dx!=0) g.fill(ax,ay-k,ax+1,ay+k+1,color);
            else g.fill(ax-k,ay,ax+k+1,ay+1,color);
        }
    }

    private static void strip(GuiGraphicsExtractor g,int x,int y,Item... items) {
        for (int i=0;i<items.length;i++) {
            if (i>0) arrow(g,x+i*32-8,y+8,1,0);
            icon(g,x+i*32,y,items[i]);
        }
    }

    private static void cellLoop(GuiGraphicsExtractor g,int x,int y) {
        for (int row=0;row<2;row++) {
            int top=y+36*row, dx=row==0 ? -1 : 1;
            icon(g,x,top,CHARGED_MOON_CELL.get());
            icon(g,x+28,top,MOON_INFUSER_ITEM.get());
            icon(g,x+56,top,MOON_CELL.get());
            arrow(g,x+22,top+8,dx,0);
            arrow(g,x+50,top+8,dx,0);
        }
        arrow(g,x+8,y+26,0,1);
        arrow(g,x+64,y+26,0,-1);
    }

    private static void powered(GuiGraphicsExtractor g,int x,int y,Item input,Item machine,Item output) {
        icon(g,x,y,output);
        icon(g,x,y+18,machine);
        icon(g,x,y+36,input);
        arrow(g,x+22,y+14,0,-1);
        arrow(g,x+22,y+38,0,-1);
        icon(g,x+28,y+18,SHAFT_ITEM.get());
        icon(g,x+56,y+18,WATER_WHEEL_ITEM.get());
        arrow(g,x+22,y+26,-1,0);
        arrow(g,x+50,y+26,-1,0);
    }

    static void draw(GuiGraphicsExtractor g,int page,int x,int y) {
        int other=x+83;
        switch (page) {
            case 0 -> {
                recipe(g,x,y,"    W    ",Items.OAK_PLANKS,4);
                recipe(g,other,y,"PP PP    ",Items.CRAFTING_TABLE,1);
            }
            case 1 -> {
                strip(g,x,y+3,Items.STONE_PICKAXE,Items.IRON_ORE,Items.RAW_IRON,Items.FURNACE,Items.IRON_INGOT);
                strip(g,x,y+31,Items.STONE_PICKAXE,Items.COAL_ORE,Items.COAL,Items.FURNACE);
            }
            case 2 -> {
                strip(g,x,y+3,Items.STONE_PICKAXE,Items.COPPER_ORE,Items.RAW_COPPER,Items.FURNACE,Items.COPPER_INGOT);
                strip(g,x,y+31,Items.RAW_IRON,Items.FURNACE,Items.IRON_INGOT);
            }
            case 3 -> {
                recipe(g,x,y,"RRRR RRRR",Items.FURNACE,1);
                recipe(g,other,y,"   ICI   ",SHAFT_ITEM.get(),4);
            }
            case 4 -> {
                recipe(g,x,y,"   ICI   ",SHAFT_ITEM.get(),4);
                recipe(g,other,y,"PPPSCS   ",BELT_ITEM.get(),6);
            }
            case 5 -> {
                recipe(g,x,y,"PPPSCS   ",BELT_ITEM.get(),6);
                barrel(g,other,y);
            }
            case 6 -> {
                recipe(g,x,y,"IIICSCRRR",MECHANICAL_PRESS_ITEM.get(),1);
                recipe(g,other,y,"PPPPSPPPP",WATER_WHEEL_ITEM.get(),1);
            }
            case 7 -> {
                strip(g,x,y+3,Items.STONE_PICKAXE,Items.AMETHYST_CLUSTER,Items.AMETHYST_SHARD);
                strip(g,x,y+31,Items.IRON_INGOT,MECHANICAL_PRESS_ITEM.get(),IRON_PLATE.get());
            }
            case 8 -> {
                recipe(g,x,y," A TBTRRR",MOON_INFUSER_ITEM.get(),1);
                barrel(g,other,y);
            }
            case 9,10 -> {
                strip(g,x,y+3,MOON_STEEL.get(),MECHANICAL_PRESS_ITEM.get());
                strip(g,x,y+31,Items.IRON_INGOT,MECHANICAL_PRESS_ITEM.get(),IRON_PLATE.get(),
                        MOON_INFUSER_ITEM.get(),MOON_STEEL.get());
            }
            case 11 -> {
                strip(g,x,y+3,IRON_PLATE.get(),ALLOY_FURNACE_ITEM.get(),STEEL_PLATE.get());
                strip(g,x,y+31,CHARGED_MOON_CELL.get(),MOON_INFUSER_ITEM.get(),MOON_STEEL.get());
            }
            case 12 -> {
                recipe(g,x,y,"TMTCFCRRR",ALLOY_FURNACE_ITEM.get(),1);
                recipe(g,other,y,"RRRR RRRR",Items.FURNACE,1);
            }
            case 13 -> {
                recipe(g,x,y," C MD  C ",MOON_DRIVE.get(),4);
                recipe(g,other,y,"PPPSCS   ",BELT_ITEM.get(),6);
            }
            case 14 -> {
                recipe(g,x,y," C DAD C ",MOON_CELL.get(),2);
                recipe(g,other,y," A TBTRRR",MOON_INFUSER_ITEM.get(),1);
            }
            case 15 -> {
                icon(g,x+18,y,MOON_STEEL.get());
                icon(g,x,y+18,CHARGED_MOON_CELL.get());
                icon(g,x+18,y+18,MOON_INFUSER_ITEM.get());
                icon(g,x+36,y+18,MOON_CELL.get());
                icon(g,x+18,y+36,IRON_PLATE.get());
                barrel(g,other,y);
            }
            case 16 -> {
                recipe(g,x,y,"CBCM M   ",SLUICE_ITEM.get(),1);
                cellLoop(g,other,y);
            }
            case 17 -> {
                powered(g,x,y,Items.BARREL,MECHANICAL_LIFT_ITEM.get(),Items.BARREL);
                powered(g,other,y,MOON_CELL.get(),MOON_RESONATOR_ITEM.get(),CHARGED_MOON_CELL.get());
            }
            case 18 -> {
                recipe(g,x,y,"TMTCFCRRR",ALLOY_FURNACE_ITEM.get(),1);
                recipe(g,other,y,"I I I    ",Items.BUCKET,1);
            }
            case 19 -> {
                recipe(g,x,y,"DMDCFC S ",STEAM_GENERATOR_ITEM.get(),1);
                recipe(g,other,y,"   CTC   ",POWER_CABLE_ITEM.get(),8);
            }
            case 20 -> {
                recipe(g,x,y,"D DCBC M ",ELECTROLYSIS_CELL_ITEM.get(),1);
                icon(g,other+18,y,ETCHED_CRYSTAL.get());
                icon(g,other,y+18,POWER_CABLE_ITEM.get());
                icon(g,other+18,y+18,ELECTROLYSIS_CELL_ITEM.get());
                icon(g,other+36,y+18,Items.COPPER_NUGGET);
                icon(g,other+18,y+36,Items.COPPER_INGOT);
            }
            case 21 -> {
                recipe(g,x,y,"DEDC C M ",ARCANE_ASSEMBLER_ITEM.get(),1);
                icon(g,other+18,y,MOON_CELL.get());
                icon(g,other,y+18,POWER_CABLE_ITEM.get());
                icon(g,other+18,y+18,ARCANE_ASSEMBLER_ITEM.get());
                icon(g,other+18,y+36,STEEL_PLATE.get());
            }
            case 22 -> {
                strip(g,x,y+3,MOON_CELL.get(),MOON_INFUSER_ITEM.get(),CHARGED_MOON_CELL.get());
                strip(g,x,y+31,CHARGED_MOON_CELL.get(),MOON_INFUSER_ITEM.get(),MOON_STEEL.get());
            }
            case 23 -> {
                strip(g,x,y+3,STEAM_GENERATOR_ITEM.get(),POWER_CABLE_ITEM.get(),ELECTROLYSIS_CELL_ITEM.get());
                strip(g,x,y+31,ETCHED_CRYSTAL.get(),ARCANE_ASSEMBLER_ITEM.get(),MOON_CELL.get());
            }
            case 24 -> {
                recipe(g,x,y,"DVDMSMDCD",MOON_RESONATOR_ITEM.get(),1);
                recipe(g,other,y,"PPPSCS   ",BELT_ITEM.get(),6);
            }
        }
    }
}
