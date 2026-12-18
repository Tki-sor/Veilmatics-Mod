package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Factory settings viewed from the north. No side is reserved and several
/// functions may share a fitting; only a missing machine role is invalid.
public enum PortStencil {
    STEAM("steam_generator", port(FUEL,UP), port(WATER,SOUTH), port(COOLING,DOWN), port(POWER_OUT,NORTH),
            port(PRODUCT,SOUTH)),
    ELECTROLYSIS("electrolysis_cell", port(FEED,SOUTH), port(REAGENT,UP), port(MEDIUM,DOWN), port(POWER,WEST),
            port(PRODUCT,NORTH), port(BYPRODUCT,EAST)),
    PUMP("river_pump", port(FEED,SOUTH), port(PRODUCT,NORTH), port(MEDIUM,DOWN), port(SHAFT,WEST), port(POWER,EAST)),
    CONDENSER("rock_condenser", port(PRODUCT,NORTH), port(POWER,SOUTH), port(WATER,WEST), port(MEDIUM,EAST)),
    FURNACE("alloy_furnace", port(FEED,SOUTH), port(PRODUCT,NORTH), port(FUEL,UP), port(COOLING,DOWN),
            port(WATER,EAST), port(POWER,WEST)),
    TANK("surge_tank", port(WATER,DOWN)),
    INCOMING("incoming_feeder",port(POWER,NORTH)),
    SWITCHBOARD("switchboard",port(POWER,NORTH)),
    OUTGOING("outgoing_feeder",port(POWER_OUT,NORTH)),
    WIND_FOOT("wind_foot", port(POWER_OUT,NORTH)),
    INERTIA("inertia_spindle",port(POWER,DOWN)),
    SAIL_HUB("sail_bearing",port(POWER_OUT,NORTH)),
    RIDGE("ridge_turbine", port(POWER_OUT,NORTH)),
    ACCUMULATOR("power_accumulator", port(POWER_OUT,NORTH), port(POWER,SOUTH)),
    MOON("moon_cell_generator", port(FUEL,UP), port(CELL,SOUTH), port(POWER_OUT,NORTH)),
    ASSEMBLER("arcane_assembler", port(FEED,SOUTH), port(REAGENT,UP), port(MEDIUM,WEST), port(POWER,WEST),
            port(PRODUCT,NORTH), port(BYPRODUCT,EAST)),
    PRESS("mechanical_press", port(FEED,SOUTH), port(PRODUCT,NORTH)),
    HALL_PRESS_CONTROL("hall_press_control",port(POWER,WEST)),
    HALL_PRESS_BED("hall_press_bed",port(FEED,SOUTH),port(PRODUCT,NORTH)),
    INFUSER("moon_infuser", port(FEED,SOUTH), port(CELL,WEST), port(PRODUCT,NORTH), port(BYPRODUCT,EAST)),
    RELAY("relay_pump", port(WATER,SOUTH), port(PRODUCT,NORTH), port(POWER,EAST)),
    VALVE("shuttle_valve", port(WATER,SOUTH), port(PRODUCT,NORTH), port(BYPRODUCT,EAST)),
    ROLLER("case_roller", port(FEED,SOUTH), port(PRODUCT,NORTH), port(REAGENT,WEST), port(POWER,EAST)),
    GRAVITY("gravity_winch", port(POWER_OUT,NORTH), port(POWER,SOUTH)),
    FOLDWING("foldwing_turbine", port(POWER_OUT,NORTH)),
    LADLE("lava_ladle", port(MEDIUM,SOUTH), port(PRODUCT,NORTH)),
    SOLAR("sunwell", port(POWER_OUT,NORTH), port(WATER,SOUTH)),
    PICKER("picker_arm", port(FEED,SOUTH), port(PRODUCT,NORTH), port(POWER,EAST)),
    JIG("jig_table", port(PRODUCT,NORTH), port(POWER,EAST), port(FEED,SOUTH)),
    THERMO("thermopile", port(POWER_OUT,NORTH), port(WATER,WEST), port(MEDIUM,EAST)),
    RIFFLE("riffle_table", port(FEED,SOUTH), port(PRODUCT,NORTH), port(BYPRODUCT,EAST),
            port(WATER,WEST), port(POWER,DOWN)),
    RUNNER("head_runner", port(WATER,UP), port(PRODUCT,EAST), port(POWER_OUT,NORTH)),
    THROTTLE("impulse_turbine", port(HEAT_IN,SOUTH), port(POWER_OUT,NORTH)),
    SWAGE("swage_mill", port(FEED,SOUTH), port(REAGENT,SOUTH), port(PRODUCT,NORTH),
            port(BYPRODUCT,EAST), port(POWER,DOWN)),
    WEIR("spill_weir", port(WATER,UP), port(PRODUCT,EAST), port(BYPRODUCT,WEST)),
    DRUM("steam_drum", port(HEAT_IN,SOUTH)),
    CRANK("steam_engine", port(HEAT_IN,SOUTH), port(SHAFT,NORTH)),
    LOCATOR("locator_table", port(FEED,SOUTH), port(REAGENT,WEST), port(MEDIUM,EAST),
            port(PRODUCT,NORTH), port(POWER,DOWN)),
    TWIN("twin_outfeed", port(FEED,SOUTH), port(PRODUCT,WEST), port(BYPRODUCT,EAST)),
    VOLUME_HEARTH("induction_hearth", port(WATER,WEST), port(POWER,DOWN)),
    BLAST("blast_foundry", port(FEED,SOUTH), port(FUEL,EAST), port(PRODUCT,NORTH),
            port(WATER,WEST), port(POWER,DOWN)),
    RETORT("crystal_retort", port(FEED,SOUTH), port(REAGENT,EAST), port(PRODUCT,NORTH),
            port(WATER,WEST), port(POWER,DOWN), port(COOLING,UP)),
    EXHAUST("exhaust_turbine", port(POWER_OUT,NORTH)),
    CRUSHER_ROLL("crusher_roll", port(FEED,UP), port(PRODUCT,SOUTH), port(BYPRODUCT,EAST)),
    CRUSHER("ore_crusher", port(FEED,SOUTH), port(PRODUCT,NORTH), port(BYPRODUCT,EAST), port(POWER,DOWN)),
    HOIST("hydro_hoist", port(SHAFT,SOUTH), port(PRODUCT,NORTH), port(WATER,WEST), port(POWER,DOWN)),
    PLATING("plating_bath", port(FEED,SOUTH), port(REAGENT,EAST), port(PRODUCT,NORTH),
            port(WATER,WEST), port(POWER,DOWN)),
    COPPICE("coppice_mill", port(PRODUCT,NORTH), port(WATER,WEST), port(POWER,DOWN)),
    KILN("charcoal_kiln", port(FEED,SOUTH), port(FUEL,DOWN), port(PRODUCT,NORTH)),
    REFLUX("reflux_still", port(PRODUCT,NORTH), port(POWER,DOWN)),
    WIRE("wire_mill", port(FEED,SOUTH), port(PRODUCT,NORTH), port(SHAFT,WEST), port(POWER,DOWN)),
    MAGNET("magnetic_separator", port(FEED,SOUTH), port(PRODUCT,NORTH), port(BYPRODUCT,EAST),
            port(WATER,WEST), port(POWER,DOWN)),
    GLASS("glass_kiln", port(FEED,SOUTH), port(REAGENT,EAST), port(PRODUCT,NORTH),
            port(WATER,WEST), port(POWER,DOWN)),
    LATHE("gear_lathe", port(FEED,SOUTH), port(PRODUCT,NORTH), port(POWER,DOWN)),
    SAWMILL("timber_mill", port(FEED,SOUTH), port(PRODUCT,NORTH), port(BYPRODUCT,EAST),
            port(WATER,WEST), port(POWER,DOWN)),
    OPTICAL_SPINDLE("optical_spindle", port(FEED,UP), port(PRODUCT,DOWN)),
    POLISHER("optical_polisher", port(FEED,SOUTH), port(REAGENT,EAST), port(PRODUCT,NORTH),
            port(WATER,WEST), port(POWER,DOWN)),
    PAN("crystal_pan", port(SHAFT,SOUTH), port(PRODUCT,NORTH), port(POWER,DOWN)),
    BUCKET_DOCK("bucket_dock", port(FEED,SOUTH), port(PRODUCT,NORTH), port(WATER,WEST), port(POWER,DOWN)),
    CASTER("continuous_caster", port(FEED,SOUTH), port(FUEL,EAST), port(PRODUCT,NORTH), port(WATER,WEST), port(POWER,DOWN)),
    SALVAGE("salvage_bench", port(FEED,SOUTH), port(PRODUCT,NORTH), port(BYPRODUCT,EAST), port(POWER,DOWN)),
    ALTERNATOR("shaft_alternator", port(POWER_OUT,NORTH));

    private record Port(Role role,Direction side) {}
    private static Port port(Role role, Direction side) { return new Port(role,side); }
    private static final Map<Identifier,PortStencil> BY_ID = new HashMap<>();
    static {
        for (var type : values()) BY_ID.put(type.id,type);
    }

    private final Identifier id;
    private final Map<Role,Direction> standard = new EnumMap<>(Role.class);
    private final List<Role> roles;

    PortStencil(String name, Port... ports) {
        id = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,name);
        var order = new java.util.ArrayList<Role>();
        for (var port : ports) {
            order.add(port.role);
            standard.put(port.role,port.side);
        }
        roles = List.copyOf(order);
    }

    public static @Nullable PortStencil of(BlockState state) {
        return BY_ID.get(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    public Identifier id() { return id; }
    public List<Role> roles() { return roles; }
    public Direction standard(Role role, Direction front) {
        var direction = standard.getOrDefault(role,NORTH);
        if (direction.getAxis().isVertical()) return direction;
        return switch (direction) {
            case WEST -> front.getCounterClockWise();
            case EAST -> front.getClockWise();
            case SOUTH -> front.getOpposite();
            default -> front;
        };
    }
}
