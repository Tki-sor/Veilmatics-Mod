package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.FieldbookKit.LineRecipe;
import io.github.tki_sor.veilmatics.server.MeteredFeederBlock.Portion;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

/// 配方按工作台排列；铜色边框标出桶内物料。
final class FieldbookDiagrams {
    private static final String FEEDER_SIZES=Arrays.stream(Portion.values())
            .map(Portion::getSerializedName).collect(Collectors.joining("/"));

    private FieldbookDiagrams() {}

    /// 只有能跳到具体接法的零件才加入 Tab 顺序。
    static final class Link extends Button.Plain {
        private final Item item;
        private final boolean inBarrel;
        private final Component caption;

        Link(Item item,boolean inBarrel,Component purpose,Component destination,Runnable open) {
            this(item,inBarrel,purpose,destination,open,null);
        }

        Link(Item item,boolean inBarrel,Component purpose,Component destination,Runnable open,Component caption) {
            super(0,0,18,caption==null ? 18 : 34,label(item,inBarrel,purpose,destination),b->open.run(),DEFAULT_NARRATION);
            this.item=item;
            this.inBarrel=inBarrel;
            this.caption=caption;
            setTabOrderGroup(1);
        }

        private static Component label(Item item,boolean inBarrel,Component purpose,Component destination) {
            var name=item.getDefaultInstance().getHoverName();
            var label=inBarrel ? Component.translatable("block.minecraft.barrel").append(" · ").append(name) : name.copy();
            return label.append("\n").append(purpose).append("\n")
                    .append(Component.translatable("frontier.veilmatics.advance.open",destination));
        }

        void describe(Component purpose,Component destination) {
            setMessage(label(item,inBarrel,purpose,destination));
        }

        @Override public boolean shouldTakeFocusAfterInteraction() { return isVisible(); }

        @Override protected void extractContents(GuiGraphicsExtractor g) {
            boolean key=isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard();
            boolean highlighted=isHovered() || key;
            int x=getX(),y=getY();
            slot(g,x,y,item,inBarrel,highlighted);
            g.fill(x+13,y,x+18,y+2,0xff71efce);
            g.fill(x+16,y,x+18,y+5,0xff71efce);
            if (caption!=null) {
                g.fill(x,y+18,x+18,getBottom(),highlighted ? 0xff436676 : 0xff223e50);
                g.centeredText(Minecraft.getInstance().font,caption,x+9,y+22,0xff71efce);
            }
            if (highlighted) {
                g.outline(x-1,y-1,20,getHeight()+2,0xffffbd7e);
                g.setTooltipForNextFrame(getMessage(),key ? x+9 : g.mouseX(),key ? y+9 : g.mouseY());
            }
        }
    }

    private static void icon(GuiGraphicsExtractor g,int x,int y,Item item) {
        icon(g,x,y,item,false);
    }

    private static void bin(GuiGraphicsExtractor g,int x,int y,Item item) {
        icon(g,x,y,item,true);
    }

    private static void icon(GuiGraphicsExtractor g,int x,int y,Item item,boolean inBarrel) {
        icon(g,x,y,item,inBarrel,null);
    }

    private static void icon(GuiGraphicsExtractor g,int x,int y,Item item,boolean inBarrel,String note) {
        boolean hover=item!=Items.AIR && g.mouseX()>=x && g.mouseX()<x+18 && g.mouseY()>=y && g.mouseY()<y+18;
        slot(g,x,y,item,inBarrel,hover);
        if (hover) {
            var name=item.getDefaultInstance().getHoverName();
            var hint=inBarrel ? Component.translatable("block.minecraft.barrel").append(" · ").append(name) : name.copy();
            if (note==null) g.setTooltipForNextFrame(hint,g.mouseX(),g.mouseY());
            else diagramTip(g,hint,Component.translatable(
                    note.startsWith("tooltip.") ? note : "frontier.veilmatics."+note));
        }
    }

    /// 逐行交给 NeoForge 按指针两侧的可用宽度折行。
    static void diagramTip(GuiGraphicsExtractor g,Component... lines) {
        g.setComponentTooltipForNextFrame(Minecraft.getInstance().font,List.of(lines),g.mouseX(),g.mouseY());
    }

    private static void slot(GuiGraphicsExtractor g,int x,int y,Item item,boolean inBarrel,boolean hover) {
        g.fill(x,y,x+17,y+17,hover ? 0xff436676 : 0xff223e50);
        if (item==Items.AIR) return;
        Fieldbook.icon(g,item.getDefaultInstance(),x+1,y+1);
        if (inBarrel) g.outline(x,y,18,18,0xffbd8956);
    }

    static Item ingredient(char symbol) {
        return switch (symbol) {
            case 'P' -> Items.OAK_PLANKS;
            case 'L' -> Items.OAK_SLAB;
            case 'W' -> Items.OAK_LOG;
            case 'B' -> Items.BARREL;
            case 'S' -> SHAFT_ITEM.get();
            case 'C' -> Items.COPPER_INGOT;
            case 'I' -> Items.IRON_INGOT;
            case 'K' -> Items.IRON_PICKAXE;
            case 'G' -> Items.GLASS;
            case 'Z' -> Items.REDSTONE;
            case 'X' -> POWER_CABLE_ITEM.get();
            case 'Y' -> BELT_ITEM.get();
            case 'H' -> Items.LEVER;
            case 'R' -> Items.COBBLESTONE;
            case 'A' -> Items.AMETHYST_SHARD;
            case 'F' -> Items.FURNACE;
            case 'T' -> IRON_PLATE.get();
            case 'M' -> MOON_STEEL.get();
            case 'D' -> STEEL_PLATE.get();
            case 'E' -> ETCHED_CRYSTAL.get();
            case 'J' -> ARCANE_CHIP.get();
            case 'Q' -> Items.SHEARS;
            case 'U' -> Items.PISTON;
            case 'V' -> MOON_DRIVE.get();
            case 'O' -> ELECTRIC_MOTOR_ITEM.get();
            case 'N' -> Items.CAULDRON;
            case ' ' -> Items.AIR;
            default -> throw new IllegalArgumentException("Unknown ingredient "+symbol);
        };
    }

    private static void recipe(GuiGraphicsExtractor g,int x,int y,String slots,Item result,int amount) {
        recipe(g,x,y,slots,result,amount,null);
    }

    private static void recipe(GuiGraphicsExtractor g,int x,int y,String slots,Item result,int amount,String note) {
        for (int i=0;i<9;i++) icon(g,x+i%3*18,y+i/3*18,ingredient(slots.charAt(i)));
        g.fill(x+57,y+17,x+76,y+36,0xffcd965e);
        icon(g,x+58,y+18,result,false,note);
        g.centeredText(net.minecraft.client.Minecraft.getInstance().font,"×"+amount,x+66,y+40,0xffffbf88);
    }

    private static void recipe(GuiGraphicsExtractor g,int x,int y,FieldbookKit kit) {
        recipe(g,x,y,kit.recipe,kit.station(),1);
    }

    private static void recipe(GuiGraphicsExtractor g,int x,int y,LineRecipe line) {
        recipe(g,x,y,line.recipe,line.item.get(),line.amount);
    }

    private static void barrel(GuiGraphicsExtractor g,int x,int y) {
        recipe(g,x,y,"PLPP PPLP",Items.BARREL,1);
    }

    static void pumpKit(GuiGraphicsExtractor g,int x,int y) {
        recipe(g,x,y," E DUDC C",RIVER_PUMP_ITEM.get(),1,"pump.watch");
        var font=Minecraft.getInstance().font;
        icon(g,x,y+63,BELT_ITEM.get(),false,"pump.full");
        g.text(font,"×3",x+21,y+68,0xffecf5ff,false);
        icon(g,x+42,y+63,POWER_CABLE_ITEM.get(),false,"pump.cutout");
        g.text(font,"×7",x+63,y+68,0xffecf5ff,false);
    }

    /// 中图俯视凝岩器；右图沿前桶剖开。两处蓝格各贴一台机器。
    static void rockSift(GuiGraphicsExtractor g,int x,int y) {
        var font=Minecraft.getInstance().font;
        g.fill(x,y-4,x+278,y-3,0xff375665);
        g.fill(x+85,y,x+86,y+89,0xff375665);
        g.fill(x+182,y,x+183,y+89,0xff375665);
        g.centeredText(font,Component.translatable("block.minecraft.crafting_table"),x+41,y+2,0xffaccbd9);
        recipe(g,x+3,y+18,"DEDCNCRVR",ROCK_CONDENSER_ITEM.get(),1,"tooltip.veilmatics.rock_condenser");
        g.centeredText(font,Component.translatable("frontier.veilmatics.layout.compass"),x+41,y+77,0xffaccbd9);

        /// 双盘时中桶只收石，两台给料器背靠中桶，分别补足各自的盘顶桶。
        int machine=x+125;
        g.centeredText(font,Component.translatable("frontier.veilmatics.rock.pair"),machine+9,y+2,0xff71efce);
        icon(g,machine,y+16,Items.COBBLESTONE,true,"rock.split");
        for (int side=-1;side<=1;side+=2) {
            int feeder=machine+18*side, target=machine+36*side;
            slot(g,feeder,y+16,METERED_FEEDER_ITEM.get(),false,false);
            int edge=side<0 ? feeder : feeder+16;
            g.fill(edge,y+18,edge+2,y+32,0xffffc567);
            arrow(g,feeder+8,y+37,side,0);
            slot(g,target,y+16,Items.COBBLESTONE,true,false);
            g.centeredText(font,"64",target+9,y+38,0xffffbd7e);
        }
        arrow(g,machine+8,y+37,0,-1);
        flowTile(g,machine-18,y+42);
        icon(g,machine,y+42,ROCK_CONDENSER_ITEM.get(),false,"tooltip.veilmatics.rock_condenser");
        icon(g,machine+18,y+42,Items.CAULDRON,false,"tooltip.veilmatics.rock_condenser");
        g.fill(machine+22,y+47,machine+32,y+50,0xffff781b);
        icon(g,machine,y+60,POWER_CABLE_ITEM.get());
        g.centeredText(font,"16 × 4 = 64",machine+9,y+80,0xffffbd7e);

        int pan=x+221;
        g.centeredText(font,Component.literal("Y ↑    ").append(Component.translatable("hud.veilmatics.east"))
                .append(" →"),pan+9,y+2,0xff71efce);
        icon(g,pan,y+16,Items.COBBLESTONE,true,"rock.shared");
        arrow(g,pan+8,y+37,0,1);
        flowTile(g,pan-18,y+42);
        icon(g,pan,y+42,SLUICE_ITEM.get(),false,"sluice.sift");
        arrow(g,pan+8,y+63,0,1);
        bin(g,pan,y+68,Items.RAW_IRON);
        g.text(font,"Y+1",pan+23,y+21,0xffaccbd9,false);
        g.text(font,"Y=0",pan+23,y+47,0xffaccbd9,false);
        g.text(font,"Y−1",pan+23,y+73,0xffaccbd9,false);
    }

