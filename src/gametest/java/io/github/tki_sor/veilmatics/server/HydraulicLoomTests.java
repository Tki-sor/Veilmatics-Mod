package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.LoomPart.Kind;
import io.github.tki_sor.veilmatics.simulation.RelayGear;
import java.util.List;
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
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class HydraulicLoomTests {
    private static final BlockPos A = new BlockPos(2, 2, 4), B = A.east(5);
    private static final int E = LoomPart.bit(EAST), W = LoomPart.bit(WEST);
    private static final Identifier DUAL = id("loom_dual_chamber"), PUMP = id("loom_packed_pump"),
            POWER = id("loom_wet_power"), STEAM = id("loom_steam_diode"), LID = id("loom_grate_rotation"),
            BANK = id("loom_bank_mouths"), GAUGES = id("loom_lane_pickups"),
            BALANCE = id("loom_lane_balance"), RETURN = id("loom_steam_return"), QUAY = id("loom_condensing_works"), HEAD = id("loom_pressure_lateral"), GLASS = id("wet_tube_draw"), HOOD = id("hooded_glass_run"), THROAT = id("glass_mold_face"), VENT = id("glass_flue_outlet"), GANG = id("optical_lane_stop");

    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, name); }

    @SubscribeEvent
    public static void functions(RegisterEvent event) {
        event.register(Registries.TEST_FUNCTION, r -> {
            r.register(DUAL, HydraulicLoomTests::dual);
            r.register(PUMP, HydraulicLoomTests::pump);
            r.register(POWER, HydraulicLoomTests::electrolysis);
            r.register(STEAM, HydraulicLoomTests::steam);
            r.register(LID, HydraulicLoomTests::grate);
            r.register(BANK, HydraulicLoomTests::bank);
            r.register(GAUGES, HydraulicLoomTests::gauges);
            r.register(BALANCE, HydraulicLoomTests::balance);
            r.register(RETURN, HydraulicLoomTests::flash);
            r.register(QUAY, HydraulicLoomTests::quay);
            r.register(HEAD, HydraulicLoomTests::lateral);
            r.register(GLASS, HydraulicLoomTests::tubeDraw);
            r.register(HOOD, HydraulicLoomTests::hooded);
            r.register(THROAT, HydraulicLoomTests::throat);
            r.register(VENT, t -> hooded(t,true));
            r.register(GANG, HydraulicLoomTests::opticalStop);
        });
    }

    @SubscribeEvent
    public static void tests(RegisterGameTestsEvent event) {
        var group = event.registerEnvironment(DUAL);
        for (var key : List.of(DUAL, PUMP, POWER, STEAM, LID, BANK, GAUGES, BALANCE, RETURN, QUAY, HEAD, GLASS, HOOD, THROAT, VENT, GANG))
            event.registerTest(key, new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, key),
                    new TestData<>(group, id("workshop_test"), 220, 0, true)));
    }

    private static void opticalStop(GameTestHelper t) {
        var k=new BlockPos(4,3,4); var l=t.getLevel(); var p=t.absolutePos(k);
        var left=k.east(); var bend=left.south(); var glass=bin(t,k.south());
        var front=bin(t,k.north()); var one=bin(t,left.below()); var two=bin(t,bend.below());
        var inA=bin(t,left.above()); var inB=bin(t,bend.above());
        glass.setItem(0,new ItemStack(Items.GLASS));glass.setItem(1,new ItemStack(Items.AMETHYST_SHARD));
        inA.setItem(0,new ItemStack(SILICA_PLATE.get()));inB.setItem(0,new ItemStack(SILICA_PLATE.get()));
        for (int i=0;i<two.getContainerSize();i++) two.setItem(i,new ItemStack(Items.COBBLESTONE,64));
        t.setBlock(k,OPTICAL_POLISHER.get()); var main=l.getBlockState(p);
        t.assertTrue(MachinePorts.resolve(l,p,main).with(REAGENT,SOUTH).write(l,p,main),"share the real input bin");
        var spindle=OPTICAL_SPINDLE.get().defaultBlockState();
        t.setBlock(left,spindle.setValue(OpticalSpindleBlock.IN,WEST).setValue(OpticalSpindleBlock.OUT,SOUTH));
        t.setBlock(bend,spindle.setValue(OpticalSpindleBlock.IN,NORTH).setValue(OpticalSpindleBlock.OUT,EAST));
        t.assertTrue(l.getBlockState(t.absolutePos(left)).getValue(OpticalSpindleBlock.COUPLED),"physical shaft mates through the bend");
        fit(t,k.west(),lane(1,Kind.WATER,3));
        t.assertTrue(fill(new PipeTap(l,p.west(),null,1),false,750,true)==750,"two occupied beds paid from the physical common main");
        t.setBlock(k.below(),POWER_CABLE.get());
        var battery=k.below().west();var pos=t.absolutePos(battery);
        t.setBlock(battery,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,EAST));
        t.assertTrue(EnergyBuffer.storeJ(l,pos,l.getBlockState(pos),16000),"prime the finite test battery");
        t.succeedWhen(()->{
            t.assertTrue(front.countItem(LENS_BLANK.get())==2 && one.countItem(LENS_BLANK.get())==4
                    && glass.isEmpty() && inA.isEmpty() && inB.countItem(SILICA_PLATE.get())==1
                    && two.countItem(LENS_BLANK.get())==0 && ProcessBuffer.water(l,p)==0
                    && EnergyBuffer.storedJ(l,pos,l.getBlockState(pos))==0,"jammed last bed never reserves another bed's stock or power");
            t.setBlock(bend,Blocks.AIR); t.assertTrue(!l.getBlockState(t.absolutePos(left)).getValue(OpticalSpindleBlock.COUPLED),
                    "end clutch retracts after dismantling without losing the last bed's inventory");
        });
    }

    private static void throat(GameTestHelper t) {
        var l=t.getLevel(); var k=new BlockPos(3,2,4); var p=t.absolutePos(k);
        var feed=bin(t,k.south()); var flux=bin(t,k.east()); var top=bin(t,k.above());
        feed.setItem(0,new ItemStack(Items.SAND,4)); flux.setItem(0,new ItemStack(Items.CALCITE));
        t.setBlock(k, GLASS_KILN.get());
        for (var face:List.of(EAST,DOWN,UP)) {
            var st = l.getBlockState(p);
            var ports = MachinePorts.resolve(l,p,st).with(MachinePorts.Role.PRODUCT,face).with(MachinePorts.Role.POWER,WEST);
            t.assertTrue(ports.write(l,p,st),"reroute the real product port");
            var shell=l.getBlockState(p);
            t.assertTrue(shell.getValue(GlassKilnBlock.THROAT)==CellEnvelope.port(NORTH,face).ordinal()
                    && MachinePorts.resolve(l,p,shell).side(MachinePorts.Role.PRODUCT)==face,
                    "select the same casting die for the installed shell and output port");
        }
        var spot=k.west();
        t.setBlock(spot, POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,EAST));
        var battery=t.absolutePos(spot);
        t.assertTrue(EnergyBuffer.storeJ(l,battery,l.getBlockState(battery),24000),"pay this single mold");
        t.succeedWhen(()->t.assertTrue(top.countItem(Items.GLASS)==4 && feed.isEmpty() && flux.isEmpty()
                && EnergyBuffer.storedJ(l,battery,l.getBlockState(battery))==0,
                "four blocks in the actual upper output, without a horizontal delivery or a second charge"));
    }

    private static void hooded(GameTestHelper t) { hooded(t,false); }

    private static void hooded(GameTestHelper t, boolean belowDeck) {
        var l=t.getLevel();
        var k=new BlockPos(3,2,4);
        var p=t.absolutePos(k);
        var bend=k.north();
        var end=bend.east();
        var feed=bin(t,k.south());
        var flux=bin(t,k.east());
        var out=bin(t,end.east());
        feed.setItem(0,new ItemStack(Items.SAND,4)); flux.setItem(0,new ItemStack(Items.CALCITE));
        t.setBlock(k,GLASS_KILN.get());
        var east=ANNEALING_ROLL.get().defaultBlockState().setValue(AnnealingRollBlock.FACING,EAST);
        t.setBlock(bend,east); t.setBlock(end,east);
        t.setBlock(bend.above(),COOLING_HOOD.get());
        t.setBlock(end.above(),COOLING_HOOD.get());
        t.setBlock(end.above(2),Blocks.IRON_BLOCK);
        var mapped=l.getBlockState(t.absolutePos(bend));
        t.assertTrue(mapped.getValue(AnnealingRollBlock.APRON)==2 && mapped.getValue(AnnealingRollBlock.HOOD),
                "glass turns east in the actual work line, with a canopy mounted on its piers");
        t.assertTrue(!l.getBlockState(t.absolutePos(end.above())).getValue(CoolingHoodBlock.OPEN)
                && GlassTrain.read(l,p,NORTH).water()==500,"capped flue can't cool the second roll");
        t.setBlock(end.above(2),Blocks.AIR);
        t.assertTrue(GlassTrain.read(l,p,NORTH).water()==250,"both real draught throats cool the irregular train");
        if (belowDeck) {
            var port=end.above(2); var elbow=port.east(); var exit=elbow.north();
            var duct=EXHAUST_DUCT.get().defaultBlockState();
            t.setBlock(port,duct.setValue(DraughtDuctBlock.IN,DOWN).setValue(DraughtDuctBlock.OUT,EAST));
            t.setBlock(elbow,duct.setValue(DraughtDuctBlock.IN,WEST).setValue(DraughtDuctBlock.OUT,NORTH));
            t.setBlock(port.above(),Blocks.IRON_BLOCK); t.setBlock(elbow.above(),Blocks.IRON_BLOCK);
            var socket=t.absolutePos(port);
            t.assertTrue(WetBlueprint.crossings(l,socket,l.getBlockState(socket),null,v->!v.equals(socket.east()))==LoomPart.bit(EAST),
                    "truncating the duct removes the last connected section from a drawing");
            t.setBlock(exit,Blocks.IRON_BLOCK);
            t.assertTrue(GlassTrain.read(l,p,NORTH).water()==500,"a plugged remote flue cannot cool through the roof");
            t.setBlock(exit,Blocks.AIR);
            t.assertTrue(GlassTrain.read(l,p,NORTH).water()==250,"under-deck corner duct carries heat to the real free outlet");
        }
        var state=l.getBlockState(p);
        t.assertTrue(MachinePorts.resolve(l,p,state).with(MachinePorts.Role.POWER,WEST).with(WATER,WEST).write(l,p,state),
                "seat utilities");
        fit(t,k.west(),lane(1,Kind.WATER,3),lane(2,Kind.CABLE,13));
        t.assertTrue(fill(new PipeTap(l,p.west(),null,1),false,250,true)==250,"pay minimum quench");
        var battery=k.west(2);
        t.setBlock(battery,POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING,EAST));
        var power=t.absolutePos(battery);
        t.assertTrue(EnergyBuffer.storeJ(l,power,l.getBlockState(power),24000),"charge the production bus");
        t.succeedWhen(()->{
            t.assertTrue(out.countItem(SILICA_PLATE.get())==8 && feed.isEmpty() && flux.isEmpty()
                    && ProcessBuffer.water(l,p)==0 && EnergyBuffer.storedJ(l,power,l.getBlockState(power))==0,
                    "two working hoods substitute for two extra rollers; still pay the full 24 kJ");
            if (belowDeck) t.assertTrue(l.getBlockState(t.absolutePos(end.above())).getValue(CoolingHoodBlock.OPEN),
                    "remote physical outlet also releases the actual canopy louvres");
            t.setBlock(bend.above(),Blocks.AIR);
            t.assertTrue(GlassTrain.read(l,p,NORTH).water()==500,"taking down one hood restores the water load");
            t.setBlock(end,Blocks.AIR);
            t.assertTrue(l.getBlockState(t.absolutePos(end.above())).isAir(),"unseated canopy comes off with its frame");
        });
    }

    private static void tubeDraw(GameTestHelper t) {
        var l = t.getLevel();
        var kiln = new BlockPos(3, 2, 4);
        var p = t.absolutePos(kiln);
        var west = kiln.west();
        var feeder = bin(t, kiln.south());
        var flux = bin(t, kiln.east());
        var roller = kiln.north().east();
        var copper = bin(t, roller.above(2));
        var outlet = bin(t, roller.east());
        feeder.setItem(0, new ItemStack(Items.SAND, 8));
        flux.setItem(0, new ItemStack(Items.CALCITE, 2));
        t.setBlock(kiln, GLASS_KILN.get());
        var route = ANNEALING_ROLL.get().defaultBlockState().setValue(AnnealingRollBlock.FACING, EAST);
        t.setBlock(kiln.north(), route);
        t.setBlock(roller, route);
        t.setBlock(roller.above(), WINDING_HEAD.get().defaultBlockState().setValue(WindingHeadBlock.FACING, DOWN));
        var state = l.getBlockState(p);
        t.assertTrue(MachinePorts.resolve(l, p, state).with(MachinePorts.Role.POWER, WEST).with(WATER, WEST).write(l, p, state),
                "set common water and power inlet");
        var part = new LoomPart(4, Kind.WATER, 8, 8, 8, E|W, 0, 63, 63, true);
        fit(t, west, part, lane(5, Kind.CABLE, 3));
        t.assertTrue(fill(new PipeTap(l, p.west(), null, 4), false, 1500, true) == 1500, "load two quenches");
        var cell = kiln.west(2);
        t.setBlock(cell, POWER_ACCUMULATOR.get().defaultBlockState().setValue(PowerAccumulatorBlock.FACING, EAST));
        var source = t.absolutePos(cell);
        t.assertTrue(EnergyBuffer.storeJ(l, source, l.getBlockState(source), 24000), "one charge in a real cell");
        t.runAtTickTime(22, () -> {
            t.assertTrue(feeder.countItem(Items.SAND) == 8 && flux.countItem(Items.CALCITE) == 2
                    && EnergyBuffer.storedJ(l, source, l.getBlockState(source)) == 24000
                    && ProcessBuffer.water(l, p) == 1500, "missing bands spend nothing");
            copper.setItem(0, new ItemStack(COPPER_STRIP.get(), 4));
        });
        t.runAtTickTime(170, () -> {
            t.assertTrue(outlet.countItem(FLUID_PIPE_ITEM.get()) == 32
                    && outlet.countItem(SILICA_PLATE.get()) == 0 && copper.isEmpty()
                    && feeder.countItem(Items.SAND) == 4 && flux.countItem(Items.CALCITE) == 1
                    && ProcessBuffer.water(l, p) == 750
                    && EnergyBuffer.storedJ(l, source, l.getBlockState(source)) == 0,
                    "a bent two-roller line draws 32 pipes from 4 sand, 1 calcite, 4 strips, 750 mB and 24 kJ");
            t.setBlock(roller.above(), Blocks.AIR);
            t.assertTrue(EnergyBuffer.storeJ(l, p, state, 24000), "preheat second melt");
        });
        t.runAtTickTime(200, () -> {
            t.assertTrue(outlet.countItem(FLUID_PIPE_ITEM.get()) == 32 && outlet.countItem(SILICA_PLATE.get()) == 8
                    && ProcessBuffer.water(l, p) == 0 && feeder.isEmpty() && flux.isEmpty(),
                    "removing one head changes the next pour back to substrates without producing extra pipes");
            t.succeed();
        });
    }

    private static LoomPart lane(int id, Kind kind, int y) {
        return new LoomPart(id, kind, 8, y, 8, E | W, 0, 63, 63, true);
    }

    private static LoomPart valve(int id, boolean forward) {
        return new LoomPart(id, Kind.STEAM, 8, 3, 8, E | W, 0, forward ? W : E, forward ? E : W, true);
    }

    private static void fit(GameTestHelper t, BlockPos pos, LoomPart... parts) {
        t.assertTrue(Conduits.set(t.getLevel(), t.absolutePos(pos), List.of(parts), false), "layout at " + pos);
    }

    private static int fill(PipeTap tap, boolean lava, int amount, boolean pay) {
        try (var tx = Transaction.openRoot()) {
            int pushed = tap.insert(0, FluidResource.of(lava ? Fluids.LAVA : Fluids.WATER), amount, tx);
            if (pay) tx.commit();
            return pushed;
        }
    }

    private static void dual(GameTestHelper t) {
        var level = t.getLevel();
        var machine = t.absolutePos(B);
        t.setBlock(B, ROCK_CONDENSER.get());
        var state = level.getBlockState(machine);
        t.assertTrue(MachinePorts.resolve(level, machine, state).with(WATER, WEST).with(MEDIUM, WEST)
                .write(level, machine, state), "water and hot core on one face");
        for (int i = 1; i <= 4; i++)
            fit(t, A.east(i), lane(100 + i, Kind.WATER, 3), lane(20 + i, Kind.CABLE, 13), lane(30 + i, Kind.WATER, 8));
        var edge = t.absolutePos(A.east());
        var cold = new PipeTap(level, edge, null, 31);
        var hot = new PipeTap(level, edge, null, 101);
        var c = Conduits.get(level, edge);
        t.assertTrue(fill(cold, true, 250, true) == 0 && fill(hot, false, 250, true) == 0, "reject wrong medium");
        t.assertTrue(fill(hot, true, 420, false) == 420 && fill(cold, false, 240, false) == 240, "quote");
        t.assertTrue(ProcessBuffer.water(level, machine) == 0 && ProcessBuffer.lava(level, machine) == 0
                && c.receipt(0).value() == 0 && c.receipt(2).value() == 0, "quotes never move liquid");
        t.assertTrue(fill(cold, false, 125, true) == 125 && fill(hot, true, 500, true) == 500, "two chambers");
        t.assertTrue(c.receipt(0).value() == -500 && c.receipt(2).value() == 125 && c.receipt(1).value() == 0,
                "each local id has its own signed receipt");
        var tip = machine.west();
        var scan = new ModuleRule.Source(level, tip, level.getBlockState(tip), null, tip::equals);
        var marks = LoomDrawing.read(new ConduitModules().read(scan));
        t.assertTrue(marks.edge(0, EAST) != 0 && marks.edge(2, EAST) != 0
                && marks.edge(0, EAST) != marks.edge(2, EAST), "distinct external sockets in the copied tip");
        fit(t, A.east(2), lane(32, Kind.WATER, 8), lane(22, Kind.CABLE, 13));
        t.assertTrue(fill(cold, false, 125, true) == 125 && fill(hot, true, 500, true) == 0,
                "cut lane cannot steal a mate");
        t.assertTrue(ProcessBuffer.water(level, machine) == 250 && ProcessBuffer.lava(level, machine) == 500,
                "no spill or crossfeed");
        t.succeed();
    }

    private static void lateral(GameTestHelper t) {
        var l=t.getLevel();
        var runner=t.absolutePos(A); var receiver=runner.west(); var foot=A.east(3).south();
        var tank=t.absolutePos(foot.above(2));
        t.setBlock(A,HEAD_RUNNER.get()); t.setBlock(A.west(),STEAM_GENERATOR.get());
        t.setBlock(foot,PENSTOCK.get()); t.setBlock(foot.above(),PENSTOCK.get()); t.setBlock(foot.above(2),SURGE_TANK.get());
        var wheel=l.getBlockState(runner); var boiler=l.getBlockState(receiver);
        t.assertTrue(MachinePorts.resolve(l,runner,wheel).with(WATER,EAST).with(PRODUCT,WEST).write(l,runner,wheel)
                && MachinePorts.resolve(l,receiver,boiler).with(WATER,EAST).write(l,receiver,boiler),"pressure and discharge seats");
        try (var tx=Transaction.openRoot()) {
            t.assertTrue(ProcessBuffer.get(l,tank,false).handler(null,true)
                    .insert(0,FluidResource.of(Fluids.WATER),13000,tx)==13000,"finite head tank");
            tx.commit();
        }
        int n=LoomPart.bit(NORTH),s=LoomPart.bit(SOUTH);
        var check=new LoomPart(51,Kind.WATER,8,8,8,W|s,0,s,W,true);
        fit(t,A.east(),lane(11,Kind.CABLE,3),lane(21,Kind.WATER,8),new LoomPart(31,Kind.WATER,8,13,8,n|s,0,63,63,true));
        fit(t,A.east(2),check);
        fit(t,A.east(2).south(),new LoomPart(61,Kind.WATER,8,8,8,n|E,0,E,n,true));
        t.startSequence().thenExecuteAfter(12,()->{
            t.assertValueEqual(ProcessBuffer.water(l,receiver),500,"one paid stroke across both corners");
            t.assertValueEqual(ProcessBuffer.water(l,tank),12500,"tank charged exactly the delivered volume");
            t.assertTrue(EnergyBuffer.storedJ(l,runner,wheel)>0,"real head recovered at the shaft");
            var rack=Conduits.get(l,runner.east());
            t.assertTrue(rack.receipt(1).value()==500 && rack.receipt(2).value()==0,"crossing remains dry");
            fit(t,A.east(2),new LoomPart(51,Kind.WATER,8,8,8,W|s,0,W,s,true));
        }).thenExecuteAfter(22,()->{
            t.assertValueEqual(ProcessBuffer.water(l,receiver),500,"backwards check valve holds pressure");
            fit(t,A.east(2),check);
        }).thenExecuteAfter(22,()->{
            t.assertTrue(ProcessBuffer.water(l,receiver)>500,"reconnected wheel resumes");
        }).thenSucceed();
    }

    private static void quay(GameTestHelper t) {
        var l=t.getLevel(); var p=t.absolutePos(A);
        CondensingWorks.build(l,p);
        var tip=p.east(2); var lanes=Conduits.at(l,tip);
        t.assertTrue(LoomContact.role(l,tip,lanes,lanes.get(1),SOUTH,l.getBlockState(tip.south()))==1,
                "the electrolysis medium hose is cold water, not a lava socket");
        t.succeedWhen(() -> {
            var state=CondensingWorks.read(l,p);
            t.assertTrue(state.produced(),state.toString());
        });
    }

    private static void bank(GameTestHelper t) {
        var level = t.getLevel();
        var section = A.east(2);
        var root = section.south(2);
        var out = section.east();
        var in = section.west();
        var tank = t.absolutePos(root);
        var outlet = t.absolutePos(out);
        var inlet = t.absolutePos(in);
        var port = CISTERN_VALVE.get().defaultBlockState();
        t.setBlock(root, SURGE_TANK.get());
        t.setBlock(root.north(), CISTERN.get());
        t.setBlock(section, CISTERN.get());
        t.setBlock(in, port.setValue(CisternValveBlock.FACING, WEST));
        t.setBlock(out, port.setValue(CisternValveBlock.FACING, EAST).setValue(CisternValveBlock.OUTLET, true));
        fit(t, A, lane(2, Kind.CABLE, 3), lane(9, Kind.WATER, 8));
        fit(t, out.east(), lane(17, Kind.CABLE, 3), lane(6, Kind.WATER, 8));
        var source = new PipeTap(level, inlet.west(), null, 9);
        var target = new PipeTap(level, outlet.east(), null, 6);
        t.assertTrue(fill(source, false, 2000, false) == 2000 && target.getAmountAsLong(0) == 0,
                "quoting a remote fill must not start the compensator");
        t.assertTrue(fill(source, false, 2000, true) == 2000 && ProcessBuffer.water(level, tank) == 2000
                && ProcessBuffer.water(level, t.absolutePos(section)) == 0, "only the service tank receives the stroke");
        t.assertTrue(fill(target, false, 250, true) == 0 && source.getAmountAsLong(0) == 0
                && fill(new PipeTap(level, inlet, UP), false, 125, true) == 0, "wrong direction or side");
        var release = FluidLine.tapped(level, outlet.east(), 6, true);
        var receive = FluidLine.tapped(level, inlet.west(), 9, false);
        t.assertTrue(release.available() == 2000 && release.passTo(receive, 125) == 0,
                "pumping back into the same bank through a different wall is a short");
        try (var tx = Transaction.openRoot()) {
            t.assertTrue(target.extract(0, FluidResource.of(Fluids.WATER), 750, tx) == 750, "actual valve draw");
            tx.commit();
        }
        t.assertTrue(ProcessBuffer.water(level, tank) == 1250, "water is not duplicated in the manifold");
        t.setBlock(out.above(), Blocks.REDSTONE_BLOCK);
        t.assertTrue(target.getAmountAsLong(0) == 0, "redstone locks an individual valve");
        t.setBlock(out.above(), Blocks.AIR);
        t.assertTrue(target.getAmountAsLong(0) == 1250, "same capability reopens");
        t.setBlock(section.north(), SURGE_TANK.get());
        t.assertTrue(target.getAmountAsLong(0) == 0 && receive.supply(250, null) == 0,
                "multiple controllers: suspend fresh scans and already quoted transfers");
        t.setBlock(section.north(), Blocks.AIR);
        t.setBlock(root.north(), Blocks.AIR);
        t.assertTrue(fill(source, false, 500, true) == 0 && target.getAmountAsLong(0) == 0
                && ProcessBuffer.water(level, tank) == 1250, "a detached wall cannot reach the old controller");
        t.setBlock(section, Blocks.AIR);
        t.assertTrue(level.getBlockState(inlet).isAir() && level.getBlockState(outlet).isAir(),
                "no unsupported wall ports");
        t.succeed();
    }

    private static void steam(GameTestHelper t) {
        var level = t.getLevel();
        var target = t.absolutePos(B);
        t.setBlock(A, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, EAST)
                .setValue(SteamGeneratorBlock.CHARGE, 7));
        t.setBlock(B, IMPULSE_TURBINE.get().defaultBlockState().setValue(ImpulseTurbineBlock.FACING, EAST));
        for (int i = 1; i <= 4; i++) fit(t, A.east(i), lane(9, Kind.WATER, 8), valve(i, i != 2));
        t.assertTrue(SteamMain.select(level, target, WEST).take(level, true) == 0, "wrong valve direction");
        fit(t, A.east(2), valve(2, true), lane(9, Kind.WATER, 8));
        var supply = SteamMain.select(level, target, WEST);
        int quote = supply.take(level, false);
        t.assertBlockProperty(A, SteamGeneratorBlock.CHARGE, 7);
        int paid = supply.take(level, true);
        t.assertTrue(paid > 0 && paid == quote && supply.take(level, true) == 0, "one paid stroke");
        t.assertBlockProperty(A, SteamGeneratorBlock.CHARGE, 6);
        var network = LoomHydraulics.read(level, t.absolutePos(A.east()), 1);
        t.assertTrue(network.sources() == 1 && network.users() == 1 && network.length() == 4, "read both directions");
        for (int i = 1; i <= 4; i++) {
            var c = Conduits.get(level, t.absolutePos(A.east(i)));
            int slot = c.parts().getFirst().kind() == Kind.STEAM ? 0 : 1;
            var r = c.receipt(slot);
            t.assertTrue(r.value() == paid && r.in() == W && r.out() == E && c.receipt(1 - slot).value() == 0,
                    "steam direction at span " + i);
        }
        t.succeed();
    }

    private static BarrelBlockEntity bin(GameTestHelper t, BlockPos p) {
        t.setBlock(p, Blocks.BARREL);
        return t.getBlockEntity(p, BarrelBlockEntity.class);
    }

    private static void electrolysis(GameTestHelper t) {
        var level = t.getLevel();
        t.setBlock(A, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, EAST));
        bin(t, A.above()).setItem(0, new ItemStack(Items.COAL));
        bin(t, A.west()).setItem(0, new ItemStack(Items.WATER_BUCKET));
        bin(t, B.south()).setItem(0, new ItemStack(Items.COPPER_INGOT));
        bin(t, B.above()).setItem(0, new ItemStack(Items.AMETHYST_SHARD));
        var chips = bin(t, B.north());
        var offcuts = bin(t, B.east());
        t.setBlock(B, ELECTROLYSIS_CELL.get());
        var cell = t.absolutePos(B);
        var state = level.getBlockState(cell);
        t.assertTrue(MachinePorts.resolve(level, cell, state).with(MEDIUM, WEST).with(MachinePorts.Role.POWER, WEST)
                .write(level, cell, state), "share a face");
        for (int i = 1; i <= 4; i++) fit(t, A.east(i), lane(100 + i, Kind.CABLE, 8), lane(i, Kind.WATER, 3));
        var tap = new PipeTap(level, t.absolutePos(A.east()), WEST);
        t.assertTrue(fill(tap, false, 250, true) == 250, "one batch");
        t.startSequence().thenExecuteAfter(92, () -> {
            t.assertValueEqual(chips.countItem(ETCHED_CRYSTAL.get()), 1, "etched crystal");
            t.assertValueEqual(offcuts.countItem(Items.COPPER_NUGGET), 1, "copper");
            t.assertValueEqual(ProcessBuffer.water(level, cell), 0, "spent water");
        }).thenSucceed();
    }

    private static void pump(GameTestHelper t) {
        var level = t.getLevel();
        var pos = t.absolutePos(A);
        var lift = pos.east();
        var src = pos.north();
        var dest = pos.south();
        t.setBlock(A.east(), RELAY_PUMP.get());
        t.setBlock(A.north(), SURGE_TANK.get());
        t.setBlock(A.south(), SURGE_TANK.get());
        var shell = level.getBlockState(lift);
        t.assertTrue(MachinePorts.resolve(level, lift, shell).with(WATER, WEST).with(PRODUCT, WEST)
                .write(level, lift, shell), "pump ports");
        for (var tank : List.of(src, dest)) {
            var state = level.getBlockState(tank);
            t.assertTrue(MachinePorts.resolve(level, tank, state).with(WATER, tank == src ? SOUTH : NORTH)
                    .write(level, tank, state), "reservoir ports");
        }
        int n = LoomPart.bit(NORTH), s = LoomPart.bit(SOUTH);
        var take = new LoomPart(10, Kind.WATER, 8, 3, 8, E | n, 0, n, E, true);
        var send = new LoomPart(9, Kind.WATER, 8, 8, 8, E | s, 0, E, s, true);
        fit(t, A, take, send);
        try (var tx = Transaction.openRoot()) {
            var tap = level.getCapability(Capabilities.Fluid.BLOCK, src, SOUTH);
            t.assertTrue(tap != null && tap.insert(0, FluidResource.of(Fluids.WATER), 2200, tx) == 2200, "prime");
            tx.commit();
        }
        var state = level.getBlockState(lift);
        t.assertTrue(EnergyBuffer.storeJ(level, lift, state, 1000), "credit");
        var result = RelayPumpBlock.cycle(level, lift, state, true);
        int moved = ProcessBuffer.water(level, dest);
        int left = EnergyBuffer.storedJ(level, lift, level.getBlockState(lift));
        t.assertTrue(result == RelayPumpBlock.Phase.FLOW && moved > 0
                && ProcessBuffer.water(level, src) + moved == 2200 && left == 1000 - moved * RelayGear.J_PER_MB,
                "conservation of water and work");
        fit(t, A, send);
        t.assertTrue(RelayPumpBlock.cycle(level, lift, level.getBlockState(lift), true) == RelayPumpBlock.Phase.RETURN
                && ProcessBuffer.water(level, dest) == moved, "lone hose is not a loop");
        t.succeed();
    }

    private static void grate(GameTestHelper t) {
        var level = t.getLevel();
        var pos = t.absolutePos(A);
        var plate = SERVICE_DECK.get().defaultBlockState().setValue(ServiceDeckBlock.AXIS, Axis.X);
        t.setBlock(A, plate);
        var parts = List.of(lane(4, Kind.WATER, 3), valve(12, true).move(8, 8, 8));
        t.assertTrue(!Conduits.set(level, pos, List.of(lane(1, Kind.CABLE, 13)), true), "overlapping lid");
        t.assertTrue(level.getBlockState(pos) == plate && Conduits.set(level, pos, parts, true), "two low fittings");
        var state = level.getBlockState(pos);
        var rule = new ConduitModules();
        var shell = rule.shell(state);
        var note = rule.read(new ModuleRule.Source(level, pos, state, null, pos::equals));
        t.assertTrue(rule.material(shell, note) == SERVICE_DECK_ITEM.get() && rule.extras(shell, note).size() == 2,
                "two lines and one grating");
        t.assertTrue(ConduitBlock.standalone(shell.rotate(Rotation.CLOCKWISE_90)).getValue(ServiceDeckBlock.AXIS)
                == Axis.Z, "rotation preserves stringer direction");
        var contents = level.getBlockEntity(pos).saveWithFullMetadata(level.registryAccess());
        var restored = (ConduitEntity) BlockEntity.loadStatic(pos, state, contents, level.registryAccess());
        t.assertTrue(restored.conduits().parts().equals(parts), "ids, offsets and check valves survive storage");
        t.setBlock(A.above(), Blocks.RAIL);
        t.assertTrue(Conduits.set(level, pos, List.of(), true) && level.getBlockState(pos) == plate
                && level.getBlockState(pos.above()).is(Blocks.RAIL), "last line out leaves the aligned rail support");
        t.succeed();
    }


    private static void gauges(GameTestHelper t) {
        var level = t.getLevel();
        var target = t.absolutePos(B);
        t.setBlock(B, ROCK_CONDENSER.get());
        var state = level.getBlockState(target);
        t.assertTrue(MachinePorts.resolve(level, target, state).with(WATER, WEST).with(MEDIUM, WEST)
                .write(level, target, state), "dual intake");
        for (int i = 1; i <= 4; i++)
            fit(t, A.east(i), lane(100+i, Kind.WATER, 3), lane(20+i, Kind.CABLE, 13), lane(30+i, Kind.WATER, 8));
        var root = t.absolutePos(A.east());
        var station = A.east(2);
        var seat = t.absolutePos(station);
        var counter = DOSE_METER.get().defaultBlockState();
        t.setBlock(station.below(), counter.setValue(DoseMeterBlock.FACING, UP));
        t.setBlock(station.south(), counter.setValue(DoseMeterBlock.FACING, NORTH));
        t.setBlock(station.north(), MAKEUP_VALVE.get().defaultBlockState()
                .setValue(MakeupValveBlock.FACING, SOUTH).setValue(MakeupValveBlock.MARK, 3));
        // Visual contact geometry is intentionally cached for the current tick.
        t.runAfterDelay(1, () -> {
            var a = (DoseMeter) level.getBlockEntity(seat.south());
            var b = (DoseMeter) level.getBlockEntity(seat.below());
            var tank = new PipeTap(level, root, null, 31);
            var melt = new PipeTap(level, root, null, 101);
            t.assertTrue(Conduits.get(level, seat).geometry().gauges() == 5, "two independent gauge rings");
            t.assertTrue(FluidLine.tapped(level, root, 31, false).mark() == 3
                    && FluidLine.tapped(level, root, 101, false).mark() == 4, "headroom is local to one lane");
            t.assertTrue(fill(tank, false, 125, false) == 125 && fill(melt, true, 500, false) == 500
                    && a.total(false) == 0 && b.total(true) == 0, "simulation does not turn a counter");
            t.assertTrue(fill(tank, false, 125, true) == 125 && fill(melt, true, 500, true) == 500, "both paid");
            t.assertTrue(a.total(false) == 125 && a.total(true) == 0 && b.total(false) == 0 && b.total(true) == 500,
                    "no crossed readings");
            t.setBlock(station.below(), net.minecraft.world.level.block.Blocks.AIR);
            t.assertTrue(fill(melt, true, 100, true) == 100 && a.total(true) == 0, "no stray heat");
            t.runAfterDelay(2, () -> {
                t.assertTrue(Conduits.get(level, seat).geometry().gauges() == 4, "remove only the hot clip");
                t.succeed();
            });
        });
    }


    private static void balance(GameTestHelper t) {
        var level = t.getLevel();
        var left = A.west().north();
        var right = B.east().south();
        t.setBlock(left, SURGE_TANK.get());
        t.setBlock(right, SURGE_TANK.get());
        t.setBlock(A.west(), CISTERN.get());
        t.setBlock(B.east(), CISTERN.get());
        var valve = CISTERN_VALVE.get().defaultBlockState();
        t.setBlock(A, valve.setValue(CisternValveBlock.FACING, EAST).setValue(CisternValveBlock.OUTLET, true));
        t.setBlock(B, valve.setValue(CisternValveBlock.FACING, WEST));
        var source = t.absolutePos(left);
        var dest = t.absolutePos(right);
        t.setBlock(left.north(), valve.setValue(CisternValveBlock.FACING, NORTH));
        t.assertTrue(fill(new PipeTap(level, source.north(), NORTH), false, 8000, true) == 8000, "prime high side");
        for (int i = 1; i <= 4; i++)
            fit(t, A.east(i), lane(10+i, Kind.WATER, 8), lane(70+i, Kind.WATER, 3));
        var clip = A.east(2).north();
        var head = t.absolutePos(clip);
        var control = EQUALIZING_VALVE.get().defaultBlockState().setValue(EqualizingValveBlock.FACING, SOUTH);
        t.setBlock(clip, control);
        t.setBlock(A.east(3).below(), control.setValue(EqualizingValveBlock.FACING, UP));
        t.assertTrue(EqualizingValveBlock.pulse(level, head, control) == EqualizingValveBlock.Mode.LIMIT
                && ProcessBuffer.water(level, source) == 8000 && ProcessBuffer.water(level, dest) == 0,
                "a side tap never drains the lower half of a service tank");
        t.assertTrue(fill(new PipeTap(level, source.north(), NORTH), false, 1000, true) == 1000, "raise water level");
        var mode = EqualizingValveBlock.pulse(level, head, control);
        t.assertTrue(mode == EqualizingValveBlock.Mode.EAST
                && ProcessBuffer.water(level, source) == 8500 && ProcessBuffer.water(level, dest) == 500,
                "separate controllers, one paid balance stroke across the outer valves: " + mode);
        var rack = Conduits.get(level, head.south());
        t.assertTrue(rack.receipt(0).value() == 500 && rack.receipt(1).value() == 0, "use the exact hose");
        fit(t, A.east(3), new LoomPart(13, Kind.WATER, 8,8,8, E|W,0,E,W,true), lane(73,Kind.WATER,3));
        t.assertTrue(EqualizingValveBlock.pulse(level, head, control) == EqualizingValveBlock.Mode.PAUSED
                && ProcessBuffer.water(level, source) == 8500 && ProcessBuffer.water(level, dest) == 500,
                "no balance stroke against a one-way valve");
        t.succeed();
    }

    private static void flash(GameTestHelper t) {
        var level = t.getLevel();
        var generator = t.absolutePos(A);
        var bank = t.absolutePos(B);
        t.setBlock(A, STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, EAST));
        var coal = bin(t, A.above());
        coal.setItem(0, new ItemStack(Items.COAL, 2));
        t.setBlock(B, SURGE_TANK.get());
        var shell = level.getBlockState(generator);
        var tank = level.getBlockState(bank);
        t.assertTrue(MachinePorts.resolve(level, generator, shell).with(POWER_OUT, EAST)
                .with(WATER, EAST).with(PRODUCT, EAST).with(COOLING, SOUTH).write(level, generator, shell)
                && MachinePorts.resolve(level, bank, tank).with(WATER, WEST).write(level, bank, tank), "return socket");
        for (int i = 1; i <= 2; i++)
            t.setBlock(A.south(i), FIN_BANK.get().defaultBlockState().setValue(FinBankBlock.FACING, NORTH));
        for (int i = 1; i <= 4; i++)
            fit(t, A.east(i), lane(71, Kind.CABLE, 3),
                    new LoomPart(21, Kind.WATER, 8, 8, 8, E|W, 0, W, E, true),
                    new LoomPart(51, Kind.WATER, 8, 13, 8, E|W, 0, E, W, true));
        var first = generator.east();
        var unit = ProcessBuffer.get(level, generator, false);
        var c = Conduits.get(level, first);
        t.assertTrue(fill(new PipeTap(level, first, null, 51), false, 1000, true) == 1000
                && ProcessBuffer.water(level, generator) == 1000, "outer bore fills the boiler");
        t.assertTrue(SteamGeneratorBlock.canDraw(level, generator, EAST) && ProcessBuffer.water(level, bank) == 0
                && coal.countItem(Items.COAL) == 2 && c.receipt(1).value() == 0 && c.receipt(2).value() == 1000, "only the paid feed stroke is recorded before maintenance");
        var feed = Conduits.find(level,first,51);
        t.assertTrue(Conduits.set(level,first,Conduits.substitute(c.parts(),51,feed.withSides(E)),false)
                && LoomHydraulics.port(level,first,Conduits.find(level,first,21),WEST,shell) == PRODUCT,
                "closing the supply does not turn the remaining drain into a fill nipple");
        t.assertTrue(SteamGeneratorBlock.draw(level, generator, EAST), "an already filled boiler still returns this charge");
        t.assertTrue(ProcessBuffer.water(level, bank) == 500 && ProcessBuffer.water(level, generator) == 0
                && c.receipt(1).value() == 500 && c.receipt(2).value() == 0 && c.receipt(0).value() == 0
                && unit.condensate(level.getGameTime()) == 500 && coal.countItem(Items.COAL) == 1,
                "one wet charge returns half a bucket through the center bore");
        t.startSequence().thenExecuteAfter(SteamGeneratorBlock.INTERVAL + 1, () -> {
            t.assertTrue(SteamGeneratorBlock.draw(level, generator, EAST) && ProcessBuffer.water(level, bank) == 500
                    && coal.countItem(Items.COAL) == 1, "stored stroke cannot return the same charge twice");
            var bidir = new LoomPart(51,Kind.WATER,8,13,8,E|W,0,63,63,true);
            fit(t,A.east(),new LoomPart(21,Kind.WATER,8,8,8,E|W,0,63,63,true),bidir);
            t.assertTrue(Conduits.set(level,first,List.of(bidir),false), "take out only the fill pipe");
            var kept = Conduits.find(level,first,51);
            t.assertTrue(kept.accepts(WEST) && !kept.sends(WEST) && kept.sends(EAST)
                    && LoomHydraulics.port(level,first,kept,WEST,shell) == PRODUCT,
                    "the surviving automatic return keeps its seat, not a valve on the far end");
        }).thenSucceed();
    }

    private HydraulicLoomTests() {}
}
