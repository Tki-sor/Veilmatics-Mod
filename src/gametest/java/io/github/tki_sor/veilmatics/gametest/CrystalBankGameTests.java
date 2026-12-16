package io.github.tki_sor.veilmatics.gametest;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;

import com.mojang.authlib.GameProfile;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.BankSite;
import io.github.tki_sor.veilmatics.server.KitOrder;
import io.github.tki_sor.veilmatics.server.BankSite.Fit;
import io.github.tki_sor.veilmatics.server.CrystalBank;
import io.github.tki_sor.veilmatics.server.CrystalBank.Circuit;
import io.github.tki_sor.veilmatics.server.CrystalBank.Setup;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.PortPlan;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ServiceDeckBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.OptionalInt;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class CrystalBankGameTests {
    private static final Identifier TEST = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "crystal_bank");
    private static final Identifier FIT = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "crystal_bank_fit");
    private CrystalBankGameTests() {}

    @SubscribeEvent public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> {
            r.register(TEST,CrystalBankGameTests::drawings);
            r.register(FIT,CrystalBankGameTests::install);
        });
    }

    @SubscribeEvent public static void tests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(TEST),
                Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "press_test"), 70, 0, true);
        event.registerTest(TEST,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,TEST),data));
        event.registerTest(FIT,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,FIT),data));
    }

    private static FakePlayer operator(GameTestHelper test, BlockPos pos) {
        var viewer = new FakePlayer(test.getLevel(),new GameProfile(UUID.randomUUID(),"line-fit")) {
            @Override public OptionalInt openMenu(MenuProvider provider) {
                var menu = provider.createMenu(9,getInventory(),this);
                if (menu == null) return OptionalInt.empty();
                containerMenu = menu;
                return OptionalInt.of(menu.containerId);
            }
        };
        viewer.setPos(Vec3.atBottomCenterOf(pos.south(2)));
        test.assertTrue(MachinePortsMenu.open(viewer,pos),"打开本人面板");
        return viewer;
    }

    /// Check the actual compare-and-set path, not only the drawing encoder.
    private static void install(GameTestHelper test) {
        var bank = new CrystalBank(new Setup(3,false,false,true));
        var drawing = bank.profile(PortStencil.ELECTROLYSIS);
        test.assertTrue(drawing != null && bank.profile(PortStencil.ASSEMBLER) == null,"只对图内机型开放");
        var rel = new BlockPos(3,2,3);
        var pos = test.absolutePos(rel);
        var here = bank.cells().getFirst();
        var body = bank.parts().get(here).state().setValue(BlockStateProperties.HORIZONTAL_FACING,EAST);
        test.setBlock(rel,body);
        var first = operator(test,pos);
        var second = operator(test,pos);
        var a = (MachinePortsMenu) first.containerMenu;
        var b = (MachinePortsMenu) second.containerMenu;
        var old = PortPlan.of(a.ports());
        var saved = b.request(old);
        var request = a.request(drawing);
        test.assertFalse(a.clickMenuButton(second,request),"不可借用他人窗口");
        test.assertTrue(a.clickMenuButton(first,request),"六个接头一并切换");
        var rotated = drawing.facing(EAST);
        test.assertValueEqual(a.ports(),rotated,"向东的机器保留相对方向");
        test.assertValueEqual(rotated.side(PRODUCT),SOUTH,"晶片去南");
        test.assertValueEqual(rotated.side(BYPRODUCT),EAST,"铜粒去东");
        test.assertFalse(a.clickMenuButton(first,request),"过期的套用请求无效");
        test.assertFalse(b.clickMenuButton(second,saved),"另一位工人的旧图不能覆盖");
        test.assertValueEqual(MachinePorts.resolve(test.getLevel(),pos,body),rotated,"过期请求不拆改接口");
        test.assertTrue(a.clickMenuButton(first,a.request(old)),"单次撤销还原原机");
        test.assertValueEqual(a.ports(),old.facing(EAST),"撤销后六面与原来一致");
        first.setPos(Vec3.atCenterOf(pos.south(12)));
        test.assertFalse(a.clickMenuButton(first,a.request(drawing)),"离开现场不能配置");
        test.succeed();
    }

    private static void drawings(GameTestHelper test) {
        test.assertTrue(!Setup.fits(0,false) && !Setup.fits(5,false) && !Setup.fits(3,true), "单线不接受空单和超载");
        int count = 0;
        for (boolean boosted : new boolean[]{false,true})
            for (boolean condense : new boolean[]{false,true})
                for (boolean stacked : new boolean[]{false,true})
                    for (int i=1; i<=Setup.capacity(boosted); i++) {
                        var bank = new CrystalBank(new Setup(i,boosted,condense,stacked));
                        verify(test,bank);
                        for (var facing : Direction.Plane.HORIZONTAL) {
                            rotate(test,bank,facing);
                            count++;
                        }
                    }
        test.assertValueEqual(count,96,"24 种布置各转四面");
        test.succeed();
    }

    private static void verify(GameTestHelper test, CrystalBank bank) {
        var unit = bank.setup();
        var meters = bank.meters();
        var bill = bank.equipment();
        var orders = KitOrder.forEquipment(bill);
        test.assertValueEqual(orders.size(),bill.size(),"所有实装设备可抄到备料台");
        test.assertValueEqual(orders.stream().mapToInt(KitOrder::target).sum(),bank.parts().size(),"管线共段只抄一次");
        for (var order : orders) {
            long seen = bank.parts().values().stream().filter(p -> p.state().getBlock().asItem() == order.item()).count();
            test.assertValueEqual((long) order.target(),seen,"各类抄单和独立方块清点一致");
        }
        test.assertValueEqual(bank.cells().size(),unit.count(),"工作位数");
        test.assertTrue(Math.abs(meters.generatedW() - Electrical.workshopWatts(unit.boosted())*unit.count()) < .001,
                "工单额定值和机台负载相同");
        test.assertTrue(meters.generatedW() <= Electrical.CABLE_W, "供电不越过线限");
        double flow = ProcessWater.PUMP_MB/Electrical.seconds(ProcessWater.PUMP_TICKS);
        test.assertTrue(meters.freshMb() <= bank.pumps().size()*flow && meters.freshMb() > (bank.pumps().size()-1)*flow,
                "最少水轮泵覆盖供水量");
        for (var entry : bank.ports().entrySet()) {
            var sockets = entry.getValue();
            var state = bank.parts().get(entry.getKey()).state();
            test.assertTrue(PortStencil.of(state)==sockets.type() && sockets.valid(),"每组接头只对应实际存在的机型");
            var profile = bank.profile(sockets.type());
            test.assertValueEqual(profile,PortPlan.of(sockets),"同型机组共用相对接口方案");
            var roundTrip = profile.facing(sockets.front());
            for (var role : sockets.type().roles()) {
                test.assertValueEqual(roundTrip.side(role),sockets.side(role),"接头图纸相对转向");
            }
        }
        for (var pos : bank.cells()) {
            var machine = bank.ports().get(pos);
            test.assertTrue(bank.cables().contains(pos.relative(machine.side(POWER))),"动力接入");
            test.assertTrue(bank.pipes().contains(pos.relative(machine.side(MEDIUM))),"供水接入");
            test.assertTrue(machine.side(FEED)==machine.side(REAGENT) && bank.inlet(pos.south())==SOUTH,
                    "铜锭与紫晶共用入口");
            test.assertTrue(machine.side(PRODUCT)==EAST && machine.side(BYPRODUCT)==NORTH
                    && bank.inlet(pos.east())==WEST && bank.inlet(pos.north())==SOUTH,"主副产品分带直连");
            for (var bay : Set.of(pos.south(2),pos.east(3),pos.east(3).north())) {
                test.assertTrue(!bank.parts().containsKey(bay),"端头交接位被占用：" + bay);
            }
        }
        connected(test,bank,bank.pipes(),BlockPos.ZERO.below());
        connected(test,bank,bank.cables(),BlockPos.ZERO.east());
    }

    private static void connected(GameTestHelper test, CrystalBank bank, Set<BlockPos> net, BlockPos start) {
        var visited = new HashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        queue.add(start);
        while (!queue.isEmpty()) {
            var at = queue.removeFirst();
            if (!visited.add(at)) continue;
            var state = bank.parts().get(at).state();
            for (var side : Direction.values()) {
                if (!state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))) continue;
                var next = at.relative(side);
                if (net.contains(next)) {
                    test.assertTrue(bank.parts().get(next).state().getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side.getOpposite())),
                            "干线接头双向连续");
                    queue.add(next);
                } else test.assertTrue(bank.ports().containsKey(next),"悬空的管线接头");
            }
        }
        test.assertValueEqual(visited,net,"没有脱离主干的支路");
    }

    private static void rotate(GameTestHelper test, CrystalBank bank, Direction front) {
        var origin = new BlockPos(15, 63, -16);
        var site = new BankSite(bank,Circuit.CORE,origin,front);
        test.assertTrue(site.at(origin,front),"锅炉定位");
        var boiler = bank.profile(PortStencil.STEAM).facing(front);
        test.assertTrue(site.mismatch(boiler) == null && site.mismatch(null) == null,"未实测的接头不能判错");
        test.assertTrue(site.mismatch(boiler.with(WATER,UP)).relative() == DOWN,"补水按图从机底接");
        test.assertTrue(site.mismatch(boiler.with(FUEL,UP)).relative() == SOUTH,"燃料按图从后侧接");
        test.assertTrue(site.mismatch(boiler.with(POWER_OUT,UP)).relative() == NORTH,"电缆接机头");
        var coolant = site.mismatch(boiler.with(COOLING,UP));
        test.assertTrue(bank.setup().condense() ? coolant != null && coolant.relative() == WEST : coolant == null,
                "只有回水图才校验左侧冷端");
        var water = new BankSite(bank,Circuit.WATER,origin,front);
        test.assertTrue(water.mismatch(boiler.with(FUEL,UP)) == null,"水路图不诊断输送");
        test.assertTrue(water.mismatch(boiler.with(WATER,UP)) != null,"水路图校对补水口");
        test.assertTrue(site.mismatch(new MachinePorts(PortStencil.STEAM,front.getOpposite(),0)) == null,
                "已转向的机台不采用上次读数");
        var seen = new HashSet<BlockPos>();
        for (var slot : site.slots()) {
            test.assertTrue(seen.add(slot.pos()),"旋转不得重叠");
            var state = slot.part().state();
            var face = BlockStateProperties.HORIZONTAL_FACING;
            if (state.hasProperty(face)) {
                var out = slot.side(state.getValue(face));
                test.assertValueEqual(slot.face(),out,"放样朝向提示");
                state = state.setValue(face,out);
                test.assertValueEqual(slot.inspect(state.setValue(face,out.getOpposite())),Fit.TURN,"反向输送");
            }
            if (state.hasProperty(BlockStateProperties.AXIS)) {
                var axis = BlockStateProperties.AXIS;
                var along = Direction.fromAxisAndDirection(state.getValue(axis),AxisDirection.POSITIVE);
                state = state.setValue(axis,slot.side(along).getAxis());
                test.assertValueEqual(slot.axis(),state.getValue(axis),"传动校轴");
                test.assertValueEqual(slot.inspect(state.setValue(axis,Axis.Y)),Fit.TURN,"错轴提示");
            }
            if (state.hasProperty(ServiceDeckBlock.AXIS))
                state = state.setValue(ServiceDeckBlock.AXIS,slot.side(EAST).getAxis());
            if (state.hasProperty(FluidPipeBlock.JOINT)) {
                var shut = state.setValue(FluidPipeBlock.JOINT,FluidPipeBlock.Joint.SEALED);
                test.assertValueEqual(slot.inspect(shut),Fit.CLOSED,"封口未连接");
                var arm = slot.blockedFace(shut);
                test.assertTrue(arm != null && net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION
                        .entrySet().stream().anyMatch(e -> slot.side(e.getKey()) == arm && slot.part().state().getValue(e.getValue())),
                        "封口提示必须指向图纸用到的世界侧");
                test.assertTrue(slot.blockedFace(state) == null,"畅通管段无封口提示");
            }
            if (state.hasProperty(TransportBlock.SLOPE))
                test.assertValueEqual(slot.inspect(state.setValue(TransportBlock.SLOPE,TransportBlock.Slope.UP)),Fit.TURN,"误摆斜段");
            if (state.hasProperty(TransportBlock.UPGRADED) && state.getValue(TransportBlock.UPGRADED))
                test.assertValueEqual(slot.inspect(state.setValue(TransportBlock.UPGRADED,false)),Fit.UPGRADE,"慢带识别");
            test.assertValueEqual(slot.inspect(state),Fit.PRESENT,"图纸匹配");
            test.assertValueEqual(slot.inspect(Blocks.AIR.defaultBlockState()),Fit.ABSENT,"空格");
            test.assertValueEqual(slot.inspect(Blocks.STONE.defaultBlockState()),Fit.OBSTRUCTION,"障碍物");
        }
        test.assertValueEqual(seen.size(),bank.parts().size(),"旋转到区块边缘不丢件");
    }
}
