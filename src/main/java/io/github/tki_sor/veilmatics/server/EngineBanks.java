package io.github.tki_sor.veilmatics.server;
import java.util.*;
import net.minecraft.core.*;
import static io.github.tki_sor.veilmatics.server.EngineHouseBlock.*;
import static io.github.tki_sor.veilmatics.server.EngineHouseBlock.Fitting.Job;

/// Read the open machine from its crank line outwards. A girder can join the
/// envelope, but can never impersonate a missing shaft, guide, or pressure port.
public final class EngineBanks{
    public record Beam(BlockPos crank,Direction bank,int span,int phase){}
    public record Layout(Direction.Axis axis,List<Beam> bank,List<Beam> waterEnds,Map<BlockPos,Direction> intakes,Map<BlockPos,Direction> exhausts,Set<BlockPos> shafts,int teeth,int perWindow,int travel){
        public boolean ready(){return !bank.isEmpty()&&!intakes.isEmpty()&&(!shafts.isEmpty()||!waterEnds.isEmpty());}
    }
    static final Layout NONE=new Layout(Direction.Axis.X,List.of(),List.of(),Map.of(),Map.of(),Set.of(),0,0,0);
    static Layout read(VoxelPlant.Snapshot g){
        var origin=g.core();var center=origin==null?null:g.parts().get(origin);if(center==null||!(center.state().getBlock() instanceof Bed))return NONE;
        var axis=center.state().getValue(Axial.AXIS);var positive=Direction.fromAxisAndDirection(axis,Direction.AxisDirection.POSITIVE);
        var journals=new LinkedHashMap<BlockPos,Integer>();var in=new LinkedHashMap<BlockPos,Direction>();var exhaust=new LinkedHashMap<BlockPos,Direction>();var outlets=new HashSet<BlockPos>();
        // Core is also the first bearing, not a free piston.
        journals.put(origin,0);
        for(var d:List.of(positive,positive.getOpposite())){
            var at=origin;
            for(;;){at=at.relative(d);var v=g.parts().get(at);if(v==null)break;
                if(v.state().getBlock() instanceof Crank && v.state().getValue(Axial.AXIS)==axis){journals.put(at,v.state().getValue(Crank.THROW));continue;}
                if(Fitting.output(v.state())&&v.state().getValue(Fitting.FACE)==d&&v.exposed(d))outlets.add(at);break;
            }
        }
        for(var v:g.parts().values())if(v.state().getBlock() instanceof Fitting f){
            var face=v.state().getValue(Fitting.FACE);if(!v.exposed(face))continue;
            if(f.job==Job.ADMISSION)in.put(v.pos(),face);else if(f.job==Job.EXHAUST)exhaust.put(v.pos(),face);
        }
        var banks=new ArrayList<Beam>();var water=new ArrayList<Beam>();int torque=0,rate=0,travel=0,phases=0;
        for(var journal:journals.entrySet())for(var side:Direction.values()){
            if(side.getAxis()==axis)continue;var q=journal.getKey();int span=0;
            for(;;){q=q.relative(side);span++;var member=g.parts().get(q);if(member==null)break;var s=member.state();
                if(s.getBlock() instanceof Axial a&&a.role().equals("crosshead")&&s.getValue(Axial.AXIS)==side.getAxis())continue;
                if(s.getBlock() instanceof EnginePumpBlock&&s.getValue(EnginePumpBlock.ROD)==side.getOpposite()){water.add(new Beam(journal.getKey(),side,span,journal.getValue()));break;}
                if(s.getBlock() instanceof Fitting f&&f.job==Job.CYLINDER&&s.getValue(Fitting.FACE)==side.getOpposite()){
                    int quadrant=(journal.getValue()+quarter(axis,side))&3;
                    banks.add(new Beam(journal.getKey(),side,span,journal.getValue()));torque+=Math.min(5,span+1);rate+=Math.max(2,5-Math.min(3,span));travel=Math.max(travel,span);
                    phases|=1<<(quadrant&1);
                }break;
            }
        }
        // A quartered bank crosses the first bank's dead centre. Opposed
        // cylinders sharing one crank do not qualify for that improvement.
        if(phases==3)rate+=Math.min(4,banks.size());
        return new Layout(axis,List.copyOf(banks),List.copyOf(water),Map.copyOf(in),Map.copyOf(exhaust),Set.copyOf(outlets),Math.min(5,torque),rate,travel);
    }
    static int quarter(Direction.Axis a,Direction d){
        Direction zero=a==Direction.Axis.Y?Direction.NORTH:Direction.UP;
        if(d==zero)return 0;if(d==zero.getOpposite())return 2;
        Direction right=a==Direction.Axis.X?Direction.SOUTH:Direction.EAST;
        return d==right?1:3;
    }
    static int[] pose(Layout l,BlockPos base){
        var rods=new ArrayList<>(l.bank());rods.addAll(l.waterEnds());int[] a=new int[rods.size()*6];int i=0;
        for(var b:rods){a[i++]=b.crank().getX()-base.getX();a[i++]=b.crank().getY()-base.getY();a[i++]=b.crank().getZ()-base.getZ();a[i++]=b.bank().get3DDataValue();a[i++]=b.span();a[i++]=b.phase();}
        return a;
    }
    private EngineBanks(){}
}
