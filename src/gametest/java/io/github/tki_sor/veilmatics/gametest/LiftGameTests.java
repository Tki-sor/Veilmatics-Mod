package io.github.tki_sor.veilmatics.gametest;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ElectricMotorBlock;
import io.github.tki_sor.veilmatics.server.Conduits;
import io.github.tki_sor.veilmatics.server.LandingHeadBlock;
import io.github.tki_sor.veilmatics.server.LoomPart;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
import io.github.tki_sor.veilmatics.server.MoonResonatorBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class LiftGameTests {
    private static final Identifier POWER = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "lift_power");
    private static final Identifier COLUMN = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "lift_column");
    private static final Identifier OPPOSED = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "lift_opposed");
    private static final Identifier CELL_LOOP = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "lift_cell_loop");
    private static final Identifier HOPPER = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "lift_hopper_turn");
    private static final Identifier RELAY = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "lift_relay");
    private static final Identifier CALL = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "lift_wired_landing");
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "workshop_test");

    private LiftGameTests() {}

    @SubscribeEvent
    public static void registerFunctions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, registry -> {
            registry.register(POWER, LiftGameTests::power);
            registry.register(COLUMN, LiftGameTests::column);
            registry.register(OPPOSED, LiftGameTests::opposed);
            registry.register(CELL_LOOP, LiftGameTests::cellLoop);
            registry.register(HOPPER, LiftGameTests::hopperTurn);
            registry.register(RELAY, LiftGameTests::relay);
            registry.register(CALL, LiftGameTests::wiredLanding);
        });
    }

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        var environment = event.registerEnvironment(POWER);
        for (Identifier id : new Identifier[]{POWER, COLUMN, OPPOSED, CELL_LOOP, HOPPER, RELAY, CALL}) {
            var data = new TestData<>(environment, TEMPLATE, id.equals(CELL_LOOP) ? 4000 : 600, 0, true);
            event.registerTest(id, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, id), data));
        }
    }

    private static BarrelBlockEntity barrel(GameTestHelper test, BlockPos pos) {
        test.setBlock(pos, Blocks.BARREL);
        return test.getBlockEntity(pos, BarrelBlockEntity.class);
    }

    private static BlockState shaft(Direction.Axis axis) {
        return ContentRegistry.SHAFT.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis);
    }

    private static void drive(GameTestHelper test, BlockPos foot, boolean flowing) {
        drive(test, foot, Direction.EAST, Direction.UP, flowing);
    }

    private static void drive(GameTestHelper test, BlockPos base, Direction side, Direction inlet, boolean flowing) {
        BlockPos wheel = base.relative(side, 2);
        test.setBlock(base.relative(side), shaft(side.getAxis()));
        test.setBlock(wheel, ContentRegistry.WATER_WHEEL.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, side.getAxis()));
        for (Direction wall : Direction.values()) {
            if (wall.getAxis() == inlet.getAxis()) continue;
            test.setBlock(wheel.relative(wall).relative(inlet), Blocks.STONE);
            test.setBlock(wheel.relative(wall).relative(inlet, 2), Blocks.STONE);
        }
        test.setBlock(wheel.relative(inlet, 3), Blocks.STONE);
        test.setBlock(wheel.relative(inlet, flowing ? 2 : 1), Blocks.WATER);
    }

    private static void power(GameTestHelper test) {
        BlockPos foot = new BlockPos(3, 1, 4);
        BlockPos top = foot.above(2);
        var input = barrel(test, foot.below());
        var output = barrel(test, top.west());
        input.setItem(0, new ItemStack(Items.IRON_INGOT, 6));
        for (int i = 0; i < output.getContainerSize(); i++) output.setItem(i, new ItemStack(Items.STONE, 64));
        test.setBlock(foot, ContentRegistry.MECHANICAL_LIFT.get());
        test.setBlock(foot.above(), ContentRegistry.MECHANICAL_LIFT.get());
        test.setBlock(top, ContentRegistry.BELT.get().defaultBlockState().setValue(TransportBlock.FACING, Direction.WEST));
        drive(test, foot, false);

        test.startSequence()
                .thenExecuteAfter(36, () -> {
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 6, "静水不能驱动提升机");
                    test.setBlock(foot.east(2).above(), Blocks.AIR);
                    test.setBlock(foot.east(2).above(2), Blocks.WATER);
                    test.setBlock(foot.east(), shaft(Direction.Axis.Z));
                })
                .thenExecuteAfter(36, () -> {
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 6, "错轴不能取货");
                    test.setBlock(foot.east(), shaft(Direction.Axis.X));
                })
                .thenWaitUntil(() -> test.assertBlockProperty(foot, TransportBlock.OCCUPIED, true))
                .thenExecute(() -> test.setBlock(foot.east(), Blocks.AIR))
                .thenExecuteAfter(36, () -> {
                    test.useBlock(foot);
                    test.assertBlockProperty(foot.above(), TransportBlock.OCCUPIED, false);
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 5, "断轴应保留原货并停抽");
                    var node = test.getBlockEntity(foot, TransportBlockEntity.class);
                    var registries = test.getLevel().registryAccess();
                    test.assertTrue(!node.liftBlocked(), "断轴时不能误报出料堵塞");
                    var saved = (TransportBlockEntity) BlockEntity.loadStatic(test.absolutePos(foot), test.getBlockState(foot),
                            node.saveWithFullMetadata(registries), registries);
                    test.assertValueEqual(saved.cargo().getItem(), Items.IRON_INGOT, "断轴读档保留货物");
                    test.assertValueEqual(saved.entrySide(), Direction.DOWN, "货物从下方进入");
                    test.assertValueEqual(saved.travelTicks(), 12, "读档不得按普通带速度运输");
                    test.setBlock(foot.east(), shaft(Direction.Axis.X));
                })
                .thenWaitUntil(() -> test.assertBlockProperty(top, TransportBlock.OCCUPIED, true))
                .thenExecuteAfter(60, () -> {
                    test.assertBlockProperty(foot, TransportBlock.OCCUPIED, true);
                    test.assertBlockProperty(foot.above(), TransportBlock.OCCUPIED, true);
                    var head = test.getBlockEntity(foot.above(), TransportBlockEntity.class);
                    var base = test.getBlockEntity(foot, TransportBlockEntity.class);
                    var registries = test.getLevel().registryAccess();
                    test.assertTrue(head.liftBlocked() && !base.liftBlocked(), "出口受阻只点亮最上面一节");
                    test.assertTrue(head.getUpdateTag(registries).getBooleanOr("lift_blocked", false)
                            && !head.saveWithFullMetadata(registries).contains("lift_blocked"), "止动信号只发给客户端");
                    test.assertValueEqual(input.countItem(Items.IRON_INGOT), 3, "两节提升机和一格平带只缓冲三件");
                    test.assertValueEqual(output.countItem(Items.STONE), output.getContainerSize() * 64, "满桶不得覆盖");
                    output.clearContent();
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(Items.IRON_INGOT), 6, "重启后经上层平带交付"))
                .thenExecuteAfter(24, () -> {
                    test.assertContainerEmpty(foot.below());
                    test.assertTrue(!test.getBlockEntity(foot.above(), TransportBlockEntity.class).liftBlocked(),
                            "出料后不残留堵塞信号");
                    for (int i = 0; i < 3; i++) test.assertBlockProperty(foot.above(i), TransportBlock.OCCUPIED, false);
                    test.assertItemEntityNotPresent(Items.IRON_INGOT);
                })
                .thenSucceed();
    }

    private static void column(GameTestHelper test) {
        BlockPos foot = new BlockPos(3, 0, 4);
        var input = barrel(test, foot.west(2));
        input.setItem(0, new ItemStack(Items.COPPER_INGOT, 8));
        test.setBlock(foot.west(), ContentRegistry.BELT.get().defaultBlockState()
                .setValue(TransportBlock.FACING, Direction.EAST));
        test.setBlock(foot, ContentRegistry.MECHANICAL_LIFT.get());
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ContentRegistry.MECHANICAL_LIFT_ITEM.get(), 3));
        for (int i = 0; i < 3; i++) {
            BlockPos support = foot.above(i);
            BlockPos hit = test.absolutePos(support);
            test.useBlock(support, player, new BlockHitResult(Vec3.atBottomCenterOf(hit.above()), Direction.UP, hit, false));
            test.assertBlockPresent(ContentRegistry.MECHANICAL_LIFT.get(), support.above());
        }
        test.assertTrue(player.getMainHandItem().isEmpty(), "逐节搭建每格消耗一个提升机");
        test.setBlock(foot.above(4), ContentRegistry.MECHANICAL_LIFT.get());
        test.startSequence()
                .thenExecuteAfter(36, () -> {
                    test.assertBlockProperty(foot, TransportBlock.OCCUPIED, false);
                    test.assertValueEqual(input.countItem(Items.COPPER_INGOT), 7, "无动力时货物留在侧带");
                    drive(test, foot, true);
                })
                .thenWaitUntil(() -> test.assertBlockProperty(foot.above(3), TransportBlock.OCCUPIED, true))
                .thenExecuteAfter(96, () -> {
                    for (int i = 0; i < 4; i++) test.assertBlockProperty(foot.above(i), TransportBlock.OCCUPIED, true);
                    test.assertBlockProperty(foot.above(4), TransportBlock.OCCUPIED, false);
                    test.assertValueEqual(input.countItem(Items.COPPER_INGOT), 3, "第五节超高，整列退压");
                    test.setBlock(foot.above(4), Blocks.BARREL);
                })
                .thenWaitUntil(() -> {
                    var output = test.getBlockEntity(foot.above(4), BarrelBlockEntity.class);
                    test.assertValueEqual(output.countItem(Items.COPPER_INGOT), 8, "四节提升机向同一列顶桶交货");
                })
                .thenSucceed();
    }

    private static void wiredLanding(GameTestHelper test) {
        var foot = new BlockPos(5,0,5);
        var level = test.getLevel();
        var landing = foot.above().west();
        var wire = landing.south();
        var source = wire.south();
        var input = barrel(test,foot.north(2));
        var top = barrel(test,foot.above(2));
        var floor = barrel(test,landing.west());
        for (int i=0;i<2;i++) test.setBlock(foot.above(i), ContentRegistry.MECHANICAL_LIFT.get());
        test.setBlock(foot.north(),ContentRegistry.BELT.get().defaultBlockState().setValue(TransportBlock.FACING,Direction.SOUTH));
        test.setBlock(wire,ContentRegistry.BELT.get());
        var pair = LoomPart.bit(Direction.SOUTH) | LoomPart.bit(Direction.NORTH);
        var control = new LoomPart(1,LoomPart.Kind.SIGNAL,3,3,8,pair,0,pair,pair,true);
        var cable = new LoomPart(2,LoomPart.Kind.CABLE,13,3,8,pair,0,pair,pair,true);
        test.assertTrue(Conduits.set(level,test.absolutePos(wire),java.util.List.of(control,cable),false),
                "Independent control and power under the belt");
        test.setBlock(source,Blocks.REDSTONE_BLOCK);
        drive(test,foot,true);
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(test.getBlockEntity(wire, TransportBlockEntity.class).conduits().signal(0) > 0,
                        "Control wire powered before fitting the landing"))
                .thenExecute(() -> test.setBlock(landing,ContentRegistry.LANDING_HEAD.get().defaultBlockState()
                        .setValue(TransportBlock.FACING,Direction.WEST)))
                .thenWaitUntil(() -> test.assertBlockProperty(landing,LandingHeadBlock.BYPASS,true))
                .thenExecute(() -> {
                    test.assertTrue((level.getBlockState(test.absolutePos(foot.above()))
                            .getValue(TransportBlock.Lift.LANDINGS) & 8) != 0, "Lift has a west-side landing");
                    test.assertFalse(level.hasNeighborSignal(test.absolutePos(landing)),"No vanilla power at the landing");
                    input.setItem(0,new ItemStack(Items.COPPER_INGOT));
                })
                .thenWaitUntil(() -> test.assertValueEqual(top.countItem(Items.COPPER_INGOT),1,"Skip the wired floor"))
                .thenExecute(() -> {
                    test.assertValueEqual(floor.countItem(Items.COPPER_INGOT),0,"A bypassed floor cannot take the parcel");
                    test.setBlock(source,Blocks.AIR);
                })
                .thenWaitUntil(() -> test.assertBlockProperty(landing,LandingHeadBlock.BYPASS,false))
                .thenExecute(() -> input.setItem(0,new ItemStack(Items.IRON_INGOT)))
                .thenWaitUntil(() -> test.assertValueEqual(floor.countItem(Items.IRON_INGOT),1,"Unload at the reopened floor"))
                .thenSucceed();
    }

    private static void relay(GameTestHelper test) {
        var foot = new BlockPos(5, 0, 5);
        var relay = foot.above(2);
        var lower = foot.east(2);
        var upper = relay.west(2);
        var output = barrel(test, foot.above(4));
        var input = barrel(test, foot.north(2));
        for (int i = 0; i < 4; i++) test.setBlock(foot.above(i), ContentRegistry.MECHANICAL_LIFT.get());
        test.setBlock(foot.north(), ContentRegistry.BELT.get().defaultBlockState()
                .setValue(TransportBlock.FACING, Direction.SOUTH));
        test.setBlock(foot.east(), shaft(Direction.Axis.X));
        test.setBlock(relay.west(), shaft(Direction.Axis.X));
        var motor = ContentRegistry.ELECTRIC_MOTOR.get().defaultBlockState();
        test.setBlock(lower, motor.setValue(ElectricMotorBlock.FACING, Direction.WEST)
                .setValue(ElectricMotorBlock.WORK, 7));
        test.setBlock(upper, motor.setValue(ElectricMotorBlock.FACING, Direction.EAST));

        var player = new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), "lift-relay"));
        var absolute = test.absolutePos(relay);
        player.setPos(Vec3.atBottomCenterOf(absolute.south(2)));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ContentRegistry.STEEL_GEAR.get(), 2));
        var hit = new BlockHitResult(Vec3.atCenterOf(absolute), Direction.SOUTH, absolute, false);
        Runnable use = () -> player.gameMode.useItemOn(player, test.getLevel(),
                player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        use.run();
        use.run();
        test.assertBlockProperty(relay, TransportBlock.Lift.GEARED, true);
        test.assertValueEqual(player.getMainHandItem().getCount(), 1, "接力节只扣一个钢齿轮");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHEARS));
        player.setShiftKeyDown(true);
        input.setItem(0, new ItemStack(Items.COPPER_INGOT, 3));

        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(foot.above(), TransportBlock.OCCUPIED, true))
                .thenExecuteAfter(40, () -> {
                    test.assertBlockProperty(relay, TransportBlock.OCCUPIED, false);
                    test.assertBlockProperty(lower, ElectricMotorBlock.WORK, 6);
                    test.setBlock(upper, motor.setValue(ElectricMotorBlock.FACING, Direction.EAST)
                            .setValue(ElectricMotorBlock.WORK, 7));
                })
                .thenWaitUntil(() -> test.assertBlockProperty(relay, TransportBlock.OCCUPIED, true))
                .thenExecute(() -> {
                    use.run();
                    test.assertBlockProperty(relay, TransportBlock.Lift.GEARED, true);
                    test.assertTrue(player.getMainHandItem().isEmpty(), "接力节载货时不允许抽走齿轮");
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(Items.COPPER_INGOT), 3, "全部交到顶仓"))
                .thenExecute(() -> {
                    test.assertBlockProperty(lower, ElectricMotorBlock.WORK, 1);
                    test.assertBlockProperty(upper, ElectricMotorBlock.WORK, 1);
                    use.run();
                    test.assertBlockProperty(relay, TransportBlock.Lift.GEARED, false);
                    test.assertTrue(player.getMainHandItem().is(ContentRegistry.STEEL_GEAR.get()),
                            "空载拆下后返还钢齿轮");
                })
                .thenSucceed();
    }

    private static void hopperTurn(GameTestHelper test) {
        var lift = new BlockPos(3, 1, 4);
        var target = lift.above();
        var motor = lift.east(2);
        var lock = target.north();
        var input = barrel(test, lift.below());
        var output = barrel(test, target.west());
        var parcel = new ItemStack(Items.COPPER_INGOT, 3);
        parcel.set(DataComponents.CUSTOM_NAME, Component.literal("Lift test parcel"));
        input.setItem(0, parcel);
        test.setBlock(lift, ContentRegistry.MECHANICAL_LIFT.get());
        test.setBlock(lift.east(), shaft(Direction.Axis.X));
        test.setBlock(motor, ContentRegistry.ELECTRIC_MOTOR.get().defaultBlockState()
                .setValue(ElectricMotorBlock.FACING, Direction.WEST).setValue(ElectricMotorBlock.WORK, 7));
        var hopperState = Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.WEST);
        test.setBlock(target, hopperState.setValue(HopperBlock.FACING, Direction.DOWN));

        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(lift, TransportBlock.OCCUPIED, true))
                .thenExecuteAfter(24, () -> {
                    test.assertBlockProperty(motor, ElectricMotorBlock.WORK, 7);
                    test.assertValueEqual(input.countItem(Items.COPPER_INGOT), 2, "朝下漏斗不接，仍只暂存一件");
                    test.assertContainerEmpty(target);
                    test.assertContainerEmpty(target.west());
                    test.setBlock(target, hopperState);
                    test.setBlock(lock, Blocks.REDSTONE_BLOCK);
                })
                .thenExecuteAfter(24, () -> {
                    test.assertBlockProperty(target, HopperBlock.ENABLED, false);
                    test.assertBlockProperty(lift, TransportBlock.OCCUPIED, true);
                    test.assertBlockProperty(motor, ElectricMotorBlock.WORK, 7);
                    test.assertContainerEmpty(target);
                    for (int i = 0; i < output.getContainerSize(); i++)
                        output.setItem(i, new ItemStack(Items.STONE, 64));
                    var hopper = test.getBlockEntity(target, HopperBlockEntity.class);
                    for (int i = 0; i < hopper.getContainerSize(); i++)
                        hopper.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
                    test.setBlock(lock, Blocks.AIR);
                })
                .thenExecuteAfter(24, () -> {
                    test.assertBlockProperty(target, HopperBlock.ENABLED, true);
                    test.assertBlockProperty(lift, TransportBlock.OCCUPIED, true);
                    test.assertBlockProperty(motor, ElectricMotorBlock.WORK, 7);
                    test.assertValueEqual(input.countItem(Items.COPPER_INGOT), 2, "满漏斗不抽下一件");
                    var hopper = test.getBlockEntity(target, HopperBlockEntity.class);
                    test.assertValueEqual(hopper.countItem(Items.COPPER_INGOT), 0, "满漏斗不得覆盖");
                    hopper.clearContent();
                    output.clearContent();
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(Items.COPPER_INGOT), 3, "原生横向漏斗转交上层库"))
                .thenExecuteAfter(48, () -> {
                    test.assertBlockProperty(lift, TransportBlock.OCCUPIED, false);
                    test.assertBlockProperty(motor, ElectricMotorBlock.WORK, 4);
                    test.assertContainerEmpty(lift.below());
                    test.assertContainerEmpty(target);
                    test.assertTrue(ItemStack.matches(output.getItem(0), parcel), "组件和数量守恒");
                    test.assertValueEqual(output.countItem(Items.COPPER_INGOT), 3, "无重复出料");
                })
                .thenSucceed();
    }

    private static void cellLoop(GameTestHelper test) {
        var infuser = new BlockPos(6, 0, 5);
        var resonator = infuser.above(3);
        var foot = infuser.east().above();
        test.setBlock(infuser.above(), Blocks.STONE);
        test.setBlock(infuser, ContentRegistry.MOON_INFUSER.get());
        test.setBlock(resonator, ContentRegistry.MOON_RESONATOR.get().defaultBlockState()
                .setValue(MoonResonatorBlock.FACING, Direction.WEST));
        var input = barrel(test, infuser.south());
        var output = barrel(test, infuser.north());
        var spent = barrel(test, infuser.east());
        var supply = barrel(test, infuser.west());
        var rear = barrel(test, resonator.east());
        var front = barrel(test, resonator.west());
        input.setItem(0, new ItemStack(ContentRegistry.IRON_PLATE.get(), 16));
        rear.setItem(0, ContentRegistry.MOON_CELL.get().getDefaultInstance());
        for (int i = 1; i <= 2; i++) {
            test.setBlock(infuser.east().above(i), ContentRegistry.MECHANICAL_LIFT.get());
            test.setBlock(infuser.west().above(i), ContentRegistry.CHUTE.get());
        }
        drive(test, foot, true);
        drive(test, resonator, Direction.NORTH, Direction.WEST, true);

        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(foot, TransportBlock.OCCUPIED, true))
                .thenExecute(() -> test.setBlock(foot.east(), Blocks.AIR))
                .thenExecuteAfter(900, () -> {
                    var cargo = test.getBlockEntity(foot, TransportBlockEntity.class).cargo();
                    test.assertTrue(cargo.is(ContentRegistry.MOON_CELL.get()) && cargo.getCount() == 1, "断轴时唯一空匣停在底节");
                    test.assertValueEqual(output.countItem(ContentRegistry.MOON_STEEL.get()), 8, "一匣只够八块月钢");
                    test.assertValueEqual(input.countItem(ContentRegistry.IRON_PLATE.get()), 8, "余板等回充");
                    test.setBlock(foot.east(), shaft(Direction.Axis.X));
                })
                .thenWaitUntil(() -> test.assertValueEqual(output.countItem(ContentRegistry.MOON_STEEL.get()), 16, "复机续产"))
                .thenWaitUntil(() -> test.assertValueEqual(supply.countItem(ContentRegistry.CHARGED_MOON_CELL.get()), 1, "满匣回库"))
                .thenExecute(() -> {
                    test.assertBlockProperty(infuser, MoonInfuserBlock.CHARGE, 0);
                    test.assertTrue(input.isEmpty() && spent.isEmpty() && rear.isEmpty() && front.isEmpty(), "无多余原料和匣");
                    for (int i = 1; i <= 2; i++) {
                        test.assertBlockProperty(infuser.east().above(i), TransportBlock.OCCUPIED, false);
                        test.assertBlockProperty(infuser.west().above(i), TransportBlock.OCCUPIED, false);
                    }
                })
                .thenSucceed();
    }

    private static void opposed(GameTestHelper test) {
        BlockPos foot = new BlockPos(3, 1, 4);
        var lower = barrel(test, foot.below());
        var upper = barrel(test, foot.above(2));
        lower.setItem(0, new ItemStack(Items.COPPER_INGOT, 2));
        drive(test, foot, true);
        test.setBlock(foot, ContentRegistry.MECHANICAL_LIFT.get());
        test.setBlock(foot.above(), ContentRegistry.CHUTE.get());

        test.startSequence()
                .thenWaitUntil(() -> test.assertBlockProperty(foot, TransportBlock.OCCUPIED, true))
                .thenExecuteAfter(14, () -> {
                    test.assertBlockProperty(foot.above(), TransportBlock.OCCUPIED, false);
                    test.assertValueEqual(lower.countItem(Items.COPPER_INGOT), 1, "不能向下行滑道推送");
                    test.getLevel().destroyBlock(test.absolutePos(foot), true);
                })
                .thenExecuteAfter(2, () -> {
                    test.assertItemEntityCountIs(Items.COPPER_INGOT, foot, 2, 1);
                    test.assertItemEntityCountIs(ContentRegistry.MECHANICAL_LIFT_ITEM.get(), foot, 2, 1);
                    lower.clearContent();
                    test.setBlock(foot, ContentRegistry.MECHANICAL_LIFT.get());
                    upper.setItem(0, new ItemStack(Items.IRON_INGOT, 2));
                })
                .thenWaitUntil(() -> test.assertBlockProperty(foot.above(), TransportBlock.OCCUPIED, true))
                .thenExecuteAfter(10, () -> {
                    test.assertBlockProperty(foot, TransportBlock.OCCUPIED, false);
                    test.assertValueEqual(upper.countItem(Items.IRON_INGOT), 1, "滑道不能反向推入提升机");
                })
                .thenSucceed();
    }
}
