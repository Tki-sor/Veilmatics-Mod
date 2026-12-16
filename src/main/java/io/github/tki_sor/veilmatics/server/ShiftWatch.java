package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.ShiftBook;
import io.github.tki_sor.veilmatics.simulation.ShiftStrip;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/// A sealed report contains a stable role and compass face, not a link to a
/// world, coordinates, inventory contents, player identity or a permission.
public final class ShiftWatch {
    private static final Role[] PINS = {
            Role.FEED, Role.REAGENT, Role.CELL, Role.POWER, Role.POWER_OUT, Role.WATER, Role.COOLING,
            Role.MEDIUM, Role.BYPRODUCT, Role.FUEL, Role.HEAT_IN, Role.HEAT_OUT, Role.PRODUCT, Role.SHAFT
    };
    private static final Direction[] SIDES = {
            Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    private ShiftWatch() {}

    public static @Nullable Role pin(int mark) {
        int id = ShiftStrip.port(mark);
        return id < 1 || id > PINS.length ? null : PINS[id - 1];
    }

    public static @Nullable Direction face(int mark) {
        int side = ShiftStrip.side(mark);
        return side < 1 || side > SIDES.length ? null : SIDES[side - 1];
    }

    public static @Nullable PortStencil family(int model) {
        return switch (model) {
            case ShiftBook.ASSEMBLY -> PortStencil.ASSEMBLER;
            case ShiftBook.BATH -> PortStencil.ELECTROLYSIS;
            case ShiftBook.ALLOY -> PortStencil.FURNACE;
            case ShiftBook.PRESSED -> PortStencil.PRESS;
            default -> null;
        };
    }

    private static int address(Object[] pins, Object value) {
        for (int i = 0; i < pins.length; i++) if (pins[i] == value) return i + 1;
        return 0;
    }

    static int read(ServerLevel level, BlockPos pos, int model) {
        var block = PowerCableBlock.loaded(level, pos);
        if (block == null || ShiftClockBlock.station(block) != model) return 0;
        if (model == ShiftBook.PRESSED) return switch (block.getValue(MechanicalPressBlock.PROGRESS)) {
            case PressRule.EMPTY -> ShiftStrip.IDLE;
            case PressRule.READY -> ShiftStrip.FORMED;
            default -> ShiftStrip.BILLET;
        };
        var buffer = ProcessBuffer.get(level, pos, false);
        if (buffer == null) return 0;
        int flag = buffer.mode() + 1;
        if (!ShiftStrip.alert(flag)) return flag;
        var role = buffer.faultPort();
        // Only unequivocal fittings have an inferred role. No face is guessed.
        if (role == null) {
            if (flag == ShiftStrip.POWER) role = Role.POWER;
            else if (flag == ShiftStrip.DRY && model == ShiftBook.BATH) role = Role.MEDIUM;
            else if (flag == ShiftStrip.JAM && model == ShiftBook.ALLOY) role = Role.PRODUCT;
            else return flag;
        }
        var ports = MachinePorts.resolve(level, pos, block);
        if (ports.type() == null || !ports.type().roles().contains(role)) return flag;
        return ShiftStrip.issue(flag, address(PINS, role), address(SIDES, ports.side(role)), buffer.recipe());
    }

    /// A click can only move a present operator to the same still-faulted port
    /// of the adjacent machine. No position, row or command comes from paper.
    static boolean inspect(ServerPlayer actor, ShiftClockEntity clock, int sample) {
        if (sample < 0 || sample >= clock.strip().length() || actor.isSleeping()) return false;
        var actual = actor.level();
        var pos = clock.getBlockPos().relative(clock.getBlockState().getValue(ShiftClockBlock.FACING));
        var mark = clock.strip().at(sample);
        var pin = pin(mark);
        if (pin == null || !MachinePorts.permitted(actor, actual, pos)
                || !PowerCableBlock.activePosition(actual, pos) || !PortReadout.allowedSight(actor, pos)
                || read(actual, pos, clock.book().station()) != mark) return false;
        var type = family(clock.book().station());
        if (type == null) return false;
        int row = type.roles().indexOf(pin);
        return row >= 0 && MachinePortsMenu.openAt(actor, pos, row);
    }
}
