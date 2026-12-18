package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class EtchScopedWaterTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","etch_scoped_gantry_water");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,EtchScopedWaterTest::run));}
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1450,0,true)));
    }
    private static void place(ServerLevel l,BlockPos p,BlockState s){l.setBlock(p,s,Block.UPDATE_ALL);}
    private static BlockState port(Block b,Direction outward){return b.defaultBlockState().setValue(EtchingPart.Port.FACING,outward);}
    private static Container barrel(ServerLevel l,BlockPos p){place(l,p,Blocks.BARREL.defaultBlockState());return (Container)l.getBlockEntity(p);}
    private static int mask(Direction a,Direction b){return (1<<a.get3DDataValue())|(1<<b.get3DDataValue());}
    private static void run(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(9,6,8));
        var bottom=p.south();var upper=bottom.above(3);var topFeed=p.above(3);var take=upper.south();
        place(l,p,ETCHING_HALL.get().defaultBlockState());
        place(l,p.below(),port(ETCHING_GRAINS.get(),DOWN));
        place(l,p.above(),PLANT_FRAME.get().defaultBlockState());
        place(l,p.above(2),PLANT_FRAME.get().defaultBlockState());
        place(l,topFeed,port(ETCHING_STOCK.get(),NORTH));
        place(l,take,port(ETCHING_CRYSTAL.get(),SOUTH));
        for(var b:new BlockPos[]{bottom,bottom.south(),upper})place(l,b,ETCHING_BATH.get().defaultBlockState());
        for(var pad:new BlockPos[]{topFeed,upper,take})place(l,pad.above(),ETCHING_GANTRY_RAIL.get().defaultBlockState());
        var anode=upper.east();place(l,anode,port(ETCHING_ELECTRODE.get(),EAST));
        place(l,anode.east(),POWER_CABLE.get().defaultBlockState());
        var cell=anode.east(2);
        place(l,cell,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,WEST));
        var held=barrel(l,topFeed.north());var chips=barrel(l,take.south());var grains=barrel(l,p.below(2));

        // Real gravity sources, a real transparent pipe for each: low from
        // the south, high from the west. Only actual paid production can send
        // spent rinse through the lower takeoff into the remote trap.
        var low=EtchPlumbedStack.supply(l,bottom.south(2),SOUTH);
        var high=EtchPlumbedStack.supply(l,upper.west(),WEST);
        var foot=upper.below();var waste=foot.west();
        place(l,foot,ETCHING_MANIFOLD.get().defaultBlockState().setValue(EtchManifoldBlock.CHANNELS,mask(UP,WEST)));
        place(l,waste,port(ETCHING_SETTLER.get(),WEST));
        place(l,high.tube(),Blocks.AIR.defaultBlockState());
        VoxelPlant.refresh(l,p);
        var hall=(EtchingGallery)l.getBlockEntity(p);
        t.startSequence().thenWaitUntil(()->t.assertTrue(low.formed(l)&&high.formed(l)&&VoxelPlant.read(l,p).formed(),"three real bath cells and two actual water tanks formed"))
        .thenExecute(()->{
            t.assertTrue(EtchingGallery.formationGuide(VoxelPlant.read(l,p)).routes().containsKey(upper),"true upper clamp, feed and release route is fitted");
            t.assertTrue(EnergyBuffer.storeJ(l,cell,l.getBlockState(cell),12000),"finite charged supply");
            t.assertValueEqual(low.insert(l,500),500,"put an actual half bucket in the lower gravity tank only");
        }).thenWaitUntil(()->t.assertTrue(hall.basinWater(bottom)==500&&hall.basinWater(upper)==0&&low.stored(l)==0,"only the physically connected low basin receives metered water"))
        .thenExecute(()->{held.setItem(0,new ItemStack(Items.COPPER_NUGGET,9));held.setItem(1,new ItemStack(Items.AMETHYST_SHARD,1));})
        .thenIdle(75).thenExecute(()->{
            t.assertTrue(chips.isEmpty()&&hall.basinWater(bottom)==500&&hall.basinWater(upper)==0
                            &&held.countItem(Items.COPPER_NUGGET)==9&&held.countItem(Items.AMETHYST_SHARD)==1
                            &&EnergyBuffer.storedJ(l,cell,l.getBlockState(cell))==12000,
                    "a dry upper bath leaves its actual stock queued and takes neither local power nor lower water");
            t.assertValueEqual(high.insert(l,250),250,"a quarter bucket placed into the real separate upper source");
        }).thenIdle(35).thenExecute(()->{
            t.assertTrue(high.stored(l)==250&&hall.basinWater(upper)==0&&chips.isEmpty(),"the missing high feed pipe cannot transfer from its waterworks");
            place(l,high.tube(),FLUID_PIPE.get().defaultBlockState());
        }).thenWaitUntil(()->t.assertTrue(chips.countItem(ETCHED_CRYSTAL.get())==1&&((EtchSettlingTank)l.getBlockEntity(waste)).volume()==125,
                "restored physical pipe funds one upper batch and only real low return recovers it; wet="+hall.basinWater(upper)+" source="+high.stored(l)))
        .thenExecute(()->{
            t.assertTrue(hall.basinWater(bottom)==500&&hall.basinWater(upper)==0&&high.stored(l)==0
                    &&grains.countItem(Items.COPPER_NUGGET)==1&&held.isEmpty()
                    &&EnergyBuffer.storedJ(l,cell,l.getBlockState(cell))<12000,"exact 500 retained below, 250 paid above, one byproduct");
            System.out.println("ETCH_SCOPE_LIVE lower=500mB untouchedUpperDryFeedAndPower=true paidHigh=250mB highSource=0 cryst=1 realRemoteReturn=125mB");
            t.succeed();
        });
    }
}
