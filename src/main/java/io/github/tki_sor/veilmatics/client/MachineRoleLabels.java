package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
import io.github.tki_sor.veilmatics.server.PortStencil;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;

public final class MachineRoleLabels {
    private MachineRoleLabels() {}

    private static final Component[] MODES = {
            lamp("hold"), lamp("active"), lamp("feed"), lamp("water"),
            lamp("power"), lamp("full"), lamp("pause")
    };
    private static Component lamp(String key) {
        return Component.translatable("factory.veilmatics." + key);
    }

    private static final Component NO_DRIVE = Component.translatable("machine_ports.veilmatics.gauge.no_drive");
    private static final Component PUMP_FULL = Component.translatable("machine_ports.veilmatics.gauge.pump_full");
    private static final Component COLD = Component.translatable("factory.veilmatics.cold_end");
    private static final Component RESIDUE = lamp("residue_jam");
    private static final Component PRIMARY = lamp("primary_jam");
    private static final Component SECONDARY = lamp("secondary_jam");
    private static final Component IRON_CHUTE = lamp("iron_jam");
    private static final Component COPPER_CHUTE = lamp("copper_jam");
    private static final Component RETURN = lamp("return_jam");
    private static final Component CHARGE = lamp("cell_wait");
    private static final Component NO_ROOM = lamp("charged_jam");
    private static final Component FUEL = lamp("check_fuel");
    private static final Component REAGENT = lamp("check_reagent");

    static Component status(PortStencil type, int mode, @Nullable Role checked) {
        if (type == PortStencil.KILN && mode == ProcessBuffer.UNPOWERED)
            return ForgingBench.line("kiln.cold");
        if (type == PortStencil.BUCKET_DOCK) {
            if (mode == ProcessBuffer.NO_STOCK)
                return Component.translatable("machine_ports.veilmatics.bucket_dock.wait");
            if (mode == ProcessBuffer.DRY)
                return Component.translatable("machine_ports.veilmatics.bucket_dock.check");
        }
        if (type == PortStencil.PLATING && mode == ProcessBuffer.NO_STOCK)
            return ForgingBench.line(checked == Role.REAGENT ? "plating.copper" : "plating.blank");
        if (type == PortStencil.RETORT && mode == ProcessBuffer.NO_STOCK)
            return Component.translatable(checked == Role.REAGENT
                    ? "machine_ports.veilmatics.gauge.retort.seed" : "machine_ports.veilmatics.gauge.retort.sand");
        if (type == PortStencil.PUMP) {
            // A disconnected shaft and an unpowered cable can coincide. The
            // pump uses either source. It does not know which one was intended.
            if (mode == ProcessBuffer.UNPOWERED) return NO_DRIVE;
            if (mode == ProcessBuffer.JAMMED) return PUMP_FULL;
        }
        if (checked == Role.COOLING && mode == ProcessBuffer.DRY) return COLD;
        // Neither machine assigns the generic BYPRODUCT role to waste.
        // The shaker can route either metal to its main chute; dies are fixed.
        if (mode == ProcessBuffer.JAMMED && (checked == Role.BYPRODUCT || checked == Role.PRODUCT)) {
            if (type == PortStencil.RIFFLE || (type == PortStencil.CRUSHER || type == PortStencil.CRUSHER_ROLL) || type == PortStencil.SALVAGE || type == PortStencil.MAGNET || type == PortStencil.SAWMILL) return checked == Role.BYPRODUCT ? SECONDARY : PRIMARY;
            if (type == PortStencil.SWAGE) return checked == Role.BYPRODUCT ? COPPER_CHUTE : IRON_CHUTE;
        }
        // A main product can have a completely free exit while a residual
        // fitting blocks the batch. A refused hand-off is not proof of a full chest.
        if (mode == ProcessBuffer.JAMMED && checked == Role.BYPRODUCT) {
            if (type == PortStencil.ELECTROLYSIS) return RESIDUE;
            if (type == PortStencil.ASSEMBLER || type == PortStencil.INFUSER) return RETURN;
        }
        // Shared barrels return empties through CELL when making steel,
        // but a full charged cell through FEED while capturing moonlight.
        if (type == PortStencil.INFUSER && mode == ProcessBuffer.JAMMED) {
            if (checked == Role.CELL) return RETURN;
            if (checked == Role.FEED) return NO_ROOM;
        }
        if (mode == ProcessBuffer.NO_STOCK) {
            if (checked == Role.MEDIUM && type == PortStencil.ASSEMBLER) return CHARGE;
            if (checked == Role.FUEL) return FUEL;
            if (checked == Role.REAGENT) return REAGENT;
        }
        return mode < 0 || mode >= MODES.length ? MODES[0] : MODES[mode];
    }

