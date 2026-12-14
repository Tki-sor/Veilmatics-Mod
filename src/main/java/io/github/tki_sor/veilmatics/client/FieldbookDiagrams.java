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
            case 'T' -> IRON_PLATE.get();
            case 'M' -> MOON_STEEL.get();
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

    private static void strip(GuiGraphicsExtractor g,int x,int y,Item... items) {
        for (int i=0;i<items.length;i++) {
            if (i>0) {
                int ax=x+i*32-12;
                g.fill(ax,y+8,ax+8,y+9,0xff71efce);
                for (int k=1;k<=3;k++) g.fill(ax+8-k,y+8-k,ax+9-k,y+9+k,0xff71efce);
            }
            icon(g,x+i*32,y,items[i]);
        }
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
            default -> {
                recipe(g,x,y,"CBCM M   ",SLUICE_ITEM.get(),1);
                barrel(g,other,y);
            }
        }
    }
}
