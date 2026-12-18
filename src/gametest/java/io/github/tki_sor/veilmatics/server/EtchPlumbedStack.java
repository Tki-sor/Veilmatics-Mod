package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// Two independent gravity-fed lines for the tall three-bath gallery. This
/// fixture never seeds or writes the etching controller's internal ledger.
public final class EtchPlumbedStack {
    public record Supply(BlockPos header,BlockPos inlet,BlockPos tube,BlockPos source,BlockPos faucet,Direction fillSide){
        public int insert(ServerLevel l,int finite){
            var handler=l.getCapability(Capabilities.Fluid.BLOCK,faucet,fillSide);if(handler==null)return 0;
            try(var tx=Transaction.openRoot()){
                int n=handler.insert(0,FluidResource.of(Fluids.WATER),finite,tx);
                if(n>0)tx.commit();return n;
            }
        }
        public int stored(ServerLevel l){
            return l.getBlockEntity(source) instanceof WaterworksEntity stand?stand.volume():0;
        }
        public boolean formed(ServerLevel l){return VoxelPlant.read(l,source).formed();}
    }
    public record Rig(Supply lower,Supply upper){
        public boolean formed(ServerLevel l){return lower.formed(l)&&upper.formed(l);}
    }

    private static int side(Direction d){return 1<<d.get3DDataValue();}
    private static void put(ServerLevel l,BlockPos at,BlockState state){l.setBlock(at,state,Block.UPDATE_ALL);}
    private static BlockState vesselPort(Direction face,boolean out){
        return VESSEL_PORT.get().defaultBlockState().setValue(WaterworksBlock.Port.FACING,face)
                .setValue(WaterworksBlock.Port.OUTLET,out);
    }
    public static Supply supply(ServerLevel l,BlockPos header,Direction direction){
        if(!direction.getAxis().isHorizontal())throw new IllegalArgumentException("A gravity test tank must sit beside its gallery");
        var inside=direction.getOpposite();var fillSide=direction.getCounterClockWise();
        var inlet=header.relative(direction);var tube=inlet.relative(direction);
        var nozzle=tube.relative(direction);var mount=nozzle.relative(direction);
        var core=mount.above();var fill=mount.relative(fillSide);
        put(l,header,ETCHING_MANIFOLD.get().defaultBlockState().setValue(EtchManifoldBlock.CHANNELS,side(inside)|side(direction)));
        put(l,inlet,ETCHING_RINSE.get().defaultBlockState().setValue(EtchingPart.Port.FACING,direction));
        put(l,tube,FLUID_PIPE.get().defaultBlockState());
        put(l,mount,PLANT_FRAME.get().defaultBlockState());
        put(l,core,WATERWORKS_CORE.get().defaultBlockState());
        put(l,core.relative(direction),VESSEL_CHAMBER.get().defaultBlockState());
        put(l,fill,vesselPort(fillSide,false));put(l,nozzle,vesselPort(inside,true));
        VoxelPlant.refresh(l,core);
        return new Supply(header,inlet,tube,core,fill,fillSide);
    }

    public static Rig install(ServerLevel l,BlockPos core){
        // The original vertical guide passes to the west; its return moves
        // down the east. Only the real southern exposed bath sides are used.
        var low=supply(l,core.offset(0,0,3),SOUTH);
        var high=supply(l,core.offset(0,3,2),SOUTH);
        VoxelPlant.refresh(l,core);
        return new Rig(low,high);
    }
    private EtchPlumbedStack(){}
}
