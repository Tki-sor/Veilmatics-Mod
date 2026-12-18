package io.github.tki_sor.veilmatics.server;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import org.jspecify.annotations.Nullable;

/// One real cistern port supplies any number of adjacent tanker stations on
/// this manifold. Each station keeps its own job, brake and traction meter;
/// all journeys draw from exactly the same external fluid handler.
/// Neither the header, the pipes, nor the standpipes own a second liquid inventory.
public class RailFluidJunction extends VoxelPlantBlock {
    static final String FAMILY="rail_fluid_junction", HEAD="header", PIPE="riser", ARM="coupler";
    static final String TEXT="status.veilmatics.rail_junction.";
    public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
    private static final ReferenceQueue<VoxelPlant.Snapshot> STALE=new ReferenceQueue<>();
    private static final Map<ShapeKey,Set<BlockPos>> ARMS=new HashMap<>();
    private static final class ShapeKey extends WeakReference<VoxelPlant.Snapshot> {
        private final int hash;
        ShapeKey(VoxelPlant.Snapshot s,@Nullable ReferenceQueue<VoxelPlant.Snapshot> queue){
            super(s,queue);hash=System.identityHashCode(s);
        }
        @Override public int hashCode(){return hash;}
        @Override public boolean equals(Object other){
            if(this==other)return true;
            return other instanceof ShapeKey k&&get()!=null&&get()==k.get();
        }
    }

    private RailFluidJunction(Properties properties,String role,boolean core){super(properties,FAMILY,role,core);}
    public static RailFluidJunction riser(Properties p){return new RailFluidJunction(p,PIPE,false);}

    static Component text(String key,Object... args){return Component.translatable(TEXT+key,args);}

    /// Only installed fittings conduct. Support frames can hold a loft or even
    /// connect two islands mechanically, but cannot jump a missing water leg.
    private static synchronized Set<BlockPos> arms(VoxelPlant.Snapshot s){
        if(s.core()==null)return Set.of();
        for(var key=STALE.poll();key!=null;key=STALE.poll())ARMS.remove(key);
        var existing=ARMS.get(new ShapeKey(s,null));
        if(existing!=null)return existing;
        var fitted=walk(s);ARMS.put(new ShapeKey(s,STALE),fitted);return fitted;
    }
    private static Set<BlockPos> walk(VoxelPlant.Snapshot s){
        var seen=new HashSet<BlockPos>();var ends=new HashSet<BlockPos>();
        var queue=new ArrayDeque<BlockPos>();queue.add(s.core());
        while(!queue.isEmpty()){
            var p=queue.removeFirst();
            if(!seen.add(p))continue;
            var here=s.parts().get(p);
            if(here==null)continue;
            if(here.role().equals(ARM)){ends.add(p);continue;}
            if(!here.role().equals(PIPE)&&!here.role().equals(HEAD))continue;
            for(var d:Direction.values()){
                var q=p.relative(d);var there=s.parts().get(q);
                if(there!=null&&structuralJoint(here.state(),d,there.state()))queue.addLast(q);
            }
        }
        return Set.copyOf(ends);
    }

    @Override public BlockState formSurface(BlockState state,BlockPos at,Function<BlockPos,@Nullable BlockState> peek){
        if(!state.getValue(FORMED))return state;
        for(var dir:Direction.values()){
            var adjacent=peek.apply(at.relative(dir));
            if(joined(state,dir)&&(adjacent==null||!(adjacent.getBlock() instanceof RailFluidJunction)))
                state=state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(dir),false);
        }
        return state;
    }

    /// Kept separate from BLOCK capability registration: only the native
    /// tanker dock can reach this arm, and it resolves against the current
    /// graph during each real transaction. A cached capability cannot bridge
    /// a removed riser or a not-yet-loaded chunk.
    static @Nullable ResourceHandler<FluidResource> transfer(ServerLevel l,BlockPos arm,Direction dockSide,boolean loading){
        var state=PowerCableBlock.loaded(l,arm);
        if(state==null||!(state.getBlock() instanceof Coupler)||state.getValue(FACING)!=dockSide
                ||!state.getValue(FORMED))return null;
        var dockState=PowerCableBlock.loaded(l,arm.relative(dockSide));
        if(dockState==null||!(dockState.getBlock() instanceof ShuttleDockBlock)
                ||dockState.getValue(ShuttleDockBlock.FACING)!=dockSide)return null;
        var shape=VoxelPlant.read(l,arm);
        if(!shape.formed()||!arms(shape).contains(arm))return null;
        var source=source(l,shape);
        return source==null?null:TankRailExchange.port(l,source.at,source.state,source.face,loading);
    }
    private record Source(BlockPos at,BlockState state,Direction face){}
    private static @Nullable Source source(ServerLevel l,VoxelPlant.Snapshot form){
        var core=form.parts().get(form.core());
        if(core==null||!core.role().equals(HEAD))return null;
        var d=core.state().getValue(FACING);
        if(!core.exposed(d))return null;
        var at=core.pos().relative(d);
        var ext=PowerCableBlock.loaded(l,at);
        if(ext==null||ext.getBlock() instanceof RailFluidJunction||!PowerCableBlock.activePosition(l,at))return null;
        return new Source(at,ext,d.getOpposite());
    }

    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState model){
        var shape=VoxelPlant.read(l,p);
        if(!shape.formed())return shape.message();
        var fitted=arms(shape);
        if(role().equals(ARM)&&!fitted.contains(p))return text("dead_arm");
        int docks=0;
        for(var a:fitted){
            var d=shape.parts().get(a).state().getValue(FACING);
            var side=PowerCableBlock.loaded(l,a.relative(d));
            if(side!=null&&side.getBlock() instanceof ShuttleDockBlock&&side.getValue(ShuttleDockBlock.FACING)==d)docks++;
        }
        var source=source(l,shape);
        if(source==null||l.getCapability(Capabilities.Fluid.BLOCK,source.at,source.face)==null)
            return text("missing_store",fitted.size(),docks);
        return text("ready",fitted.size(),docks);
    }

    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos at,CollisionContext ctx){
        return box(3,1,3,13,14,13);
    }

    public abstract static class Port extends RailFluidJunction {
        private Port(Properties props,String role, boolean core){
            super(props,role,core);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
            super.createBlockStateDefinition(b);b.add(FACING);
        }
        @Override protected boolean admitsJoint(BlockState s,Direction d){
            return d!=s.getValue(FACING)&&super.admitsJoint(s,d);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){
            return defaultBlockState().setValue(FACING,c.getNearestLookingDirection().getOpposite());
        }
        @Override protected BlockState rotate(BlockState s,Rotation turn){
            return super.rotate(s,turn).setValue(FACING,turn.rotate(s.getValue(FACING)));
        }
        @Override protected BlockState mirror(BlockState s,Mirror flip){
            return super.mirror(s,flip).setValue(FACING,flip.mirror(s.getValue(FACING)));
        }
    }
    public static final class Header extends Port {
        public Header(Properties p){super(p,HEAD,true);}
        @Override protected boolean accepts(VoxelPlant.Snapshot s){return !arms(s).isEmpty();}
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){
            if(s.count(ARM)==0)return text("add_couplers");
            return arms(s).isEmpty()?text("add_risers"):null;
        }
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),text("storage_side"));}
    }
    public static final class Coupler extends Port {
        public Coupler(Properties p){super(p,ARM,false);}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),text("station_side"));}
    }
}
