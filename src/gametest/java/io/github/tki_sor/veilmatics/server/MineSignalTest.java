package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import java.util.List;

@EventBusSubscriber(modid = "veilmatics")
public final class MineSignalTest {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("veilmatics","mine_control_socket");
    @SubscribeEvent public static void register(RegisterEvent e) {
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,MineSignalTest::run));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e) {
        var data=new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),220,0,true);
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),data));
    }
    /// The stop from a shared raceway follows the physical shaft, never the
    /// underlying redstone block. The test stays inside its supplied template.
    private static void run(GameTestHelper t) {
        var level=t.getLevel();
        var p=new BlockPos(2,3,2);
        var head=t.absolutePos(p);
        var duct=p.west();
        var at=t.absolutePos(duct);
        t.setBlock(p.below(3),Blocks.STONE);
        for (int i=1;i<=2;i++) t.setBlock(p.below(i),SHAFT.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS,Axis.Y));
        t.setBlock(p,POWERED_MINE.get().defaultBlockState().setValue(PoweredMineBlock.FACING,NORTH));
        int sockets=LoomPart.bit(SOUTH)|LoomPart.bit(EAST);
        var stop=new LoomPart(1,LoomPart.Kind.SIGNAL,8,13,13,sockets,0,sockets,sockets,true);
        var wire=new LoomPart(2,LoomPart.Kind.CABLE,8,8,8,sockets,0,sockets,sockets,true);
        t.assertTrue(Conduits.set(level,at,List.of(stop,wire),false),"control pair beside mine power");
        t.setBlock(duct.south(),Blocks.REDSTONE_BLOCK);
        t.startSequence().thenWaitUntil(()->t.assertTrue(SignalLanes.held(level,head),"stop received"))
                .thenExecute(()->{
                    t.assertTrue(!level.hasNeighborSignal(head),"cable does not leak vanilla redstone");
                    t.assertValueEqual(PoweredMineBlock.washSource(level,head),HydroHoistBlock.STOPPED,"wash plant honours shaft stop");
                    t.assertTrue(Conduits.set(level,at,List.of(wire),false),"withdraw only the brake wire");
                }).thenWaitUntil(()->t.assertTrue(!SignalLanes.held(level,head),"removing control releases the shaft"))
                .thenExecute(()->{
                    t.assertTrue(PoweredMineBlock.washSource(level,head)!=HydroHoistBlock.STOPPED,"shaft restarts");
                    t.assertTrue(Conduits.at(level,at).equals(List.of(wire)),"power stays in its own lane");
                    t.setBlock(p,HYDRO_HOIST.get());
                    t.assertTrue(Conduits.set(level,at,List.of(stop,wire),false),"restore separate hoist control");
                }).thenWaitUntil(()->t.assertTrue(SignalLanes.held(level,head),"hoist accepts the same cable"))
                .thenWaitUntil(()->t.assertValueEqual(t.getBlockEntity(p,ProcessBuffer.class).mode(),ProcessBuffer.PAUSED,"hoist is held before taking any water or energy"))
                .thenExecute(()->{
                    var state=t.getBlockState(p);
                    var message=HYDRO_HOIST.get().readStatus(level,head,state);
                    t.assertTrue(message.equals(net.minecraft.network.chat.Component.translatable("status.veilmatics.hydro_hoist.held")),"the meter identifies the lift's own stop input");
                }).thenSucceed();
    }
}