    /// Prefer a socket confirmed by the attempted batch. Older or unmetered
    /// devices only identify the affected family; never guess a stock count.
    static boolean fault(PortStencil machine, int mode, Role key, @Nullable Role checked) {
        if (checked != null) return checked == key;
        // These machines emit a role only when the failing socket is known.
        // A waiting assembly may be reporting its partner, not a local port.
        if (machine == PortStencil.JIG || machine == PortStencil.LOCATOR || machine == PortStencil.PICKER) return false;
        return switch (mode) {
            case ProcessBuffer.NO_STOCK -> key == Role.FEED || key == Role.FUEL || key == Role.REAGENT;
            case ProcessBuffer.DRY -> key == Role.WATER || key == Role.MEDIUM;
            case ProcessBuffer.UNPOWERED -> key == Role.POWER || machine == PortStencil.PUMP && key == Role.SHAFT;
            case ProcessBuffer.JAMMED -> key == Role.PRODUCT || key == Role.BYPRODUCT;
            default -> false;
        };
    }

    /// Only jump from a warning to an unambiguous socket. The pump can take
    /// either drive; a missing prime and missing coolant are also distinct.
    static @Nullable Role focused(PortStencil machine, int mode, @Nullable Role reported) {
        if (mode != ProcessBuffer.NO_STOCK && mode != ProcessBuffer.DRY
                && mode != ProcessBuffer.UNPOWERED && mode != ProcessBuffer.JAMMED) return null;
        if (reported != null) return machine.roles().contains(reported) ? reported : null;
        return switch (mode) {
            case ProcessBuffer.UNPOWERED -> switch (machine) {
                case ELECTROLYSIS, ASSEMBLER, FURNACE -> Role.POWER;
                default -> null;
            };
            case ProcessBuffer.DRY -> machine == PortStencil.ELECTROLYSIS ? Role.MEDIUM : null;
            case ProcessBuffer.JAMMED -> machine == PortStencil.FURNACE ? Role.PRODUCT : null;
            default -> null;
        };
    }

    public static Component name(Item machine, Role role) {
        var id = BuiltInRegistries.ITEM.getKey(machine);
        for (var type : PortStencil.values()) if (type.id().equals(id)) return name(type,role);
        return name((PortStencil)null,role);
    }

    public static Component name(PortStencil machine, Role role, int program) {
        var resource = material(machine, role, program);
        return resource == null ? name(machine, role) : resource;
    }

