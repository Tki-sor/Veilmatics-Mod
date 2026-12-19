package io.github.tki_sor.veilmatics.server;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/// An electrically joined fitting need not be load bearing. Frames and seated
/// banks transmit the load; a moving hatch or an aperture never supports another
/// fitting. Compute once per changed plant or explicit drawing, not per cycle.
public record LunarAssembly(Set<BlockPos> roofs, Set<BlockPos> banks, Set<BlockPos> intakes, Set<BlockPos> outlets,
                            @Nullable BlockPos unsupported) {
    private record Memo(java.lang.ref.WeakReference<VoxelPlant.Snapshot> source,LunarAssembly assembly){}
    private static final ThreadLocal<Memo> LATEST=new ThreadLocal<>();
    public static LunarAssembly of(VoxelPlant.Snapshot plant){
        var memo=LATEST.get();
        if(memo!=null&&memo.source.get()==plant)return memo.assembly;
        var answer=analyze(plant);
        LATEST.set(new Memo(new java.lang.ref.WeakReference<>(plant),answer));
        return answer;
    }
    private static LunarAssembly analyze(VoxelPlant.Snapshot plant){
        var members=plant.parts();
        var anchors=new LinkedHashSet<BlockPos>();
        var pending=new ArrayDeque<BlockPos>();
        if(plant.core()!=null){anchors.add(plant.core());pending.add(plant.core());}
        while(!pending.isEmpty()){
            var from=pending.removeFirst();
            var here=members.get(from);
            for(var face:Direction.values()){
                var to=from.relative(face);
                var part=members.get(to);
                if(part!=null&&bearing(part.role())&&VoxelPlantBlock.structuralJoint(here.state(),face,part.state())
                        &&anchors.add(to))pending.add(to);
            }
        }
        var banks=new LinkedHashSet<BlockPos>();
        // A bank may sit on a core/rack, be bracketed to one at its side,
        // or stack on another seated bank. A lid, valve or connector cannot carry one.
        for(var from:anchors) for(var face:Direction.values()){
            if(face==Direction.DOWN)continue;
            var at=from.relative(face);
            if(joins(plant,from,face,LunariumPart.STORAGE)&&banks.add(at))pending.add(at);
        }
        // One joined offset bay may hang off a directly mounted bank side.
        // Its vertical stack shares the bay footing. Successive unsupported
        // side bays cannot create an indefinitely cantilevered reservoir.
        for(var from:Set.copyOf(banks))for(var face:Direction.Plane.HORIZONTAL){
            var to=from.relative(face);
            if(joins(plant,from,face,LunariumPart.STORAGE)&&banks.add(to))pending.add(to);
        }
        while(!pending.isEmpty()){
            var start=pending.removeFirst();
            var at=start.above();
            if(joins(plant,start,Direction.UP,LunariumPart.STORAGE)&&banks.add(at))pending.add(at);
        }
        anchors.addAll(banks);
        var roofs=new LinkedHashSet<BlockPos>();
        var in=new LinkedHashSet<BlockPos>();
        var out=new LinkedHashSet<BlockPos>();
        BlockPos unsupported=null;
        for(var p:members.values()){
            var role=p.role();
            if(!role.equals(LunariumPart.LIGHT)&&!role.equals(LunariumPart.IN)
                    &&!role.equals(LunariumPart.OUT)&&!role.equals(LunariumPart.STORAGE))continue;
            if(role.equals(LunariumPart.STORAGE)){
                if(!banks.contains(p.pos())&&unsupported==null)unsupported=p.pos();
                continue;
            }
            var found=false;
            for(var face:Direction.values()){
                if(face==Direction.DOWN)continue; // no hanging from a decorative roof
                var support=p.pos().relative(face.getOpposite());
                if(anchors.contains(support)&&joins(plant,support,face,role)){found=true;break;}
            }
            if(!found){if(unsupported==null)unsupported=p.pos();continue;}
            if(role.equals(LunariumPart.LIGHT)){if(p.exposed(Direction.UP))roofs.add(p.pos());}
            else if(p.exposed(p.state().getValue(LunariumPart.Socket.FACING)))
                (role.equals(LunariumPart.IN)?in:out).add(p.pos());
        }
        return new LunarAssembly(Set.copyOf(roofs),Set.copyOf(banks),Set.copyOf(in),Set.copyOf(out),unsupported);
    }
    private static boolean bearing(String role){
        // The existing etch table and sealed pole mounts carry their own
        // mini-tower. Lightweight relay optics and moving mouths cannot.
        return role.equals("frame")||role.equals(ResonantEtchBlock.POLE)||role.equals(ResonantEtchBlock.BED);
    }
    private static boolean joins(VoxelPlant.Snapshot shape,BlockPos from,Direction face,String role){
        var a=shape.parts().get(from);
        var b=shape.parts().get(from.relative(face));
        return a!=null&&b!=null&&b.role().equals(role)&&VoxelPlantBlock.structuralJoint(a.state(),face,b.state());
    }
    public static Component unsupported(BlockPos p){
        return Component.translatable(LunariumPart.STATUS+"support",p.getX(),p.getY(),p.getZ());
    }
    public boolean seated(VoxelPlant.Part part){
        return switch(part.role()){
            case LunariumPart.LIGHT->roofs.contains(part.pos());
            case LunariumPart.STORAGE->banks.contains(part.pos());
            case LunariumPart.IN->intakes.contains(part.pos());
            case LunariumPart.OUT->outlets.contains(part.pos());
            default->true;
        };
    }
}
