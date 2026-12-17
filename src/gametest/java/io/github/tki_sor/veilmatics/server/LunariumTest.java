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
    private static final Identifier TEMPER=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"lunar_moonsteel_plant");
    private static final Identifier GRID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"lunar_grid_factory");
    private static final Identifier HEAT=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"lunar_furnace_recovery");
    private static final BlockPos CORE=new BlockPos(5,4,5);
    @SubscribeEvent public static void functions(RegisterEvent e) {
        e.register(Registries.TEST_FUNCTION,r->{
            r.register(ID,LunariumTest::cycle);
            r.register(HAUL,LunariumTest::haul);
            r.register(RELAY,LunariumTest::inside);
            r.register(BANK,LunariumTest::dayVault);
            r.register(TEMPER,LunariumTest::moonsteel);
            r.register(GRID,LunariumTest::solarGrid);
            r.register(HEAT,LunariumTest::furnaceRecovery);
        });
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e) {
        e.registerTest(HEAT,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,HEAT),
                new TestData<>(e.registerEnvironment(HEAT),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),1300,0,true)));
        e.registerTest(GRID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,GRID),
                new TestData<>(e.registerEnvironment(GRID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),460,0,true)));
        e.registerTest(TEMPER,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,TEMPER),
                new TestData<>(e.registerEnvironment(TEMPER),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),560,0,true)));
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

    private static void moonsteel(GameTestHelper t) {
        var l=t.getLevel();long clock=l.getOverworldClockTime();t.setTime(15000);
        shape(t,false);
        var bed=CORE.west();
        var supply=bed.south();var output=bed.north();
        var strut=CORE.offset(1,1,1);
        t.setBlock(CORE.north(),Blocks.AIR);
        t.setBlock(bed,LUNAR_TEMPER.get().defaultBlockState().setValue(LunarTemperBlock.FACING,NORTH));
        t.setBlock(supply,Blocks.BARREL);t.setBlock(output,Blocks.STONE);
        var plate=t.getBlockEntity(supply,BarrelBlockEntity.class);
        plate.setItem(0,new ItemStack(IRON_PLATE.get(),3));
        var work=t.getBlockEntity(bed,LunarTemperWork.class);
        var light=t.getBlockEntity(CORE,LunariumStore.class);
        t.assertTrue(VoxelPlant.refresh(l,t.absolutePos(CORE)).formed(),"real metal-only configuration without dummy cell ports");
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(light.reserve(),8,"one real roof fills the initial reserve"))
          .thenExecute(()->{
              t.assertTrue(work.progress()==0 && plate.countItem(IRON_PLATE.get())==3,"blocked outlet neither consumes a plate nor light");
              t.setTime(6000);t.setBlock(output,Blocks.BARREL);
          }).thenWaitUntil(()->t.assertValueEqual(work.progress(),1,"one real fixture takes the plate"))
          .thenExecute(()->{
              t.assertValueEqual(light.reserve(),7,"one normal lunar step, not an entire cell");
              t.setBlock(strut,Blocks.AIR);VoxelPlant.refresh(l,t.absolutePos(CORE));
          }).thenExecuteAfter(31,()->{
              t.assertTrue(work.progress()==1 && light.reserve()==7 && plate.countItem(IRON_PLATE.get())==2,
                    "detach the roof branch and keep the committed plate without further payment");
              t.setBlock(strut,PLANT_FRAME.get());VoxelPlant.refresh(l,t.absolutePos(CORE));
          }).thenWaitUntil(()->t.assertValueEqual(t.getBlockEntity(output,BarrelBlockEntity.class).countItem(MOON_STEEL.get()),1,"paid plate finishes on repair"))
          .thenExecute(()->{
              // Preserve the already active west-facing tempering bed while
              // extending the footprint and adding a different, upper bed.
              LunariumLayouts.cells(true).forEach((off,state)->{
                  var target=CORE.offset(off);
                  if(!target.equals(bed)&&!target.equals(CORE.north())&& t.getBlockState(target).getBlock()!=state.getBlock())
                      t.setBlock(target,state);
              });
              t.setBlock(CORE.north(),PLANT_FRAME.get()); // actual north overhang makes the rebuilt span five
              var upper=CORE.offset(3,1,3);
              t.setBlock(upper,LUNAR_TEMPER.get().defaultBlockState().setValue(LunarTemperBlock.FACING,EAST));
              t.setBlock(upper.west(),Blocks.BARREL);t.setBlock(upper.east(),Blocks.BARREL);
              t.getBlockEntity(upper.west(),BarrelBlockEntity.class).setItem(0,new ItemStack(IRON_PLATE.get(),2));
              var body=VoxelPlant.refresh(l,t.absolutePos(CORE));
              t.assertTrue(body.formed()&&body.bounds().x()==5&&body.bounds().y()==5&&body.bounds().z()==5
                    &&body.count(LunarTemperBlock.ROLE)==2,"5³ asymmetric foundry shares a real reserve across two sides and heights");
          }).thenWaitUntil(()->{
              t.assertValueEqual(t.getBlockEntity(output,BarrelBlockEntity.class).countItem(MOON_STEEL.get()),3,"original lower outlet");
              t.assertValueEqual(t.getBlockEntity(CORE.offset(4,1,3),BarrelBlockEntity.class).countItem(MOON_STEEL.get()),2,"upper output");
          }).thenExecute(()->{
              t.assertValueEqual(light.reserve(),3,"five matching completed pieces cost exactly five real steps");
              t.setTime(clock);
              System.out.println("LUNAR_MOONSTEEL_PASS metal-only 3³→5³, two movable valid machining positions, 5 plates→5 moonsteel, 5 stored steps, no extra pay on detach");
          }).thenSucceed();
    }

    private static void solarGrid(GameTestHelper t){
        var l=t.getLevel();long clock=l.getOverworldClockTime();t.setTime(15000);
        shape(t,false);
        t.setBlock(CORE.north(),Blocks.AIR);
        var west=CORE.west();var east=CORE.east();
        t.setBlock(west,LUNAR_GRID_TAP.get().defaultBlockState().setValue(LunarGridTapBlock.FACING,WEST));
        t.setBlock(east,LUNAR_GRID_TAP.get().defaultBlockState().setValue(LunarGridTapBlock.FACING,EAST));
        var store=t.getBlockEntity(CORE,LunariumStore.class);
        var s=VoxelPlant.refresh(l,t.absolutePos(CORE));
        t.assertTrue(s.formed()&&s.count(LunarGridTapBlock.ROLE)==2,"open 3d frame supports two real outlets without cell sockets");
        var path=CORE.south();var at=t.absolutePos(path);
        var frame=l.getBlockState(at);
        t.assertTrue(frame.getValue(MillGantryFrame.OPTIC)
                && frame.getShape(l,at).bounds().maxZ<1,"no connection means no collision arm across the hollow");
        t.setBlock(path.south(),PLANT_FRAME.get());VoxelPlant.refresh(l,t.absolutePos(CORE));
        var elbow=l.getBlockState(at);
        t.assertTrue(elbow.getShape(l,at).bounds().maxZ==1,"a built third branch adds a real collision member");
        t.setBlock(path.south(),Blocks.AIR);VoxelPlant.refresh(l,t.absolutePos(CORE));
        t.assertTrue(l.getBlockState(at).getShape(l,at).bounds().maxZ<1,"removing the branch restores the actual opening");
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(store.reserve(),8,"one actual aperture fills an empty hall"))
          .thenExecute(()->{
              t.setTime(6000);
              for(var lead:java.util.List.of(west.west(),east.east()))t.setBlock(lead,POWER_CABLE.get());
              for(var mill:java.util.List.of(west.west().above(),east.east().above())){
                  t.setBlock(mill,WIRE_MILL.get().defaultBlockState().setValue(WireMillBlock.FACING,NORTH));
                  t.setBlock(mill.north(),Blocks.BARREL);
                  t.setBlock(mill.south(),Blocks.BARREL);
                  t.getBlockEntity(mill.south(),BarrelBlockEntity.class).setItem(0,new ItemStack(COPPER_STRIP.get(),2));
              }
          })
          .thenWaitUntil(()->{
              for(var mill:java.util.List.of(west.west().above(),east.east().above()))
                  t.assertValueEqual(t.getBlockEntity(mill.north(),BarrelBlockEntity.class).countItem(COPPER_WIRE.get()),4,"separate real wire mill output");
          })
          .thenExecute(()->{
              t.assertValueEqual(store.electricAvailable(),18_000,"4 draws of 500 J deducted once from common 20 kJ ledger");
              var outside=t.absolutePos(west);
              var state=PowerCableBlock.loaded(l,outside);
              t.assertValueEqual(LUNAR_GRID_TAP.get().serve(l,outside,state,EAST,1,false,true),0,"actual case cannot supply from wrong side");
              t.assertValueEqual(LUNAR_GRID_TAP.get().serve(l,outside,state,WEST,1000,true,false),1000,"meter can quote a live wire");
              t.assertValueEqual(store.electricAvailable(),18_000,"quote does not convert any light");
              var branch=CORE.offset(1,1,1);
              t.setBlock(branch,Blocks.AIR);VoxelPlant.refresh(l,t.absolutePos(CORE));
              var current=l.getBlockState(outside);
              t.assertValueEqual(LUNAR_GRID_TAP.get().serve(l,outside,current,WEST,1,false,true),0,"unformed roof connection cannot spend paid charge");
              t.setBlock(branch,PLANT_FRAME.get());VoxelPlant.refresh(l,t.absolutePos(CORE));
              t.assertValueEqual(store.electricAvailable(),18_000,"retained charge after reconnect");
              t.setTime(clock);
              System.out.println("LUNAR_GRID_PASS two physical copper circuits made eight wires after sunrise; exact light-equivalent 18 kJ remains");
          }).thenSucceed();
    }
    private static void furnaceRecovery(GameTestHelper t){
        var l=t.getLevel();long clock=l.getOverworldClockTime();t.setTime(6000);
        shape(t,false);
        t.setBlock(CORE.north(),Blocks.AIR);
        var mount=CORE.west();var bridge=mount.west();var furnace=bridge.west();
        t.setBlock(mount,LUNAR_HEAT_RECEIVER.get().defaultBlockState().setValue(LunarHeatReceiverBlock.FACING,EAST));
        t.setBlock(bridge,HEAT_BRIDGE.get().defaultBlockState().setValue(HeatBridgeBlock.FACING,EAST));
        t.setBlock(furnace,ALLOY_FURNACE.get().defaultBlockState().setValue(AlloyFurnaceBlock.FACING,NORTH));
        var tap=CORE.east();
        t.setBlock(tap,LUNAR_GRID_TAP.get().defaultBlockState().setValue(LunarGridTapBlock.FACING,EAST));
        var sleeve=tap.east();var mill=sleeve.above();
        t.setBlock(sleeve,POWER_CABLE.get());
        t.setBlock(mill,WIRE_MILL.get().defaultBlockState().setValue(WireMillBlock.FACING,NORTH));
        t.setBlock(mill.south(),Blocks.BARREL);t.setBlock(mill.north(),Blocks.BARREL);
        t.getBlockEntity(mill.south(),BarrelBlockEntity.class).setItem(0,new ItemStack(COPPER_STRIP.get(),1));
        t.setBlock(furnace.south(),Blocks.BARREL);t.setBlock(furnace.north(),Blocks.BARREL);t.setBlock(furnace.above(),Blocks.BARREL);
        var feed=t.getBlockEntity(furnace.south(),BarrelBlockEntity.class);
        var box=t.getBlockEntity(furnace.north(),BarrelBlockEntity.class);
        var fuel=t.getBlockEntity(furnace.above(),BarrelBlockEntity.class);
        var store=t.getBlockEntity(CORE,LunariumStore.class);
        feed.setItem(0,new ItemStack(IRON_PLATE.get(),1));
        fuel.setItem(0,new ItemStack(Items.COAL,3));
        VoxelPlant.refresh(l,t.absolutePos(CORE));
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(box.countItem(STEEL_PLATE.get()),1,"first real batch with misdocked bridge"))
                .thenExecute(()->{
                    t.assertBlockProperty(bridge,HeatBridgeBlock.HEAT,0);
                    t.assertValueEqual(store.electricAvailable(),0,"daylight and a reversed socket cannot invent a light dose");
                    t.setBlock(mount,LUNAR_HEAT_RECEIVER.get().defaultBlockState().setValue(LunarHeatReceiverBlock.FACING,WEST));
                    VoxelPlant.refresh(l,t.absolutePos(CORE));
                    feed.setItem(0,new ItemStack(IRON_PLATE.get(),8));
                })
                .thenWaitUntil(()->t.assertValueEqual(box.countItem(STEEL_PLATE.get()),9,"eight additional paid iron plates provide two pure heat bridges"))
                .thenWaitUntil(()->{
                    t.assertValueEqual(t.getBlockEntity(mill.north(),BarrelBlockEntity.class).countItem(COPPER_WIRE.get()),2,"a real 500J wire draw works after sunrise via recovered heat");
                    t.assertValueEqual(store.electricAvailable(),4_500,"two measured doses with one real 500J draw");
                    t.assertBlockProperty(bridge,HeatBridgeBlock.HEAT,0);
                }).thenExecute(()->{
                    t.setTime(clock);
                    System.out.println("LUNAR_HEAT_PASS four paid cycles per dose from a straight high-temperature bridge; two doses minus a real 500 J wire draw leave 4500 J");
                }).thenSucceed();
    }
}
