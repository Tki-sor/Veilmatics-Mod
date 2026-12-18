package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RedstoneSide;
import static net.minecraft.core.Direction.*;

/// The physical branch controller in the playable precision district. A board
/// enters the receipt barrel, and the comparator selects the carousel route
/// and releases the next crystal reagent. Empty the board store to prefer dry
/// pressing again. The auxiliary hopper never creates or copies a reagent.
final class PrecisionReceiptRelay{
    static BlockPos reagentHopper(BlockPos core){return core.offset(-2,1,-1);}
    private static void place(ServerLevel l,BlockPos p,BlockState s){
        if(!l.isEmptyBlock(p)&&!l.getBlockState(p).is(s.getBlock()))
            throw new IllegalStateException("precision relay needs clear space at "+p);
        l.setBlockAndUpdate(p,s);
    }
    private static void support(ServerLevel l,BlockPos p){
        place(l,p,Blocks.POLISHED_ANDESITE.defaultBlockState());
    }
    private static void dust(ServerLevel l,BlockPos p){
        support(l,p.below());
        place(l,p,Blocks.REDSTONE_WIRE.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.NORTH_REDSTONE,RedstoneSide.SIDE)
            .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SOUTH_REDSTONE,RedstoneSide.SIDE).setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WEST_REDSTONE,RedstoneSide.SIDE)
            .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.EAST_REDSTONE,RedstoneSide.SIDE));
    }
    private static void diode(ServerLevel l,BlockPos p,Direction input,boolean compare){
        support(l,p.below());
        place(l,p,(compare?Blocks.COMPARATOR:Blocks.REPEATER).defaultBlockState().setValue(DiodeBlock.FACING,input));
    }
    static void build(ServerLevel l,BlockPos e){
        var bar=e.offset(-5,0,2);
        diode(l,bar.south(),NORTH,true);diode(l,bar.south(2),NORTH,false);
        dust(l,bar.south(3));dust(l,e.offset(-5,-1,6));
        for(int z=6;z>=-1;z--)dust(l,e.offset(-4,-1,z));
        dust(l,e.offset(-3,-1,2));diode(l,e.offset(-2,-1,2),WEST,false);
        support(l,e.offset(-1,-1,2)); // Strongly powered immediately under the turnout.
        diode(l,e.offset(-3,-1,-1),WEST,false);support(l,e.offset(-2,-1,-1));
        place(l,e.offset(-2,0,-1),Blocks.REDSTONE_TORCH.defaultBlockState());
        place(l,e.offset(-2,1,0),Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING,DOWN));
        place(l,reagentHopper(e),Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING,SOUTH));
    }
}
