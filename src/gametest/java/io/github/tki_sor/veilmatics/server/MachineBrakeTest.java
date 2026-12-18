package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class MachineBrakeTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","machine_shop_brakes");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,MachineBrakeTest::run));}
    @SubscribeEvent public static void test(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),300,0,true)));
    }
    private static void gearAndWire(GameTestHelper t,BlockPos p,boolean drawing){
        var l=t.getLevel();var s=drawing?WIRE_MILL.get().defaultBlockState():GEAR_LATHE.get().defaultBlockState();
        l.setBlockAndUpdate(p,s);
        t.assertTrue(MachinePorts.resolve(l,p,s).with(FEED,SOUTH).with(PRODUCT,NORTH).with(POWER,WEST).write(l,p,s),"working ports");
        for(var b:List.of(p.north(),p.south()))l.setBlockAndUpdate(b,Blocks.BARREL.defaultBlockState());
        box(l,p.south()).setItem(0,new ItemStack(drawing?COPPER_STRIP.get():STEEL_PLATE.get(),1));
        var g=p.west(2);
        var gs=STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.CHARGE,7);
        l.setBlockAndUpdate(g,gs);
        t.assertTrue(MachinePorts.resolve(l,g,gs).with(POWER_OUT,EAST).write(l,g,gs),"electrical supply");
        int straight=LoomPart.bit(EAST)|LoomPart.bit(WEST),turn=LoomPart.bit(NORTH)|LoomPart.bit(EAST);
        var hot=new LoomPart(1,LoomPart.Kind.CABLE,8,8,8,straight,0,straight,straight,true);
        var brake=new LoomPart(2,LoomPart.Kind.SIGNAL,8,3,8,turn,0,turn,turn,true);
        t.assertTrue(Conduits.set(l,p.west(),List.of(hot,brake),false),"individually fitted power and remote stop");
        l.setBlockAndUpdate(p.west().north(),Blocks.REDSTONE_BLOCK.defaultBlockState());
    }
    private static Container box(ServerLevel l,BlockPos p){return (Container)l.getBlockEntity(p);}
    private static int energy(ServerLevel l,BlockPos p){return EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    private static void run(GameTestHelper t){
        var l=t.getLevel();var wire=t.absolutePos(new BlockPos(4,4,4));var lathe=wire.south(4);
        gearAndWire(t,wire,true);gearAndWire(t,lathe,false);
        var advance=t.startSequence().thenExecuteAfter(22,()->{
            for(var p:List.of(wire,lathe)){
                t.assertTrue(!l.hasNeighborSignal(p)&&SignalLanes.held(l,p),"only the individual strand is live");
                t.assertValueEqual(energy(l,p.west(2)),28000,"held workshop drew no electricity");
                t.assertTrue(!box(l,p.south()).isEmpty()&&box(l,p.north()).isEmpty(),"no input or output movement while stopped");
                var head=ProcessBuffer.get(l,p,false);
                t.assertTrue(WorkshopHatch.admission(l,head,SOUTH,box(l,p.south()).getItem(0),false)==WorkshopHatch.Admission.PAUSED,"staged machine admission agrees with wired brake");
                l.setBlockAndUpdate(p.west().north(),Blocks.AIR.defaultBlockState());
            }
        });
        advance.thenWaitUntil(()->t.assertTrue(box(l,wire.north()).countItem(COPPER_WIRE.get())==2 && energy(l,lathe)>0 && energy(l,lathe)<GearLatheBlock.WORK_J,"drawbench finished, gear pass has paid a real part"));
        int[] held=new int[2];
        advance.thenExecute(()->{
            held[0]=energy(l,lathe);held[1]=energy(l,lathe.west(2));l.setBlockAndUpdate(lathe.west().north(),Blocks.REDSTONE_BLOCK.defaultBlockState());
        }).thenExecuteAfter(24,()->{
            t.assertValueEqual(energy(l,lathe),held[0],"stopping preserved paid gear cutting");
            t.assertValueEqual(energy(l,lathe.west(2)),held[1],"stopping froze extra draw");
            t.assertTrue(box(l,lathe.south()).isEmpty() && ProcessBuffer.get(l,lathe,false).latheWidth==1 && !ProcessBuffer.get(l,lathe,false).hobCut && box(l,lathe.north()).isEmpty(),"one real plate stays in the stopped chuck");
            l.setBlockAndUpdate(lathe.west().north(),Blocks.AIR.defaultBlockState());
        }).thenWaitUntil(()->t.assertValueEqual(box(l,lathe.north()).countItem(STEEL_GEAR.get()),2,"two cut gears reach the bin"))
          .thenExecute(()->{
            t.assertValueEqual(energy(l,lathe.west(2)),28000-GearLatheBlock.WORK_J,"one gear pass paid only once");
            t.assertValueEqual(energy(l,wire.west(2)),28000-WireMillBlock.WORK_J,"one wire pass paid only once");
          }).thenSucceed();
    }
}
