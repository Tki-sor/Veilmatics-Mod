package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.PortStencil;
import java.util.Locale;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;

public final class MachineRoleLabels {
    private MachineRoleLabels() {}

    public static Component name(Item machine, Role role) {
        var id = BuiltInRegistries.ITEM.getKey(machine);
        for (var type : PortStencil.values()) if (type.id().equals(id)) return name(type,role);
        return name((PortStencil)null,role);
    }

    public static Component name(PortStencil machine, Role role, int program) {
        if (program > 0 && (role == Role.FEED || role == Role.REAGENT)
                && (machine == PortStencil.ASSEMBLER || machine == PortStencil.ELECTROLYSIS)) {
            var workshop = machine == PortStencil.ELECTROLYSIS
                    ? ContentRegistry.ELECTROLYSIS_CELL.get() : ContentRegistry.ARCANE_ASSEMBLER.get();
            Item item = workshop.requiredMaterial(program, role);
            if (item != null) return item.getDefaultInstance().getHoverName();
        }
        return name(machine, role);
    }

    public static Component name(PortStencil machine, Role role) {
        String token = role.name().toLowerCase(Locale.ROOT);
        if (machine == PortStencil.MOON && role == Role.FUEL) token = "return_cell";
        else if (machine == PortStencil.MOON && role == Role.CELL) token = "full_cell";
        else if (role == Role.MEDIUM) {
            if (machine == PortStencil.ELECTROLYSIS) token = "water";
            else if (machine == PortStencil.CONDENSER) token = "lava";
            else if (machine == PortStencil.PUMP) token = "intake";
            else if (machine == PortStencil.ASSEMBLER) token = "full_cell";
        } else if (role == Role.PRODUCT && machine == PortStencil.PUMP) token = "delivery";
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

    public static int color(PortStencil machine, Role role) { return color(symbol(machine, role)); }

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
