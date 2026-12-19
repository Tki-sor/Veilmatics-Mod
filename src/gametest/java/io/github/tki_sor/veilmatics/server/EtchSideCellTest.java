package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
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

@EventBusSubscriber(modid="veilmatics")
public final class EtchSideCellTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","side_press_live_refit");
    @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,EtchSideCellTest::run));}
    @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(
        ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),2500,0,true)));}
    static void build(ServerLevel l,BlockPos p,EtchSideCell.Stage stage){
        EtchSideCell.parts(stage).forEach((at,s)->{var world=p.offset(at);if(!l.getBlockState(world).is(s.getBlock()))l.setBlockAndUpdate(world,s);});
        VoxelPlant.refresh(l,p);
    }
    static Container barrel(ServerLevel l,BlockPos p){l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());return (Container)l.getBlockEntity(p);}
    static void power(ServerLevel l,BlockPos electrode,Direction out){
        l.setBlockAndUpdate(electrode.relative(out),POWER_CABLE.get().defaultBlockState());
        var cell=electrode.relative(out,2);l.setBlockAndUpdate(cell,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,out.getOpposite()));
        if(!EnergyBuffer.storeJ(l,cell,l.getBlockState(cell),12000))throw new IllegalStateException("unfunded demonstration cell");
    }
    static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(9,5,8));
        for(int x=-6;x<=5;x++)for(int y=-2;y<=4;y++)for(int z=-2;z<=6;z++)l.setBlockAndUpdate(p.offset(x,y,z),Blocks.AIR.defaultBlockState());
        var single=EtchSideCell.Stage.SINGLE;var full=EtchSideCell.Stage.SIDE_PRESS;
        var first=p.offset(EtchSideCell.FIRST);var wet=p.offset(EtchSideCell.second(full));
        var bed=p.offset(EtchSideCell.platen(full));var in=barrel(l,p.west(2));var chip=barrel(l,p.east(2));
        var grain=barrel(l,p.below(2));var boards=barrel(l,bed.west(2));build(l,p,single);power(l,first.east(),EAST);
        var hall=(EtchingGallery)l.getBlockEntity(p);

        h.startSequence().thenWaitUntil(()->h.assertTrue(EtchingGallery.formationGuide(VoxelPlant.read(l,p)).routes().containsKey(first),"single bath has its reachable physical clamp"))
        .thenExecute(()->{
            var source=l.getCapability(Capabilities.Fluid.BLOCK,p.north(),NORTH);
            h.assertTrue(source!=null,"exposed rinse inlet actually accepts fluid");
            try(var tx=Transaction.openRoot()){h.assertValueEqual(source.insert(0,FluidResource.of(Fluids.WATER),500,tx),500,"two paid rinses");tx.commit();}
            h.assertValueEqual(hall.basinWater(first),500,"first bath actually holds both paid doses");
            for(int i=0;i<grain.getContainerSize();i++)grain.setItem(i,new ItemStack(Items.COBBLESTONE,64));
            in.setItem(0,new ItemStack(Items.COPPER_INGOT));in.setItem(1,new ItemStack(Items.AMETHYST_SHARD));})
        .thenIdle(290).thenExecute(()->{h.assertTrue(chip.isEmpty(),"blocked byproduct must not deliver the first crystal");grain.clearContent();})
        .thenWaitUntil(()->h.assertValueEqual(chip.countItem(ETCHED_CRYSTAL.get()),1,"wet-only delivers the first external crystal; "+hall.status(VoxelPlant.read(l,p)).getString()+" stock="+in.countItem(Items.COPPER_INGOT)+" grains="+grain.countItem(Items.COPPER_NUGGET)+" water="+hall.water()+" state="+hall.getUpdateTag(l.registryAccess()).getListOrEmpty("etch_view_clamp")))
        .thenIdle(200).thenExecute(()->{
            h.assertTrue(grain.countItem(Items.COPPER_NUGGET)==1&&hall.water()==250,"external batch paid only once");
            build(l,p,full);l.setBlockAndUpdate(first.east().below(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            power(l,wet.east(),EAST);power(l,bed.south(),SOUTH);
            var g=EtchingGallery.formationGuide(VoxelPlant.read(l,p)).routes();
            h.assertTrue(g.size()==2&&g.get(wet).output().equals(p.offset(EtchSideCell.dock(full))),"added cell delivers sideways into the real entry chute: "+g);
            h.assertTrue(l.getBlockState(p.offset(-2,0,1)).isAir()&&l.getBlockState(p.offset(-2,1,1)).isAir(),"two-block aisle remains clear at inside corner");
            in.setItem(0,new ItemStack(Items.COPPER_NUGGET,9));in.setItem(1,new ItemStack(Items.AMETHYST_SHARD));
            in.setItem(2,new ItemStack(SILICA_PLATE.get()));in.setItem(3,new ItemStack(COPPER_STRIP.get(),2));
            l.setBlockAndUpdate(p.offset(EtchSideCell.dock(full)).below(),Blocks.REDSTONE_BLOCK.defaultBlockState());})
        .thenIdle(300).thenExecute(()->{h.assertTrue(boards.isEmpty()&&chip.countItem(ETCHED_CRYSTAL.get())==1,"blocked real side transfer cannot output a board or reroute a paid wafer");l.setBlockAndUpdate(p.offset(EtchSideCell.dock(full)).below(),Blocks.AIR.defaultBlockState());})
        .thenWaitUntil(()->h.assertValueEqual(boards.countItem(CONTROL_CIRCUIT.get()),2,"one newly connected side station handles the paid wafer; "+hall.status(VoxelPlant.read(l,p)).getString()+" stock="+in.countItem(Items.COPPER_NUGGET)+" grains="+grain.countItem(Items.COPPER_NUGGET)+" water="+hall.water()+" state="+hall.getUpdateTag(l.registryAccess()).getListOrEmpty("etch_view_clamp")))
        .thenIdle(75).thenExecute(()->{
            h.assertTrue(grain.countItem(Items.COPPER_NUGGET)==2&&chip.countItem(ETCHED_CRYSTAL.get())==1&&in.isEmpty()
                    &&hall.water()==0&&boards.countItem(CONTROL_CIRCUIT.get())==2,"one external wafer; two dry boards; two recovered grains; no second bill");
            System.out.println("ETCH_SIDE_REFIT_LIVE wetExternal=1 dryBoards=2 copperByproducts=2 waterPaid=500mB insideCornerWalkable=true blockedByproductAndChuteRecovered=true");
            var dock=p.offset(EtchSideCell.dock(full));
            l.removeBlock(dock,false);VoxelPlant.refresh(l,p);
            var remaining=VoxelPlant.read(l,p);
            h.assertTrue(remaining.formed()&&EtchingGallery.formationGuide(remaining).routes().containsKey(first),"removing a dry transfer keeps the independent wet outlet");
            var port=l.getCapability(Capabilities.Fluid.BLOCK,p.north(),NORTH);
            try(var tx=Transaction.openRoot()){h.assertValueEqual(port.insert(0,FluidResource.of(Fluids.WATER),250,tx),250,"one new wet-only rinse");tx.commit();}
            l.removeBlock(first.east().below(),false);
            in.setItem(0,new ItemStack(Items.COPPER_INGOT));in.setItem(1,new ItemStack(Items.AMETHYST_SHARD));
        }).thenWaitUntil(()->h.assertValueEqual(chip.countItem(ETCHED_CRYSTAL.get()),2,"a new wet wafer really exported without the dry transfer seat"))
            .thenExecute(()->{
                h.assertValueEqual(boards.countItem(CONTROL_CIRCUIT.get()),2,"no virtual transfer to dry press");
                h.assertTrue(EtchGantryClearance.liftFits(first),"carried item fits the mouth, floor and lift clearance");
                System.out.println("ETCH_MIN_REAL brokenDock=true newExternal=1 oldBoards=2 totalExternal=2");
                h.succeed();});
    }
}
