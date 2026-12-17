package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/// Two examples in the research shelf. Formation never calls this class: no fixed stencil is required.
public final class GlassworksLayouts{
    public record Sample(int size,BlockPos core,BlockPos inlet,BlockPos freeTap,BlockPos rollingTap,
                         List<BlockPos> baths,List<BlockPos> coils,Map<BlockPos,BlockState> cells){}
    static BlockState mouth(Direction d,boolean out){return GLASSWORKS_MOUTH.get().defaultBlockState()
        .setValue(GlassworksBlock.Mouth.FACING,d).setValue(GlassworksBlock.Mouth.OUTLET,out);}
    public static Sample exhibit(BlockPos p,int n){
        if(n!=3&&n!=5)throw new IllegalArgumentException("unrecognised exhibit");
        var in=p.offset(n-1,0,n-1);var free=p.offset(0,0,1);var sheet=p.offset(n-1,n-1,n-1);
        var coils=n==3?List.of(p.offset(1,0,0)):List.of(p.offset(1,0,0),p.offset(2,0,0));
        var baths=n==3?List.of(p.offset(0,1,1)):List.of(p.offset(0,1,3),p.offset(4,1,3));
        var cells=new LinkedHashMap<BlockPos,BlockState>();
        for(int y=0;y<n;y++)for(int x=0;x<n;x++)for(int z=0;z<n;z++){
            if(n==3 ? x==1&&z==1&&y>=1 : z==2&&(y==1||y==2)||x>=3&&z<=1&&y>=1||z==0&&y==4)continue;
            var a=p.offset(x,y,z);
            var s=a.equals(p)?GLASSWORKS_CORE.get().defaultBlockState():a.equals(in)?mouth(EAST,false):
                a.equals(free)?mouth(WEST,true):a.equals(sheet)?mouth(EAST,true):baths.contains(a)?
                GLASSWORKS_BATH.get().defaultBlockState():coils.contains(a)?GLASSWORKS_ELECTRODE.get().defaultBlockState():PLANT_FRAME.get().defaultBlockState();
            cells.put(a,s);
        }
        return new Sample(n,p,in,free,sheet,baths,coils,Map.copyOf(cells));
    }
}
