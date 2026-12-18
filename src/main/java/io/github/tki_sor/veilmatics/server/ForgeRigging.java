package io.github.tki_sor.veilmatics.server;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/// The gearbox lifts an actual hanging mass. A running block trades travel
/// for pull; an unanchored or obstructed rope contributes no free gearing.
final class ForgeRigging {
    private static final Set<String> ROOF=Set.of("beam","hoist","upright");
    private static boolean roof(VoxelPlant.Snapshot s,BlockPos p){var k=s.parts().get(p);return k!=null&&ROOF.contains(k.role());}
    record Return(BlockPos top,Direction outer){}
    record Layout(@Nullable BlockPos drum,Direction feed,List<Return> blocks,int mass,int lift,int[] crown){
        int ratio(){return blocks.isEmpty()?1:2*blocks.size();}
        int teeth(){return Math.ceilDiv(mass,ratio());}
        boolean safe(ServerLevel l){
            for(var r:blocks){var line=r.top().relative(r.outer());for(int h=0;h<=lift+2;h++){
                var p=line.below(h);var s=PowerCableBlock.loaded(l,p);
                if(s==null||!s.getCollisionShape(l,p).isEmpty())return false;
            }}return true;
        }
        int[] pose(BlockPos center){
            if(drum==null)return new int[0];int[] a=new int[4+4*blocks.size()];int i=0;
            a[i++]=drum.getX()-center.getX();a[i++]=drum.getY()-center.getY();a[i++]=drum.getZ()-center.getZ();a[i++]=feed.get3DDataValue();
            for(var r:blocks){var p=r.top().subtract(center);a[i++]=p.getX();a[i++]=p.getY();a[i++]=p.getZ();a[i++]=r.outer().get3DDataValue();}return a;
        }
    }
    static @Nullable Layout plan(VoxelPlant.Snapshot s,ForgeFrame.Frame f){
        if(!s.formed()||s.count("rope_drum")==0)return null;
        var idle=new Layout(null,Direction.NORTH,List.of(),f.weights().size(),f.lift(),new int[0]);
        var roof=new HashSet<BlockPos>();var queue=new ArrayDeque<BlockPos>();roof.add(f.head());queue.add(f.head());
        while(!queue.isEmpty()){var p=queue.remove();for(var side:Direction.Plane.HORIZONTAL){var k=p.relative(side);if(roof(s,k)&&roof.add(k))queue.add(k);}}
        BlockPos drum=null;Direction feed=Direction.NORTH;var rings=new ArrayList<Return>();var weights=new HashSet<>(f.weights());
        for(var part:s.parts().values())switch(part.role()){
            case "rope_drum"->{var p=part.pos();var side=part.state().getValue(ForgeParts.Face.FACING);if(drum!=null||!roof.contains(p.below())||!part.exposed(side))return idle;drum=p;feed=side;}
            case "running_block"->{var p=part.pos();var side=part.state().getValue(ForgeParts.Face.FACING);
                if(!roof.contains(p.below())||!weights.contains(p.below(2))||!part.exposed(side)||s.parts().containsKey(p.below().relative(side))||s.parts().containsKey(p.below(2).relative(side)))return idle;
                rings.add(new Return(p,side));}
        }
        rings.sort(Comparator.comparingLong(k->k.top().asLong()));
        if(drum==null)return idle;
        var stops=rings.isEmpty()?List.of(f.head()):rings.stream().map(k->k.top().below()).toList();
        var crown=ForgeRope.course(roof,drum.below(),stops,f.head());
        return new Layout(drum,feed,List.copyOf(rings),f.weights().size(),f.lift(),crown);
    }
    static int pull(ServerLevel l,Layout rig,int need,int[] remainder){
        remainder[1]=0;if(rig.drum()==null||!rig.safe(l)||SignalLanes.held(l,rig.drum()))return 0;
        int from=Math.min(need,remainder[0]);if(from==need){remainder[0]-=from;return from;}
        int n=rig.teeth();if(n<1||n>5)return 0;
        // The falling hammer needs mass*lift*200 J regardless of the rope layout.
        // Additional rope reduces the torque of one stroke and thus its energy per step;
        // the game consequently needs more paid steps for the same finished ring.
        // On the last partial step, keep unused prepaid work, never silently mint it.
        if(!MechanicalPressBlock.gearFeed(l,rig.drum(),rig.feed(),n,MechanicalPressBlock.DriveIntent.PREVIEW).running()
        ||!MechanicalPressBlock.gearFeed(l,rig.drum(),rig.feed(),n,MechanicalPressBlock.DriveIntent.RUN).running())return 0;
        remainder[1]=1;int credit=remainder[0]+n*200;int used=Math.min(credit,need);remainder[0]=credit-used;return used;
    }
    private ForgeRigging(){}
}
