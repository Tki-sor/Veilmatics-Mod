package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jspecify.annotations.Nullable;

/// Mounted six-way electrical terminal of a single formed optical machine.
/// Every physical terminal has its own outgoing line limit, but no local
/// energy inventory: the owner's paid store is the one common source.
public final class LunarGridTapBlock extends VoxelPlantBlock implements PowerPlant {
    static final String ROLE="lunar_grid_tap";
    static final int STEP_J=Electrical.CELL_BATCH_J/MoonCycle.CAPACITY;
    public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
    public static final BooleanProperty LIT=BlockStateProperties.LIT;

    public LunarGridTapBlock(Properties props){
        super(props,LunariumPart.FAMILY,ROLE,false);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(LIT,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> s){
        super.createBlockStateDefinition(s);s.add(FACING,LIT);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){
        return defaultBlockState().setValue(FACING,ctx.getClickedFace());
    }
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(LIT,false),b.setValue(LIT,false));}
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(LIT,false);}
    @Override public Direction defaultOutlet(BlockState s){return s.getValue(FACING);}
    @Override public int ratedW(){return 2000;}
    @Override public int installedW(ServerLevel l,BlockPos p,BlockState s){return rack(l,p,s.getValue(FACING))==null?0:ratedW();}
    @Override protected LayoutPort layoutPort(BlockState s){
        return new LayoutPort(s.getValue(FACING),Component.translatable("status.veilmatics.lunarium.grid_out"));
    }
    static boolean exposed(VoxelPlant.Snapshot shape,VoxelPlant.Part p){
        if(!(p.state().getBlock() instanceof LunarGridTapBlock))return false;
        var face=p.state().getValue(FACING);
        if(p.exposed(face))return true;
        var support=shape.parts().get(p.pos().relative(face));
        return support!=null&&support.state().getBlock() instanceof PlantServiceFrame;
    }
    record Rack(VoxelPlant.Snapshot shape,LunariumStore store){}
    static @Nullable Rack rack(ServerLevel l,BlockPos p,Direction out){
        var state=PowerCableBlock.loaded(l,p);
        if(state==null || !(state.getBlock() instanceof LunarGridTapBlock) || state.getValue(FACING)!=out
                || SignalLanes.held(l,p))return null;
        var s=VoxelPlant.read(l,p);var part=s.parts().get(p);
        return s.formed() && part!=null && exposed(s,part) && !SignalLanes.held(l,s.core())
                && TransportBlockEntity.present(l,s.core()) instanceof LunariumStore store?new Rack(s,store):null;
    }
    @Override public int generate(ServerLevel l,BlockPos p,BlockState s,Direction out,int j,boolean exact,boolean commit){
        var r=rack(l,p,out);
        if(r==null)return 0;
        int took=r.store().electrical(l,r.shape(),j,0,exact,commit);
        if(commit && took>0){
            if(!s.getValue(LIT)&&l.getBlockState(p)==s)l.setBlock(p,s.setValue(LIT,true),UPDATE_CLIENTS);
            if(!l.getBlockTicks().hasScheduledTick(p,this))l.scheduleTick(p,this,10);
        }
        return took;
    }
    @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){
        if(s.getValue(LIT))l.setBlock(p,s.setValue(LIT,false),UPDATE_CLIENTS);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState state){
        var shape=VoxelPlant.read(l,p);var rack=rack(l,p,state.getValue(FACING));
        if(rack==null)return shape.formed()?Component.translatable("status.veilmatics.lunarium.grid_closed"):shape.message();
        return Component.translatable("status.veilmatics.lunarium.grid_power",
                io.github.tki_sor.veilmatics.simulation.EngineeringUnits.power(ratedW()),
                io.github.tki_sor.veilmatics.simulation.EngineeringUnits.energy(rack.store().electricAvailable()));
    }
}
