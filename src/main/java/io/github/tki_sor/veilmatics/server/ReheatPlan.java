package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/// Representative legal plants. The exhibited path and fuel zone come from
/// the live stock-clearance planner, not a separate hand-drawn demonstration.
public final class ReheatPlan{
    public record View(Map<BlockPos,BlockState> skin,List<BlockPos> way,int soak,boolean broad,boolean tiered){
        public int travel(){int total=0;for(int i=1;i<way.size();i++)total+=WalkingHearth.workBetween(broad?2:1,way.get(i-1),way.get(i));return total;}
        public int firing(){return broad?8:4;}
        public int water(){return broad?1000:250;}
        public int lift(){return broad?600:200;}
        public int ticks(){return 10*(way.size()+firing())+(broad?40:20)+5*((lift()+499)/500);}
    }
    static void put(Map<BlockPos,BlockState> m,BlockPos p,Block b){m.put(p,b.defaultBlockState());}
    static void face(Map<BlockPos,BlockState> m,BlockPos p,Block b,Direction d){m.put(p,b.defaultBlockState().setValue(ReheatParts.Port.FACING,d));}
    public static View show(boolean wide){return show(wide,false);}
    public static View show(boolean wide,boolean tiered){return build(wide,tiered,false,wide);}
    public static View sorted(boolean ring){return build(true,true,true,ring);}
    private static View build(boolean wide,boolean tiered,boolean sorted,boolean displayRing){
        var g=new LinkedHashMap<BlockPos,BlockState>();var c=BlockPos.ZERO;face(g,c,HEARTH_CHARGER.get(),NORTH);
        put(g,c.south(),WALKING_HEARTH.get());for(int i=0;i<4;i++)put(g,c.offset(i,0,2),WALKING_HEARTH.get());
        face(g,c.south(3),HEARTH_FIREBOX.get(),SOUTH);if(!tiered)face(g,c.offset(4,0,2),HEARTH_EXIT.get(),EAST);
        put(g,c.offset(0,1,2),SOAK_ARCH.get());if(wide){for(int x=1;x<4;x++)put(g,c.offset(x,0,1),WALKING_HEARTH.get());for(int x=0;x<2;x++)for(int z=1;z<=2;z++)put(g,c.offset(x,1,z),SOAK_ARCH.get());}
        if(tiered){
            for(int y=0;y<=2;y++)for(int x=2;x<4;x++)for(int z=1;z<=2;z++)put(g,c.offset(x,y,z),HEARTH_LIFT.get());
            for(int z=1;z<=2;z++)put(g,c.offset(4,2,z),WALKING_HEARTH.get());
            face(g,c.offset(5,2,2),HEARTH_EXIT.get(),EAST);
        }
        if(sorted){
            var lower=c.offset(-1,0,2);face(g,lower,HEARTH_EXIT.get(),WEST);
            g.put(lower,g.get(lower).setValue(ReheatParts.Discharge.GAUGE,1));
            var high=c.offset(5,2,2);g.put(high,g.get(high).setValue(ReheatParts.Discharge.GAUGE,2));
        }
        var s=VoxelPlant.preview(c,g.get(c),p->g.getOrDefault(p,Blocks.AIR.defaultBlockState()));var m=ReheatRoute.read(s);
        if(!s.formed()||m==null||wide!=(m.ring()!=null))throw new IllegalStateException("Invalid heat treatment gallery");
        var path=displayRing?m.ring():m.shaft();var skin=new LinkedHashMap<BlockPos,BlockState>();s.parts().values().forEach(t->skin.put(t.pos(),VoxelPlant.projected(s,t,g.get(t.pos()))));
        int i=0;while(i<path.way().size()&&!path.firing().containsKey(path.way().get(i)))i++;
        if(i==path.way().size())throw new IllegalStateException("Displayed route passes no lit zone");
        return new View(Map.copyOf(skin),path.way().stream().map(ReheatRoute.Tile::seat).toList(),i,displayRing,tiered);
    }
    private ReheatPlan(){}
}
