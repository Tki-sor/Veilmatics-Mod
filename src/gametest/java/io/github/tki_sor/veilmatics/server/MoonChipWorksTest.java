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
public final class MoonChipWorksTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","etched_moonsteel_on_one_feed_belt");
    @SubscribeEvent static void functions(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,MoonChipWorksTest::run));}
    @SubscribeEvent static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1700,0,true)));
    }
    private static Container barrel(ServerLevel l,BlockPos p){
        l.setBlockAndUpdate(p,Blocks.BARREL.defaultBlockState());
        return (Container)l.getBlockEntity(p);
    }
    private static void belt(ServerLevel l,BlockPos p,Direction face){
        l.setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
        l.setBlockAndUpdate(p,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,face));
    }
    private static void run(GameTestHelper t){
        var l=t.getLevel();var near=t.absolutePos(new BlockPos(6,5,6));
        var moon=new BlockPos((near.getX()>>4)*16+9,near.getY(),(near.getZ()>>4)*16+7);
        for(int x=-8;x<6;x++)for(int y=0;y<8;y++)for(int z=-5;z<6;z++)
            l.setBlockAndUpdate(moon.offset(x,y,z),Blocks.AIR.defaultBlockState());
        long originalTime=l.getOverworldClockTime();
        t.setTime(15000);
        LunariumLayouts.engraving(false).forEach((p,s)->l.setBlockAndUpdate(moon.offset(p),s));
        var lower=moon.offset(LunariumLayouts.ENGRAVE_LOWER);
        var clamp=moon.offset(2,0,2);
        l.setBlockAndUpdate(clamp,LUNAR_TEMPER.get().defaultBlockState().setValue(LunarTemperBlock.FACING,EAST));
        var steelOutlet=barrel(l,clamp.east());
        var finished=barrel(l,lower.south()); // Also the steel clamp's raw iron bin.
        var wet=moon.offset(-5,0,-2);
        EtchingLayouts.cells(false).forEach((p,s)->l.setBlockAndUpdate(wet.offset(p),s));
        var feed=barrel(l,wet.west(2));
        var returned=barrel(l,wet.offset(2,0,1));
        for(int x=-3;x<=0;x++)belt(l,moon.offset(x,0,-2),EAST);
        for(int z=1;z>=-1;--z)belt(l,moon.offset(3,0,z),NORTH);
        belt(l,moon.offset(3,0,-2),WEST);belt(l,moon.offset(2,0,-2),WEST);
        belt(l,moon.offset(1,0,-2),SOUTH);belt(l,moon.offset(1,0,-1),SOUTH);
        var last=lower.north();
        belt(l,last,EAST); // carries actual goods, but cannot yet hand them into the bench.
        var source=wet.south(4);
        l.setBlockAndUpdate(source.north(),POWER_CABLE.get().defaultBlockState());
        l.setBlockAndUpdate(source,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,NORTH));
        t.assertTrue(EnergyBuffer.storeJ(l,source,l.getBlockState(source),12000),"only the wet machine has an electrical feed");
        var in=wet.offset(-2,0,1);
        l.setBlockAndUpdate(in,FLUID_PIPE.get().defaultBlockState().setValue(FluidPipeBlock.JOINT,FluidPipeBlock.Joint.ALONG_X));
        t.assertTrue(VoxelPlant.refresh(l,moon).formed()&&VoxelPlant.refresh(l,wet).formed(),"two independent open machines have genuinely formed");
        var handler=l.getCapability(Capabilities.Fluid.BLOCK,in,WEST);
        t.assertTrue(handler!=null,"actual water pipe connects to exposed inlet");
        try(var tx=Transaction.openRoot()){
            t.assertValueEqual(handler.insert(0,FluidResource.of(Fluids.WATER),500,tx),500,"two wet charges of water");
            tx.commit();
        }
        var vault=(LunariumStore)l.getBlockEntity(moon);
        var engraver=(ResonantEtchWork)l.getBlockEntity(lower);
        var bath=(EtchingGallery)l.getBlockEntity(wet);
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(vault.reserve(),8,"the exposed roof aperture actually collects the moonlight"))
          .thenExecute(()->{
              t.setTime(6000);
              finished.setItem(0,new ItemStack(IRON_PLATE.get(),2));
              feed.setItem(0,new ItemStack(Items.COPPER_NUGGET,18));
              feed.setItem(1,new ItemStack(Items.AMETHYST_SHARD,2));
          }).thenWaitUntil(()->t.assertTrue(l.getBlockEntity(last) instanceof TransportBlockEntity end&&!end.cargo().isEmpty(),
                    "an actual newly made component arrives at the deliberately misaligned final belt"))
          .thenExecute(()->{
              t.assertTrue(engraver.steelInTray()==0&&engraver.etchedInTray()==0&&engraver.progress()==0,
                        "wrong-facing belt cannot secretly fill the engraving tray");
              l.setBlockAndUpdate(last,l.getBlockState(last).setValue(TransportBlock.FACING,SOUTH));
          }).thenWaitUntil(()->t.assertValueEqual(finished.countItem(ARCANE_CHIP.get()),2,
                    "both actual moonsteel and etched crystal came through one belt and became two real chips"))
          .thenExecute(()->{
              t.assertTrue(feed.isEmpty()&&steelOutlet.isEmpty()&&finished.countItem(IRON_PLATE.get())==0
                    &&engraver.etchedInTray()==0&&engraver.steelInTray()==0&&engraver.progress()==0,"real intermediary and staging inventories close");
              t.assertTrue(bath.water()==0&&returned.countItem(Items.COPPER_NUGGET)==2,"actual recovered copper and exactly 500mB consumed");
              t.assertValueEqual(EnergyBuffer.storedJ(l,source,l.getBlockState(source)),4000,"two wet cycles, exactly eight kJ");
              t.assertValueEqual(vault.reserve(),2,"two steel temperings + two engravings spent six of the eight captured doses");
              t.setTime(originalTime);
              System.out.println("MOON_CHIP_FACTORY_PASS actual copper and amethyst, iron plates and night light; 8kJ/500mB wet, six moon doses; two real arcane chips from same mixed belt.");
          }).thenSucceed();
    }
}
