package io.github.tki_sor.veilmatics.server;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// This is a bevel gear, not an independent drive. The original steam crank
/// pays for every shaft tooth, whether the other side makes goods or electricity.
public final class RotorTakeoffBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    private static final Map<Direction,VoxelShape> BODY = Shapes.rotateAll(Shapes.or(
            box(3,3,13,13,13,16), box(4,4,6,12,12,13), box(5,5,3,11,11,7), box(6,6,0,10,10,4)));

    public RotorTakeoffBlock(Properties properties) {
        super(properties.noOcclusion());
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FACING);}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return BODY.get(s.getValue(FACING));}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getClickedFace());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return s.setValue(FACING,m.mirror(s.getValue(FACING)));}

    record Link(BlockPos collector, BlockPos crank, Direction crankOut) {}

    /// Look for the bearing cap along the actual axle, never through another
    /// machine or an unloaded chunk. Only a complete axle can transmit torque.
    static @Nullable Link resolve(ServerLevel level, BlockPos tap, Direction out) {
        BlockPos origin=tap.relative(out.getOpposite());
        var drum=PowerCableBlock.loaded(level,origin);
        if(drum==null || !(drum.getBlock() instanceof RotorBedBlock))return null;
        var axis=drum.getValue(RotorBedBlock.FACING);
        if(axis.getAxis()==out.getAxis())return null;
        for(int sign:new int[]{-1,1}){
            Direction dir=sign<0?axis.getOpposite():axis;
            for(int n=1;n<=AlternatorBlock.MAX_DRUMS;n++){
                BlockPos at=origin.relative(dir,n);
                var s=PowerCableBlock.loaded(level,at);
                if(s==null)break;
                if(s.getBlock() instanceof RotorBedBlock && s.getValue(RotorBedBlock.FACING).getAxis()==axis.getAxis())continue;
                if(s.getBlock() instanceof AlternatorBlock && s.getValue(AlternatorBlock.FACING)==dir){
                    var train=AlternatorBlock.shaft(level,at,s);
                    if(train.crank()!=null && train.drums()>=n)return new Link(at,train.crank(),dir);
                }
                break;
            }
        }
        return null;
    }

    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s) {
        var link=resolve(l,p,s.getValue(FACING));
        if(link==null || !(TransportBlockEntity.present(l,link.collector()) instanceof AlternatorBlock.CoilBuffer collector))
            return Component.translatable("status.veilmatics.rotor_takeoff.open");
        return Component.translatable("status.veilmatics.rotor_takeoff.coupled",
                io.github.tki_sor.veilmatics.simulation.EngineeringUnits.power(collector.mechanicalW(l.getGameTime())),
                io.github.tki_sor.veilmatics.simulation.EngineeringUnits.power(PowerCircuit.actualW(l,link.collector())));
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level level,BlockPos p,Player player,BlockHitResult hit) {
        if(level instanceof ServerLevel l)player.sendOverlayMessage(readStatus(l,p,s));
        return InteractionResult.SUCCESS;
    }
}
