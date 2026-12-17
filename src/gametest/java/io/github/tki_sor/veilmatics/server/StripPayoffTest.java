package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.simulation.WireRun;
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
public final class StripPayoffTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","strip_payoff_train");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,StripPayoffTest::run));}
    @SubscribeEvent public static void test(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),300,0,true)));
    }
    private static Container box(ServerLevel l, BlockPos p) { return (Container)l.getBlockEntity(p); }
    private static int energy(ServerLevel l, BlockPos p) { return EnergyBuffer.storedJ(l,p,l.getBlockState(p)); }
    private static void run(GameTestHelper t) {
        var l = t.getLevel();
        var p = t.absolutePos(new BlockPos(5,3,5));
        var base = WIRE_MILL.get().defaultBlockState();
        l.setBlockAndUpdate(p,base);
        t.assertTrue(MachinePorts.resolve(l,p,base).with(FEED,SOUTH).with(PRODUCT,NORTH)
                .with(POWER,WEST).write(l,p,base),"real mill ports");
        var generator = p.west();
        var gs = STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.CHARGE,7);
        l.setBlockAndUpdate(generator,gs);
        t.assertTrue(MachinePorts.resolve(l,generator,gs).with(POWER_OUT,EAST).write(l,generator,gs),"independent power");
        for(var side : new net.minecraft.core.Direction[]{EAST,UP}) {
            var towards = side.getOpposite();
            l.setBlockAndUpdate(p.relative(side),WINDING_HEAD.get().defaultBlockState().setValue(WindingHeadBlock.FACING,towards));
            l.setBlockAndUpdate(p.relative(side,2),STRIP_PAYOFF.get().defaultBlockState().setValue(StripPayoffBlock.FACING,side==UP?NORTH:towards));
            l.setBlockAndUpdate(p.relative(side,3),Blocks.BARREL.defaultBlockState());
            box(l,p.relative(side,3)).setItem(0,new ItemStack(COPPER_STRIP.get(),side==EAST?2:1));
        }
        l.setBlockAndUpdate(p.north(),Blocks.BARREL.defaultBlockState());
        var w = ProcessBuffer.get(l,p,true);
        var out = box(l,p.north());
        var east = box(l,p.east(3)); var up = box(l,p.above(3));
        t.startSequence().thenWaitUntil(()->t.assertValueEqual(w.staged(FEED,COPPER_WIRE.get()),2,
                "a fitted arm must pay to draw and physically stage two wires"))
            .thenExecute(()->{
                t.assertValueEqual(energy(l,generator),27500,"drawing paid independently");
                t.assertTrue(out.isEmpty() && east.countItem(COPPER_STRIP.get())==1 && up.countItem(COPPER_STRIP.get())==1,"no coil or misoriented reel charged");
                t.assertTrue(WireRun.payingOff(w.recipe()) && WireRun.active(w.recipe())==1<<EAST.ordinal(),"only the actually fed arm animates");
                l.setBlockAndUpdate(p.below(),Blocks.REDSTONE_BLOCK.defaultBlockState());
                l.setBlockAndUpdate(p.above(2),STRIP_PAYOFF.get().defaultBlockState().setValue(StripPayoffBlock.FACING,DOWN));
            }).thenExecuteAfter(24,()->{
                t.assertTrue(energy(l,generator)==27500 && w.staged(FEED,COPPER_WIRE.get())==2 && out.isEmpty(),"stopped machinery retained its drawn wire");
                l.setBlockAndUpdate(p.below(),Blocks.AIR.defaultBlockState());
            }).thenWaitUntil(()->t.assertValueEqual(out.countItem(MOTOR_COIL.get()),1,"wound the already paid wire"))
            .thenWaitUntil(()->t.assertValueEqual(w.staged(FEED,COPPER_WIRE.get()),4,"a horizontal and vertical arm draw in parallel"))
            .thenExecute(()->{
                t.assertTrue(WireRun.payingOff(w.recipe()) && Integer.bitCount(WireRun.active(w.recipe()))==2,"both paid arms animate");
                t.assertTrue(east.isEmpty() && up.isEmpty() && energy(l,generator)==26000,"both real copper strips consumed");
            }).thenWaitUntil(()->t.assertValueEqual(out.countItem(MOTOR_COIL.get()),3,"three strips have become three real coils"))
            .thenExecuteAfter(20,()->{
                t.assertTrue(w.staged(FEED,COPPER_WIRE.get())==0 && energy(l,generator)==25000,"six paid half-steps, no phantom wire or idle cost");
                t.assertTrue(w.mode()!=ProcessBuffer.RUNNING,"idle machinery is no longer winding");
            }).thenSucceed();
    }
}
