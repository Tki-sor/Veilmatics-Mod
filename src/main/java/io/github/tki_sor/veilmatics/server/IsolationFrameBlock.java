package io.github.tki_sor.veilmatics.server;

import java.util.EnumMap;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// A real dividing panel, rather than a radius or an inferred nearest core.
/// Its five ordinary sides stay part of the owner's machine. The gasketed side
/// is a wall even when the next machine touches it or a loop reaches the far side.
public final class IsolationFrameBlock extends VoxelPlantBlock {
    public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
    private static final EnumMap<Direction,VoxelShape> CAP=new EnumMap<>(Direction.class);
    static{
        CAP.put(Direction.NORTH,Block.box(0,0,0,16,16,2));CAP.put(Direction.SOUTH,Block.box(0,0,14,16,16,16));
        CAP.put(Direction.WEST,Block.box(0,0,0,2,16,16));CAP.put(Direction.EAST,Block.box(14,0,0,16,16,16));
        CAP.put(Direction.DOWN,Block.box(0,0,0,16,2,16));CAP.put(Direction.UP,Block.box(0,14,0,16,16,16));
    }
    public IsolationFrameBlock(Properties p){super(p,null,"frame",false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING);}
    @Override protected boolean admitsJoint(BlockState s,Direction face){return s.getValue(FACING)!=face;}
    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx){
        var s=super.getStateForPlacement(ctx);return s==null?null:s.setValue(FACING,ctx.getClickedFace());
    }
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter world,BlockPos p,CollisionContext ctx){
        var frame=super.getShape(s,world,p,ctx);return s.getValue(FORMED)?frame:Shapes.or(frame,CAP.get(s.getValue(FACING)));
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level world,BlockPos p,Player who,BlockHitResult hit){
        if(!who.isSecondaryUseActive()||!MachineHints.handsEmpty(who))return super.useWithoutItem(s,world,p,who,hit);
        if(world instanceof ServerLevel l && who instanceof ServerPlayer actor && MachinePorts.permitted(actor,l,p)&&l.getBlockState(p)==s){
            if(s.getValue(FACING)!=hit.getDirection())l.setBlockAndUpdate(p,s.setValue(FACING,hit.getDirection()));
            actor.sendOverlayMessage(Component.translatable("status.veilmatics.isolation_frame.wall",Component.translatable(
                    "status.veilmatics.voxel_probe.direction."+hit.getDirection().getSerializedName())));
        }
        return InteractionResult.SUCCESS;
    }
}