    /// A recipe with reversible or alternative inputs only identifies a
    /// socket. A generic socket label is not the name of a missing item.
    static @Nullable Component material(PortStencil machine, Role role, int program) {
        if (machine == PortStencil.BUCKET_DOCK && program != 0 && (role == Role.FEED || role == Role.PRODUCT)) {
            boolean filling = (program & io.github.tki_sor.veilmatics.server.BucketDockBlock.FILL) != 0;
            var container = io.github.tki_sor.veilmatics.server.BucketDockBlock.vessel(program, (role == Role.PRODUCT) == filling);
            return Component.translatable(container.getDescriptionId());
        }
        if (machine == PortStencil.POLISHER && role == Role.FEED && program != 0)
            return Component.translatable((program & io.github.tki_sor.veilmatics.server.OpticalPolisherBlock.QUARTZ) != 0
                    ? "item.veilmatics.silica_plate" : "block.minecraft.glass");
        if (machine == PortStencil.GLASS) {
            if (role == Role.FEED) return Component.translatable("block.minecraft.sand");
            if (role == Role.REAGENT) return Component.translatable("block.minecraft.calcite");
            if (role == Role.PRODUCT && program != 0) return Component.translatable(
                    io.github.tki_sor.veilmatics.simulation.GlassRun.tubes(program) ? "block.veilmatics.fluid_pipe"
                    : (program & io.github.tki_sor.veilmatics.simulation.GlassRun.SHEET) != 0
                        ? "item.veilmatics.silica_plate" : "block.minecraft.glass");
        }
        if (machine == PortStencil.SAWMILL) {
            if (role == Role.FEED) return Component.translatable("item.veilmatics.timber_mill.logs");
            if (role == Role.PRODUCT) return Component.translatable("item.veilmatics.timber_mill.planks");
            if (role == Role.BYPRODUCT) return Component.translatable("item.minecraft.paper");
        }
        if (machine == PortStencil.MAGNET) {
            if (role == Role.FEED) return Component.translatable("block.minecraft.sand");
            if (role == Role.PRODUCT) return Component.translatable("item.minecraft.redstone");
            if (role == Role.BYPRODUCT) return Component.translatable("block.minecraft.calcite");
        }
        if (machine == PortStencil.PAN && role == Role.PRODUCT) {
            var item = io.github.tki_sor.veilmatics.server.CrystalPanBlock.product(program);
            if (item != null) return item.getDefaultInstance().getHoverName();
        }
        if (machine == PortStencil.CASTER) {
            int metal = program & 3;
            if (role == Role.FEED) return Component.translatable(metal == 2
                    ? "item.minecraft.copper_ingot" : metal == 0
                    ? "status.veilmatics.continuous_caster.feed" : "item.minecraft.iron_ingot");
            if (role == Role.FUEL) return ForgingBench.line("kiln.coal");
            if (role == Role.PRODUCT) return io.github.tki_sor.veilmatics.server.ContinuousCasterBlock
                    .plate(metal == 0 && (program & 0x4000) != 0 ? 3 : metal).getDefaultInstance().getHoverName();
        }
        if (machine == PortStencil.SALVAGE) {
            var job = io.github.tki_sor.veilmatics.server.SalvageBenchBlock.Job.read(program);
            if (job != null) {
                if (role == Role.FEED) return job.machine().getDefaultInstance().getHoverName();
                if (role == Role.PRODUCT) return job.main().getDefaultInstance().getHoverName();
                if (role == Role.BYPRODUCT) return job.spare().getDefaultInstance().getHoverName();
            }
        }
        if (machine == PortStencil.LATHE) {
            if (role == Role.FEED) return Component.translatable("item.veilmatics.steel_plate");
            if (role == Role.PRODUCT) return Component.translatable("item.veilmatics.steel_gear");
        }
        if (machine == PortStencil.WIRE) {
            boolean winding = (program & 63) != 0;
            if (role == Role.FEED) return Component.translatable(winding
                    ? "item.veilmatics.copper_wire" : "status.veilmatics.wire_mill.copper");
            if (role == Role.PRODUCT) return Component.translatable(winding
                    ? "item.veilmatics.motor_coil" : "item.veilmatics.copper_wire");
        }
        if (machine == PortStencil.KILN) {
            if (role == Role.FEED) return ForgingBench.line("kiln.logs");
            if (role == Role.FUEL) return ForgingBench.line("kiln.coal");
            if (role == Role.PRODUCT) return Component.translatable("item.minecraft.charcoal");
        }
        if (machine == PortStencil.RETORT && io.github.tki_sor.veilmatics.server.CrystalBedBlock.count(program) > 0) {
            if (role == Role.REAGENT) return Component.translatable("machine_ports.veilmatics.gauge.retort.off");
            if (role == Role.PRODUCT) return Component.translatable("item.minecraft.amethyst_shard");
        }
        if (machine == PortStencil.INFUSER && role == Role.FEED) {
            if (program == MoonInfuserBlock.FILL_CELL)
                return Component.translatable("machine_ports.veilmatics.role.empty_cell");
            if (program == MoonInfuserBlock.MAKE_STEEL || program == MoonInfuserBlock.DRAW_CELL)
                return Component.translatable("item.veilmatics.iron_plate");
        }
        if (program > 0 && (role == Role.FEED || role == Role.REAGENT)
                && (machine == PortStencil.ASSEMBLER || machine == PortStencil.ELECTROLYSIS)) {
            var workshop = machine == PortStencil.ELECTROLYSIS
                    ? ContentRegistry.ELECTROLYSIS_CELL.get() : ContentRegistry.ARCANE_ASSEMBLER.get();
            Item item = workshop.requiredMaterial(program, role);
            if (item != null) return item.getDefaultInstance().getHoverName();
        }
        return null;
    }

