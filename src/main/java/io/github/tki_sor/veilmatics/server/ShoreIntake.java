package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import org.jspecify.annotations.Nullable;

/// A wet well can extend out over the bank or descend into it. A grate on a
/// buried face can't drink through chambers, diagonals, or unloaded terrain.
public final class ShoreIntake extends WaterworksBlock {
    public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
    public ShoreIntake(Properties p){super(p,"shore_intake",false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){return defaultBlockState().setValue(FACING,ctx.getClickedFace());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable("block.veilmatics.shore_intake"));}
    static @Nullable BlockPos surface(ServerLevel l,BlockPos screen,BlockState st){
        if(!(st.getBlock() instanceof ShoreIntake)||l.hasNeighborSignal(screen))return null;
        var p=screen.relative(st.getValue(FACING));
        for(int h=0;h<=8;h++){
            var state=PowerCableBlock.loaded(l,p);if(state==null||!state.is(Blocks.WATER)||!state.getFluidState().isSource())return null;
            var n=PowerCableBlock.loaded(l,p.above());if(n==null)return null;
            if(!n.is(Blocks.WATER)||!n.getFluidState().isSource())return p;
            p=p.above();
        }
        return null;
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState st){
        var shape=VoxelPlant.read(l,p);var core=WaterworksEntity.at(l,shape);
        if(!shape.formed()||core==null)return Component.translatable("status.veilmatics.shore.form");
        var part=shape.parts().get(p);if(part==null||!part.exposed(st.getValue(FACING)))return Component.translatable("status.veilmatics.shore.blocked");
        if(l.hasNeighborSignal(p))return Component.translatable("status.veilmatics.shore.closed");
        var wet=surface(l,p,st);if(wet==null)return Component.translatable("status.veilmatics.shore.dry");
        var surveyed=InlandLakes.lookup(l,wet);if(surveyed.pending())return Component.translatable("status.veilmatics.river_pump.shore");
        if(RiverReach.available(l,wet)==0)return Component.translatable("status.veilmatics.shore.empty");
        if(core.rack.motors().isEmpty())return Component.translatable("status.veilmatics.shore.drive");
        return Component.translatable("status.veilmatics.shore.rate",EngineeringUnits.volume(core.shoreFlow(l,p)*2),EngineeringUnits.volume(core.volume()),EngineeringUnits.volume(core.rack.courses().capacity()));
    }
}
