package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;

/// One physical water family. The cartridge feed and filling head work from an
/// adjacent ordinary inventory; neither owns an invented second input stock.
public class RinsePart extends WaterworksBlock {
    RinsePart(Properties p,String role){super(p,role,false);}
    public static final class Column extends RinsePart implements PowerInlet {
        public Column(Properties p){super(p,"ion_column");}
        @Override public boolean acceptsPower(BlockState state,Direction face){return true;}
    }
    public static final class Mouth extends RinsePart {
        public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
        final boolean dispenser;
        public Mouth(Properties p,boolean fill){super(p,fill?"rinse_head":"carbon_filter");dispenser=fill;registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getClickedFace());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable("status.veilmatics.polish."+(dispenser?"bottles":"carbon")));}
    }
    @Override public Component readStatus(ServerLevel l,BlockPos pos,BlockState s){
        var shape=VoxelPlant.read(l,pos);var owner=WaterworksEntity.at(l,shape);
        if(owner!=null&&shape.formed()){owner.refresh(shape);return owner.polishInfo();}
        if(this instanceof Mouth m&&m.dispenser){
            var bath=pos.relative(s.getValue(Mouth.FACING).getOpposite());var buffer=ProcessBuffer.get(l,bath,false);
            if(buffer!=null&&buffer.getBlockState().getBlock() instanceof PlatingBathBlock)
                return Component.translatable("status.veilmatics.polish.rinse",buffer.cleanRinse);
        }
        return Component.translatable("status.veilmatics.polish.join");
    }
}
