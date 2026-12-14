package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class WorkshopReachTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_reach");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "press_test");

    private WorkshopReachTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, WorkshopReachTest::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(TEST);
        var data = new TestData<>(environment, TEMPLATE, 600, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static void check(GameTestHelper test) {
        for (var attribute : List.of(Attributes.BLOCK_INTERACTION_RANGE, Attributes.ENTITY_INTERACTION_RANGE)) {
            var range = new AttributeInstance(attribute, ignored -> {});
            double base = range.getBaseValue();
            var other = new AttributeModifier(Identifier.parse("example:other"), 2, AttributeModifier.Operation.ADD_VALUE);
            range.addPermanentModifier(other);
            for (int cycle = 0; cycle < 2; cycle++) {
                WorkshopReach.update(range, true);
                WorkshopReach.update(range, true);
                if (range.getValue() != base + 3 || range.getPermanentModifiers().size() != 1)
                    throw new AssertionError("重复切换不叠加，额外一格不写入存档");
                WorkshopReach.update(range, false);
                WorkshopReach.update(range, false);
                if (range.getValue() != base + 2 || !range.hasModifier(other.id()))
                    throw new AssertionError("退出保留其他模组加成");
            }
        }
        test.succeed();
    }
}
