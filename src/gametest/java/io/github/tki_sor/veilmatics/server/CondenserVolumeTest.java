package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.Expansion;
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
public final class CondenserVolumeTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"condenser_paid_steam");

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION,r -> r.register(ID,CondenserVolumeTest::works));
    }

    @SubscribeEvent public static void tests(RegisterGameTestsEvent event) {
        var env=event.registerEnvironment(ID);
        var arena=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test");
        event.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(env,arena,450,0,true)));
    }

    private static void works(GameTestHelper t) {
        var level=t.getLevel();
        var turbine=new BlockPos(4,2,4);
        var rotor=IMPULSE_TURBINE.get().defaultBlockState().setValue(ImpulseTurbineBlock.FACING,NORTH);
        var hub=turbine.east();
        var exhaust=EXHAUST_TURBINE.get().defaultBlockState().setValue(ExhaustTurbineBlock.FACING,NORTH);
        var tower=DRAFT_STACK.get().defaultBlockState();
        t.setBlock(turbine,rotor);
        t.setBlock(hub,exhaust);
        t.setBlock(hub.above(),tower);
        t.setBlock(turbine.south(),STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,NORTH));
        t.setBlock(turbine.south().above(),Blocks.BARREL);
        t.setBlock(turbine.south(2),Blocks.BARREL);
        var coal=t.getBlockEntity(turbine.south().above(),BarrelBlockEntity.class);
        var fresh=t.getBlockEntity(turbine.south(2),BarrelBlockEntity.class);
        coal.setItem(0,new ItemStack(Items.COAL));
        fresh.setItem(0,new ItemStack(Items.WATER_BUCKET));
        var receiver=hub.east();
        var body=receiver.east();
        var fin=body.above();
        var down=body.south();
        var neck=t.absolutePos(body);
        CondenserLayouts.cells(false).forEach((pos,state) -> t.setBlock(body.offset(pos),state));
        // A pipe, then an ordinary real finite storage tank.
        var pipe=down.south();
        var tank=down.south(2);
        var tankShell = SURGE_TANK.get().defaultBlockState();
        t.setBlock(tank,tankShell);
        var intake=t.absolutePos(tank);
        MachinePorts.resolve(level,intake,tankShell).with(MachinePorts.Role.WATER,NORTH).write(level,intake,tankShell);
        t.setBlock(pipe,FluidPipeBlock.connections(level,t.absolutePos(pipe),FLUID_PIPE.get().defaultBlockState(),java.util.Set.of()));
        for (var side : new net.minecraft.core.Direction[]{NORTH,SOUTH,EAST,WEST}) t.setBlock(fin.relative(side),Blocks.STONE);
        var paid = Expansion.FEED_MB;
        t.startSequence().thenExecuteAfter(5,() -> {
            var view=VoxelPlant.refresh(level,neck);
            t.assertTrue(view.formed() && view.bounds().x()==3 && view.bounds().y()==3 && view.bounds().z()==3,
                    "real first body has irregular 3x3x3 bounds");
            t.assertValueEqual(CondenserBody.cooling(level,view),0,"sealed fin cannot cool");
            var from=t.absolutePos(turbine);
            t.assertValueEqual(IMPULSE_TURBINE.get().generate(level,from,rotor,NORTH,4000,true,false),4000,
                    "measure first without consuming");
            var ledger=t.getBlockEntity(body,CondenserBody.class);
            t.assertTrue(ledger.stored()==0 && coal.getItem(0).is(Items.COAL)
                    && fresh.getItem(0).is(Items.WATER_BUCKET),"a power probe cannot condense free water");
            t.assertValueEqual(IMPULSE_TURBINE.get().generate(level,from,rotor,NORTH,4000,true,true),4000,
                    "accept real paid turbine stroke");
            t.assertTrue(coal.isEmpty() && fresh.getItem(0).is(Items.BUCKET),"actually paid steam and water");
            t.assertTrue(ledger.hot()==paid && ledger.clean()==0,"all real condensate initially hot");
        }).thenExecuteAfter(25,() -> {
            var ledger=t.getBlockEntity(body,CondenserBody.class);
            t.assertTrue(ledger.hot()==paid && ledger.clean()==0,"blocked radiator preserves fluid without discharging");
            var compact=CondenserLayouts.cells(false);
            CondenserLayouts.cells(true).forEach((pos,state) -> {
                if (!compact.containsKey(pos)) t.setBlock(body.offset(pos),state);
            });
            var view=VoxelPlant.refresh(level,neck);
            t.assertTrue(view.formed() && view.bounds().x()==5 && view.bounds().y()==5 && view.bounds().z()==5,
                    "activate the same core with a new 5³ staggered high cooling wing");
            t.assertTrue(view.count(SteamCondenserBlock.FIN)==3 && !view.parts().containsKey(t.absolutePos(body.east(2).above(2).north())),
                    "keep empty window between wings");
            t.assertValueEqual(CondenserBody.cooling(level,view),100,"only new externally ventilated fins count");
        }).thenWaitUntil(() -> {
            var ledger=t.getBlockEntity(body,CondenserBody.class);
            t.assertTrue(ledger.stored()==0,"exact cooled return finished");
            var tankData=t.getBlockEntity(tank,ProcessBuffer.class);
            t.assertValueEqual(tankData.waterMb(),paid,"the whole paid batch arrives through a real pipe exactly once");
        }).thenExecute(() -> {
            t.assertTrue(coal.isEmpty() && fresh.getItem(0).is(Items.BUCKET),"expanding never created another charge");
            System.out.println("CONDENSER_VOLUME_PASS real wet steam -> one measured batch; same 3x3x3 core extends to 5x5x5 with two separately ventilated radiators; blocked fin contributes zero");
        }).thenSucceed();
    }
}