    private static void flowTile(GuiGraphicsExtractor g,int x,int y) {
        g.fill(x,y,x+17,y+17,0xff3d91dc);
        g.fill(x+3,y+5,x+10,y+6,0xffcbefff);
        g.fill(x+7,y+11,x+14,y+12,0xffcbefff);
        if (g.mouseX()>=x && g.mouseX()<x+17 && g.mouseY()>=y && g.mouseY()<y+17)
            diagramTip(g,Component.translatable("status.veilmatics.sluice.water"));
    }

    /// 左图沿东西向剖开；右图俯视同一分流器和锅炉顶桶。
    static void charcoal(GuiGraphicsExtractor g,int x,int y) {
        var font=Minecraft.getInstance().font;
        g.fill(x,y-4,x+278,y-3,0xff375665);
        g.fill(x+139,y,x+140,y+108,0xff375665);
        g.text(font,"Y ↑",x+3,y+5,0xffaccbd9,false);
        g.centeredText(font,Component.translatable("hud.veilmatics.east").append(" →"),x+106,y+5,0xff71efce);

        bin(g,x+56,y,Items.OAK_LOG);
        icon(g,x+56,y+18,CHUTE_ITEM.get(),false,"tooltip.veilmatics.chute_hold");
        icon(g,x+56,y+36,Items.FURNACE);
        icon(g,x+56,y+54,CHUTE_ITEM.get(),false,"tooltip.veilmatics.chute_hold");
        for (int i=1;i<=4;i++) arrow(g,x+78,y+18*i,0,1);
        icon(g,x,y+36,Items.COAL,true,"charcoal.fuel");
        arrow(g,x+22,y+44,1,0);
        icon(g,x+28,y+36,BELT_ITEM.get(),false,"charcoal.fuel");
        arrow(g,x+50,y+44,1,0);
        charcoalOutlet(g,x+56,y+72);
        bin(g,x+56,y+90,Items.WATER_BUCKET);
        arrow(g,x+78,y+98,1,0);
        icon(g,x+84,y+90,STEAM_GENERATOR_ITEM.get(),false,"charcoal.steam");
        arrow(g,x+106,y+90,0,1);
        arrow(g,x+106,y+98,1,0);
        icon(g,x+112,y+90,POWER_CABLE_ITEM.get());

        g.centeredText(font,Component.translatable("frontier.veilmatics.charcoal.layer"),x+209,y+4,0xff71efce);
        charcoalOutlet(g,x+186,y+18);
        arrow(g,x+194,y+42,0,1);
        icon(g,x+186,y+49,Items.BUCKET,true,"charcoal.side");
        int line=y+74;
        for (var row:font.split(Component.translatable("frontier.veilmatics.charcoal.return"),130)) {
            g.text(font,row,x+146,line,0xffaccbd9,false);
            line+=10;
        }
    }

