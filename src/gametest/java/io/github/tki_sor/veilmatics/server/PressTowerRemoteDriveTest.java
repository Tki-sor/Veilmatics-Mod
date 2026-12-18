package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.Set;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Break the second ordinary cable or shaft while leaving the visible
/// coupling on the head untouched. The same tower continues with paid cargo.
@EventBusSubscriber(modid="veilmatics")
public final class PressTowerRemoteDriveTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","press_tower_remote_drive_break");
    @SubscribeEvent static void fn(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,PressTowerRemoteDriveTest::run));
    }
    @SubscribeEvent static void cases(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1800,0,true)));
    }
    record Boiler(Container fuel,Container water){}
    private static Boiler boiler(ServerLevel l,BlockPos at,Direction out,Direction fuelFace,Direction waterFace,
                                  ItemStack coal,ItemStack bucket){
        var state=STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,out);
        l.setBlockAndUpdate(at,state);
        MachinePorts.resolve(l,at,state).with(MachinePorts.Role.FUEL,fuelFace).with(MachinePorts.Role.WATER,waterFace)
            .with(MachinePorts.Role.POWER_OUT,out).write(l,at,state);
        var fuel=at.relative(fuelFace);var water=at.relative(waterFace);
        l.setBlockAndUpdate(fuel,Blocks.BARREL.defaultBlockState());
        l.setBlockAndUpdate(water,Blocks.BARREL.defaultBlockState());
        var f=(Container)l.getBlockEntity(fuel);var w=(Container)l.getBlockEntity(water);
        f.setItem(0,coal);w.setItem(0,bucket);f.setChanged();w.setChanged();
        return new Boiler(f,w);
    }
    private static void run(GameTestHelper h){
        var world=h.getLevel();var p=h.absolutePos(new BlockPos(6,6,5));
        var rig=PressTowerProof.install(world,p);var head=rig.head();
        var inShaft=head.east();var farShaft=head.east(2);var crank=head.east(3);
        var shaft=SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS,Axis.X);
        var coal=rig.fuel().removeItemNoUpdate(0);var bucket=rig.water().removeItemNoUpdate(0);
        world.setBlockAndUpdate(farShaft,shaft);
        world.setBlockAndUpdate(crank,STEAM_ENGINE.get().defaultBlockState().setValue(SteamEngineBlock.FACING,WEST));
        var source=boiler(world,head.east(4),WEST,SOUTH,EAST,coal,bucket);
        BlockPos inWire=head.south(),farWire=head.south(2);
        var wire=POWER_CABLE.get().defaultBlockState();
        Boiler[] electric={null};PressLiftCarriage[] c={null};
        long[] hold={0,0,0};long[] before={0}, mechanicalAccount={0};
        h.startSequence().thenWaitUntil(()->{
            h.assertTrue(!rig.cabinet().lifts().isEmpty()&&MechanicalPressBlock.shopCoupled(world,head,EAST),
                "The original tower's lift genuinely sees a two-shaft steam drive");
            c[0]=rig.cabinet().lifts().getFirst();
        }).thenExecute(()->PressTowerProof.send(rig))
          .thenWaitUntil(()->h.assertTrue(c[0].phase()==PressLiftCarriage.Phase.LIFT&&c[0].liftJ()>=400,"The remote shaft test starts in an actual paid climb"))
          .thenExecute(()->{
              before[0]=c[0].liftJ();
              world.setBlockAndUpdate(farShaft,Blocks.AIR.defaultBlockState());
              h.assertTrue(world.getBlockState(inShaft).is(SHAFT.get())&&!MechanicalPressBlock.shopCoupled(world,head,EAST),
                   "The head still has its shaft stub, but the real downstream axle has no complete path");
          }).thenWaitUntil(()->h.assertTrue(c[0].phase()==PressLiftCarriage.Phase.STARVED,"A broken remote shaft freezes paid travel"))
          .thenExecute(()->remember(h,rig,c[0],before[0],hold))
          .thenExecuteAfter(22,()->{
              verifyHold(h,rig,c[0],hold);world.setBlockAndUpdate(farShaft,shaft);
          }).thenWaitUntil(()->h.assertTrue(c[0].dropCount()==1&&rig.upperPressOutput().countItem(IRON_PLATE.get())==1,
                  "Repaired shaft finished that same iron exactly once in the real upper press"))
          .thenExecute(()->{
              h.assertTrue(source.fuel.isEmpty()&&source.water.countItem(Items.BUCKET)==1,"Only actual paid steam fired the first drive");
              mechanicalAccount[0]=c[0].liftJ()+c[0].transferJ();
              world.setBlockAndUpdate(farShaft,Blocks.AIR.defaultBlockState());
              electric[0]=boiler(world,head.south(3),NORTH,EAST,SOUTH,new ItemStack(Items.COAL),new ItemStack(Items.WATER_BUCKET));
              world.setBlockAndUpdate(inWire,PowerCableBlock.connections(world,inWire,wire,Set.of()));
              world.setBlockAndUpdate(farWire,PowerCableBlock.connections(world,farWire,wire,Set.of()));
              h.assertTrue(PowerCableBlock.connectedSupply(world,head,SOUTH),"Same press now has a real electrical circuit on its other side");
              PressTowerProof.send(rig);
          }).thenWaitUntil(()->h.assertTrue(c[0].phase()==PressLiftCarriage.Phase.LIFT&&c[0].liftJ()>=6400,
                  "The electrical return and next loaded ascent actually began"))
          .thenExecute(()->{
              before[0]=c[0].liftJ();
              world.setBlockAndUpdate(farWire,Blocks.AIR.defaultBlockState());
              h.assertTrue(world.getBlockState(inWire).is(POWER_CABLE.get())&&!PowerCableBlock.connectedSupply(world,head,SOUTH),
                  "Removing only the second conductor leaves a local stub, not a live circuit");
          }).thenWaitUntil(()->h.assertTrue(c[0].phase()==PressLiftCarriage.Phase.STARVED,"A real remote cable gap freezes the already-funded climb"))
          .thenExecute(()->remember(h,rig,c[0],before[0],hold))
          .thenExecuteAfter(22,()->{
              verifyHold(h,rig,c[0],hold);
              world.setBlockAndUpdate(farWire,PowerCableBlock.connections(world,farWire,wire,Set.of()));
          }).thenWaitUntil(()->h.assertTrue(c[0].dropCount()==2&&rig.upperPressOutput().countItem(IRON_PLATE.get())==2,
                  "The second line paid the same resumed load, then really pressed it"))
          .thenWaitUntil(()->h.assertTrue(c[0].phase()==PressLiftCarriage.Phase.WAIT_STOCK&&c[0].yQ()==p.getY()*256,
                  "The unloaded platform really parks back at the lower input"))
          .thenExecute(()->{
              h.assertTrue(rig.feed().isEmpty()&&!c[0].occupied()&&electric[0].fuel.isEmpty()
                    &&electric[0].water.countItem(Items.BUCKET)==1,"Only two actual pieces went through two paid prime movers");
              long lifts=2L*(PressLiftDrum.quoteJ(5,true)+PressLiftDrum.quoteJ(5,false));
              h.assertValueEqual(c[0].liftJ(),lifts,"Two 5m loads and two actual unloaded returns; no duplicate work");
              h.assertValueEqual(c[0].transferJ(),800L,"Only four actual roller strokes");
              int actualElectric=32000-EnergyBuffer.storedJ(world,head.south(3),world.getBlockState(head.south(3)));
              h.assertValueEqual((long)actualElectric,lifts+c[0].transferJ()-mechanicalAccount[0],
                  "The real electrical boiler pays exactly the work after the actual source swap");
              System.out.println("PRESS_TOWER_REMOTE_DRIVE_PASS shaft_gap=true cable_gap=true pair=2stubs actual_plates=2 lift_J="+lifts+
                  " roller_J=800 mechanical_J="+mechanicalAccount[0]+" electric_J="+actualElectric+" two_physical_empty_returns=true");
          }).thenSucceed();
    }
    private static void remember(GameTestHelper h,PressTowerProof.Live rig,PressLiftCarriage c,long paid,long[] hold){
        h.assertTrue(c.cargo().is(Items.IRON_INGOT)&&rig.feed().isEmpty()&&c.liftJ()==paid,
            "The stopped cabin actually holds its one already-paid piece, no new charge");
        hold[0]=c.yQ();hold[1]=c.liftJ();hold[2]=c.transferJ();
    }
    private static void verifyHold(GameTestHelper h,PressTowerProof.Live rig,PressLiftCarriage c,long[] hold){
        h.assertTrue(c.phase()==PressLiftCarriage.Phase.STARVED&&c.yQ()==hold[0]&&c.liftJ()==hold[1]&&c.transferJ()==hold[2]
                &&rig.upperPressOutput().countItem(IRON_PLATE.get())==c.dropCount()&&c.cargo().is(Items.IRON_INGOT),
             "A real outage freezes position, keeps the single cargo and neither buys nor hands off");
    }
}
