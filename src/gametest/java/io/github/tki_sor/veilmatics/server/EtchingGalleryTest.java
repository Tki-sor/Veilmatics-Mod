package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// A compact gallery is rebuilt on the live server as an open hall. Both
/// versions use physical cable, water pipe and storage routes. Two cells
/// cannot claim the same last grain or spend power against a blocked chip bin.
@EventBusSubscriber(modid="veilmatics")
public final class EtchingGalleryTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","variable_rinse_gallery");
    @SubscribeEvent public static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,EtchingGalleryTest::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        var data=new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1200,0,true);
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),data));
    }
    private static Container box(ServerLevel l,BlockPos pos){
        var b=l.getBlockEntity(pos);
        if(!(b instanceof Container c))throw new IllegalArgumentException("No barrel at "+pos);
        return c;
    }
    private static Container barrel(ServerLevel l,BlockPos pos){
        l.setBlockAndUpdate(pos,Blocks.BARREL.defaultBlockState());return box(l,pos);
    }
    private static void put(Container box,int grains,int gems){
        box.setItem(0,new ItemStack(Items.COPPER_NUGGET,grains));box.setItem(1,new ItemStack(Items.AMETHYST_SHARD,gems));
    }
    private static EtchingGallery data(ServerLevel l,BlockPos p){return (EtchingGallery)l.getBlockEntity(p);}
    private static int joules(ServerLevel l,BlockPos p){return EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    private static void source(GameTestHelper h,BlockPos cable,BlockPos acc){
        var l=h.getLevel();l.setBlockAndUpdate(cable,POWER_CABLE.get().defaultBlockState());
        var face=cable.getZ()<acc.getZ()?NORTH:SOUTH;
        l.setBlockAndUpdate(acc,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,face));
        var s=l.getBlockState(acc);
        h.assertTrue(EnergyBuffer.storeJ(l,acc,s,12000),"source capacitor is a real finite grid block");
    }
    private static void build(ServerLevel l,BlockPos o,boolean large){
        EtchingLayouts.cells(large).forEach((p,s)->{
            var at=o.offset(p);if(l.getBlockState(at).getBlock()!=s.getBlock())l.setBlockAndUpdate(at,s);
        });
        VoxelPlant.refresh(l,o);
    }
    private static int spread(VoxelPlant.Snapshot s,int axis){
        var coords=s.parts().keySet().stream().mapToInt(p->switch(axis){case 0->p.getX();case 1->p.getY();default->p.getZ();}).summaryStatistics();
        return coords.getMax()-coords.getMin()+1;
    }
    private static void run(GameTestHelper h){
        var l=h.getLevel();var o=h.absolutePos(new BlockPos(7,2,7));
        var wet=o.offset(-2,0,1);var inlet=wet.east();
        var current=o.south(4);var remote=o.offset(3,0,-4);
        build(l,o,false);
        var feed=barrel(l,o.west(2));put(feed,9,1);
        var chips=barrel(l,o.east(2));
        for(int i=0;i<chips.getContainerSize();i++)chips.setItem(i,new ItemStack(Items.COBBLESTONE,64));
        var scraps=barrel(l,o.offset(2,0,1));
        source(h,o.south(3),current);
        l.setBlockAndUpdate(wet,FLUID_PIPE.get().defaultBlockState().setValue(FluidPipeBlock.JOINT,FluidPipeBlock.Joint.ALONG_X));
        VoxelPlant.refresh(l,o);
        var basin=VoxelPlant.read(l,o);
        System.out.println("ETCH_HALL build compact: "+basin.phase()+" size="+basin.parts().size());
        h.assertTrue(basin.formed()&&spread(basin,0)==3&&spread(basin,1)==3&&spread(basin,2)==3
            &&EtchingGallery.stations(basin).size()==1,"one real electrode feeds the open 3×3×3 compact bath");
        h.assertTrue(l.getCapability(Capabilities.Fluid.BLOCK,inlet,UP)==null,"wrong wall has no hose capability");
        var tap=l.getCapability(Capabilities.Fluid.BLOCK,wet,WEST);
        h.assertTrue(tap!=null,"physical glass pipe communicates with the rinse port");
        var water=FluidResource.of(Fluids.WATER);
        try(var tx=Transaction.openRoot()){h.assertValueEqual(tap.insert(0,water,250,tx),250,"negotiated water cancels");}
        h.assertValueEqual(data(l,o).water(),0,"aborted receipts do not leave wet liquid");
        try(var tx=Transaction.openRoot()){h.assertValueEqual(tap.insert(0,water,750,tx),750,"physical water fills the compact bath");tx.commit();}
        System.out.println("ETCH_HALL filled physical glass line.");
        h.startSequence().thenExecuteAfter(50,()->{
            h.assertValueEqual(joules(l,current),12000,"completely full crystal outlet does not draw grid current");
            h.assertValueEqual(data(l,o).water(),750,"blocked batch takes no water");
            h.assertValueEqual(feed.countItem(Items.COPPER_NUGGET),9,"blocked batch keeps all feedstock");
            chips.clearContent();
            System.out.println("ETCH_HALL blocked then opened.");
        }).thenExecuteAfter(115,()->{
            h.assertValueEqual(chips.countItem(ETCHED_CRYSTAL.get()),1,"compact gallery pays for one real crystal");
            h.assertValueEqual(joules(l,current),8000,"one bath pays 4000 J");
            h.assertValueEqual(data(l,o).water(),500,"consumed actual rinse water");
            build(l,o,true);source(h,o.offset(3,0,-3),remote);
            var wide=VoxelPlant.read(l,o);
            System.out.println("ETCH_HALL live expansion: "+wide.phase()+" size="+wide.parts().size());
            h.assertTrue(wide.formed()&&spread(wide,0)==5&&spread(wide,1)==5&&spread(wide,2)==5
                    &&EtchingGallery.stations(wide).size()==2
                    &&l.getBlockState(o.offset(2,2,0)).isAir(),"real expansion has a 5×5×5 envelope, two stations and a traversable opening");
            l.setBlockAndUpdate(o.south(3),Blocks.AIR.defaultBlockState());
            put(feed,9,1);
        }).thenExecuteAfter(115,()->{
            h.assertValueEqual(joules(l,current),8000,"unfed older electrode cannot reserve the live standby's one ingredient lot");
            h.assertValueEqual(joules(l,remote),8000,"fresh structural branch paid for one real lot while original branch was disconnected");
            l.setBlockAndUpdate(o.south(3),POWER_CABLE.get().defaultBlockState());
            h.assertValueEqual(chips.countItem(ETCHED_CRYSTAL.get()),2,"two stations share only one remaining ingredient lot");
            h.assertValueEqual(joules(l,current)+joules(l,remote),16000,"second electrode cannot bill the same booked ingredient");
            h.assertValueEqual(data(l,o).water(),250,"one distinct charge consumes only one lot of water");
            try(var tx=Transaction.openRoot()){h.assertValueEqual(tap.insert(0,water,250,tx),250,"same installed water pipe feeds extended body");tx.commit();}
            put(feed,18,2);
        }).thenExecuteAfter(130,()->{
            h.assertValueEqual(chips.countItem(ETCHED_CRYSTAL.get()),4,"two electrode baths run off actual array and real item supply");
            h.assertValueEqual(scraps.countItem(Items.COPPER_NUGGET),4,"one separate recovery nugget was produced each time");
            h.assertValueEqual(joules(l,current),4000,"original bay pays its next actual lot after reconnecting");
            h.assertValueEqual(joules(l,remote),4000,"new bay stays active with its own current loop");
            h.assertValueEqual(data(l,o).water(),0,"two more batches consume exactly 500 mB");
            System.out.println("ETCH_HALL_PASS compact 3x3x3 -> open 5x5x5; 36 actual copper nuggets, 4 amethyst and 1B / 16kJ -> 4 etched crystals and 4 recovered grains.");
        }).thenSucceed();
    }
}
