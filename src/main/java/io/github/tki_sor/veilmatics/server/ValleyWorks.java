package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.ValleyTerrain.*;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.valley.MirrorWing;
import io.github.tki_sor.veilmatics.server.valley.RainWing;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.LevelData;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/// One authoring pass in a new, explicitly selected valley. This is a construction plan,
/// not a simulation: after handover, only normal machine, logistics and weather ticks run.
public final class ValleyWorks {
    public static final BlockPos BASE = new BlockPos(0, DATUM, 0);
    public static final BlockPos LOW = BASE.offset(QUAY, 2 - RISE, ROPE);
    public static final BlockPos HIGH = BASE.offset(HEAD, 2, ROPE);
    public static final BlockPos INPUT = LOW.west();
    private static final BlockPos QUAY_BOILER = BASE.offset(-35, 1 - RISE, -9);
    private static final BlockPos MILL_BOILER = BASE.offset(13, 1, -2);
    private static final BlockPos EAST_BOILER = BASE.offset(24, 1, -3);
    public static final BlockPos SECOND_FEED = BASE.offset(35, 1, 2);
    public static final BlockPos RECEIVER = HIGH.below();
    public static final BlockPos PRESS = BASE.offset(6, 1, ROPE);
    public static final BlockPos LOCATOR = BASE.offset(15, 1, ROPE);
    public static final BlockPos CRANE = BASE.offset(17, 3, ROPE);
    public static final BlockPos OUTPUT = CRANE.south(11).below(2);

    private ValleyWorks() {}

    /// A terrain ticket is not a live block entity. In particular the boiler on
    /// the low bank is in chunk -3, while its rope terminal is in chunk -2.
    /// Use the exact, non-loading lookup used by ProcessBuffer.Port.usable
    /// before the first write; do not keep the works loaded after arrival.
    static boolean ready(ServerLevel level) {
        if (!FreightBay.online(level, LOW) || !FreightBay.online(level, HIGH)
                || !FreightBay.online(level, QUAY_BOILER) || !FreightBay.online(level, MILL_BOILER)
                || !FreightBay.online(level, EAST_BOILER) || !FreightBay.online(level, SECOND_FEED)
                || !FreightBay.online(level, LOCATOR) || !FreightBay.online(level, CRANE)
                || !RainWing.ready(level, BASE)) return false;
        for (int x = -3; x <= 2; x++) for (int z = -2; z <= 2; z++)
            if (level.getChunkSource().getChunkNow(x, z) == null) return false;
        return true;
    }

    static boolean welcome(ServerPlayer player) {
        var level = player.level();
        if (!(level.getChunkSource().getGenerator() instanceof ValleyGenerator)
                || !ready(level) || !ValleyBuildings.clear(level)) return false;
        ValleyBuildings.build(level);
        MirrorWing.place(level, BASE);
        RainWing.place(level, BASE);
        crossing(level);
        mill(level);
        feed(level);
        spareBay(level);
        stores(level);
        outfit(player);
        return true;
    }

    private static void crossing(ServerLevel level) {
        // The drive is on the low bank. Nothing in the sample line is
        // powered across the valley or paid for by an invisible controller.
        steam(level, QUAY_BOILER, NORTH);
        for (int x = -34; x <= QUAY; x++) wire(level, BASE.offset(x, 1 - RISE, -9));
        for (int z = -9; z < ROPE; z++) wire(level, BASE.offset(QUAY, 2 - RISE, z));

        crate(level, LOW.below(), SOUTH);
        crate(level, INPUT, WEST);
        crate(level, RECEIVER, EAST);
        var station = ROPEWAY_STATION.get().defaultBlockState();
        level.setBlockAndUpdate(LOW, station.setValue(RopewayStationBlock.FACING, EAST));
        level.setBlockAndUpdate(HIGH, station.setValue(RopewayStationBlock.FACING, WEST));
        if (!(level.getBlockEntity(LOW) instanceof RopewayStationEntity source)
                || !(level.getBlockEntity(HIGH) instanceof RopewayStationEntity target)
                || source.link(level, target) != RopewayStationEntity.State.READY)
            throw new IllegalStateException("Invalid ropeway on the surveyed span");
    }

