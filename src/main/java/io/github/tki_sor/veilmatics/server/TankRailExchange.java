package io.github.tki_sor.veilmatics.server;

import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// Direct side-to-tank water exchange. An aborted probe neither leaves water
/// in the stop nor changes the car. Exactly one real packet runs per paid window.
final class TankRailExchange {
    static final int PACKET=2_000;
    private static final FluidResource WATER=FluidResource.of(Fluids.WATER);
    private TankRailExchange(){}

    static @Nullable ResourceHandler<FluidResource> port(ServerLevel level,BlockPos rear,BlockState state,
                                                          Direction towardTrack,boolean loading){
        if(!TransportBlockEntity.available(level,rear)||PowerCableBlock.loaded(level,rear)!=state)return null;
        if(state.getBlock() instanceof RailFluidJunction.Coupler)
            return RailFluidJunction.transfer(level,rear,towardTrack,loading);
        if(state.getBlock() instanceof WaterworksBlock.Port &&
                (state.getValue(WaterworksBlock.Port.FACING)!=towardTrack
                || state.getValue(WaterworksBlock.Port.OUTLET)!=loading
                || WaterworksEntity.tap(level,rear,towardTrack)==null))return null;
        return level.getCapability(Capabilities.Fluid.BLOCK,rear,towardTrack);
    }

    /// A refused insertion alone can also mean a wrong host, fluid type,
    /// direction, or closed valve. Only proven usable capacity that currently
    /// holds water can make this stop confidently call the destination full.
    static boolean full(ResourceHandler<FluidResource> port){
        if(port instanceof AqueductCell.Mouth mouth)return !mouth.out()&&mouth.room()==0;
        if(port instanceof WaterworksEntity.Tap tap)return !tap.out()&&tap.room()==0
                &&tap.isValid(0,WATER)&&tap.getCapacityAsLong(0,WATER)>0;
        boolean heldWater=false;
        for(int slot=0;slot<port.size();++slot){
            if(!port.isValid(slot,WATER))continue;
            long limit=port.getCapacityAsLong(slot,WATER);
            if(limit<=0)continue;
            if(!port.getResource(slot).equals(WATER)||port.getAmountAsLong(slot)<limit)return false;
            heldWater=true;
        }
        return heldWater;
    }

    private static int move(ResourceHandler<FluidResource> port,boolean load,int want,Transaction tx){
        int got=load?port.extract(WATER,want,tx):port.insert(WATER,want,tx);
        return got>=0&&got<=want?got:0;
    }

    static int quote(ResourceHandler<FluidResource> port,boolean load,int want) {
        if (want<=0||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return 0;
        try(var tx=Transaction.openRoot()){return move(port,load,want,tx);}
    }

    static int handoff(ResourceHandler<FluidResource> port,RailTankCart cart,boolean load,
                       int before,int want,BooleanSupplier intact){
        if(want<=0||!intact.getAsBoolean()||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return 0;
        try(var tx=Transaction.openRoot()){
            int actual=move(port,load,want,tx);
            if(actual==0||!intact.getAsBoolean()||cart.volume()!=before
                    ||!cart.shift(load?actual:-actual,tx))return 0;
            tx.commit();
            return actual;
        }
    }
}