    public static Component name(PortStencil machine, Role role) {
        if (machine == PortStencil.PAN && role == Role.SHAFT)
            return Component.translatable("machine_ports.veilmatics.role.pan_supply");
        if (machine == PortStencil.HOIST && role == Role.SHAFT)
            return Component.translatable("machine_ports.veilmatics.role.hoist_shaft");
        if (machine == PortStencil.TWIN)
            return Component.translatable("machine_ports.veilmatics.role.twin_" + role.name().toLowerCase(Locale.ROOT));
        if (machine == PortStencil.BUCKET_DOCK) {
            if (role == Role.FEED) return Component.translatable("machine_ports.veilmatics.bucket_dock.feed");
            if (role == Role.WATER) return Component.translatable("machine_ports.veilmatics.bucket_dock.water");
            if (role == Role.PRODUCT) return Component.translatable("machine_ports.veilmatics.bucket_dock.delivery");
        }
        if (machine == PortStencil.POLISHER) {
            if (role == Role.FEED) return Component.translatable("machine_ports.veilmatics.polisher.feed");
            if (role == Role.REAGENT) return Component.translatable("item.minecraft.amethyst_shard");
            if (role == Role.PRODUCT) return Component.translatable("item.veilmatics.lens_blank");
        }
        if (machine == PortStencil.PLATING) {
            if (role == Role.FEED) return Component.translatable("item.veilmatics.silica_plate");
            if (role == Role.REAGENT) return Component.translatable("item.minecraft.copper_nugget");
            if (role == Role.PRODUCT) return Component.translatable("item.veilmatics.etched_crystal");
        }
        if (machine == PortStencil.RETORT) {
            if (role == Role.FEED) return Component.translatable("block.minecraft.sand");
            if (role == Role.REAGENT) return Component.translatable("item.minecraft.amethyst_shard");
            if (role == Role.PRODUCT) return Component.translatable("item.veilmatics.silica_plate");
        }
        if (machine == PortStencil.JIG && role == Role.FEED)
            return Component.translatable("machine_ports.veilmatics.role.jig_align");
        if (machine == PortStencil.LOCATOR && role != Role.POWER)
            return Component.translatable("machine_ports.veilmatics.role.locator_" + role.name().toLowerCase(Locale.ROOT));
        if (machine == PortStencil.SWAGE && role != Role.POWER)
            return Component.translatable("machine_ports.veilmatics.role.swage_" + role.name().toLowerCase(Locale.ROOT));
        if (machine == PortStencil.PICKER && role != Role.POWER)
            return Component.translatable("machine_ports.veilmatics.role.picker_" + role.name().toLowerCase(Locale.ROOT));
        if (machine == PortStencil.ROLLER && role != Role.POWER)
            return Component.translatable("machine_ports.veilmatics.role.roller_" + role.name().toLowerCase(Locale.ROOT));
        if (machine == PortStencil.WEIR) return Component.translatable("machine_ports.veilmatics.role." + switch (role) {
            case WATER -> "weir_supply";
            case PRODUCT -> "weir_main";
            case BYPRODUCT -> "weir_over";
            default -> role.name().toLowerCase(Locale.ROOT);
        });
        if (machine == PortStencil.VALVE) return Component.translatable("machine_ports.veilmatics.role." + switch (role) {
            case WATER -> "valve_common";
            case PRODUCT -> "valve_rest";
            case BYPRODUCT -> "valve_shift";
            default -> role.name().toLowerCase(Locale.ROOT);
        });
        if (machine == PortStencil.LADLE) return Component.translatable(
                role == Role.MEDIUM ? "machine_ports.veilmatics.role.ladle_pot" : "machine_ports.veilmatics.role.ladle_out");
        if (machine == PortStencil.DRUM && role == Role.HEAT_IN)
            return Component.translatable("machine_ports.veilmatics.role.drum");
        if (machine == PortStencil.CRANK && role == Role.SHAFT)
            return Component.translatable("machine_ports.veilmatics.role.crank");
        if ((machine == PortStencil.THROTTLE || machine == PortStencil.CRANK) && role == Role.HEAT_IN)
            return Component.translatable("machine_ports.veilmatics.role.vapour");
        if (machine == PortStencil.STEAM && role == Role.PRODUCT)
            return Component.translatable("machine_ports.veilmatics.role.condensate");
        if (machine == PortStencil.STEAM && role == Role.POWER_OUT)
            return Component.translatable("machine_ports.veilmatics.role.takeoff");
        String token = role.name().toLowerCase(Locale.ROOT);
        if (machine == PortStencil.MOON && role == Role.FUEL
                || (machine == PortStencil.INFUSER || machine == PortStencil.ASSEMBLER)
                && role == Role.BYPRODUCT) token = "return_cell";
        else if ((machine == PortStencil.MOON || machine == PortStencil.INFUSER) && role == Role.CELL)
            token = "full_cell";
        else if (role == Role.MEDIUM) {
            if (machine == PortStencil.ELECTROLYSIS) token = "water";
            else if (machine == PortStencil.CONDENSER || machine == PortStencil.THERMO) token = "lava";
            else if (machine == PortStencil.PUMP) token = "intake";
            else if (machine == PortStencil.ASSEMBLER) token = "full_cell";
        } else if (role == Role.PRODUCT && (machine == PortStencil.PUMP || machine == PortStencil.RELAY
                || machine == PortStencil.REFLUX || machine == PortStencil.RUNNER)) token = "delivery";
        else if (role == Role.WATER && machine == PortStencil.RUNNER) token = "head_seat";
        else if (role == Role.WATER && machine == PortStencil.RELAY) token = "suction";
        return Component.translatable("machine_ports.veilmatics.role."+token);
    }