    private static void mill(ServerLevel level) {
        for (int x = 0; x <= 13; x++) if (x != 6)
            level.setBlockAndUpdate(BASE.offset(x, 1, ROPE),
                    BELT.get().defaultBlockState().setValue(TransportBlock.FACING, EAST));
        level.setBlockAndUpdate(PRESS, MECHANICAL_PRESS.get().defaultBlockState().setValue(MechanicalPressBlock.FACING, EAST));
        var shaft = SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z);
        level.setBlockAndUpdate(PRESS.south(), shaft);
        level.setBlockAndUpdate(PRESS.south(2), shaft);
        level.setBlockAndUpdate(PRESS.south(3), ELECTRIC_MOTOR.get().defaultBlockState().setValue(ElectricMotorBlock.FACING, NORTH));
        FittingWing.place(level, LOCATOR, 16, true);

        // Clear one full cell below the track. The second ground line can
        // terminate beneath the carrier without entering its live sweep.
        crate(level, OUTPUT, EAST);
        level.setBlockAndUpdate(CRANE, BRIDGE_CRANE.get().defaultBlockState().setValue(BridgeCraneBlock.FACING, SOUTH));
        for (int i = 1; i <= 11; i++) {
            var rail = CRANE_RAIL.get().defaultBlockState()
                    .setValue(CraneRailBlock.AXIS, Direction.Axis.Z)
                    .setValue(CraneRailBlock.LOW, false).setValue(CraneRailBlock.HIGH, i == 11);
            var at = CRANE.south(i);
            level.setBlockAndUpdate(at, Block.updateFromNeighbourShapes(rail, level, at));
        }
    }

    private static void feed(ServerLevel level) {
        // One common, visible 8 kW boiler. Longest cable is 15 segments,
        // via the inspection trench and the exposed crane riser.
        steam(level, MILL_BOILER, WEST);
        for (int x = 6; x <= 18; x++) wire(level, BASE.offset(x, -1, -2));
        wire(level, BASE.offset(14, 1, -2));
        for (int x : new int[] {6, 15}) {
            wire(level, BASE.offset(x, 0, -2));
            wire(level, BASE.offset(x, 1, -2));
        }
        for (int z = -3; z >= ROPE; z--) {
            wire(level, BASE.offset(15, -1, z));
            wire(level, BASE.offset(18, -1, z));
        }
        for (int y = 0; y <= 3; y++) wire(level, BASE.offset(18, y, ROPE));
        for (int z = -1; z <= 2; z++) wire(level, BASE.offset(15, -1, z));
        for (int x = 14; x <= 16; x++) wire(level, BASE.offset(x, 0, 2));

        // An isolated bus from the solar store awaits the second motor.
        for (int z = 12; z >= 6; z--) wire(level, BASE.offset(5, -1, z));
        for (int y = -1; y <= 1; y++) wire(level, BASE.offset(6, y, 6));
    }

    /// The empty pad takes either a parallel copy down the hill or a
    /// half-turn from the east. Only the common, high crane is installed:
    /// no products, patterns, equipment or progress come free with the bay.
    private static void spareBay(ServerLevel level) {
        level.setBlockAndUpdate(CRANE.south(8).above(), CRANE_STOP.get().defaultBlockState()
                .setValue(CraneStopBlock.AXIS, Direction.Axis.Z).setValue(CraneStopBlock.SOURCE, true));
        crate(level, SECOND_FEED, WEST);
        steam(level, EAST_BOILER, WEST);
        // Independent feeder, not a backfeed into the first mill. 16 cable
        // cells from the terminal to the farthest berth under the jib.
        for (int x = 25; x <= 28; x++) wire(level, BASE.offset(x, 1, -3));
        level.setBlockAndUpdate(BASE.offset(28, 1, -2), POWER_DISCONNECT.get().defaultBlockState()
                .setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
        for (int y = 0; y >= -1; y--) wire(level, BASE.offset(25, y, -3));
        for (int x = 24; x >= 20; x--) wire(level, BASE.offset(x, -1, -3));
        for (int z = -2; z <= 2; z++) wire(level, BASE.offset(20, -1, z));
        for (int x = 20; x >= 18; x--) wire(level, BASE.offset(x, 0, 2));
    }

    private static void wire(ServerLevel level, BlockPos pos) {
        var wire = POWER_CABLE.get().defaultBlockState();
        level.setBlockAndUpdate(pos, PowerCableBlock.connections(level, pos, wire, Set.of()));
    }

    /// A small closed loop with a real retained water charge, one
    /// etched return plate and a finite supply of ordinary fuel.
    private static void steam(ServerLevel level, BlockPos pos, Direction fuel) {
        var body = STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING, EAST);
        level.setBlockAndUpdate(pos, body);
        var water = fuel == WEST ? SOUTH : WEST;
        if (!MachinePorts.resolve(level, pos, body).with(Role.FUEL, fuel).with(Role.COOLING, DOWN)
                .with(Role.WATER, water).with(Role.POWER_OUT, EAST).write(level, pos, body))
            throw new IllegalStateException("Invalid generating set at " + pos);
        level.setBlockAndUpdate(pos.below(), Blocks.WATER.defaultBlockState());
        crate(level, pos.relative(fuel), SOUTH, new ItemStack(Items.COAL, 16), new ItemStack(ETCHED_CRYSTAL.get()));
        var inlet = level.getCapability(Capabilities.Fluid.BLOCK, pos, water);
        try (var tx = Transaction.openRoot()) {
            if (inlet == null || inlet.insert(0, FluidResource.of(Fluids.WATER), 1000, tx) != 1000)
                throw new IllegalStateException("Cannot prime boiler at " + pos);
            tx.commit();
        }
    }

    private static void stores(ServerLevel level) {
        crate(level, BASE.offset(22, 1, -2), WEST, new ItemStack(Items.COPPER_INGOT, 32), new ItemStack(SHAFT_ITEM.get(), 16));
        crate(level, BASE.offset(22, 1, -3), WEST, new ItemStack(Items.COAL, 32), new ItemStack(Items.IRON_INGOT, 32));
    }

    private static void crate(ServerLevel level, BlockPos pos, Direction face, ItemStack... stock) {
        level.setBlockAndUpdate(pos, WORKS_CRATE.get().defaultBlockState().setValue(BarrelBlock.FACING, face));
        if (!(level.getBlockEntity(pos) instanceof Container box)) throw new IllegalStateException("No crate at " + pos);
        for (int i = 0; i < stock.length; i++) box.setItem(i, stock[i]);
        box.setChanged();
    }

    private static void outfit(ServerPlayer player) {
        var inv = player.getInventory();
        inv.setSelectedSlot(0);
        inv.add(new ItemStack(Items.IRON_INGOT, 32));
        inv.add(new ItemStack(POWER_PROBE.get()));
        inv.add(new ItemStack(BELT_ITEM.get(), 32));
        inv.add(new ItemStack(POWER_CABLE_ITEM.get(), 16));
        inv.add(new ItemStack(MECHANICAL_PRESS_ITEM.get()));
        inv.add(new ItemStack(ELECTRIC_MOTOR_ITEM.get()));
        inv.add(new ItemStack(SHAFT_ITEM.get(), 18));
        inv.add(new ItemStack(Items.COPPER_INGOT, 32));
        inv.add(new ItemStack(WORKS_CRATE_ITEM.get(), 3));
        inv.add(new ItemStack(PICKER_ARM_ITEM.get()));
        inv.add(new ItemStack(LOCATOR_TABLE_ITEM.get()));
        inv.add(new ItemStack(JIG_TABLE_ITEM.get()));
        inv.add(new ItemStack(WEIGH_PAN_ITEM.get()));
        inv.add(new ItemStack(Items.COMPARATOR));
        inv.add(new ItemStack(SPUR_ARM_ITEM.get()));
        var start = ValleyGenerator.START;
        player.setRespawnPosition(new ServerPlayer.RespawnConfig(
                LevelData.RespawnData.of(player.level().dimension(), start, -119, 16), true), false);
        player.teleportTo(player.level(), start.getX() + .5, start.getY(), start.getZ() + .5, Set.of(), -119, 16, true);
        player.sendOverlayMessage(Component.translatable("demo.veilmatics.valley.dock",
                Component.keybind("key.veilmatics.fieldbook")));
    }
}
