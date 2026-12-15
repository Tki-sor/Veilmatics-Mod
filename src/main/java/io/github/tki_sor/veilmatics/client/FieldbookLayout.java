package io.github.tki_sor.veilmatics.client;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

/// 俯视图北朝上，坐标分别以装配机或河道泵为原点。
final class FieldbookLayout {
    private static final String[][] FLOORS={
            {".....v<<<<", "....xvx.M^", "...SAoRONo", "....p...I.", "....p....."},
            {"..........", "...xxxx...", ".bGxP.P.#.", "...xEn....", "....C....."}
    };
    private static final String[][] PUMP={
            {"w>v", "Yxv", "efb", "..g", "..x"},
            {"...", ".x.", ".x.", ".xK", ".xx"}
    };
    private static final int OUTLET=0xffffc567, BARREL=0xffbd8956;

    private FieldbookLayout() {}

    private static boolean hasTopBarrel(int floor,char machine) {
        return floor==1 && (machine=='G' || machine=='E');
    }

    /// 每个实际格只算一次。桶内图标不是投料清单，侧剖面只多出上方的桶。
    static Map<Item,Integer> lineParts() {
        var parts=new LinkedHashMap<Item,Integer>();
        for (int floor=0;floor<FLOORS.length;floor++) {
            for (var row:FLOORS[floor]) {
                for (int col=0;col<row.length();col++) {
                    char c=row.charAt(col);
                    // The inlet run is optional: a single bucket can prime the cell instead.
                    if (c=='.' || c=='p' || c=='#') continue;
                    parts.merge(barrel(c) ? Items.BARREL : item(c),1,Integer::sum);
                    if (hasTopBarrel(floor,c)) parts.merge(Items.BARREL,1,Integer::sum);
                }
            }
        }
        return parts;
    }

    static void draw(GuiGraphicsExtractor g,int floor,int x,int y) {
        grid(g,FLOORS[floor],floor,x,y,4,2,false);
        int key=x+190;
        g.text(Minecraft.getInstance().font,Component.translatable("frontier.veilmatics.layout.compass"),
                key,y+3,0xffecf5ff,false);
        legend(g,key,y+17,'B',"block.minecraft.barrel");
        legend(g,key,y+35,'A',"frontier.veilmatics.layout.front");
        if (floor==0) {
            legend(g,key,y+53,'<',"frontier.veilmatics.layout.belt");
            legend(g,key,y+71,'p',"frontier.veilmatics.layout.inlet");
        } else {
            var font=Minecraft.getInstance().font;
            g.text(font,"Y="+(floor+1),key,y+58,0xffaccbd9,false);
            g.text(font,"Y="+floor,key,y+76,0xffaccbd9,false);
        }
    }

    static void pump(GuiGraphicsExtractor g,int x,int y) {
        var font=Minecraft.getInstance().font;
        for (int floor=0;floor<PUMP.length;floor++) {
            int left=x+10+floor*78;
            var label=Component.translatable("frontier.veilmatics.pump."+(floor==0 ? "lower" : "upper"));
            g.centeredText(font,label,left+27,y-11,0xff71efce);
            grid(g,PUMP[floor],floor,left,y,0,1,true);
        }
        g.fill(x+154,y-11,x+155,y+89,0xff375665);
        g.centeredText(font,RIVER_PUMP_ITEM.get().getDefaultInstance().getHoverName(),x+217,y-11,0xffffbd7e);
        FieldbookDiagrams.pumpKit(g,x+179,y+3);
    }

    private static void grid(GuiGraphicsExtractor g,String[] rows,int floor,int x,int y,
                             int originX,int originZ,boolean pump) {
        for (int row=0;row<rows.length;row++) {
            for (int col=0;col<rows[row].length();col++) {
                char c=rows[row].charAt(col);
                int left=x+col*18,top=y+row*18;
                tile(g,c,left,top);
                if (!pump && hasTopBarrel(floor,c)) {
                    int stack=x+(c=='G' ? 222 : 254);
                    if (topFeed(g,stack,y+53,c,col-originX,floor,row-originZ))
                        g.outline(left,top,18,18,0xffffffff);
                }
                boolean bridge=pump && c=='x' && PUMP[1-floor][row].charAt(col)=='x';
                if (bridge) g.outline(left,top,18,18,0xff71efce);
                if (c=='.' || g.mouseX()<left || g.mouseX()>=left+18
                        || g.mouseY()<top || g.mouseY()>=top+18) continue;
                var hint=Component.literal("("+(col-originX)+", "+floor+", "+(row-originZ)+")  ").append(tileName(c));
                Direction dir=direction(c);
                if (dir!=null) hint.append(" · ").append(Component.translatable("hud.veilmatics."+dir.getName()));
                String note=c=='p' || c=='E' ? "layout.inlet_hint" : null;
                if (c=='o' || c=='O') note="cell."+(c=='o' ? "empty" : "full");
                if (pump) {
                    String role=switch (c) {
                        case 'Y' -> "intake";
                        case 'K','g','b' -> "steam";
                        case 'e','f' -> "empty";
                        case 'w','>','v' -> "full";
                        default -> bridge ? "cable" : null;
                    };
                    if (role!=null) note="pump."+role;
                }
                if (!pump && crystalColumn(row,col)) {
                    char other=FLOORS[1-floor][row].charAt(col);
                    var port=Component.literal(floor==0 ? "↑ Y=1 · " : "↓ Y=0 · ").append(tileName(other));
                    if (floor==0) FieldbookDiagrams.diagramTip(g,hint,port);
                    else FieldbookDiagrams.diagramTip(g,hint,port,Component.translatable(
                            other=='A' ? "frontier.veilmatics.layout.prime" : "frontier.veilmatics.layout.first_cell"));
                } else if (note==null) g.setTooltipForNextFrame(hint,g.mouseX(),g.mouseY());
                else FieldbookDiagrams.diagramTip(g,hint,Component.translatable("frontier.veilmatics."+note));
                g.outline(left,top,18,18,0xffffffff);
            }
        }
    }