    public static Component relative(Direction side) {
        return Component.translatable("machine_ports.veilmatics.face."+side.getName());
    }

    static Role symbol(PortStencil machine, Role role) {
        // The generator stores its empty-cell chute in the historical FUEL socket.
        // Keep that save key; the player should see an outlet, never a fuel inlet.
        if (machine == PortStencil.MOON && role == Role.FUEL) return Role.BYPRODUCT;
        return machine == PortStencil.ASSEMBLER && role == Role.MEDIUM ? Role.CELL : role;
    }

    public static int color(PortStencil machine, Role role) {
        if (machine == PortStencil.VALVE || machine == PortStencil.WEIR) return switch (role) {
            case WATER -> 0xFFDFDBB5;
            case PRODUCT -> 0xFF65DACF;
            case BYPRODUCT -> 0xFFFFAB56;
            default -> color(role);
        };
        if (machine == PortStencil.LADLE) return role == Role.MEDIUM ? 0xFFE8B070 : 0xFFFF8657;
        if ((machine == PortStencil.RUNNER || machine == PortStencil.REFLUX || machine == PortStencil.STEAM)
                && role == Role.PRODUCT) return 0xFF50CCC5;
        if ((machine == PortStencil.CONDENSER || machine == PortStencil.THERMO) && role == Role.MEDIUM) return 0xFFFF9052;
        return color(symbol(machine, role));
    }

    public static int color(Role role) {
        return switch (role) {
            case WATER, COOLING, MEDIUM -> 0xFF71CDE4;
            case POWER, POWER_OUT, HEAT_IN, HEAT_OUT, SHAFT, FUEL -> 0xFFF2AB59;
            case CELL -> 0xFFC7BAFF;
            case PRODUCT, BYPRODUCT -> 0xFF72DEBA;
            default -> 0xFFE3C98D;
        };
    }
}
