package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/// Builds a real processing bay into the light hall. The facing is the
/// finished side; the other side accepts raw plates. No fixed machine box.
public final class LunarTemperBlock extends VoxelPlantBlock implements EntityBlock {
    static final String ROLE="temper";
    public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
    public static final IntegerProperty HEAT=IntegerProperty.create("heat",0,4);

    public LunarTemperBlock(Properties props){
        super(props,LunariumPart.FAMILY,ROLE,false);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(HEAT,0));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block,BlockState> b){
        super.createBlockStateDefinition(b);b.add(FACING,HEAT);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){
        return defaultBlockState().setValue(FACING,ctx.getClickedFace());
    }
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    @Override protected boolean shapeChanged(BlockState old,BlockState next){
        return super.shapeChanged(old.setValue(HEAT,0),next.setValue(HEAT,0));
    }
    @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(HEAT,0);}
    @Override public LunarTemperWork newBlockEntity(BlockPos pos,BlockState s){return new LunarTemperWork(pos,s);}
    @Override protected LayoutPort layoutPort(BlockState s){
        return new LayoutPort(s.getValue(FACING),Component.translatable("status.veilmatics.lunarium.temper_output"));
    }
    static boolean reaches(VoxelPlant.Part p){
        if(!(p.state().getBlock() instanceof LunarTemperBlock))return false;
        var face=p.state().getValue(FACING);
        return p.exposed(face)&&p.exposed(face.getOpposite());
    }
    static void gauge(ServerLevel level,BlockPos p,int stage){
        var s=PowerCableBlock.loaded(level,p);
        if(s!=null && s.getBlock() instanceof LunarTemperBlock && s.getValue(HEAT)!=stage)
            level.setBlock(p,s.setValue(HEAT,stage),UPDATE_CLIENTS);
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var body=VoxelPlant.read(l,p);
        if(!body.formed())return body.message();
        if(l.getBlockEntity(p) instanceof LunarTemperWork work)
            return Component.translatable("status.veilmatics.lunarium.temper_progress",work.progress(),LunarTemperWork.FINISH);
        return body.message();
    }
}
