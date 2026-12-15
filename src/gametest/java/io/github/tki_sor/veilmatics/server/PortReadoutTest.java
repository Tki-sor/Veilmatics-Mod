package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.ELECTROLYSIS_CELL;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.POWER;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.PRODUCT;
import static io.github.tki_sor.veilmatics.server.PortStencil.ELECTROLYSIS;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PortReadout.Probe;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The HUD and the machine menu have to see the same non-default wiring. The
/// client cannot ask about invisible sites, or supply edits via its choice of row.
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class PortReadoutTest {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "live_port_readout");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");
    private static final BlockPos SITE = new BlockPos(7, 3, 6);
    private PortReadoutTest() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> registry.register(TEST, PortReadoutTest::check));
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST), TEMPLATE, 200, 0, true);
        event.registerTest(TEST, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, TEST), data));
    }

    private static void check(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(SITE);
        test.setBlock(SITE, ELECTROLYSIS_CELL.get());
        var state = level.getBlockState(pos);
        var cell = ELECTROLYSIS_CELL.get();
        var feed = MachinePorts.Role.FEED;
        var reagent = MachinePorts.Role.REAGENT;
        test.assertTrue(cell.requiredMaterial(0, feed) == null, "自动待料不能先猜铜锭");
        test.assertTrue(cell.requiredMaterial(1, feed) == Items.COPPER_INGOT, "蚀刻进料");
        test.assertTrue(cell.requiredMaterial(1, reagent) == Items.AMETHYST_SHARD, "蚀刻副料");
        test.assertTrue(cell.requiredMaterial(2, feed) == Items.RAW_IRON, "铁精炼不是铜料");
        test.assertTrue(cell.requiredMaterial(3, feed) == Items.RAW_COPPER, "铜精炼使用粗铜");
        test.assertTrue(cell.requiredMaterial(4, feed) == null, "回收允许两类原料");
        test.assertTrue(cell.requiredMaterial(99, feed) == null, "未知工艺不显示假材料");
        var actual = MachinePorts.resolve(level, pos, state).with(POWER, Direction.DOWN).with(PRODUCT, Direction.DOWN);
        test.assertTrue(actual.write(level, pos, state), "两种用途能共用下方出口");
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "port-probe"));
        var near = Vec3.atBottomCenterOf(pos.south(2));
        player.setPos(near);
        var read = new Probe(pos, 8, ELECTROLYSIS.ordinal(), 0);
        test.assertFalse(PortReadout.allowed(player, read), "未进入工厂视角");
        WorkshopReach.update(player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), true);
        test.assertTrue(PortReadout.allowed(player, read), "近处可读朝向");
        int count = ELECTROLYSIS.roles().size();
        for (int row = 1; row <= count; row++) {
            test.assertTrue(PortReadout.allowed(player, new Probe(pos, 9, ELECTROLYSIS.ordinal(), row)), "可查看第 " + row + " 行");
        }
        for (int row : new int[]{-1, count + 1, 256, Integer.MAX_VALUE}) {
            test.assertFalse(PortReadout.allowed(player, new Probe(pos, 9, ELECTROLYSIS.ordinal(), row)), "拒绝机器不存在的行");
        }
        var wrong = new Probe(pos, 9, PortStencil.PUMP.ordinal(), 1);
        test.assertFalse(PortReadout.allowed(player, wrong), "不能把电解槽当成水泵");
        test.setBlock(SITE.south(), Blocks.STONE);
        test.setBlock(SITE.south().above(), Blocks.STONE);
        test.assertFalse(PortReadout.allowed(player, read), "不可隔墙读取");
        test.setBlock(SITE.south(), Blocks.AIR);
        test.setBlock(SITE.south().above(), Blocks.AIR);
        player.setPos(near.add(12, 0, 0));
        test.assertFalse(PortReadout.allowed(player, read), "不得远程开机");
        player.setPos(near);
        test.assertTrue(PortReadout.allowed(player, read), "恢复通路后可再次读取");
        test.assertTrue(actual.holds(level, pos, state), "查询不得改口位");
        test.setBlock(SITE, Blocks.AIR);
        test.assertFalse(PortReadout.allowed(player, read), "设备拆除，旧请求失效");
        test.succeed();
    }
}
