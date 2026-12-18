package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/// Compact, non-production description of the *formed* steelwork. Positions
/// are relative to the controller; original server blocks remain authoritative.
public final class PressHullSketch {
    public static final int COLUMN=1,CROWN=2,RAM=3,DIE=4;
    private static final int STEP=4;
    public record Cell(BlockPos pos,int kind,int joins) {
        public boolean joins(Direction face){return (joins & 1<<face.get3DDataValue())!=0;}
    }
    public static int[] encode(BlockPos base,VoxelPlant.Snapshot s){
        if(!s.formed()||!PressHallPlan.FAMILY.equals(s.family()))return new int[0];
        var nodes=new ArrayList<Cell>();
        for(var part:s.parts().values()){
            int kind=switch(part.role()){
                case PressHallPlan.COLUMN->COLUMN;case PressHallPlan.BEAM->CROWN;
                case PressHallPlan.RAM->RAM;case PressHallPlan.BED->DIE;default->0;
            };
            if(kind!=0)nodes.add(new Cell(part.pos().subtract(base),kind,~part.exposedMask()&63));
        }
        nodes.sort(Comparator.comparingLong(c->c.pos().asLong()));int[] out=new int[nodes.size()*STEP];
        int i=0;for(var c:nodes){out[i++]=c.pos.getX();out[i++]=c.pos.getY();out[i++]=c.pos.getZ();out[i++]=c.kind|c.joins<<3;}
        return out;
    }
    public static List<Cell> decode(int[] packed){
        if(packed.length%STEP!=0||packed.length>VoxelPlant.PART_LIMIT*STEP)return List.of();
        var safe=new ArrayList<Cell>(packed.length/STEP);
        for(int i=0;i<packed.length;i+=STEP){
            int x=packed[i],y=packed[i+1],z=packed[i+2],flags=packed[i+3];
            if(x<-512||x>512||y<-512||y>512||z<-512||z>512||flags<0||flags>>>9!=0)return List.of();
            int kind=flags&7;if(kind<COLUMN||kind>DIE)return List.of();
            safe.add(new Cell(new BlockPos(x,y,z),kind,flags>>3));
        }return List.copyOf(safe);
    }
    private PressHullSketch(){}
}
