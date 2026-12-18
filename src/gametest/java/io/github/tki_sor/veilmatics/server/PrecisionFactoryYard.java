package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.simulation.IndexCarousel;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// Working precision district for the native check and the interactive demonstration save.
/// Only the two initial batches and the wire mill's feed are stocked by the fixture.
public record PrecisionFactoryYard(BlockPos origin,BlockPos index,BlockPos tower,BlockPos wetPower,BlockPos dryPower,BlockPos drive,
        Container raw,Container wafer,Container grains,Container boards,Container steel,Container tray,
        EtchingGallery hall,LunariumStore light){
    private static void put(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
    private static Container bin(ServerLevel l,BlockPos p){put(l,p,Blocks.BARREL);return (Container)l.getBlockEntity(p);}
    private static Container receiver(ServerLevel l,BlockPos p){
        if(l.getBlockEntity(p) instanceof Container existing)return existing;
        require(l.isEmptyBlock(p),"occupied receiving position "+p);
        return bin(l,p);
    }
    private static BlockPos supply(ServerLevel l,BlockPos terminal,Direction outward,int joules){
        put(l,terminal.relative(outward),POWER_CABLE.get());var a=terminal.relative(outward,2);
        l.setBlockAndUpdate(a,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,outward.getOpposite()));
        if(!EnergyBuffer.storeJ(l,a,l.getBlockState(a),joules))throw new IllegalStateException("unavailable startup supply");
        return a;
    }

    private static void require(boolean ok,String reason){if(!ok)throw new IllegalStateException(reason);}
    public static PrecisionFactoryYard build(ServerLevel l,BlockPos e){
        var i=e.offset(-1,1,9);var q=i.south(4);
        for(var pos:BlockPos.betweenClosed(e.offset(-6,-2,-3),e.offset(6,9,19)))put(l,pos,Blocks.AIR);
        var mode=EtchSideCell.Stage.SIDE_PRESS;
        var wet=e.offset(EtchSideCell.second(mode));var bed=e.offset(EtchSideCell.platen(mode));
        EtchSideCell.circuitLine().forEach((off,state)->l.setBlockAndUpdate(e.offset(off),state));
        var raw=bin(l,e.west(2));var grains=bin(l,e.below(2));var boards=bin(l,bed.west(2));bin(l,e.east(2));
        put(l,e.offset(EtchSideCell.FIRST).east().below(),Blocks.REDSTONE_BLOCK);
        var wetPower=supply(l,wet.east(),EAST,12000);var dryPower=supply(l,bed.south(),SOUTH,12000);
        var exit=e.offset(EtchSideCell.CIRCUIT_RECEIVER);
        for(int z=0;z<3;z++){var belt=exit.south(z);put(l,belt.below(),SERVICE_DECK.get());
            l.setBlockAndUpdate(belt,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,SOUTH));}
        var wafer=bin(l,exit.south(3));var body=VoxelPlant.refresh(l,e);
        var routes=EtchTrackPlan.read(body,EtchingGallery.stations(body));var hoist=EtchGantryClearance.routes(body).routes().get(wet);
        require(body.formed()&&hoist!=null&&hoist.output().equals(e.offset(EtchSideCell.CIRCUIT_SELECTOR))&&routes.exports().containsKey(e.offset(EtchSideCell.CIRCUIT_GATE))&&routes.intoPress().containsKey(bed),"original wet hoist must reach both real destinations");
        put(l,i,ASSEMBLY_INDEXER.get());for(var d:Direction.Plane.HORIZONTAL)put(l,i.relative(d),ASSEMBLY_NEST.get());
        put(l,i.east(2),ASSEMBLY_RAM.get());put(l,i.west(2),STOCK_GRIP.get());put(l,i.north(2),STOCK_GRIP.get());put(l,i.south(2),TRANSFER_TRAY.get());
        var steel=bin(l,i.west(2).below());var tray=(Container)l.getBlockEntity(i.south(2));
        var drive=i.below().east();l.setBlockAndUpdate(drive,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,WEST));
        put(l,i.below(),POWER_CABLE.get());require(EnergyBuffer.storeJ(l,drive,l.getBlockState(drive),12000),"unavailable carousel supply");
        require(IndexFrame.inspect(l,i).ok()&&((IndexCarrier)l.getBlockEntity(i)).select(l,IndexCarousel.CELLS),"grips must align with the actual belt receiver");
        put(l,q,LUNARIUM.get());l.setBlockAndUpdate(q.north(),LUNAR_FEED.get().defaultBlockState().setValue(LunariumPart.Socket.FACING,NORTH));
        l.setBlockAndUpdate(q.south(),LUNAR_DISCHARGE.get().defaultBlockState().setValue(LunariumPart.Socket.FACING,SOUTH));
        put(l,q.east(),LUNAR_BANK.get());put(l,q.above(),LUNAR_APERTURE.get());VoxelPlant.refresh(l,q);
        var yard=new PrecisionFactoryYard(e,i,q,wetPower,dryPower,drive,raw,wafer,grains,boards,steel,tray,(EtchingGallery)l.getBlockEntity(e),(LunariumStore)l.getBlockEntity(q));
        receiver(l,yard.wireStock()); // The external rolling line can deliver before the first moon cell is ready.
        return yard;
    }
    private BlockPos outlet(){return tower.south(2);}
    private BlockPos coilGenerator(){return outlet().east();}
    private BlockPos wireMill(){return tower.south(4).above();}
    public BlockPos wireStock(){return wireMill().west();}
    /// A first delivery may already have arrived over the running belt. Do not
    /// overwrite that real input simply because the operator stocks a different material.
    private static void deposit(Container bin,Item item,int amount){
        for(int n=0;n<bin.getContainerSize();n++){
            var stack=bin.getItem(n);
            if(stack.is(item)&&stack.getCount()+amount<=stack.getMaxStackSize()){
                bin.setItem(n,stack.copyWithCount(stack.getCount()+amount));return;
            }
        }
        for(int n=0;n<bin.getContainerSize();n++)if(bin.getItem(n).isEmpty()){
            bin.setItem(n,new ItemStack(item,amount));return;
        }
        throw new IllegalStateException("no space for source material "+item);
    }
    public void supplyStart(ServerLevel l){supplyStart(l,true,true);}
    /// If a rolling mill shares this wet hall, the actual belt supplies both strips.
    public void supplyStart(ServerLevel l,boolean stockCopperStrip){supplyStart(l,stockCopperStrip,true);}
    public void supplyStart(ServerLevel l,boolean stockCopperStrip,boolean stockSteel){
        var h=l.getCapability(Capabilities.Fluid.BLOCK,origin.north(),NORTH);
        try(var tx=Transaction.openRoot()){require(h!=null&&h.insert(0,FluidResource.of(Fluids.WATER),500,tx)==500,"missing 500 mB from exposed rinse inlet");tx.commit();}
        if(stockSteel)deposit(steel,STEEL_PLATE.get(),2);
        deposit(raw,Items.COPPER_INGOT,1);deposit(raw,Items.AMETHYST_SHARD,1);deposit(raw,SILICA_PLATE.get(),1);
        if(stockCopperStrip)deposit(raw,COPPER_STRIP.get(),2);
    }
    public void divertAndBlock(ServerLevel l){
        // One operator changes this actual turnout; the second wafer is never copied.
        put(l,origin.offset(EtchSideCell.CIRCUIT_SELECTOR).below(),Blocks.REDSTONE_BLOCK);VoxelPlant.refresh(l,origin);
        deposit(raw,Items.COPPER_NUGGET,9);deposit(raw,Items.AMETHYST_SHARD,1);
        var arrival=bin(l,outlet());for(int n=0;n<arrival.getContainerSize();n++)arrival.setItem(n,new ItemStack(Items.COBBLESTONE,64));
        buildShellReturn(l);
    }
    private void buildShellReturn(ServerLevel l){
        var gen=coilGenerator();var returnBarrel=gen.above().north();
        // The supply may not transact a shell in a vessel shared with the
        // consumer. Keep its upper hopper and cell barrel off all four sides
        // of the drawing bench; run a short elbow of actual cable instead.
        l.setBlockAndUpdate(gen.above(),Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING,NORTH));
        receiver(l,returnBarrel);
        var corner=returnBarrel.below().east();
        l.setBlockAndUpdate(returnBarrel.below(),Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING,EAST));
        for(var step=corner;step.getZ()>=index.south(2).getZ();step=step.north())
            l.setBlockAndUpdate(step,Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING,step.getZ()==index.south(2).getZ()?WEST:NORTH));
        l.setBlockAndUpdate(index.south(2).east(),Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING,WEST));
        l.setBlockAndUpdate(gen,MOON_CELL_GENERATOR.get().defaultBlockState().setValue(MoonCellGeneratorBlock.FACING,EAST));
        var lead=gen.east();var foot=wireMill().below();
        for(var step=lead;step.getZ()<=foot.getZ();step=step.south())put(l,step,POWER_CABLE.get());
        for(var step=lead.south(2).west();step.getX()>=foot.getX();step=step.west())put(l,step,POWER_CABLE.get());
    }
    public void reopen(ServerLevel l){((Container)l.getBlockEntity(outlet())).clearContent();}
    public int charged(ServerLevel l){return l.getBlockEntity(outlet()) instanceof Container c?c.countItem(CHARGED_MOON_CELL.get()):0;}
    public int wires(ServerLevel l){return l.getBlockEntity(wireMill().east()) instanceof Container c?c.countItem(COPPER_WIRE.get()):0;}
    public void loadMill(ServerLevel l){loadMill(l,true);}
    public void loadMill(ServerLevel l,boolean stockCopperStrip){
        var m=wireMill();
        if(!l.getBlockState(m).is(WIRE_MILL.get())){
            require(l.isEmptyBlock(m),"occupied wire-drawing position "+m);
            l.setBlockAndUpdate(m,WIRE_MILL.get().defaultBlockState().setValue(WireMillBlock.FACING,EAST));
        }
        receiver(l,m.east());var stock=receiver(l,wireStock());
        if(stockCopperStrip)deposit(stock,COPPER_STRIP.get(),2);
    }
    /// Start once when the save is made. After this the comparator, actual
    /// product barrel, two hoppers and mechanical turnout run without callbacks.
    /// With false, the three metal bins wait for actual copper and steel inputs.
    public void startAutonomous(ServerLevel l,boolean stockRollProducts){
        installAutonomousRoute(l);
        stockAutonomousRoute(l,stockRollProducts);
    }
    /// Build buried controls before a neighbouring shop rests its bridge on this bay.
    void installAutonomousRoute(ServerLevel l){
        PrecisionReceiptRelay.build(l,origin);
        receiver(l,outlet());buildShellReturn(l);loadMill(l,false);
    }
    /// Commission without replacing redstone, conveyors, hoppers or previously delivered stock.
    void stockAutonomousRoute(ServerLevel l,boolean stockRollProducts){
        var e=origin;
        if(stockRollProducts)loadMill(l,true);
        supplyStart(l,stockRollProducts,stockRollProducts);
        deposit(raw,Items.COPPER_NUGGET,9);
        var feed=(Container)l.getBlockEntity(PrecisionReceiptRelay.reagentHopper(e));
        deposit(feed,Items.AMETHYST_SHARD,1);
    }
    String terminalReading(ServerLevel l){
        var g=coilGenerator();var m=wireMill();var a=ProcessBuffer.get(l,m,false);
        return "charge="+charged(l)+", source="+MoonCellGeneratorBlock.inspectionPhase(l,g,l.getBlockState(g))+
                ", draw="+(a==null?"absent":a.mode())+", stock="+((Container)l.getBlockEntity(wireStock())).countItem(COPPER_STRIP.get())+
                ", pending="+tray.countItem(MOON_CELL.get())+", light="+light.reserve();
    }
    /// Each wet pass pays both its 4 kJ bath and the real gantry's loaded and empty travel.
    boolean parkedMeters(ServerLevel l){
        int gantryTrip=6*140+8*80;
        return EnergyBuffer.storedJ(l,wetPower,l.getBlockState(wetPower))==12000-2*(4000+gantryTrip)
                &&EnergyBuffer.storedJ(l,dryPower,l.getBlockState(dryPower))==8000
                &&EnergyBuffer.storedJ(l,drive,l.getBlockState(drive))==8000;
    }
    public boolean receipts(ServerLevel l){
        return boards.countItem(CONTROL_CIRCUIT.get())==2&&grains.countItem(Items.COPPER_NUGGET)==2&&steel.isEmpty()
                &&raw.isEmpty()&&wafer.isEmpty()&&tray.countItem(MOON_CELL.get())==1&&charged(l)==1&&wires(l)==4&&hall.water()==0&&light.reserve()==0
                &&parkedMeters(l);
    }
}
