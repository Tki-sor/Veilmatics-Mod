package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;

/// Hydrographic capacity sampled only from this reservoir's loaded valley. No water
/// blocks are created, counted as free inflow, or removed when reading a contour.
public final class EarthenBasin {
    private static final int RADIUS=32, DOWN=12, LAYERS=20, LIMIT=14000;
    private static final Direction[] SIDES=Direction.values();
    enum Edge {CLOSED, SPILL, UNLOADED, SHARED, RANGE}
    public record Shelf(int y,int previous,int capacity,int[] surface){}
    public record Chart(List<Shelf> shelves,Edge edge){
        public int capacity(){return shelves.isEmpty()?0:shelves.getLast().capacity;}
        public int floorAt(int worldY){int n=0;for(var h:shelves){if(h.y>=worldY)break;n=h.capacity;}return n;}
        public Shelf at(int water){for(var h:shelves)if(water<=h.capacity)return h;return shelves.isEmpty()?null:shelves.getLast();}
        public double surfaceY(int water){var h=at(water);return h==null?Double.NEGATIVE_INFINITY:h.y+Math.clamp((water-h.previous)/(double)(h.capacity-h.previous),0,1);}
        boolean certain(){return edge==Edge.CLOSED||edge==Edge.SPILL;}
    }
    private static boolean wettable(BlockState s){return s.isAir()||s.is(Blocks.WATER)||s.getFluidState().is(Fluids.WATER)&&s.canBeReplaced();}
    public static int x(int compact){return ((compact>>>8)&255)-64;}
    public static int z(int compact){return (compact&255)-64;}
    private static int column(BlockPos p,BlockPos gate){return (p.getX()-gate.getX()+64)<<8|p.getZ()-gate.getZ()+64;}
    static Chart survey(ServerLevel l,BlockPos gate,VoxelPlant.Snapshot shell){
        var crest=shell.parts().values().stream().filter(p->p.role().equals("dam_crest")).mapToInt(p->p.pos().getY()).max();
        if(!shell.formed()||crest.isEmpty())return new Chart(List.of(),Edge.CLOSED);
        var towards=l.getBlockState(gate).getValue(DamPlant.Gate.FACING);var wet=gate.relative(towards.getOpposite());var tail=gate.relative(towards);
        var cache=new HashMap<BlockPos,BlockState>();
        int bottom=gate.getY();
        for(int i=0;i<=DOWN;i++){var p=wet.atY(bottom-1);var s=PowerCableBlock.loaded(l,p);
            if(s==null)return new Chart(List.of(),Edge.UNLOADED);
            cache.put(p,s);if(!wettable(s))break;if(i==DOWN)return new Chart(List.of(),Edge.RANGE);bottom--;}
        var shelves=new ArrayList<Shelf>();int previous=0;var edge=Edge.CLOSED;
        for(int y=bottom;y<=crest.getAsInt()&&y<bottom+LAYERS;y++){
            var seed=wet.atY(y);var seedState=PowerCableBlock.loaded(l,seed);
            if(seedState==null){edge=Edge.UNLOADED;break;}
            if(!wettable(seedState))break;
            var queue=new ArrayDeque<BlockPos>();var seen=new HashSet<BlockPos>();queue.add(seed);seen.add(seed);
            var face=new ArrayList<Integer>();
            while(!queue.isEmpty()&&edge==Edge.CLOSED){
                var p=queue.removeFirst();if(p.getX()==tail.getX()&&p.getZ()==tail.getZ()&&p.getY()>=gate.getY()){edge=Edge.SPILL;break;}if(p.getY()==y)face.add(column(p,gate));
                for(var f:SIDES){
                    var n=p.relative(f);if(n.getY()>y||seen.contains(n))continue;
                    var s=cache.get(n);
                    if(s==null){s=PowerCableBlock.loaded(l,n);if(s==null){edge=Edge.UNLOADED;break;}cache.put(n,s);}
                    if(n.equals(gate))continue;
                    if(s.getBlock() instanceof DamPlant.Gate&&n.relative(s.getValue(DamPlant.Gate.FACING).getOpposite()).equals(p)){edge=Edge.SHARED;break;}
                    if(!wettable(s))continue;
                    // Reaching the survey budget is not evidence of a leak. Hold the
                    // inventory until a shorter shoreline or a real spill is known.
                    if(Math.abs(n.getX()-gate.getX())>RADIUS||Math.abs(n.getZ()-gate.getZ())>RADIUS||n.getY()<bottom-DOWN){edge=Edge.RANGE;break;}
                    seen.add(n);if(seen.size()>LIMIT){edge=Edge.RANGE;break;}queue.add(n);
                }
            }
            if(edge!=Edge.CLOSED)break;
            int cap=seen.size()*1000;
            if(cap<=previous)break;int[] mesh=face.stream().mapToInt(Integer::intValue).sorted().toArray();
            shelves.add(new Shelf(y,previous,cap,mesh));previous=cap;
        }
        if(crest.getAsInt()>=bottom+LAYERS&&edge==Edge.CLOSED)edge=Edge.RANGE;
        return new Chart(List.copyOf(shelves),edge);
    }
}
