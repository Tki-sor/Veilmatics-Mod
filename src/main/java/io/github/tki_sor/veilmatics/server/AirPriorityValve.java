package io.github.tki_sor.veilmatics.server;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;

/// A spring valve belongs to the real outlet at its nose, not all outlets in a
/// rectangular selection. The underlying plant only recalculates when the fitting changes.
public final class AirPriorityValve extends VoxelPlantBlock {
    public static final EnumProperty<Direction> FACE=BlockStateProperties.FACING;
    public static final IntegerProperty RESERVE=IntegerProperty.create("reserve",0,3);
    public AirPriorityValve(Properties p){super(p,PneumaticBlock.FAMILY,"priority_valve",false);
        registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH).setValue(RESERVE,1));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE,RESERVE);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getClickedFace().getOpposite());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
    @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACE),Component.translatable("status.veilmatics.air_reserve.outlet"));}
    static boolean serves(BlockState target){return target.getBlock() instanceof PneumaticBlock.Dock || PneumaticBlock.Port.outlet(target);}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
        var dir=s.getValue(FACE);var graph=VoxelPlant.read(l,p);var part=graph.parts().get(p.relative(dir));
        if(part==null||!serves(part.state())||part.exposed(dir.getOpposite()))return Component.translatable("status.veilmatics.air_reserve.attach");
        var hub=AirWorks.hub(l,graph);if(hub==null)return graph.message();
        return Component.translatable("status.veilmatics.air_reserve.read",s.getValue(RESERVE)*25,hub.floor(p.relative(dir)),hub.total(l));
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player who,BlockHitResult h){
        if(!who.isSecondaryUseActive()||!MachineHints.handsEmpty(who))return super.useWithoutItem(s,l,p,who,h);
        if(l instanceof ServerLevel server&&who instanceof ServerPlayer player&&MachinePorts.permitted(player,server,p)){
            var next=s.cycle(RESERVE);l.setBlockAndUpdate(p,next);VoxelPlant.changed(server,p);
            player.sendOverlayMessage(Component.translatable("status.veilmatics.air_reserve.set",next.getValue(RESERVE)*25));
        }return InteractionResult.SUCCESS;
    }
}
