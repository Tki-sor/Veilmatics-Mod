package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.util.RandomSource;
import net.minecraft.core.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.*;
import net.minecraft.world.level.BlockGetter;
import org.jspecify.annotations.Nullable;

/// A walkable, load-bearing draw grate. The coal/sand/ore above it is the
/// same world stock the player can pick up by hand. Below it, a continuous
/// run of horizontal gallery must physically reach the back of a reclaimer.
public final class YardReclaimGallery extends Stockyard.Apron {
    public static final BooleanProperty SHUT=BooleanProperty.create("shut");
    public YardReclaimGallery(Properties p){super(p);registerDefaultState(defaultBlockState().setValue(SHUT,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(SHUT);}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(SHUT,false),b.setValue(SHUT,false));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(SHUT,false);}
    @Override protected void onPlace(BlockState s,Level l,BlockPos p,BlockState prev,boolean moved){
        super.onPlace(s,l,p,prev,moved);if(!prev.is(this)&&l instanceof ServerLevel level)wake(level,p);
    }
    @Override protected void neighborChanged(BlockState s,Level l,BlockPos p,Block neighbor,@Nullable Orientation side,boolean moved){
        super.neighborChanged(s,l,p,neighbor,side,moved);if(l instanceof ServerLevel level)wake(level,p);
    }
    private void wake(ServerLevel l,BlockPos p){if(!l.getBlockTicks().hasScheduledTick(p,this))l.scheduleTick(p,this,1);}
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){
        boolean held=SignalLanes.held(l,p);if(s.getValue(SHUT)!=held)l.setBlock(p,s.setValue(SHUT,held),Block.UPDATE_CLIENTS);
    }
    // The mechanical decision reads the actual signal so a signal and transfer
    // on the same tick cannot slip a single extra unit through the shutter.
    static boolean blocked(ServerLevel l,BlockPos p){return l.getBlockState(p).getBlock() instanceof YardReclaimGallery&&SignalLanes.held(l,p);}
    /// Bars support a person and the material but don't fill the hopper visually.
    private static final VoxelShape FORM=Shapes.or(box(0,0,0,2,16,16),box(14,0,0,16,16,16),box(2,0,0,14,16,2),box(2,0,14,14,16,16),
        box(2,14,3,14,16,4.5),box(2,14,6,14,16,7.5),box(2,14,9,14,16,10.5),box(2,14,12,14,16,13.5)).optimize();
    private static final VoxelShape SHUT_FORM=Shapes.or(FORM,box(2,11.55,1.9,14,12.45,14.1)).optimize();
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return s.getValue(SHUT)?SHUT_FORM:FORM;}
    @Override public net.minecraft.network.chat.Component readStatus(net.minecraft.server.level.ServerLevel l,BlockPos p,BlockState state){
        var g=VoxelPlant.read(l,p);if(!g.formed()||g.core()==null||!(l.getBlockEntity(g.core()) instanceof Stockyard.Ledger core))return g.message();
        int shortest=Integer.MAX_VALUE;for(var m:core.shape(g).toes())if(m.distance()>0&&m.bed().equals(p))shortest=Math.min(shortest,m.distance());
        var col=Stockyard.column(l,p);if(blocked(l,p))return Stockyard.text("grate_shut",col.units());if(shortest==Integer.MAX_VALUE)return Stockyard.text("draw_broken",col.units());
        return Stockyard.text("draw_link",col.units(),shortest,Stockyard.TAKE_J+shortest*YardStackway.HAUL_J);
    }
    static boolean has(VoxelPlant.@Nullable Part v){return v!=null&&v.state().getBlock() instanceof YardReclaimGallery;}
    static List<Stockyard.Mouth> outlets(VoxelPlant.Snapshot s,VoxelPlant.Part takeoff){
        var start=takeoff.pos();var face=takeoff.state().getValue(Stockyard.FACE);if(!takeoff.exposed(face))return List.of();
        var q=new ArrayDeque<BlockPos>();var steps=new HashMap<BlockPos,Integer>();
        var first=start.relative(face.getOpposite());var attached=s.parts().get(first);
        if(attached==null||!(attached.state().getBlock() instanceof YardStackway))return List.of();
        steps.put(first,1);q.add(first);var reachable=new ArrayList<Stockyard.Mouth>();
        while(!q.isEmpty()){
            var p=q.remove();int n=steps.get(p);var bed=p.above();
            if(has(s.parts().get(bed)))reachable.add(new Stockyard.Mouth(start,face,bed,n));
            if(n==YardStackway.RANGE)continue;
            for(var d:Stockyard.SIDES){var adj=p.relative(d);if(steps.containsKey(adj))continue;var member=s.parts().get(adj);
                if(member==null||!(member.state().getBlock() instanceof YardStackway))continue;steps.put(adj,n+1);q.add(adj);}
        }
        reachable.sort(Comparator.comparingInt(Stockyard.Mouth::distance).thenComparingLong(x->x.bed().asLong()));return reachable;
    }
}
