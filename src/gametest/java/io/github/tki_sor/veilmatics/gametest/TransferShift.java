package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.BELT;
import static io.github.tki_sor.veilmatics.server.TransportBlock.Slope.*;

import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

/// These lines have no injectors. A belt has to take from the barrel itself.
/// Sample the first movement, the uphill/downhill pair and a full minute.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class TransferShift {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "planned_storage_transfer");

    private TransferShift() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(ID, TransferShift::run));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var template = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
        var data = new TestData<>(event.registerEnvironment(ID), template, 1_260, 0, true);
        event.registerTest(ID, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, ID), data));
    }

    private record Lane(BarrelBlockEntity source, BarrelBlockEntity sink, List<BlockPos> route, boolean fast) {
        void check(GameTestHelper test, long ticks) {
            long forecast = BeltTransfer.delivered(ticks, route.size(), fast);
            int delivered = sink.countItem(Items.COPPER_INGOT);
            String where = "货栈 " + route.getFirst() + " · " + ticks + "t";
            test.assertValueEqual((long) delivered, forecast, where);
            int carried = 0;
            for (var pos : route) {
                var node = test.getBlockEntity(pos, TransportBlockEntity.class);
                if (node.cargo().isEmpty()) continue;
                test.assertTrue(node.cargo().is(Items.COPPER_INGOT), where);
                test.assertValueEqual(node.travelTicks(), BeltTransfer.stepTicks(fast), where);
                carried += node.cargo().getCount();
            }
            test.assertValueEqual(source.countItem(Items.COPPER_INGOT) + carried + delivered, 192, where);
        }
    }

    static void run(GameTestHelper test) {
        var lanes = List.of(lane(test, 0, false, false), lane(test, 1, true, false),
                lane(test, 3, false, true), lane(test, 4, true, true));
        var sequence = test.startSequence();
        int previous = 0;
        for (int tick : new int[]{7, 8, 15, 16, 19, 20, 28, 39, 40, 56, 240, 1_199, 1_200}) {
            sequence.thenExecuteAfter(tick - previous, () -> lanes.forEach(lane -> lane.check(test, tick)));
            previous = tick;
        }
        sequence.thenSucceed();
    }

    private static Lane lane(GameTestHelper test, int z, boolean fast, boolean uphill) {
        var start = new BlockPos(1, 1, z);
        var route = uphill ? List.of(start, start.east().above(), start.east(2), start.east(3)) : List.of(start);
        var source = store(test, start.west());
        for (int slot = 0; slot < 3; slot++) source.setItem(slot, new ItemStack(Items.COPPER_INGOT, 64));
        var sink = store(test, route.getLast().east());
        if (uphill) test.setBlock(start.east(), Blocks.STONE);
        for (int i = 0; i < route.size(); i++) {
            var slope = uphill && i == 0 ? UP : i == 2 ? DOWN : FLAT;
            test.setBlock(route.get(i), BELT.get().defaultBlockState().setValue(TransportBlock.FACING, Direction.EAST)
                    .setValue(TransportBlock.SLOPE, slope).setValue(TransportBlock.UPGRADED, fast));
        }
        return new Lane(source, sink, route, fast);
    }

    private static BarrelBlockEntity store(GameTestHelper test, BlockPos at) {
        test.setBlock(at, Blocks.BARREL);
        return test.getBlockEntity(at, BarrelBlockEntity.class);
    }
}