    private static void charcoalOutlet(GuiGraphicsExtractor g,int x,int y) {
        icon(g,x,y,SPLITTER_ITEM.get());
        g.fill(x+16,y+2,x+18,y+16,0xff71efce);
        arrow(g,x+22,y+8,1,0);
        icon(g,x+28,y,Items.CHARCOAL,true,"charcoal.front");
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

    /// 营地改造后先把铁板留在压机前桶，不再连着旧灌注机。
    private static void pressLine(GuiGraphicsExtractor g,int x,int y) {
        bin(g,x,y,Items.IRON_INGOT);
        arrow(g,x+24,y+8,1,0);
        icon(g,x+32,y,MECHANICAL_PRESS_ITEM.get());
        arrow(g,x+56,y+8,1,0);
        bin(g,x+64,y,IRON_PLATE.get());
    }

    /// 室内朝北，一只满匣从左边供能，空匣退到右边。每件仍需一张铁板。
    private static void indoorTrial(GuiGraphicsExtractor g,int x,int y) {
        var font=Minecraft.getInstance().font;
        bin(g,x+64,y,MOON_STEEL.get());
        icon(g,x+64,y+18,MOON_INFUSER_ITEM.get(),false,"15.0");
        g.fill(x+66,y+18,x+80,y+20,0xffffc567);
        bin(g,x+64,y+36,IRON_PLATE.get());
        arrow(g,x+58,y+16,0,-1);
        arrow(g,x+58,y+37,0,-1);
        bin(g,x+28,y+18,CHARGED_MOON_CELL.get());
        arrow(g,x+55,y+26,1,0);
        arrow(g,x+91,y+26,1,0);
        bin(g,x+100,y+18,MOON_CELL.get());
        g.text(font,"×1",x+9,y+23,0xffaccbd9,false);
        g.text(font,"×1",x+121,y+23,0xffaccbd9,false);
        g.text(font,"×8",x+85,y+41,0xffaccbd9,false);
        g.text(font,"≤8",x+85,y+5,0xff71efce,false);
    }

    private static void cellLoop(GuiGraphicsExtractor g,int x,int y) {
        for (int row=0;row<2;row++) {
            int top=y+36*row, dx=row==0 ? -1 : 1;
            icon(g,x,top,CHARGED_MOON_CELL.get(),false,"cell.full");
            icon(g,x+28,top,MOON_INFUSER_ITEM.get(),false,"cell.role");
            g.fill(x+30,top+16,x+44,top+18,0xffffbd7e);
            icon(g,x+56,top,MOON_CELL.get(),false,"cell.empty");
            arrow(g,x+22,top+8,dx,0);
            arrow(g,x+50,top+8,dx,0);
        }
        arrow(g,x+8,y+26,0,1);
        arrow(g,x+64,y+26,0,-1);
    }

    private static void chargedBin(GuiGraphicsExtractor g,int x,int y) {
        icon(g,x,y,CHARGED_MOON_CELL.get(),true,"cell.full");
    }

    private static void resonator(GuiGraphicsExtractor g,int x,int y) {
        chargedBin(g,x,y);
        icon(g,x,y+18,MOON_RESONATOR_ITEM.get(),false,"tooltip.veilmatics.moon_resonator");
        bin(g,x,y+36,MOON_CELL.get());
        arrow(g,x+22,y+14,0,-1);
        arrow(g,x+22,y+38,0,-1);
        icon(g,x+28,y+18,SHAFT_ITEM.get());
        icon(g,x+56,y+18,WATER_WHEEL_ITEM.get());
        arrow(g,x+22,y+26,-1,0);
        arrow(g,x+50,y+26,-1,0);
    }

    /// 两节共用底轴。只有底节到顶节、顶节到平带的两次上送消耗电机余力。
    static void liftDrive(GuiGraphicsExtractor g,int x,int y,boolean motor,Direction elbow) {
        var font=Minecraft.getInstance().font;
        int line=y+3;
        for (var text:font.split(Component.translatable("frontier.veilmatics.lift.inspect"),87)) {
            g.text(font,text,x,line,0xffaccbd9,false);
            line+=10;
        }
        if (motor) {
            icon(g,x,y+36,POWER_CABLE_ITEM.get());
            arrow(g,x+24,y+44,1,0);
            icon(g,x+32,y+36,ELECTRIC_MOTOR_ITEM.get());
            g.fill(x+48,y+38,x+50,y+52,0xff71efce);
        } else {
            icon(g,x+32,y+36,WATER_WHEEL_ITEM.get());
            g.fill(x+32,y+54,x+49,y+71,0xff3d91dc);
            arrow(g,x+40,y+62,0,1);
        }
        arrow(g,x+56,y+44,1,0);
        icon(g,x+64,y+36,SHAFT_ITEM.get(),false,"lift.clutch");
        arrow(g,x+88,y+44,1,0);
        icon(g,x+96,y+54,Items.BARREL);
        icon(g,x+96,y,BELT_ITEM.get());
        arrow(g,x+120,y+8,1,0);
        icon(g,x+128,y,Items.BARREL,false,"lift.scaffold");
        for (int step=1;step<=2;step++) {
            int top=y+step*18;
            boolean over=g.mouseX()>=x+96 && g.mouseX()<x+114 && g.mouseY()>=top && g.mouseY()<top+18;
            slot(g,x+96,top,MECHANICAL_LIFT_ITEM.get(),false,over);
            arrow(g,x+120,top,0,-1);
            if (motor) g.text(font,"-1",x+129,top+3,0xffffbd7e,false);
            if (over) {
                var hint=MECHANICAL_LIFT_ITEM.get().getDefaultInstance().getHoverName().copy()
                        .append("\n").append(Component.translatable("frontier.veilmatics.lift.hint"));
                g.setTooltipForNextFrame(hint,g.mouseX(),g.mouseY());
            }
        }
        arrow(g,x+120,y+54,0,-1);
        g.fill(x+162,y,x+163,y+72,0xff375665);
        if (elbow==null) resonator(g,x+184,y+9);
        else elbowDrive(g,x+212,y+22,elbow,motor);
    }

    static Component elbowNote(Direction first) {
        return Component.translatable("frontier.veilmatics.lift.elbow",Ports.side(first),Ports.side(first.getClockWise()));
    }

    /// 只按弯头两口旋转俯视示例，不推断相邻设备。
    private static void elbowDrive(GuiGraphicsExtractor g,int x,int y,Direction first,boolean motor) {
        var second=first.getClockWise();
        int left=x-22*(first.getStepX()+second.getStepX());
        int top=y-22*(first.getStepZ()+second.getStepZ());
        icon(g,left,top,SHAFT_ELBOW_ITEM.get(),false,"tooltip.veilmatics.shaft_elbow");
        elbowArm(g,left,top,first,MECHANICAL_LIFT_ITEM.get());
        elbowArm(g,left,top,second,motor ? ELECTRIC_MOTOR_ITEM.get() : WATER_WHEEL_ITEM.get());
    }

    private static void elbowArm(GuiGraphicsExtractor g,int x,int y,Direction face,Item end) {
        int dx=face.getStepX(),dz=face.getStepZ();
        icon(g,x+22*dx,y+22*dz,SHAFT_ITEM.get());
        icon(g,x+44*dx,y+44*dz,end);
        g.fill(x+7+11*dx,y+7+11*dz,x+11+11*dx,y+11+11*dz,0xff71efce);
    }

    /// 左为东西剖面，右为同一行设备的俯视图。共桶下只筛空匣，回升另需动力。
    static void sharedCellLoop(GuiGraphicsExtractor g,int x,int y) {
        var font=Minecraft.getInstance().font;
        g.fill(x+160,y,x+161,y+72,0xff375665);
        g.text(font,Component.translatable("hud.veilmatics.east").append(" →"),x+29,y+5,0xff71efce,false);
        for (int row=0;row<4;row++) {
            g.text(font,row==0 ? "Y+1" : row==1 ? "Y" : "Y-"+(row-1),x+1,y+5+18*row,0xffaccbd9,false);
        }
        int lift=x+76, chute=lift+36;
        bin(g,lift+18,y,ETCHED_CRYSTAL.get());
        icon(g,lift+54,y,Items.STONE);
        sharedBarrelRow(g,lift,y+18);
        icon(g,chute,y+36,CHUTE_ITEM.get(),false,"lift.loop_filter");
        arrow(g,chute+23,y+45,0,1);
        for (int i=0;i<2;i++) {
            icon(g,chute-18*i,y+54,BELT_ITEM.get());
            arrow(g,chute-18*i+8,y+62,-1,0);
            icon(g,lift,y+36+18*i,MECHANICAL_LIFT_ITEM.get(),false,"lift.hint");
            arrow(g,lift+8,y+44+18*i,0,-1);
        }
        icon(g,lift-18,y+54,SHAFT_ITEM.get());
        icon(g,lift-36,y+54,ELECTRIC_MOTOR_ITEM.get());
        g.fill(lift-20,y+56,lift-18,y+70,0xff71efce);
        icon(g,lift-54,y+54,POWER_CABLE_ITEM.get());

        int plan=x+179, top=y+23;
        g.text(font,"Y=0",plan,y+9,0xffaccbd9,false);
        sharedBarrelRow(g,plan,top);
        g.fill(plan+56,top,plan+70,top+2,0xffffbd7e);
        bin(g,plan+54,top-18,MOON_STEEL.get());
        bin(g,plan+54,top+18,IRON_PLATE.get());
        icon(g,plan+18,top+18,POWER_CABLE_ITEM.get());
        g.outline(plan+72,top,18,18,0xff6b8491);
        g.centeredText(font,"×",plan+81,top+5,0xffaccbd9);
    }

    private static void sharedBarrelRow(GuiGraphicsExtractor g,int x,int y) {
        bin(g,x,y,MOON_CELL.get());
        icon(g,x+18,y,MOON_RESONATOR_ITEM.get(),false,"tooltip.veilmatics.moon_resonator");
        g.fill(x+34,y+2,x+36,y+16,0xffffbd7e);
        icon(g,x+36,y,Items.BARREL,false,"lift.loop_barrel");
        g.outline(x+36,y,18,18,0xffbd8956);
        icon(g,x+54,y,MOON_INFUSER_ITEM.get(),false,"lift.loop_barrel");
    }

    /// 固定的是两桶各收哪种粒。主矿取决于井田，不能只凭井头推断每桶份额。
    record FixedSort(Item front,Item top) {
        Component label() {
            return Component.translatable("frontier.veilmatics.survey.sort_fixed",
                    front.getDefaultInstance().getHoverName(),top.getDefaultInstance().getHoverName());
        }
    }

    static void prospecting(GuiGraphicsExtractor g,boolean mine,int x,int y,Link outlet,boolean rear,boolean sorting,
                            FixedSort fixed) {
        int side=x+83;
        if (mine) {
            recipe(g,x,y+(sorting ? 18 : 9),FieldbookKit.MINE);
            if (sorting) {
                var font=Minecraft.getInstance().font;
                icon(g,side+28,y,Items.BARREL,false,"survey.sort_more");
                arrow(g,side+50,y+8,0,-1);
                if (fixed==null) {
                    g.text(font,"×2",side+56,y+4,0xffaccbd9,false);
                    g.text(font,"×6",side+58,y+40,0xffaccbd9,false);
                } else {
                    icon(g,side+56,y,fixed.top());
                    icon(g,side+56,y+36,fixed.front());
                }
                y+=18;
            }
            if (rear) {
                String mount=sorting ? "survey.sort_mount" : "survey.rear_mount";
                icon(g,side,y,SHAFT_ITEM.get(),false,mount);
                tower(g,side,y,mount,mount);
                g.outline(side-1,y-1,20,55,0xffffbd7e);
            } else {
                icon(g,side,y,POWER_CABLE_ITEM.get());
                arrow(g,side+22,y+8,1,0);
            }
            icon(g,side+28,y,POWERED_MINE_ITEM.get(),false,"survey.sort_more");
            outlet.setPosition(side+56,y);
            arrow(g,side+50,y+8,1,0);
            tower(g,side+28,y,null,null);
            g.text(Minecraft.getInstance().font,"/",side+49,y+58,0xffaccbd9,false);
            icon(g,side+56,y+54,Items.IRON_ORE,false,"survey.gallery");
            g.fill(side+58,y+70,side+72,y+72,0xffffbd7e);
        } else {
            recipe(g,x,y," E  D  C ",GEOLOGIC_SAMPLER.get(),1);
            icon(g,side+28,y,GEOLOGIC_SAMPLER.get());
            arrow(g,side+36,y+26,0,1);
            icon(g,side+10,y+36,Items.TUFF);
            icon(g,side+28,y+36,Items.IRON_ORE);
            icon(g,side+46,y+36,Items.STONE);
        }
    }

    static void mineDelivery(GuiGraphicsExtractor g,int left,int y) {
        recipe(g,left,y+9,FieldbookKit.MINE);
        mineOutput(g,left+106,y);
    }

    private static void tower(GuiGraphicsExtractor g,int x,int y,String top,String base) {
        icon(g,x,y+18,SHAFT_ITEM.get(),false,top);
        icon(g,x,y+36,SHAFT_ITEM.get(),false,base);
        icon(g,x,y+54,Items.COBBLESTONE,false,base);
    }

    /// 正面贴井背，不经过铜缆。剖面和俯视图画的是同一组设备。
    static void windMine(GuiGraphicsExtractor g,int x,int y) {
        var font=Minecraft.getInstance().font;
        g.fill(x,y-4,x+278,y-3,0xff375665);
        g.fill(x+85,y,x+86,y+90,0xff375665);
        g.fill(x+184,y,x+185,y+90,0xff375665);
        recipe(g,x,y+3," J DODS S",RIDGE_TURBINE_ITEM.get(),1);
        icon(g,x,y+67,POWER_PROBE.get(),false,"ridge.probe");
        var probe=POWER_PROBE.get().getDefaultInstance().getHoverName();
        g.text(font,font.plainSubstrByWidth(probe.getString(),61),x+21,y+72,0xffaccbd9,false);

        windClearance(g,x+96,y);
        arrow(g,x+104,y+8,0,-1);
        g.centeredText(font,Component.translatable("hud.veilmatics.east").append(" →"),x+146,y+5,0xff71efce);
        strip(g,x+96,y+18,RIDGE_TURBINE_ITEM.get(),POWERED_MINE_ITEM.get(),Items.BARREL);
        tower(g,x+96,y+18,"ridge.site","ridge.base");
        tower(g,x+128,y+18,"ridge.base","ridge.base");
        g.fill(x+98,y+36,x+112,y+38,0xffffbd7e);

        g.centeredText(font,Component.translatable("frontier.veilmatics.layout.compass"),x+231,y+5,0xff71efce);
        int head=x+214,row=y+42;
        windClearance(g,head-18,row);
        windClearance(g,head,row-18);
        windClearance(g,head,row+18);
        icon(g,head,row,RIDGE_TURBINE_ITEM.get(),false,"ridge.open_air");
        icon(g,head+18,row,POWERED_MINE_ITEM.get(),false,"ridge.plan");
        icon(g,head+36,row,Items.BARREL);
        g.fill(head+16,row+2,head+18,row+16,0xff71efce);
        g.fill(head+34,row+2,head+36,row+16,0xffffc567);
        g.fill(head+20,row+18,head+34,row+20,0xffffbd7e);
    }

    private static void windClearance(GuiGraphicsExtractor g,int x,int y) {
        boolean hover=g.mouseX()>=x && g.mouseX()<x+18 && g.mouseY()>=y && g.mouseY()<y+18;
        g.outline(x,y,17,17,hover ? 0xffecf5ff : 0xff478a88);
        if (hover) diagramTip(g,Component.translatable("frontier.veilmatics.ridge.open_air"));
    }

    static void mineOutput(GuiGraphicsExtractor g,int x,int y) {
        strip(g,x,y,POWER_CABLE_ITEM.get(),POWERED_MINE_ITEM.get(),Items.BARREL);
        tower(g,x+32,y,null,null);
        arrow(g,x+88,y+8,1,0);
        icon(g,x+96,y,Items.RAW_IRON);
        g.text(Minecraft.getInstance().font,"/",x+118,y+4,0xffaccbd9,false);
        icon(g,x+128,y,Items.RAW_COPPER);
    }

    static void chipAssembly(GuiGraphicsExtractor g,int left,int y) {
        recipe(g,left,y,FieldbookKit.CHIP);
        bin(g,left+174,y,ETCHED_CRYSTAL.get());
        sideView(g,left+132,y,MOON_STEEL.get(),ARCANE_ASSEMBLER_ITEM.get(),ARCANE_CHIP.get(),null);
    }

    /// 两只顶桶之间是给料器，下一层的铜缆同时贴两台机器。
    static void crystalHarvest(GuiGraphicsExtractor g,int left,int y,Link feeder) {
        recipe(g,left,y+9," J DQDC C",AMETHYST_COLLECTOR_ITEM.get(),1);
        int x=left+128;
        var font=Minecraft.getInstance().font;
        g.text(font,"×2",x-19,y+4,0xffffbd7e,false);
        icon(g,x,y,Items.AMETHYST_SHARD,true,"advance.collector.pair");
        arrow(g,x+24,y+8,1,0);
        feeder.setPosition(x+32,y);
        arrow(g,x+56,y+8,1,0);
        bin(g,x+64,y,Items.AMETHYST_SHARD);
        icon(g,x,y+18,AMETHYST_COLLECTOR_ITEM.get(),false,"advance.collector.stack");
        arrow(g,x+24,y+26,-1,0);
        icon(g,x+32,y+18,POWER_CABLE_ITEM.get());
        arrow(g,x+56,y+26,1,0);
        icon(g,x+64,y+18,ELECTROLYSIS_CELL_ITEM.get());
        arrow(g,x+88,y+26,1,0);
        bin(g,x+96,y+18,Items.COPPER_NUGGET);
        icon(g,x,y+36,Items.AMETHYST_CLUSTER);
        icon(g,x,y+54,Items.BUDDING_AMETHYST);
        arrow(g,x-7,y+34,0,-1);
        arrow(g,x-7,y+19,0,-1);
        g.fill(x+64,y+36,x+81,y+53,0xff3d91dc);
        g.text(font,Component.translatable("block.minecraft.water"),x+85,y+41,0xffaccbd9,false);
    }

    /// 左侧为倒挂剖面；右侧俯视同一台朝北的电解槽。两机之间仅有一个碎片桶。
    static void hangingHarvest(GuiGraphicsExtractor g,int x,int y,int width) {
        var font=Minecraft.getInstance().font;
        int column=x+18,cell=y+72;
        g.text(font,"Y ↑",x,y+5,0xffaccbd9,false);
        icon(g,column,y,Items.BUDDING_AMETHYST);
        icon(g,column,y+18,Items.AMETHYST_CLUSTER);
        icon(g,column,y+36,AMETHYST_COLLECTOR_ITEM.get(),false,"advance.collector");
        icon(g,column,y+54,Items.AMETHYST_SHARD,true,"advance.collector.stack");
        icon(g,column,cell,ELECTROLYSIS_CELL_ITEM.get());
        g.fill(column,cell+18,column+17,cell+35,0xff3d91dc);
        if (g.mouseX()>=column && g.mouseX()<column+17 && g.mouseY()>=cell+18 && g.mouseY()<cell+35)
            diagramTip(g,Component.translatable("block.minecraft.water"));
        for (int i=0;i<3;i++) icon(g,x,y+36+18*i,POWER_CABLE_ITEM.get());
        arrow(g,x+42,y+52,0,1);
        g.text(font,"×2",x+37,y+59,0xffffbd7e,false);
        arrow(g,x+42,y+72,0,1);

        int machine=x+84;
        g.fill(x+51,y,x+52,y+116,0xff375665);
        g.centeredText(font,Component.translatable("frontier.veilmatics.layout.compass"),machine+9,y+22,0xff71efce);
        icon(g,machine,cell,ELECTROLYSIS_CELL_ITEM.get());
        icon(g,machine-27,cell,POWER_CABLE_ITEM.get());
        arrow(g,machine-5,cell+8,1,0);
        bin(g,machine,cell-27,ETCHED_CRYSTAL.get());
        arrow(g,machine+8,cell-5,0,-1);
        bin(g,machine+27,cell,Items.COPPER_NUGGET);
        arrow(g,machine+22,cell+8,1,0);
        bin(g,machine,cell+27,Items.COPPER_INGOT);
        arrow(g,machine+8,cell+22,0,-1);

        var note=Component.translatable("frontier.veilmatics.advance.collector.stack");
        var lines=font.split(note,width-136);
        for (int i=0;i<Math.min(12,lines.size());i++)
            g.text(font,lines.get(i),x+136,y+10*i,0xffd5e5ee,false);
    }

    static void electricHeat(GuiGraphicsExtractor g,int left,int diagram,int y,Link chip,boolean quench) {
        chip.setPosition(diagram+70,y);
        String hint="tooltip.veilmatics.alloy_furnace.quench";
        if (!quench) {
            recipe(g,left+(diagram-left-84)/2,y,"TMTCFCRRR",ALLOY_FURNACE_ITEM.get(),1);
            sideView(g,diagram+28,y,IRON_PLATE.get(),ALLOY_FURNACE_ITEM.get(),STEEL_PLATE.get(),hint);
            return;
        }

        /// 左俯视，右剖面；炉底同一木桶中的芯片不替代炉顶电热用的另一片。
        int plan=left+(diagram-left-102)/2;
        machineRow(g,plan,y,IRON_PLATE.get(),ALLOY_FURNACE_ITEM.get(),STEEL_PLATE.get());
        icon(g,plan+42,y,POWER_CABLE_ITEM.get(),false,hint);
        arrow(g,plan+65,y+17,0,1);
        g.centeredText(Minecraft.getInstance().font,Component.translatable("frontier.veilmatics.layout.compass"),
                plan+51,y+41,0xff71efce);
        machineRow(g,diagram+28,y,IRON_PLATE.get(),ALLOY_FURNACE_ITEM.get(),STEEL_PLATE.get());
        icon(g,diagram+61,y+36,ARCANE_CHIP.get(),false,hint);
        icon(g,diagram+79,y+36,Items.WATER_BUCKET,false,hint);
        g.outline(diagram+61,y+36,36,18,0xffbd8956);
    }

    /// 两台设备朝北，桥向东传热。直轧时，压机东侧留给电机轴。
    static void heatBridge(GuiGraphicsExtractor g,int left,int diagram,int y,boolean billet) {
        recipe(g,left+(diagram-left-84)/2,y," J CMC D ",HEAT_BRIDGE_ITEM.get(),1);
        int x=diagram+3;
        for (int unit=x;unit<=x+36;unit+=36) {
            boolean press=billet && unit!=x;
            bin(g,unit,y,press ? IRON_PLATE.get() : STEEL_PLATE.get());
            icon(g,unit,y+18,press ? MECHANICAL_PRESS_ITEM.get() : ALLOY_FURNACE_ITEM.get(),false,
                    unit==x ? null : press ? "heat.billet_setup" : "heat.press");
            g.fill(unit+2,y+18,unit+16,y+20,0xffffc567);
            bin(g,unit,y+36,press ? Items.RAW_IRON : IRON_PLATE.get());
        }
        g.fill(x+38,y+34,x+52,y+36,0xffffbd7e);
        icon(g,x+18,y+18,HEAT_BRIDGE_ITEM.get(),false,billet ? "heat.billet_rule" : "heat.rule");
        g.fill(x+34,y+20,x+36,y+34,0xff71efce);
        arrow(g,x+29,y+26,1,0);
        if (billet) {
            icon(g,x+54,y+18,SHAFT_ITEM.get());
            icon(g,x+72,y+18,ELECTRIC_MOTOR_ITEM.get());
            g.fill(x+72,y+20,x+74,y+34,0xff71efce);
            arrow(g,x+79,y+26,-1,0);
            icon(g,x+90,y+18,POWER_CABLE_ITEM.get());
            g.fill(x+112,y,x+113,y+36,0xff375665);
            g.centeredText(Minecraft.getInstance().font,"Y+1",x+133,y+4,0xffaccbd9);
            bin(g,x+124,y+18,Items.COAL);
            return;
        }
        icon(g,x+54,y+18,POWER_CABLE_ITEM.get());
        g.fill(x+83,y,x+84,y+53,0xff375665);
        g.centeredText(Minecraft.getInstance().font,"Y+1",x+124,y+4,0xffaccbd9);
        bin(g,x+97,y+18,Items.COAL);
        bin(g,x+133,y+18,ARCANE_CHIP.get());
    }

    static void motorDrive(GuiGraphicsExtractor g,int left,int diagram,int y) {
        recipe(g,left+(diagram-left-84)/2,y,"DJDCSC X ",ELECTRIC_MOTOR_ITEM.get(),1);
        int x=diagram+18;
        strip(g,x,y+18,POWER_CABLE_ITEM.get(),ELECTRIC_MOTOR_ITEM.get(),SHAFT_ITEM.get(),MECHANICAL_PRESS_ITEM.get());
        g.fill(x+48,y+20,x+50,y+34,0xff71efce);
        bin(g,x+96,y+36,Items.IRON_INGOT);
        icon(g,x+96,y,IRON_PLATE.get(),true,"stack.outlet");
        g.fill(x+98,y+18,x+112,y+20,0xffffc567);
        arrow(g,x+119,y+37,0,-1);
        arrow(g,x+119,y+15,0,-1);
    }

    /// 左图俯视，右图向北展开同一条线，铁板桶上方另有一台回收铜粒的装配机。
    static void coldPress(GuiGraphicsExtractor g,int x,int y) {
        var font=Minecraft.getInstance().font;
        g.fill(x,y-4,x+278,y-3,0xff375665);
        g.fill(x+157,y,x+158,y+90,0xff375665);
        g.centeredText(font,Component.translatable("hud.veilmatics.north").append(" ↑"),x+23,y+4,0xff71efce);
        int line=x+48;
        bin(g,line,y,IRON_PLATE.get());
        icon(g,line,y+24,MECHANICAL_PRESS_ITEM.get(),false,"cold_press.drive");
        icon(g,line,y+48,Items.IRON_NUGGET,true,"cold_press.steps");
        g.text(font,"×9",line-18,y+52,0xffffbd7e,false);
        icon(g,line,y+72,POWERED_MINE_ITEM.get(),false,"survey.sort_more");
        for (int row=24;row<=72;row+=48) g.fill(line+2,y+row,line+16,y+row+2,0xffffc567);
        for (int row=0;row<3;row++) arrow(g,line-6,y+20+24*row,0,-1);

        icon(g,line+28,y+24,SHAFT_ITEM.get(),false,"cold_press.drive");
        icon(g,line+56,y+24,ELECTRIC_MOTOR_ITEM.get(),false,"cold_press.drive");
        g.fill(line+56,y+26,line+58,y+40,0xff71efce);
        icon(g,line+84,y+24,POWER_CABLE_ITEM.get(),false,"cold_press.drive");
        for (int i=0;i<3;i++) arrow(g,line+22+28*i,y+32,-1,0);
        icon(g,line+28,y+72,POWER_CABLE_ITEM.get(),false,"cold_press.drive");
        arrow(g,line+22,y+80,-1,0);

        int head=x+166;
        String copper="cold_press.copper",shafts="cold_press.shafts";
        g.centeredText(font,Component.translatable("hud.veilmatics.north").append(" →"),head+25,y+4,0xff71efce);
        icon(g,head+54,y,ETCHED_CRYSTAL.get(),true,copper);
        g.text(font,"Y+2",head+76,y+4,0xffaccbd9,false);

        icon(g,head,y+18,Items.COPPER_NUGGET,true,copper);
        icon(g,head+18,y+18,METERED_FEEDER_ITEM.get(),false,copper);
        icon(g,head+36,y+18,Items.COPPER_NUGGET,true,copper);
        icon(g,head+54,y+18,ARCANE_ASSEMBLER_ITEM.get(),false,copper);
        icon(g,head+72,y+18,Items.COPPER_INGOT,true,shafts);
        g.text(font,"Y+1",head+91,y+22,0xffaccbd9,false);

        icon(g,head,y+36,POWERED_MINE_ITEM.get(),false,"survey.sort_more");
        icon(g,head+18,y+36,Items.IRON_NUGGET,true,"cold_press.steps");
        icon(g,head+36,y+36,MECHANICAL_PRESS_ITEM.get(),false,"cold_press.drive");
        icon(g,head+54,y+36,IRON_PLATE.get(),true,shafts);
        icon(g,head+72,y+36,ARCANE_ASSEMBLER_ITEM.get(),false,shafts);
        icon(g,head+90,y+36,SHAFT_ITEM.get(),true,shafts);
        for (int i=0;i<=4;i++) {
            int edge=head+18*i+16,row=y+(i%2==0 ? 36 : 18);
            g.fill(edge,row+2,edge+2,row+16,0xffffc567);
        }
        g.text(font,"×8",head+93,y+58,0xffffbd7e,false);

        icon(g,head,y+54,SHAFT_ITEM.get());
        g.text(font,"×2  Y-1 / Y-2",head+21,y+58,0xffaccbd9,false);
        icon(g,head,y+72,Items.COBBLESTONE);
        g.text(font,"Y-3",head+21,y+76,0xffaccbd9,false);
    }

    /// 左图沿用选铁线的俯视方向。大箱西半收回锭，东半的两段平带向北送到压机后桶。
    static void ironLine(GuiGraphicsExtractor g,int x,int y) {
        var font=Minecraft.getInstance().font;
        g.fill(x,y-4,x+278,y-3,0xff375665);
        g.fill(x+195,y,x+196,y+90,0xff375665);
        icon(g,x+28,y,POWER_CABLE_ITEM.get());
        icon(g,x+84,y,SHAFT_ITEM.get(),false,"iron_line.drive");
        bin(g,x,y+18,Items.RAW_IRON);
        icon(g,x+28,y+18,ELECTROLYSIS_CELL_ITEM.get());
        icon(g,x+56,y+18,Items.IRON_INGOT,true,"iron_line.chest");
        icon(g,x+84,y+18,MECHANICAL_PRESS_ITEM.get(),false,"iron_line.drive");
        bin(g,x+112,y+18,IRON_PLATE.get());
        icon(g,x+140,y+18,ALLOY_FURNACE_ITEM.get());
        bin(g,x+168,y+18,STEEL_PLATE.get());
        for (int i=0;i<6;i++) arrow(g,x+22+28*i,y+26,1,0);

        bin(g,x+28,y+36,Items.IRON_NUGGET);
        icon(g,x,y+54,POWER_CABLE_ITEM.get());
        arrow(g,x+22,y+62,1,0);
        icon(g,x+28,y+54,ARCANE_ASSEMBLER_ITEM.get());
        icon(g,x+28,y+72,Items.CHEST,false,"iron_line.chest");
        icon(g,x+56,y+72,Items.CHEST,false,"iron_line.chest");
        g.fill(x+46,y+79,x+56,y+83,0xffbd8956);
        g.outline(x+28,y+72,46,18,0xffbd8956);
        for (int i=2;i<=3;i++) icon(g,x+56,y+18*i,BELT_ITEM.get(),false,"iron_line.chest");
        for (int i=2;i<=4;i++) {
            arrow(g,x+50,y+18*i,0,1);
            arrow(g,x+78,y+18*i,0,-1);
        }

        /// 分层只画各自顶料和槽底水；右栏单独展开压机北侧的动力。
        g.fill(x+90,y+36,x+187,y+90,0xff192f41);
        g.text(font,"Y+1",x+93,y+41,0xffaccbd9,false);
        g.text(font,"Y",x+93,y+59,0xffaccbd9,false);
        g.text(font,"Y-1",x+93,y+77,0xffaccbd9,false);
        bin(g,x+119,y+36,ETCHED_CRYSTAL.get());
        bin(g,x+142,y+36,ETCHED_CRYSTAL.get());
        bin(g,x+165,y+36,Items.COAL);
        icon(g,x+119,y+54,ELECTROLYSIS_CELL_ITEM.get());
        icon(g,x+142,y+54,ARCANE_ASSEMBLER_ITEM.get());
        icon(g,x+165,y+54,ALLOY_FURNACE_ITEM.get());
        g.fill(x+119,y+72,x+136,y+89,0xff3d91dc);
        g.text(font,Component.translatable("block.minecraft.water"),x+141,y+77,0xffaccbd9,false);

        int drive=x+227;
        g.centeredText(font,Component.translatable("hud.veilmatics.south").append(" ↓"),drive+9,y+4,0xff71efce);
        icon(g,drive,y+18,POWER_CABLE_ITEM.get());
        icon(g,drive,y+36,ELECTRIC_MOTOR_ITEM.get(),false,"iron_line.drive");
        icon(g,drive,y+54,SHAFT_ITEM.get(),false,"iron_line.drive");
        icon(g,drive,y+72,MECHANICAL_PRESS_ITEM.get(),false,"iron_line.drive");
        for (int i=2;i<=4;i++) arrow(g,drive+23,y+18*i,0,1);
    }

    /// 左为东西剖面，右为压机层俯视。井轴占西侧，压机向北出板，后口留空才从炉底取锭。
    static void minePress(GuiGraphicsExtractor g,int x,int y) {
        var font=Minecraft.getInstance().font;
        g.fill(x,y-4,x+278,y-3,0xff375665);
        g.fill(x+139,y,x+140,y+90,0xff375665);
        g.centeredText(font,Component.translatable("hud.veilmatics.east").append(" →"),x+70,y+2,0xff71efce);
        int top=y+14;
        for (int i=0;i<4;i++) g.text(font,i==0 ? "Y" : "Y-"+i,x+1,top+18*i+5,0xffaccbd9,false);
        icon(g,x+25,top,POWER_CABLE_ITEM.get());
        icon(g,x+43,top,POWERED_MINE_ITEM.get(),false,"stack.hopper");
        tower(g,x+43,top,null,null);
        g.fill(x+44,top+19,x+46,top+53,0xffaccbd9);
        g.fill(x+59,top+2,x+61,top+16,0xffffbd7e);
        icon(g,x+61,top,Items.HOPPER,false,"stack.hopper");
        arrow(g,x+87,top+8,0,1);
        icon(g,x+61,top+18,Items.FURNACE,false,"stack.press");
        icon(g,x+79,top+18,BELT_ITEM.get());
        arrow(g,x+87,top+26,-1,0);
        bin(g,x+97,top+18,Items.COAL);
        eastDrive(g,x+61,top+36,18);

        int press=x+174,row=y+40;
        g.centeredText(font,Component.literal("Y-2  ").append(Component.translatable("frontier.veilmatics.layout.compass")),
                x+211,y+2,0xff71efce);
        icon(g,press-28,row,SHAFT_ITEM.get(),false,"stack.press");
        g.centeredText(font,"Y",press-20,row+20,0xffaccbd9);
        eastDrive(g,press,row,28);
        for (int i=0;i<3;i++) arrow(g,press+22+i*28,row+8,-1,0);
        bin(g,press,row-28,IRON_PLATE.get());
        arrow(g,press+8,row-6,0,-1);
        g.text(font,IRON_PLATE.get().getDefaultInstance().getHoverName(),press+22,row-23,0xffffbd7e,false);
        g.outline(press,row+28,18,18,0xffaccbd9);
        g.text(font,Component.translatable("block.minecraft.air"),press+22,row+33,0xffaccbd9,false);
    }

    private static void eastDrive(GuiGraphicsExtractor g,int press,int y,int pitch) {
        icon(g,press,y,MECHANICAL_PRESS_ITEM.get(),false,"stack.press");
        icon(g,press+pitch,y,SHAFT_ITEM.get(),false,"stack.press");
        g.fill(press+pitch+1,y+15,press+pitch+16,y+17,0xff71efce);
        icon(g,press+2*pitch,y,ELECTRIC_MOTOR_ITEM.get(),false,"stack.press");
        g.fill(press+2*pitch,y+2,press+2*pitch+2,y+16,0xff71efce);
        icon(g,press+3*pitch,y,POWER_CABLE_ITEM.get());
    }

    /// 无序合成，不把两件原料画成固定的工作台槽位。
    private static void fluxRecipe(GuiGraphicsExtractor g,int x,int y) {
        var font=Minecraft.getInstance().font;
        icon(g,x+11,y+2,ARCANE_CHIP.get());
        g.centeredText(font,"+",x+38,y+6,0xffaccbd9);
        icon(g,x+47,y+2,STEEL_PLATE.get());
        arrow(g,x+38,y+27,0,1);
        icon(g,x+17,y+36,RESONANT_FLUX.get(),false,"catalyst.crafter");
        g.text(font,"×24",x+40,y+41,0xffffbd7e,false);
    }

    /// 俯视：向东选铁，右口与向南的装配机共用一桶。左下角单画两台机器的上下层。
    static void feederLine(GuiGraphicsExtractor g,int left,int y,Link wire,Link mine,boolean flux) {
        var font=Minecraft.getInstance().font;
        if (flux) fluxRecipe(g,left,y);
        else recipe(g,left,y+2," Z CYC S ",METERED_FEEDER_ITEM.get(),1);
        int x=left+92;
        g.fill(x-9,y,x-8,y+75,0xff375665);
        wire.setPosition(x,y);
        mine.setPosition(x+28,y);
        icon(g,x+56,y,Items.RAW_IRON,true,"feed.freight");
        g.fill(x+58,y+18,x+72,y+20,0xffffbd7e);
        icon(g,x+84,y,METERED_FEEDER_ITEM.get(),false,"feed.hopper");
        bin(g,x+112,y,Items.RAW_IRON);
        icon(g,x+140,y,ELECTROLYSIS_CELL_ITEM.get(),false,flux ? "catalyst.feed" : "36.2");
        g.fill(x+142,y,x+156,y+2,0xff71efce);
        bin(g,x+168,y,Items.IRON_INGOT);
        for (int i=0;i<6;i++) arrow(g,x+22+i*28,y+8,1,0);
        g.centeredText(font,flux ? "×1" : FEEDER_SIZES,x+101,y+23,0xffffbd7e);
        icon(g,x+140,y+19,Items.IRON_NUGGET,true,"feed.plan");
        g.fill(x+142,y+35,x+156,y+37,0xffffbd7e);
        if (flux) {
            g.text(font,"+3",x+168,y+18,0xff71efce,false);
            g.text(font,"-9",x+168,y+37,0xffffbd7e,false);
        } else g.text(font,"×9",x+123,y+24,0xffffbd7e,false);
        icon(g,x+140,y+38,ARCANE_ASSEMBLER_ITEM.get());
        bin(g,x+140,y+57,Items.IRON_INGOT);
        for (int i=1;i<=3;i++) arrow(g,x+162,y+19*i,0,1);
        icon(g,x+112,y+38,POWER_CABLE_ITEM.get());
        arrow(g,x+134,y+46,1,0);

        /// 面朝东看剖面，北在左。电解槽右边与装配机共用粒桶，不是接线口。
        g.fill(x-2,y+20,x+80,y+77,0xff192f41);
        if (flux) {
            icon(g,x+11,y+22,ETCHED_CRYSTAL.get(),false,"catalyst.top");
            icon(g,x+29,y+22,RESONANT_FLUX.get(),false,"catalyst.top");
            g.outline(x+10,y+21,38,19,0xffbd8956);
        } else bin(g,x+20,y+22,ETCHED_CRYSTAL.get());
        bin(g,x+60,y+22,ETCHED_CRYSTAL.get());
        icon(g,x,y+40,POWER_CABLE_ITEM.get(),false,"36.2");
        icon(g,x+20,y+40,ELECTROLYSIS_CELL_ITEM.get());
        g.fill(x+20,y+42,x+22,y+56,0xff71efce);
        bin(g,x+40,y+40,Items.IRON_NUGGET);
        icon(g,x+60,y+40,ARCANE_ASSEMBLER_ITEM.get());
        g.fill(x+20,y+58,x+37,y+75,0xff3d91dc);
        g.text(font,Component.translatable("block.minecraft.water"),x+41,y+63,0xffaccbd9,false);
    }

    /// 换拆包工艺时保留原送货带和右站接料桶，只替换桶下的两格。
    static void oreFreight(GuiGraphicsExtractor g,int x,int y,boolean mineOutlet,boolean waterUnpack) {
        g.fill(x,y-4,x+278,y-3,0xff375665);
        g.fill(x+56,y,x+57,y+90,0xff375665);
        g.fill(x+221,y,x+222,y+90,0xff375665);
        freightSlots(g,x,y,true);
        freightStation(g,x+76,y,Items.RAW_IRON,Items.RAW_IRON_BLOCK);
        g.centeredText(Minecraft.getInstance().font,"1 → 9",x+193,y+9,0xffffbd7e);
        if (waterUnpack) {
            sluiceUnpack(g,x+166,y+36);
        } else {
            freightSlots(g,x+224,y,false);
            freightStation(g,x+166,y+36,Items.RAW_IRON_BLOCK,Items.RAW_IRON);
            freightPulse(g,x+166,y+36);
        }
        if (mineOutlet) {
            /// 第一台合成器背面已经是井轴，石按钮贴在合成器底面。
            icon(g,x+58,y,POWERED_MINE_ITEM.get(),false,"28.2");
            g.fill(x+74,y+2,x+76,y+16,0xff71efce);
            tower(g,x+58,y,null,null);
            icon(g,x+76,y+54,Items.STONE_BUTTON,false,"outlet.button");
            g.fill(x+78,y+54,x+92,y+56,0xffff8175);
        } else {
            freightPulse(g,x+76,y);
        }
        for (int i=0;i<3;i++) icon(g,x+112+i*18,y+36,BELT_ITEM.get());
        g.centeredText(Minecraft.getInstance().font,Component.translatable("hud.veilmatics.east"),x+139,y+20,0xff71efce);
        g.fill(x+113,y+60,x+160,y+61,0xff71efce);
        arrow(g,x+160,y+60,1,0);
    }

    private static void sluiceUnpack(GuiGraphicsExtractor g,int x,int y) {
        bin(g,x,y,Items.RAW_IRON_BLOCK);
        icon(g,x,y+18,SLUICE_ITEM.get(),false,"freight.sluice");
        g.fill(x+18,y+18,x+35,y+35,0xff3d91dc);
        arrow(g,x+26,y+26,-1,0);
        bin(g,x,y+36,Items.RAW_IRON);
        g.text(Minecraft.getInstance().font,"×9",x+21,y+41,0xffffbd7e,false);

        icon(g,x+58,y-29,ARCANE_CHIP.get(),false,"freight.sluice");
        arrow(g,x+84,y-21,1,0);
        icon(g,x+94,y-29,SLUICE_ITEM.get(),false,"freight.sluice");
        icon(g,x+58,y+2,Items.RAW_IRON_BLOCK,false,"freight.sluice");
        arrow(g,x+84,y+10,1,0);
        icon(g,x+94,y+2,Items.RAW_IRON,false,"freight.sluice");
    }

    private static void freightStation(GuiGraphicsExtractor g,int x,int y,Item input,Item output) {
        bin(g,x,y,input);
        icon(g,x,y+18,CHUTE_ITEM.get(),false,"freight.filter");
        arrow(g,x+26,y+26,0,1);
        icon(g,x,y+36,Items.CRAFTER,false,"feed.freight");
        icon(g,x+18,y+36,output,true,"feed.freight");
        g.fill(x+16,y+38,x+18,y+52,0xff71efce);
    }

    /// 红色短脉冲只指向合成器，不是给滑道供电的线路。
    private static void freightPulse(GuiGraphicsExtractor g,int x,int y) {
        int red=0xffff8175;
        g.fill(x-17,y+48,x-12,y+50,red);
        g.fill(x-14,y+40,x-12,y+49,red);
        g.fill(x-12,y+40,x-6,y+42,red);
        g.fill(x-8,y+42,x-6,y+50,red);
        g.fill(x-6,y+48,x,y+50,red);
    }

    private static void freightSlots(GuiGraphicsExtractor g,int x,int y,boolean pack) {
        var font=Minecraft.getInstance().font;
        var label=Component.translatable(pack ? "frontier.veilmatics.freight.pack" : "frontier.veilmatics.freight.unpack");
        g.centeredText(font,label,x+27,y+4,0xffecf5ff);
        for (int i=0;i<9;i++) {
            int col=x+i%3*18,row=y+18+i/3*18;
            if (pack || i==0) {
                icon(g,col,row,pack ? Items.RAW_IRON : Items.RAW_IRON_BLOCK);
            } else {
                g.fill(col,row,col+17,row+17,0xff302b37);
                g.fill(col+4,row+8,col+13,row+10,0xffd7837e);
            }
        }
        if (pack) g.centeredText(font,"9 → 1",x+27,y+77,0xffffbd7e);
    }

    /// 侧剖：后桶在左，前桶在右，顶桶与下方铜缆分别贴机。
    private static void sideView(GuiGraphicsExtractor g,int x,int y,Item feed,Item machine,Item output,String cableHint) {
        machineRow(g,x,y,feed,machine,output);
        icon(g,x+42,y+36,POWER_CABLE_ITEM.get(),false,cableHint);
    }

    private static void machineRow(GuiGraphicsExtractor g,int x,int y,Item feed,Item machine,Item output) {
        bin(g,x,y+18,feed);
        arrow(g,x+29,y+26,1,0);
        icon(g,x+42,y+18,machine);
        g.fill(x+58,y+20,x+60,y+34,0xffffc567);
        arrow(g,x+72,y+26,1,0);
        bin(g,x+84,y+18,output);
    }

    static void sensorUpgrade(GuiGraphicsExtractor g,int left,int y) {
        recipe(g,left,y,FieldbookKit.SENSOR);
        int x=left+105;
        strip(g,x,y+18,ARCANE_CHIP.get(),STOCK_SENSOR_ITEM.get());
        g.fill(x+63,y,x+64,y+53,0xff426072);
        icon(g,x+76,y+5,Items.IRON_INGOT);
        icon(g,x+94,y+5,Items.COPPER_INGOT);
        icon(g,x+76,y+31,Items.IRON_NUGGET);
        icon(g,x+94,y+31,Items.COPPER_NUGGET);
        var font=Minecraft.getInstance().font;
        g.text(font,"64",x+128,y+10,0xffff9286,false);
        g.text(font,"<16",x+128,y+36,0xff71efce,false);
    }

    /// 两台机器都能用铜锭锁工艺，样品必须与机型一起标记。
    record RecipeLock(Item machine,Item sample,Component label) {
        boolean iron() { return sample==Items.RAW_IRON || sample==Items.IRON_NUGGET; }
        boolean copper() { return sample==Items.RAW_COPPER || sample==Items.COPPER_NUGGET; }
        boolean belts() { return machine==ARCANE_ASSEMBLER_ITEM.get() && sample==BELT_ITEM.get(); }

        /// 手动工艺的样品只用来选图，不一定是进料。
        static String manual(Item machine,Item sample) {
            if (machine==ELECTROLYSIS_CELL_ITEM.get() && sample==ETCHED_CRYSTAL.get()) return "salvage";
            if (machine!=ARCANE_ASSEMBLER_ITEM.get()) return null;
            if (sample==Items.COPPER_INGOT) return "cable";
            if (sample==IRON_PLATE.get()) return "shaft";
            if (sample==MOON_DRIVE.get()) return "moon_drive";
            if (sample==BELT_ITEM.get()) return "belt";
            return null;
        }
    }

    /// 电缆和木桶都是建议位置。装配机示例让出与电解槽共用的粒桶。
    record Ports(Direction front,Direction power) {
        static final Ports EXAMPLE=new Ports(Direction.NORTH,Direction.WEST);

        Component note(String key,RecipeLock lock) {
            return Component.translatable("frontier.veilmatics.ports."+key+(lock==null ? "" : "_locked"),
                    side(front),side(front.getOpposite()),side(power),side(front.getClockWise()),
                    lock==null ? "" : lock.sample().getDefaultInstance().getHoverName());
        }

        private static Component side(Direction face) {
            return Component.translatable("status.veilmatics.stock_sensor.side."+face.getSerializedName());
        }
    }

    /// 给料器的锁样只选金属示例，不能用来判断装配机的朝向或锁定工艺。
    static void processing(GuiGraphicsExtractor g,boolean recover,int left,int x,int y,Ports ports,RecipeLock lock,Item feederNugget) {
        var font=Minecraft.getInstance().font;
        Item machine=recover ? ARCANE_ASSEMBLER_ITEM.get() : ELECTROLYSIS_CELL_ITEM.get();
        if (!recover && lock!=null && (lock.sample()==Items.RAW_IRON || lock.sample()==Items.RAW_COPPER)) {
            /// 这里只知道锁定矿种，顶桶展示可选的增产搭配。
            icon(g,left,y,ETCHED_CRYSTAL.get(),false,"catalyst.locked");
            g.centeredText(font,"+",left+23,y+4,0xff71efce);
            icon(g,left+29,y,RESONANT_FLUX.get(),false,"catalyst.locked");
            g.outline(left,y,47,18,0xffbd8956);
            arrow(g,left+53,y+8,1,0);
            icon(g,left+61,y,lock.iron() ? Items.IRON_NUGGET : Items.COPPER_NUGGET,false,"catalyst.locked");
            g.text(font,"1 → 3",left+83,y+4,0xff71efce,false);
        } else {
            bin(g,left,y,ETCHED_CRYSTAL.get());
            g.text(font,ETCHED_CRYSTAL.get().getDefaultInstance().getHoverName(),left+22,y+4,0xff71efce,false);
        }
        icon(g,left,y+18,machine);
        g.text(font,machine.getDefaultInstance().getHoverName(),left+22,y+22,0xffecf5ff,false);
        if (!recover) {
            g.fill(left,y+36,left+17,y+53,0xff3d91dc);
            g.text(font,Component.translatable("block.minecraft.water"),left+22,y+40,0xffaccbd9,false);
        } else if (feederNugget!=null) {
            icon(g,left,y+36,METERED_FEEDER_ITEM.get(),false,"recovery.feed");
            arrow(g,left+27,y+44,1,0);
            icon(g,left+36,y+36,feederNugget,false,"recovery.feed");
            g.text(font,"×9",left+58,y+40,0xffffbd7e,false);
        }
        boolean both=lock==null && feederNugget==null;
        if (both || (lock!=null ? lock.iron() : feederNugget==Items.IRON_NUGGET)) {
            metal(g,both ? x : x+41,y,machine,recover,ports,Items.RAW_IRON,Items.IRON_INGOT,Items.IRON_NUGGET);
        }
        if (both || (lock!=null ? lock.copper() : feederNugget==Items.COPPER_NUGGET)) {
            metal(g,both ? x+83 : x+41,y,machine,recover,ports,Items.RAW_COPPER,Items.COPPER_INGOT,Items.COPPER_NUGGET);
        }
    }

    private static void metal(GuiGraphicsExtractor g,int x,int y,Item machine,boolean recover,Ports ports,
                              Item raw,Item ingot,Item nugget) {
        int cx=x+28,cy=y+18;
        var rear=ports.front().getOpposite();
        icon(g,cx,cy,machine);
        port(g,cx,cy,ports.front(),ingot,true);
        port(g,cx,cy,ports.power(),POWER_CABLE_ITEM.get(),false);
        port(g,cx,cy,rear,recover ? nugget : raw,false);
        if (recover) {
            int countX=rear.getStepX()==0 ? x+49 : cx+rear.getStepX()*28+2;
            g.text(Minecraft.getInstance().font,"×9",countX,rear==Direction.NORTH ? y+4 : y+40,0xffffbd7e,false);
        } else {
            port(g,cx,cy,ports.front().getClockWise(),nugget,true);
        }
    }

    private static void port(GuiGraphicsExtractor g,int cx,int cy,Direction face,Item material,boolean output) {
        int dx=face.getStepX(),dz=face.getStepZ();
        boolean wire=material==POWER_CABLE_ITEM.get();
        boolean feed=!output && (material==Items.IRON_NUGGET || material==Items.COPPER_NUGGET);
        icon(g,cx+28*dx,cy+18*dz,material,!wire,feed ? "recovery.feed" : null);
        if (dx!=0) {
            arrow(g,cx+8+14*dx,cy+8,output ? dx : -dx,0);
        } else if (output || wire) {
            int edge=cy+8+8*dz;
            g.fill(cx+2,edge,cx+16,edge+2,wire ? 0xff71efce : 0xffffc567);
        }
    }

    static void recipeLock(GuiGraphicsExtractor g,int left,int x,int y,RecipeLock lock) {
        var client=Minecraft.getInstance();
        int width=x-10-left;
        key(g,left,y,width,client.options.keyShift.getTranslatedKeyMessage());
        g.centeredText(client.font,"+",left+width/2,y+22,0xff71efce);
        key(g,left,y+35,width,client.options.keyUse.getTranslatedKeyMessage());
        int machineX=x+157;
        choices(g,machineX,y+4,lock,ELECTROLYSIS_CELL_ITEM.get(),Items.COPPER_INGOT,Items.RAW_IRON,
                Items.RAW_COPPER,ETCHED_CRYSTAL.get());
        choices(g,machineX,y+31,lock,ARCANE_ASSEMBLER_ITEM.get(),BELT_ITEM.get(),STEEL_PLATE.get(),Items.IRON_NUGGET,
                Items.COPPER_NUGGET,MOON_STEEL.get(),Items.COPPER_INGOT,IRON_PLATE.get(),MOON_DRIVE.get());
    }

    /// 左图朝北，右图展开同一台装配机上方的第五只木桶。
    static void quadChips(GuiGraphicsExtractor g,int x,int y) {
        var font=Minecraft.getInstance().font;
        g.fill(x,y-4,x+278,y-3,0xff375665);
        g.fill(x+152,y,x+153,y+90,0xff375665);
        g.centeredText(font,Component.translatable("hud.veilmatics.north").append(" ↑"),x+28,y+3,0xff71efce);
        g.centeredText(font,"Y",x+76,y+3,0xffaccbd9);
        bin(g,x+67,y+14,ARCANE_CHIP.get());
        g.text(font,"×4",x+89,y+19,0xffffbd7e,false);
        arrow(g,x+75,y+36,0,-1);
        bin(g,x+27,y+42,CHARGED_MOON_CELL.get());
        arrow(g,x+55,y+50,1,0);
        icon(g,x+67,y+42,ARCANE_ASSEMBLER_ITEM.get(),false,"quad.base");
        g.fill(x+69,y+42,x+83,y+44,0xffffbd7e);
        arrow(g,x+95,y+50,1,0);
        bin(g,x+107,y+42,MOON_CELL.get());
        arrow(g,x+75,y+64,0,-1);
        bin(g,x+67,y+70,MOON_STEEL.get());
        g.text(font,"×4",x+89,y+75,0xffffbd7e,false);

        g.centeredText(font,"Y+1",x+215,y+3,0xffaccbd9);
        icon(g,x+206,y+20,Items.BARREL,false,"quad.top");
        g.fill(x+214,y+38,x+215,y+51,0xffbd8956);
        g.outline(x+166,y+51,98,28,0xffbd8956);
        icon(g,x+173,y+56,MOON_DRIVE.get(),false,"quad.top");
        g.text(font,"×1",x+194,y+61,0xff71efce,false);
        icon(g,x+221,y+56,ETCHED_CRYSTAL.get(),false,"quad.top");
        g.text(font,"×4",x+242,y+61,0xffffbd7e,false);
    }

    /// 左图两路对送同一顶桶。铜框内是各自的补足目标，不是装配机每批的用量。
    static void restock(GuiGraphicsExtractor g,int x,int y,boolean belts) {
        var font=Minecraft.getInstance().font;
        String top=belts ? "restock.belt_top" : "restock.top";
        Item right=belts ? Items.COPPER_INGOT : MOON_STEEL.get();
        g.fill(x,y-4,x+278,y-3,0xff375665);
        g.fill(x+160,y,x+161,y+90,0xff375665);
        g.centeredText(font,"Y+1",x+80,y+3,0xffaccbd9);
        icon(g,x+71,y+23,Items.BARREL,false,top);
        g.fill(x+79,y+41,x+80,y+55,0xffbd8956);
        g.outline(x+37,y+55,86,26,0xffbd8956);
        for (int side=-1;side<=1;side+=2) {
            Item part=side<0 ? STEEL_PLATE.get() : right;
            bin(g,x+71+64*side,y+23,part);
            icon(g,x+71+32*side,y+23,METERED_FEEDER_ITEM.get(),false,top);
            arrow(g,x+80+48*side,y+31,-side,0);
            arrow(g,x+80+16*side,y+31,-side,0);
            int slot=x+64+21*side;
            icon(g,slot,y+59,part,false,top);
            g.text(font,"×4",slot+20,y+64,0xffffbd7e,false);
        }

        g.centeredText(font,"Y",x+219,y+3,0xffaccbd9);
        bin(g,x+210,y+14,belts ? BELT_ITEM.get() : MOON_DRIVE.get());
        g.text(font,belts ? "×8" : "×4",x+232,y+19,0xffffbd7e,false);
        arrow(g,x+218,y+36,0,-1);
        icon(g,x+210,y+42,ARCANE_ASSEMBLER_ITEM.get(),false,belts ? "restock.belt_base" : "restock.base");
        g.fill(x+212,y+42,x+226,y+44,0xffffbd7e);
        icon(g,x+178,y+42,POWER_CABLE_ITEM.get());
        arrow(g,x+202,y+50,1,0);
        arrow(g,x+218,y+64,0,-1);
        bin(g,x+210,y+70,belts ? SHAFT_ITEM.get() : Items.COPPER_INGOT);
        g.text(font,"×2",x+232,y+75,0xffffbd7e,false);
    }

    private static void key(GuiGraphicsExtractor g,int x,int y,int width,Component binding) {
        var font=Minecraft.getInstance().font;
        g.fill(x,y,x+width,y+18,0xff223e50);
        g.outline(x,y,width,18,0xff426072);
        g.centeredText(font,font.plainSubstrByWidth(binding.getString(),width-6),x+width/2,y+5,0xffecf5ff);
    }

    private static void choices(GuiGraphicsExtractor g,int machineX,int y,RecipeLock lock,Item machine,Item... samples) {
        var font=Minecraft.getInstance().font;
        int pitch=samples.length>4 ? 18 : 28;
        for (int i=0;i<samples.length;i++) {
            int cell=machineX-29-pitch*(samples.length-1-i);
            if (i>0 && pitch==28) g.text(font,"/",cell-8,y+4,0xffaccbd9,false);
            String process=RecipeLock.manual(machine,samples[i]);
            icon(g,cell,y,samples[i],false,process==null ? null : "lock."+process);
            if (process!=null) g.fill(cell+1,y+18,cell+16,y+20,0xffffbd7e);
            if (samples[i]==BELT_ITEM.get()) g.fill(cell+17,y,cell+18,y+18,0xff7192ac);
            if (lock!=null && lock.machine()==machine && lock.sample()==samples[i]) {
                g.outline(cell,y,18,18,0xff71efce);
                g.fill(cell+1,y-2,cell+16,y,0xff71efce);
            }
        }
        arrow(g,machineX-6,y+8,1,0);
        icon(g,machineX,y,machine);
    }

    /// 井和探头相向夹着同一只木桶，信号从探头背后绕回井口。
    static void stockControl(GuiGraphicsExtractor g,int left,int diagram,int y) {
        recipe(g,left+(diagram-left-84)/2,y,FieldbookKit.SENSOR);
        int x=diagram+16;
        icon(g,x,y,POWER_CABLE_ITEM.get());
        arrow(g,x+22,y+8,1,0);
        icon(g,x+28,y,POWERED_MINE_ITEM.get());
        arrow(g,x+50,y+8,1,0);
        icon(g,x+56,y,Items.BARREL);
        arrow(g,x+78,y+8,-1,0);
        icon(g,x+84,y,STOCK_SENSOR_ITEM.get(),false,"stock.warehouse");
        int red=0xffe96155;
        g.fill(x+101,y+7,x+122,y+10,red);
        g.fill(x+119,y+7,x+122,y+46,red);
        g.fill(x+35,y+43,x+122,y+46,red);
        g.fill(x+35,y+24,x+38,y+46,red);
        arrow(g,x+36,y+23,0,-1);
        icon(g,x+70,y+36,Items.REDSTONE);
    }

    static void powerControl(GuiGraphicsExtractor g,int left,int diagram,int y) {
        int x=left+(diagram-left-121)/2;
        circuit(g,x,y+3,true);
        circuit(g,x,y+31,false);
        recipe(g,diagram,y,"XHX T    ",POWER_DISCONNECT_ITEM.get(),1);
        recipe(g,diagram+83,y,"DXDCECDXD",POWER_ACCUMULATOR_ITEM.get(),1);
    }

    /// 两台给料器各锁一种匣。上层监测退匣桶，不把探头当作充电设备。
    static void cellPower(GuiGraphicsExtractor g,int x,int y) {
        recipe(g,x-84,y,"DEDCVC X ",MOON_CELL_GENERATOR_ITEM.get(),1);
        var font=Minecraft.getInstance().font;
        g.text(font,Component.translatable("frontier.veilmatics.cell.return"),x,y+4,0xff71efce,false);
        g.text(font,Component.translatable("frontier.veilmatics.cell.supply"),x,y+22,0xffffbd7e,false);
        chargedBin(g,x,y+35);
        icon(g,x+30,y+35,METERED_FEEDER_ITEM.get(),false,"cell.full");
        chargedBin(g,x+60,y+35);
        icon(g,x+90,y+35,MOON_CELL_GENERATOR_ITEM.get());
        icon(g,x+120,y+35,POWER_CABLE_ITEM.get());
        icon(g,x+150,y+35,POWERED_MINE_ITEM.get());
        icon(g,x+180,y+35,Items.BARREL);
        for (int i=0;i<6;i++) arrow(g,x+23+i*30,y+43,1,0);
        arrow(g,x+98,y+26,0,-1);
        icon(g,x+90,y,MOON_CELL.get(),true,"cell.empty");
        arrow(g,x+113,y+8,1,0);
        icon(g,x+120,y,METERED_FEEDER_ITEM.get(),false,"cell.empty");
        arrow(g,x+143,y+8,1,0);
        icon(g,x+150,y,MOON_CELL.get(),true,"cell.empty");
        arrow(g,x+173,y+8,-1,0);
        icon(g,x+180,y,STOCK_SENSOR_ITEM.get(),false,"cell.sensor");
        g.text(font,"≥1",x+181,y+22,0xffffbd7e,false);
    }

    /// 左图沿东西剖开，右图分层看供电台正面和谐振器北侧。两套水轮各传一条轴。
    static void cellRoute(GuiGraphicsExtractor g,int x,int y) {
        var font=Minecraft.getInstance().font;
        g.fill(x,y-4,x+278,y-3,0xff375665);
        g.fill(x+158,y,x+159,y+90,0xff375665);
        g.fill(x+212,y+15,x+213,y+90,0xff375665);
        g.centeredText(font,Component.translatable("hud.veilmatics.east").append(" →"),x+79,y+4,0xff71efce);
        int a=x+23, b=a+28, c=b+28;
        int middle=y+45, bottom=y+72;
        for (int i=0;i<3;i++) g.text(font,i==0 ? "Y" : "Y-"+i,x,y+22+i*27,0xffaccbd9,false);

        icon(g,a,y+18,Items.BARREL,false,"cell_route.barrel");
        icon(g,b,y+18,BELT_ITEM.get());
        icon(g,c,y+18,BELT_ITEM.get());
        icon(g,a,middle,CHUTE_ITEM.get(),false,"cell_route.barrel");
        icon(g,c,middle,MECHANICAL_LIFT_ITEM.get(),false,"cell_route.wheel");
        icon(g,c+28,middle,SHAFT_ITEM.get());
        icon(g,c+56,middle,WATER_WHEEL_ITEM.get(),false,"cell_route.wheel");
        g.fill(c+56,bottom,c+73,bottom+17,0xff3d91dc);
        arrow(g,c+64,bottom+8,0,1);
        bin(g,a,bottom,MOON_CELL.get());
        icon(g,b,bottom,MOON_RESONATOR_ITEM.get(),false,"cell_route.wheel");
        bin(g,c,bottom,CHARGED_MOON_CELL.get());
        for (int i=0;i<2;i++) {
            arrow(g,a+22+28*i,y+26,-1,0);
            arrow(g,c+22+28*i,middle+8,-1,0);
            arrow(g,a+22+28*i,bottom+8,1,0);
            arrow(g,a+8,y+40+27*i,0,1);
            arrow(g,c+8,y+40+27*i,0,-1);
        }

        g.centeredText(font,"Y",x+177,y+4,0xffaccbd9);
        g.centeredText(font,Component.translatable("frontier.veilmatics.layout.compass"),x+216,y+4,0xff71efce);
        g.centeredText(font,"Y-2",x+262,y+4,0xffaccbd9);
        icon(g,x+173,y+18,Items.BARREL,false,"cell_route.barrel");
        icon(g,x+173,y+36,MOON_CELL_GENERATOR_ITEM.get(),false,"cell_route.barrel");
        icon(g,x+173,y+54,POWERED_MINE_ITEM.get());
        icon(g,x+173,y+72,Items.BARREL);
        for (int i=0;i<3;i++) arrow(g,x+197,y+36+i*18,0,1);
        arrow(g,x+205,y+36,0,-1);
        icon(g,x+231,y+18,WATER_WHEEL_ITEM.get(),false,"cell_route.wheel");
        g.fill(x+250,y+18,x+267,y+35,0xff3d91dc);
        arrow(g,x+258,y+26,0,1);
        icon(g,x+231,middle,SHAFT_ITEM.get());
        icon(g,x+231,bottom,MOON_RESONATOR_ITEM.get(),false,"cell_route.wheel");
        arrow(g,x+239,y+40,0,1);
        arrow(g,x+239,y+67,0,1);
    }

    /// 断开上游后余电仍可放出；切断下游才隔离负载。
    private static void circuit(GuiGraphicsExtractor g,int x,int y,boolean upstream) {
        icon(g,x,y,STEAM_GENERATOR_ITEM.get());
        icon(g,x+(upstream ? 32 : 64),y,POWER_DISCONNECT_ITEM.get(),false,upstream ? "power.zone" : "power.shed");
        icon(g,x+(upstream ? 64 : 32),y,POWER_ACCUMULATOR_ITEM.get(),false,"power.reserve");
        icon(g,x+96,y,POWERED_MINE_ITEM.get());
        arrow(g,x+24,y+8,1,0);
        arrow(g,x+(upstream ? 88 : 56),y+8,1,0);
        int stop=x+(upstream ? 56 : 88);
        for (int i=-3;i<=3;i++) {
            g.fill(stop+i,y+8+i,stop+i+2,y+10+i,0xfff16a59);
            g.fill(stop+i,y+8-i,stop+i+2,y+10-i,0xfff16a59);
        }
    }

    /// 左边俯视同层接线，右栏单列顶桶和槽底；装配机顶桶用的是第二片晶片。
    private static void trialPorts(GuiGraphicsExtractor g,int x,int y,boolean etch,Link cable) {
        bin(g,x+18,y,etch ? ETCHED_CRYSTAL.get() : MOON_CELL.get());
        cable.setPosition(x,y+18);
        icon(g,x+18,y+18,etch ? ELECTROLYSIS_CELL_ITEM.get() : ARCANE_ASSEMBLER_ITEM.get());
        if (etch) bin(g,x+36,y+18,Items.COPPER_NUGGET);
        bin(g,x+18,y+36,etch ? Items.COPPER_INGOT : STEEL_PLATE.get());

        var font=Minecraft.getInstance().font;
        g.fill(x+55,y,x+56,y+54,0xff426072);
        int column=x+58;
        icon(g,column,y,etch ? Items.AMETHYST_SHARD : ETCHED_CRYSTAL.get(),true,etch ? null : "survey.reserve");
        g.centeredText(font,"Y+1",column+9,y+18,0xffaccbd9);
        if (etch) {
            g.centeredText(font,"Y-1",column+9,y+28,0xffaccbd9);
            g.fill(column,y+37,column+17,y+54,0xff3d91dc);
            if (g.mouseX()>=column && g.mouseX()<column+17 && g.mouseY()>=y+37 && g.mouseY()<y+54)
                diagramTip(g,Component.translatable("block.minecraft.water"));
        }
    }

    static void draw(GuiGraphicsExtractor g,int page,int x,int y,Link cable) {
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
                recipe(g,other,y,LineRecipe.BELT);
            }
            case 5 -> {
                recipe(g,x,y,LineRecipe.BELT);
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
                recipe(g,x,y,LineRecipe.INFUSER);
                barrel(g,other,y);
            }
            case 9 -> {
                strip(g,x,y+3,MOON_STEEL.get(),MECHANICAL_PRESS_ITEM.get());
                strip(g,x+96,y+3,Items.STONE_PICKAXE,MOON_INFUSER_ITEM.get());
                pressLine(g,x,y+31);
            }
            case 10 -> {
                var font=Minecraft.getInstance().font;
                pressLine(g,x,y+3);
                g.text(font,"×24",x+86,y+8,0xff71efce,false);
                icon(g,x,y+31,IRON_PLATE.get());
                g.text(font,"24 = 4 + 2 + 17 + 1",x+24,y+36,0xffffbd7e,false);
            }
            case 11 -> indoorTrial(g,x,y);
            case 12 -> {
                recipe(g,x,y,"TMTCFCRRR",ALLOY_FURNACE_ITEM.get(),1);
                recipe(g,other,y,"RRRR RRRR",Items.FURNACE,1);
            }
            case 13 -> {
                recipe(g,x,y," C MD  C ",MOON_DRIVE.get(),4);
                recipe(g,other,y,LineRecipe.BELT);
            }
            case 14 -> {
                recipe(g,x,y," C DAD C ",MOON_CELL.get(),2);
                recipe(g,other,y,LineRecipe.INFUSER);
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
                recipe(g,x,y,"CBCM M   ",SLUICE_ITEM.get(),1,"sluice.sift");
                cellLoop(g,other,y);
            }
            case 18 -> {
                recipe(g,x,y,"TMTCFCRRR",ALLOY_FURNACE_ITEM.get(),1);
                recipe(g,other,y,"I I I    ",Items.BUCKET,1);
            }
            case 19 -> {
                recipe(g,x,y,LineRecipe.GENERATOR);
                recipe(g,other,y,LineRecipe.CABLE);
            }
            case 20 -> {
                recipe(g,x,y,LineRecipe.CELL);
                trialPorts(g,other,y,true,cable);
            }
            case 21 -> {
                recipe(g,x,y,LineRecipe.ASSEMBLER);
                trialPorts(g,other,y,false,cable);
            }
            case 22 -> {
                bin(g,x+7,y,MOON_CELL.get());
                arrow(g,x+37,y+8,1,0);
                icon(g,x+53,y,MOON_INFUSER_ITEM.get());
                g.centeredText(Minecraft.getInstance().font,"/",x+78,y+5,0xffaccbd9);
                icon(g,x+86,y,MOON_RESONATOR_ITEM.get());
                arrow(g,x+119,y+8,1,0);
                bin(g,x+131,y,CHARGED_MOON_CELL.get());

                /// 换匣和交钢共用一台机器，不是满匣直接变成月钢。
                bin(g,x+7,y+18,CHARGED_MOON_CELL.get());
                bin(g,x+7,y+36,IRON_PLATE.get());
                icon(g,x+69,y+27,MOON_INFUSER_ITEM.get(),false,"trial.history");
                bin(g,x+131,y+18,MOON_CELL.get());
                bin(g,x+131,y+36,MOON_STEEL.get());
                for (int row=26;row<=44;row+=18) {
                    arrow(g,x+47,y+row,1,0);
                    arrow(g,x+109,y+row,1,0);
                }
                g.fill(x+56,y+26,x+57,y+45,0xff71efce);
                g.fill(x+56,y+35,x+69,y+36,0xff71efce);
                g.fill(x+87,y+35,x+101,y+36,0xff71efce);
                g.fill(x+100,y+26,x+101,y+45,0xff71efce);
            }
            case 23 -> {
                strip(g,x,y+3,STEAM_GENERATOR_ITEM.get(),POWER_CABLE_ITEM.get(),ELECTROLYSIS_CELL_ITEM.get());
                strip(g,x,y+31,ETCHED_CRYSTAL.get(),ARCANE_ASSEMBLER_ITEM.get(),MOON_CELL.get());
            }
            case 24 -> {
                recipe(g,x,y,LineRecipe.RESONATOR);
                recipe(g,other,y,LineRecipe.BELT);
            }
        }
    }
}
