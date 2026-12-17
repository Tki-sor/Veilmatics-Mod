package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class LunariumTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"lunar_charging_hall");
    private static final Identifier HAUL=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"lunar_hall_haul");
    private static final Identifier RELAY=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"lunar_hall_prism");
    private static final Identifier BANK=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"lunar_day_vault");
    private static final BlockPos CORE=new BlockPos(5,4,5);
    @SubscribeEvent public static void functions(RegisterEvent e) {
        e.register(Registries.TEST_FUNCTION,r->{
            r.register(ID,LunariumTest::cycle);
            r.register(HAUL,LunariumTest::haul);
            r.register(RELAY,LunariumTest::inside);
            r.register(BANK,LunariumTest::dayVault);
        });
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e) {
        e.registerTest(BANK,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,BANK),
                new TestData<>(e.registerEnvironment(BANK),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),790,0,true)));
        e.registerTest(RELAY,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,RELAY),
                new TestData<>(e.registerEnvironment(RELAY),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),360,0,true)));
        e.registerTest(HAUL,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,HAUL),
                new TestData<>(e.registerEnvironment(HAUL),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),600,0,true)));
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),460,0,true)));
    }
    private static void shape(GameTestHelper t,boolean tall) {
        LunariumLayouts.cells(tall).forEach((o,s)->{
            var p=CORE.offset(o);
            if(t.getBlockState(p).getBlock()!=s.getBlock())t.setBlock(p,s);
            if(s.getBlock() instanceof LunariumPart.Aperture)
                for(int y=1;y<=7;y++)t.setBlock(p.above(y),Blocks.AIR);
        });
        VoxelPlant.refresh(t.getLevel(),t.absolutePos(CORE));
    }
    private static void cycle(GameTestHelper t) {
        var w=t.getLevel();var at=t.absolutePos(CORE);
        long firstTime=w.getOverworldClockTime();
        var left=CORE.west(2); var out=CORE.north(2);
        t.setBlock(left,Blocks.BARREL);t.setBlock(out,Blocks.BARREL);
        var input=t.getBlockEntity(left,BarrelBlockEntity.class);
        var stock=t.getBlockEntity(out,BarrelBlockEntity.class);
        input.setItem(0,new ItemStack(MOON_CELL.get(),4));
        t.setTime(6000);
        shape(t,false);
        var roof=CORE.offset(1,2,1);
        var body=t.getBlockEntity(CORE,LunariumStore.class);
        var small=VoxelPlant.read(w,at);
        t.assertTrue(small.formed() && small.bounds().x()==3 && small.bounds().y()==3 && small.bounds().z()==3,
                "3×3×3 open moon rig");
        t.startSequence().thenExecuteAfter(44,()->{
            t.assertTrue(body.reserve()==0 && stock.isEmpty() && input.getItem(0).getCount()==4,"no collection at noon");
            t.setBlock(roof.above(),Blocks.STONE);
            t.setTime(15000);
        }).thenExecuteAfter(33,()->{
            t.assertTrue(body.reserve()==0 && stock.isEmpty() && input.getItem(0).getCount()==4,"stone blocks the first roof");
            t.setBlock(roof.above(),Blocks.AIR);
        }).thenWaitUntil(()->{
            t.assertValueEqual(stock.countItem(CHARGED_MOON_CELL.get()),1,"first sky-visible lens charges a real cell");
        }).thenExecute(()->{
            t.assertValueEqual(input.countItem(MOON_CELL.get()),3,"old charging ratio uses one real cell");
            t.setBlock(CORE.offset(2,1,2),Blocks.AIR); // Clear the arena, not the connected gallery.
            shape(t,true);
            var larger=VoxelPlant.refresh(w,at);
            t.assertTrue(larger.formed(),"rebuilt roof remains live: "+larger.phase());
            t.assertValueEqual(larger.bounds().x(),5,"wide gallery span");
            t.assertValueEqual(larger.bounds().y(),5,"five-storey wing");
            t.assertValueEqual(larger.bounds().z(),5,"offset bay depth");
            t.assertValueEqual(larger.count(LunariumPart.LIGHT),3,"three real optics");
            t.assertTrue(w.isEmptyBlock(t.absolutePos(CORE.offset(2,1,2))),"maintenance opening untouched");
            for(int i=0;i<stock.getContainerSize();i++)stock.setItem(i,new ItemStack(Items.COBBLESTONE,64));
        }).thenWaitUntil(()->{
            t.assertValueEqual(body.reserve(),24,"three visible lenses store three existing cell doses");
        }).thenExecute(()->{
            t.assertValueEqual(input.countItem(MOON_CELL.get()),3,"full destination did not consume the blanks");
            t.setTime(6000);
            stock.clearContent();
        }).thenWaitUntil(()->{
            t.assertValueEqual(stock.countItem(CHARGED_MOON_CELL.get()),3,"stored light charges three cells in daylight");
        }).thenExecute(()->{
            t.assertTrue(body.reserve()==0 && input.isEmpty(),"one paid moonlight dose used per real cell");
            var machine=out.east();var sink=machine.east();
            t.setBlock(machine.above(),Blocks.BARREL);
            t.setBlock(machine,MOON_CELL_GENERATOR.get().defaultBlockState().setValue(MoonCellGeneratorBlock.FACING,EAST));
            t.setBlock(sink,POWER_CABLE.get());
            int generated=PowerCableBlock.transfer(w,t.absolutePos(sink),WEST,1000,1000,true);
            t.assertValueEqual(generated,1000,"existing electromagnetic source fed by actual hall output");
            t.assertValueEqual(stock.countItem(CHARGED_MOON_CELL.get()),2,"exactly one of the three cells paid");
            t.assertValueEqual(t.getBlockEntity(machine.above(),BarrelBlockEntity.class).countItem(MOON_CELL.get()),1,"empty cell truly returned");
            t.setTime(firstTime);
            System.out.println("LUNARIUM_VOLUME_PASS paid cells one then three, roof and night checks, daylight storage, working generator");
        }).thenSucceed();
    }
    private static void haul(GameTestHelper t) {
        var w=t.getLevel();
        long firstTime=w.getOverworldClockTime();
        t.setTime(15000);
        shape(t,false);
        var source=CORE.west(3);
        var in=CORE.west(2);
        var out=CORE.north(2);
        var sink=CORE.north(3);
        t.setBlock(source,Blocks.BARREL);
        t.setBlock(in.below(),Blocks.STONE);
        t.setBlock(out.below(),Blocks.STONE);
        t.setBlock(in,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,EAST));
        t.setBlock(out,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,NORTH));
        t.setBlock(sink,Blocks.STONE);
        var feed=t.getBlockEntity(source,BarrelBlockEntity.class);
        var store=t.getBlockEntity(CORE,LunariumStore.class);
        feed.setItem(0,new ItemStack(MOON_CELL.get(),3));
        t.startSequence().thenWaitUntil(()->{
            var staged=LunariumPart.Socket.pocket(w,t.absolutePos(CORE.north()),false,false);
            var waiting=LunariumPart.Socket.pocket(w,t.absolutePos(CORE.west()),true,false);
            t.assertTrue(staged!=null && staged.countItem(CHARGED_MOON_CELL.get())==1
                    && waiting!=null && waiting.countItem(MOON_CELL.get())==1 && store.reserve()==8,
                    "one cell in the blocked belt, one paid cell at the mouth, one blank safe with a full optical dose");
        }).thenExecute(()->{
            t.setTime(6000);
            t.setBlock(sink,Blocks.BARREL);
        }).thenWaitUntil(()->{
            t.assertValueEqual(t.getBlockEntity(sink,BarrelBlockEntity.class).countItem(CHARGED_MOON_CELL.get()),3,
                    "three actual cells move to final stock after the belt is cleared");
        }).thenExecute(()->{
            t.assertTrue(feed.isEmpty() && store.reserve()==0,"only the three original blanks and paid light used");
            t.setTime(firstTime);
            System.out.println("LUNARIUM_HAUL_PASS real conveyor input and consistent backpressure, three charged cells delivered on recovery");
        }).thenSucceed();
    }

    private static void inside(GameTestHelper t) {
        var w=t.getLevel();long oldTime=w.getOverworldClockTime();
        t.setTime(15000);
        shape(t,false);
        var aperture=CORE.offset(1,2,1);var receiver=aperture.above();
        var span=receiver.west(2);var collector=receiver.west(3);
        var roof=receiver.above();var supply=CORE.west(2);var delivery=CORE.north(2);
        t.setBlock(supply,Blocks.BARREL);t.setBlock(delivery,Blocks.BARREL);
        var input=t.getBlockEntity(supply,BarrelBlockEntity.class);
        var output=t.getBlockEntity(delivery,BarrelBlockEntity.class);
        input.setItem(0,new ItemStack(MOON_CELL.get(),2));
        t.setBlock(receiver,MOON_LENS.get().defaultBlockState().setValue(MoonLensBlock.FACING,WEST));
        for(int y=1;y<8;y++)t.setBlock(collector.above(y),Blocks.AIR);
        t.setBlock(collector,MOON_LENS.get().defaultBlockState().setValue(MoonLensBlock.FACING,EAST));
        t.setBlock(roof,Blocks.STONE);t.setBlock(span,Blocks.TINTED_GLASS);
        var room=t.getBlockEntity(CORE,LunariumStore.class);
        t.assertTrue(MoonLensBlock.receiver(w,t.absolutePos(receiver)),"receiver is on a real formed moonlight aperture");
        t.startSequence().thenExecuteAfter(41,()->{
            t.assertTrue(room.reserve()==0 && input.countItem(MOON_CELL.get())==2 && output.isEmpty(),
                    "tinted glass blocks the only real optical path");
            t.setBlock(span,Blocks.GLASS);
            t.assertTrue(MoonLensBlock.look(w,t.absolutePos(receiver),t.getBlockState(receiver)).linked(),
                    "ordinary window passes the actual beam");
        }).thenWaitUntil(()->t.assertValueEqual(output.countItem(CHARGED_MOON_CELL.get()),1,"first real indoor charged cell"))
           .thenExecute(()->{
               t.assertTrue(!SkyExposure.above(w,t.absolutePos(aperture)),"physical opaque ceiling remains");
               t.setBlock(collector.above(),Blocks.STONE);
           }).thenExecuteAfter(41,()->{
               t.assertTrue(room.reserve()==0 && output.countItem(CHARGED_MOON_CELL.get())==1,"shading the outer lens stops the line");
               t.setBlock(collector.above(),Blocks.AIR);
           }).thenWaitUntil(()->t.assertValueEqual(output.countItem(CHARGED_MOON_CELL.get()),2,"real second cell"))
           .thenExecute(()->{
               t.assertTrue(room.reserve()==0 && input.isEmpty(),"exactly the two paid doses");
               t.setTime(oldTime);
               System.out.println("LUNARIUM_PRISM_PASS two real cells below a roof, tinted glass and shading stop the physical relay");
           }).thenSucceed();
    }

    private static void dayVault(GameTestHelper t) {
        var w=t.getLevel();long firstTime=w.getOverworldClockTime();
        t.setTime(15000);shape(t,false);
        var room=t.getBlockEntity(CORE,LunariumStore.class);
        var bank=CORE.offset(0,1,1);
        var source=CORE.west(2);var sink=CORE.north(2);
        t.setBlock(source,Blocks.BARREL);t.setBlock(sink,Blocks.BARREL);
        var blank=t.getBlockEntity(source,BarrelBlockEntity.class);
        var charged=t.getBlockEntity(sink,BarrelBlockEntity.class);
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(room.reserve(),8,"single aperture baseline"))
          .thenExecuteAfter(43,()->{
              t.assertValueEqual(room.reserve(),8,"must store no more until the player fits a real bank");
              t.setBlock(bank,LUNAR_BANK.get());VoxelPlant.refresh(w,t.absolutePos(CORE));
              t.assertValueEqual(room.reserve(),8,"installing the bank creates no charge");
          }).thenExecuteAfter(34,()->{
              t.assertTrue(room.reserve()>=10 && room.reserve()<=12,"bank retains the same one-window collection speed");
          }).thenWaitUntil(()->t.assertValueEqual(room.reserve(),40,"extra four-cell reserve is actually paid by night collection"))
          .thenExecute(()->{
              t.assertValueEqual(t.getBlockState(bank).getValue(LunariumPart.Bank.BAND),4,"physical gauge of the four bank slots");
              t.setTime(6000);blank.setItem(0,new ItemStack(MOON_CELL.get(),6));
          }).thenWaitUntil(()->t.assertValueEqual(charged.countItem(CHARGED_MOON_CELL.get()),5,"saved moonlight charges five actual blanks by day"))
          .thenExecuteAfter(42,()->{
              t.assertTrue(room.reserve()==0 && blank.countItem(MOON_CELL.get())==1,"no daylight output from an empty vault");
              t.assertValueEqual(t.getBlockState(bank).getValue(LunariumPart.Bank.BAND),0,"physical gauge drops to zero");
              t.setTime(firstTime);
              System.out.println("LUNARIUM_BANK_PASS costs original moonlight; physical capacity 1→5 cells; daylight charges exactly 5");
          }).thenSucceed();
    }

}
