package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.DOWN;
import static net.minecraft.core.Direction.NORTH;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A single pressure header can serve two wheels. Extra nozzles and a
/// steam drum must not turn one firing into a nominal two-boiler plant.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class SteamPlanTest {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "steam_plan_shared_header");

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(ID, SteamPlanTest::header));
    }

    @SubscribeEvent public static void tests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(ID),
                Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test"), 80, 0, true);
        event.registerTest(ID, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, ID), data));
    }

    private static void header(GameTestHelper t) {
        var level = t.getLevel();
        var hub = new BlockPos(5, 2, 4);
        var fin = hub.above();
        var header = hub.south();
        var boiler = STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, NORTH);
        var head = IMPULSE_TURBINE.get().defaultBlockState().setValue(ImpulseTurbineBlock.FACING, NORTH);
        var closed = STEAM_DUCT.get().defaultBlockState().setValue(SteamDuctBlock.CLOSED, true);
        var operator = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "steam-fitters"));
        operator.setPos(Vec3.atBottomCenterOf(t.absolutePos(hub.north(2))));
        WorkshopReach.update(operator.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);
        var pin = t.absolutePos(hub.north().west());
        var corner = t.absolutePos(fin.south(2).east());
        java.util.function.IntSupplier rating = () -> ModuleDrawing.capture(operator, pin, corner).supplyWatts;
        t.setBlock(hub, EXHAUST_TURBINE.get().defaultBlockState().setValue(ExhaustTurbineBlock.FACING, NORTH));
        t.setBlock(hub.east(), head);
        t.setBlock(hub.west(), head);
        t.setBlock(fin, FIN_BANK.get().defaultBlockState().setValue(FinBankBlock.FACING, DOWN));
        t.setBlock(header, STEAM_DUCT.get());
        t.setBlock(header.east(), STEAM_DUCT.get());
        t.setBlock(header.west(), STEAM_DUCT.get());
        t.setBlock(header.west().south(), boiler);
        var second = header.east().south();
        t.setBlock(second, STEAM_DRUM.get().defaultBlockState()
                .setValue(SteamDrumBlock.FACING, NORTH.getOpposite()));
        t.assertValueEqual(rating.getAsInt(), 10000, "One boiler shared across two admission valves");
        t.setBlock(second, boiler);
        t.assertValueEqual(rating.getAsInt(), 20000, "Two independent boilers on the common header");
        var drain = boiler.getProperties().stream().filter(p -> p.getName().equals("drain_only")).findFirst().orElseThrow();
        t.setBlock(second, boiler.cycle(drain));
        t.assertValueEqual(rating.getAsInt(), 10000, "A drained template does not carry a stored firing");
        t.setBlock(second, boiler);
        t.setBlock(fin.east(), WORKS_CRATE.get());
        t.assertValueEqual(rating.getAsInt(), 18000, "One of two condenser passages blocked");
        t.setBlock(fin.north(), WORKS_CRATE.get());
        t.assertValueEqual(rating.getAsInt(), 16000, "Exhaust stopped by both obstructions");
        t.setBlock(fin.east(), Blocks.AIR);
        t.setBlock(fin.north(), Blocks.AIR);
        t.setBlock(header.east(), closed);
        t.assertValueEqual(rating.getAsInt(), 18000, "One isolated admission");
        t.setBlock(header.west(), closed);
        t.assertValueEqual(rating.getAsInt(), 16000, "No live path to a boiler");
        t.succeed();
    }
}
