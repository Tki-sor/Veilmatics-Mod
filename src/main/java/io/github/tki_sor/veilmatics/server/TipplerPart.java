package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/// Bearing foot and rail cradle support a vanilla rail on their top face.
public class TipplerPart extends Block {
    public static final EnumProperty<Direction> FACE=BlockStateProperties.HORIZONTAL_FACING;
    public TipplerPart(Properties p){super(p);registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FACE);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return s.setValue(FACE,r.rotate(s.getValue(FACE)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return s.setValue(FACE,m.mirror(s.getValue(FACE)));}
    public static final class Motor extends TipplerPart implements PowerInlet {
        public Motor(Properties p){super(p);}
        @Override public boolean acceptsPower(BlockState s, Direction d){return true;}
    }
}