    private static boolean crystalColumn(int row,int col) {
        char machine=FLOORS[0][row].charAt(col);
        return (machine=='A' || machine=='R') && FLOORS[1][row].charAt(col)=='P';
    }

    private static Component tileName(char c) {
        var name=item(c).getDefaultInstance().getHoverName();
        return barrel(c) ? Component.translatable("block.minecraft.barrel").append(" · ").append(name) : name;
    }

    /// 两个顶桶的位置跟着同列机器，悬停时在俯视图上标出对应工位。
    private static boolean topFeed(GuiGraphicsExtractor g,int x,int y,char machine,int dx,int floor,int dz) {
        char feed=machine=='G' ? 'K' : 'a';
        tile(g,feed,x,y);
        tile(g,machine,x,y+18);
        if (g.mouseX()<x || g.mouseX()>=x+18 || g.mouseY()<y || g.mouseY()>=y+36) return false;
        var heading=Component.literal("("+dx+", "+(floor+1)+", "+dz+")  ")
                .append(Component.translatable("block.minecraft.barrel")).append(" · ")
                .append(item(feed).getDefaultInstance().getHoverName());
        FieldbookDiagrams.diagramTip(g,heading,Component.literal("↓ ").append(item(machine).getDefaultInstance().getHoverName()));
        return true;
    }

    private static void legend(GuiGraphicsExtractor g,int x,int y,char c,String label) {
        tile(g,c,x,y);
        g.text(Minecraft.getInstance().font,Component.translatable(label),x+22,y+5,0xffaccbd9,false);
    }

    private static boolean barrel(char c) { return "BSIoOMbPnCweKa".indexOf(c)>=0; }

    private static Direction direction(char c) {
        return switch (c) {
            case '^','N','E','Y' -> Direction.NORTH;
            case 'A','R','G','>' -> Direction.EAST;
            case 'v','g' -> Direction.SOUTH;
            case '<','f' -> Direction.WEST;
            default -> null;
        };
    }

    private static void tile(GuiGraphicsExtractor g,char c,int x,int y) {
        g.fill(x,y,x+17,y+17,c=='.' ? 0xff172e40 : c=='p' ? 0xff163d52 : 0xff234257);
        if (c=='.') return;
        Direction dir=direction(c);
        if (c=='^' || c=='<' || c=='v' || c=='>') {
            FieldbookDiagrams.arrow(g,x+8,y+8,dir.getStepX(),dir.getStepZ());
            if (g.mouseX()>=x && g.mouseX()<x+18 && g.mouseY()>=y && g.mouseY()<y+18)
                Fieldbook.mark(item(c).getDefaultInstance(),x,y);
            return;
        }
        Fieldbook.icon(g,item(c).getDefaultInstance(),x+1,y+1);
        if (barrel(c)) g.outline(x,y,18,18,BARREL);
        if (dir==Direction.NORTH) g.fill(x+2,y,x+16,y+2,OUTLET);
        if (dir==Direction.EAST) g.fill(x+16,y+2,x+18,y+16,OUTLET);
        if (dir==Direction.SOUTH) g.fill(x+2,y+16,x+16,y+18,OUTLET);
        if (dir==Direction.WEST) g.fill(x,y+2,x+2,y+16,OUTLET);
    }

    private static Item item(char c) {
        return switch (c) {
            case 'A' -> ARCANE_ASSEMBLER_ITEM.get();
            case 'R' -> MOON_RESONATOR_ITEM.get();
            case 'N' -> MOON_INFUSER_ITEM.get();
            case 'G','g' -> STEAM_GENERATOR_ITEM.get();
            case 'Y' -> RIVER_PUMP_ITEM.get();
            case 'f' -> METERED_FEEDER_ITEM.get();
            case 'E' -> ELECTROLYSIS_CELL_ITEM.get();
            case 'p' -> FLUID_PIPE_ITEM.get();
            case 'x' -> POWER_CABLE_ITEM.get();
            case '^','<','v','>' -> BELT_ITEM.get();
            case 'S' -> STEEL_PLATE.get();
            case 'I' -> IRON_PLATE.get();
            case 'M' -> MOON_STEEL.get();
            case 'o' -> MOON_CELL.get();
            case 'O' -> CHARGED_MOON_CELL.get();
            case 'P' -> ETCHED_CRYSTAL.get();
            case 'C' -> Items.COPPER_INGOT;
            case 'n' -> Items.COPPER_NUGGET;
            case 'b','w' -> Items.WATER_BUCKET;
            case 'e' -> Items.BUCKET;
            case 'K' -> Items.COAL;
            case 'a' -> Items.AMETHYST_SHARD;
            case 'B' -> Items.BARREL;
            case '#' -> Items.STONE;
            default -> throw new IllegalArgumentException("Unknown layout symbol "+c);
        };
    }
}
