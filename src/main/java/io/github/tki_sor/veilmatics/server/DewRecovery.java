package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

/// Refrigerant circulates only along connected chiller/coil members. Sharing an
/// outer vessel is not enough: a row separated by a chamber is not refrigerated.
final class DewRecovery {
    private static final Direction[] SIDES={Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST};
    record Fin(BlockPos pos,List<Direction> faces){}
    record Bank(List<BlockPos> heads,List<Fin> fins){}
    record Meter(int faces,int humidity,int water,int spent,long when){}
    static List<Bank> form(VoxelPlant.Snapshot s){
        if(!s.formed()||s.count("dew_chiller")==0||s.count("dew_coil")==0)return List.of();
        var seen=new HashSet<BlockPos>();var banks=new ArrayList<Bank>();
        for(var part:s.parts().values()){
            if(!part.role().equals("dew_chiller")||!seen.add(part.pos()))continue;
            var todo=new ArrayDeque<BlockPos>();todo.add(part.pos());
            var heads=new ArrayList<BlockPos>();var fins=new ArrayList<Fin>();
            while(!todo.isEmpty()){
                var p=todo.remove();var cur=s.parts().get(p);
                if(cur.role().equals("dew_chiller"))heads.add(p);
                else{
                    var faces=new ArrayList<Direction>(4);
                    for(var side:SIDES)if(cur.exposed(side))faces.add(side);
                    fins.add(new Fin(p,List.copyOf(faces)));
                }
                for(var side:Direction.values()){
                    var next=p.relative(side);var n=s.parts().get(next);
                    if(n!=null&&!cur.exposed(side)&&(n.role().equals("dew_coil")||n.role().equals("dew_chiller"))&&seen.add(next))todo.add(next);
                }
            }
            if(!fins.isEmpty()){
                heads.sort(Comparator.comparingLong(BlockPos::asLong));fins.sort(Comparator.comparingLong(f->f.pos().asLong()));
                banks.add(new Bank(List.copyOf(heads),List.copyOf(fins)));
            }
        }
        return List.copyOf(banks);
    }
    static int air(ServerLevel l,Fin fin){
        int faces=0;
        for(var side:fin.faces()){
            var a=fin.pos().relative(side);var b=a.relative(side);
            var as=PowerCableBlock.loaded(l,a);var bs=PowerCableBlock.loaded(l,b);
            if(as!=null&&bs!=null&&as.isAir()&&bs.isAir()&&l.canSeeSky(b))faces++;
        }
        return faces;
    }
    static int moisture(ServerLevel l,BlockPos p){
        if(l.dimension()!=Level.OVERWORLD)return 0;
        var bio=l.getBiome(p).value();var climate=bio.getModifiedClimateSettings();
        int grade=1+Math.clamp(Math.round(climate.downfall()*3),0,3);
        if(l.isRaining()&&bio.hasPrecipitation()&&bio.getPrecipitationAt(p,l.getSeaLevel())==Biome.Precipitation.RAIN)grade+=2;
        return grade;
    }
    static int cost(int grade){return io.github.tki_sor.veilmatics.simulation.DewCycle.cost(grade);}
    static int draw(ServerLevel l,BlockPos p,int wanted){
        if(wanted<=0||l.hasNeighborSignal(p))return 0;
        // Fitting an aligned mechanical shaft selects direct drive; no charging
        // from the cable as well when a player's mechanical line stalls.
        for(var side:Direction.values()){
            var s=PowerCableBlock.loaded(l,p.relative(side));
            if(s==null||!s.is(ContentRegistry.SHAFT.get())||!s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS)
                    ||s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS)!=side.getAxis())continue;
            for(int teeth=Math.min(5,Math.ceilDiv(wanted,200));teeth>0;teeth--)
                if(MechanicalPressBlock.gearFeed(l,p,side,teeth,MechanicalPressBlock.DriveIntent.PREVIEW).running())
                    return MechanicalPressBlock.gearFeed(l,p,side,teeth,MechanicalPressBlock.DriveIntent.RUN).running()?teeth*200:0;
            return 0;
        }
        return PowerCableBlock.transfer(l,p,null,Math.min(2000,wanted),2000,true);
    }
}
