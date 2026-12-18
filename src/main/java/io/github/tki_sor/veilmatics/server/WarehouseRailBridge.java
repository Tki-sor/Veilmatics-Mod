package io.github.tki_sor.veilmatics.server;

import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// A terminal and a working warehouse meet at one shared face. The existing
/// stop owns braking and each charged rail stroke; the existing gate owns
/// exactly one piece until its independently driven internal cart moves it.
final class WarehouseRailBridge {
    private WarehouseRailBridge() {}

    static ShuttleDockEntity.@Nullable State exchange(ServerLevel l,BlockPos p,BlockState s,Direction facing,
                                                     MinecartChest cart,Item item,boolean load,
                                                     BooleanSupplier charge,BooleanSupplier intact){
        if(!(s.getBlock() instanceof WarehouseBlock.Port))return null;
        if(!linked(l,p,s,facing,load))return ShuttleDockEntity.State.WAREHOUSE_PORT;
        if(!(TransportBlockEntity.present(l,p) instanceof WarehouseGate gate)
                || !WarehouseDispatch.trainRoute(l,gate))return ShuttleDockEntity.State.WAREHOUSE_ROUTE;
        if(!gate.allows(new ItemStack(item)))return ShuttleDockEntity.State.WAREHOUSE_FILTER;
        if(load)return load(l,gate,facing,cart,item,charge,intact);
        return unload(l,gate,facing,cart,item,charge,intact);
    }

    private static boolean linked(ServerLevel l,BlockPos p,BlockState s,Direction d,boolean load){
        if(!d.getAxis().isHorizontal()||!FreightBay.online(l,p)||l.getBlockState(p)!=s
                ||s.getValue(WarehouseBlock.Port.FACING)!=d||s.getValue(WarehouseBlock.Port.OUTLET)!=load)return false;
        return attached(l,p,d)!=null;
    }

    /// A terminal behind this actual exposed port, never a wayside arm.
    static @Nullable ShuttleDockEntity attached(ServerLevel l,BlockPos port,Direction out){
        if(!out.getAxis().isHorizontal())return null;
        var dock=port.relative(out);
        var seat=PowerCableBlock.loaded(l,dock);
        return seat!=null&&seat.getBlock() instanceof ShuttleDockBlock&&seat.getValue(ShuttleDockBlock.FACING)==out
                &&TransportBlockEntity.present(l,dock) instanceof ShuttleDockEntity stop
                &&!(l.getBlockState(dock.above()).getBlock() instanceof WaysideLoaderBlock)?stop:null;
    }

    static @Nullable Item outboundOrder(ShuttleDockEntity stop,WarehouseGate gate){
        var material=stop.ticket();
        return stop.limit()>0&&material!=null&&gate.allows(new ItemStack(material))?material:null;
    }

    static boolean plain(ItemStack stack,Item item){
        return !stack.isEmpty()&&stack.is(item)&&stack.isComponentsPatchEmpty();
    }

    /// This terminal exchanges loose goods only. Packages of the same
    /// material stay whole and never satisfy the loose departure order.
    static int count(MinecartChest cart,@Nullable Item item){
        if(item==null)return 0;
        int result=0;
        for(int slot=0;slot<cart.getContainerSize();slot++){
            var load=cart.getItem(slot);
            if(plain(load,item))result+=load.getCount();
        }
        return result;
    }

    private static ShuttleDockEntity.State load(ServerLevel l,WarehouseGate gate,Direction out,MinecartChest cart,
                                                Item kind,BooleanSupplier charge,BooleanSupplier intact){
        var offer=release(l,gate,out,kind);
        if(offer.isEmpty())return ShuttleDockEntity.State.STOCK;
        if(FreightBay.landing(cart,offer)<0)return ShuttleDockEntity.State.FULL;
        if(!charge.getAsBoolean())return ShuttleDockEntity.State.LOW;
        if(!intact.getAsBoolean())return ShuttleDockEntity.State.WAIT;
        var live=release(l,gate,out,kind);
        if(live!=offer)return ShuttleDockEntity.State.WAIT;
        int slot=FreightBay.landing(cart,offer);
        if(slot<0)return ShuttleDockEntity.State.FULL;
        var p=gate.getBlockPos();
        var incoming=offer.copyWithCount(cart.getItem(slot).getCount()+1);
        // Nothing external is notified before the cart and gate both agree.
        cart.setItem(slot,incoming);
        gate.park(ItemStack.EMPTY);
        cart.setChanged();
        WarehouseDispatch.wake(l,p);
        WagonLoad.aboard(l,p.relative(out),cart,slot,kind);
        return ShuttleDockEntity.State.STROKE;
    }

    private static ItemStack release(ServerLevel l,WarehouseGate gate,Direction out,Item kind){
        return gate.journey()==null&&!gate.empty()&&plain(gate.offer(),kind)&&gate.allows(gate.offer())
                &&WarehouseDispatch.mouth(l,gate,out,true)!=null&&WarehouseDispatch.trainRoute(l,gate)
                ?gate.offer():ItemStack.EMPTY;
    }

    private static int locate(MinecartChest cart,Item wanted){
        for(int i=0;i<cart.getContainerSize();i++)if(plain(cart.getItem(i),wanted))return i;
        return -1;
    }

    private static ShuttleDockEntity.State unload(ServerLevel l,WarehouseGate gate,Direction out,MinecartChest cart,
                                                  Item kind,BooleanSupplier charge,BooleanSupplier intact){
        int slot=locate(cart,kind);
        if(slot<0)return ShuttleDockEntity.State.WRONG;
        var one=cart.getItem(slot).copyWithCount(1);
        if(!gate.admits(l,out,one,false)||!WarehouseDispatch.roomForTrain(l,gate,one))return ShuttleDockEntity.State.FULL;
        if(!charge.getAsBoolean())return ShuttleDockEntity.State.LOW;
        if(!intact.getAsBoolean())return ShuttleDockEntity.State.WAIT;
        var held=cart.getItem(slot);
        if(!plain(held,kind)||!gate.admits(l,out,one,false)||!WarehouseDispatch.roomForTrain(l,gate,one))
            return ShuttleDockEntity.State.WAIT;
        cart.setItem(slot,held.copyWithCount(held.getCount()-1));
        if(!gate.admits(l,out,one,true)){
            cart.setItem(slot,held);
            return ShuttleDockEntity.State.WAIT;
        }
        cart.setChanged();
        WagonLoad.taken(l,cart);
        return ShuttleDockEntity.State.STROKE;
    }
}
