package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Prediction;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// A recipe-sized reserve per input, one completed lot per output. The role owns the
/// material, not the currently assigned face or the transport attached there.
final class WorkshopHatch {
    private static final Role[] INPUTS = {FEED, REAGENT, CELL};
    private static final Role[] OUTPUTS = {PRODUCT, BYPRODUCT};
    static final int SLOT_COUNT = 8;
    private final ProcessBuffer owner;
    private final Tray feed = new Tray("feed", 1);
    private final Tray reagent;
    private final Tray cell = new Tray("cell", 1);
    private final Tray main = new Tray("out", 1);
    private final Tray side = new Tray("side", 1);
    private final Tray[] trays;

    WorkshopHatch(ProcessBuffer owner) {
        this.owner = owner;
        // The burner holds one piece of coal and an optional condensing insert.
        boolean boiler = owner.getBlockState().getBlock() instanceof SteamGeneratorBlock;
        reagent = new Tray(boiler ? "fuel" : "aux", boiler ? 2 : 4);
        trays = boiler ? new Tray[]{reagent} : new Tray[]{feed, reagent, cell, main, side};
    }

    final class Tray extends SimpleContainer {
        private final String key;

        Tray(String key, int size) { super(size); this.key = "work_" + key + "_"; }

        @Override public void setChanged() {
            if (owner.getLevel() instanceof ServerLevel level && !owner.isRemoved())
                level.blockEntityChanged(owner.getBlockPos());
        }

        int inlet(ItemStack item, int cap) {
            int empty = -1;
            for (int i = 0; i < getContainerSize(); ++i) {
                var stack = getItem(i);
                if (stack.isEmpty() && empty < 0) empty = i;
                if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(item, stack))
                    return stack.getCount() < cap ? i : -1;
            }
            return empty;
        }
    }

    int staged(Role role, Item item) { return tray(role).countItem(item); }

    /// The menu carries only a public item identifier and its quantity, never
    /// inventory stacks, names, coordinates or serialized components.
    static int base(Role role) {
        return switch (role) {
            case FEED -> 0;
            case REAGENT, FUEL -> 1;
            case CELL, POWER -> 5;
            case PRODUCT -> 6;
            case BYPRODUCT -> 7;
            default -> -1;
        };
    }

    int packed(int index) {
        var stack = index == 0 ? feed.getItem(0)
                : index < 5 ? index <= reagent.getContainerSize() ? reagent.getItem(index - 1) : ItemStack.EMPTY
                : (index == 5 ? cell : index == 6 ? main : side).getItem(0);
        return stack.isEmpty() ? 0 : Item.getId(stack.getItem()) << 8 | stack.getCount();
    }

    private Tray tray(Role role) {
        return switch (role) {
            case FEED -> feed;
            case REAGENT, FUEL -> reagent;
            case CELL -> cell;
            case PRODUCT -> main;
            case BYPRODUCT -> side;
            default -> throw new IllegalArgumentException("Not a workshop hatch: " + role);
        };
    }

    /// A temporary view, never an inventory. A player can replace the inlet
    /// belt with a chest mid-batch without losing the already staged parts.
    /// All writes are reserved against the owning tray or the actual chest.
    static final class Joined extends CompoundContainer {
        final Tray tray;
        final Container crate;

        Joined(Tray tray, Container crate) {
            super(tray, crate);
            this.tray = tray;
            this.crate = crate;
        }
    }

    static @Nullable Container input(ServerLevel level, BlockPos machine, Role role, BlockPos source) {
        var crate = MechanicalPressBlock.inventory(level, source);
        if (TransportBlockEntity.present(level, machine) instanceof ProcessBuffer tank && tank.hatch != null) {
            var tray = tank.hatch.tray(role);
            if (!tray.isEmpty()) return crate == null ? tray : new Joined(tray, crate);
        }
        return crate;
    }

    static boolean owns(Container source, Container slot) {
        return slot == source || source instanceof Joined pair && (slot == pair.tray || slot == pair.crate);
    }

    /// The obstruction visible from the belt must be the same decision that
    /// actually controlled handoff. No second recipe table or inventory scan.
    enum Admission {
        OPEN("ready"), UNLOADED("unloaded"), PAUSED("port_paused"), CUSTOM("port_tag"),
        WRONG_FACE("port_face"), WRONG_RECIPE("port_recipe"), OCCUPIED("port_occupied");

        final String phase;
        Admission(String phase) { this.phase = phase; }
    }

    static boolean accepts(ServerLevel level, ProcessBuffer target, Direction face, ItemStack stack, boolean commit) {
        return admission(level, target, face, stack, commit) == Admission.OPEN;
    }

    static Admission admission(ServerLevel level, ProcessBuffer target, Direction face, ItemStack stack, boolean commit) {
        var state = target.getBlockState();
        var pos = target.getBlockPos();
        if (target.isRemoved()
                || !TransportBlockEntity.available(level, pos) || target.getLevel() != level
                || level.getBlockState(pos) != state || !level.isAreaLoaded(pos, 1)) return Admission.UNLOADED;
        if (level.hasNeighborSignal(pos)) return Admission.PAUSED;
        if (stack.isEmpty()) return Admission.WRONG_RECIPE;
        if (!ItemStack.isSameItemSameComponents(stack, stack.getItem().getDefaultInstance())) return Admission.CUSTOM;
        var ports = MachinePorts.resolve(level, pos, state);
        if (state.getBlock() instanceof SteamGeneratorBlock) {
            if (SteamGeneratorBlock.maintenance(state)) return Admission.PAUSED;
            if (ports.side(FUEL) != face) return Admission.WRONG_FACE;
            boolean fuel = FurnaceFuelPort.ordinary(stack);
            if (!fuel && !stack.is(ContentRegistry.ETCHED_CRYSTAL.get())) return Admission.WRONG_RECIPE;
            if (!commit && target.hatch == null) return Admission.OPEN;
            var pocket = target.workshop().reagent;
            int slot = fuel ? 0 : 1;
            if (!pocket.getItem(slot).isEmpty()) return Admission.OCCUPIED;
            if (commit) pocket.setItem(slot, stack.copyWithCount(1));
            return Admission.OPEN;
        }
        if (!(state.getBlock() instanceof ElectricWorkshopBlock block)) return Admission.WRONG_RECIPE;
        boolean registered = false;
        boolean matches = false;
        for (Role role : INPUTS) {
            Role connector = role == CELL ? MEDIUM : role;
            int limit = block.inletLimit(state, role, stack.getItem());
            if (limit <= 0) continue;
            registered = true;
            if (ports.side(connector) != face) continue;
            matches = true;
            if (!commit && target.hatch == null) return Admission.OPEN;
            var tray = target.workshop().tray(role);
            int slot = tray.inlet(stack, limit);
            if (slot < 0) continue;
            if (commit) tray.setItem(slot, stack.copyWithCount(1 + tray.getItem(slot).getCount()));
            return Admission.OPEN;
        }
        return matches ? Admission.OCCUPIED : registered ? Admission.WRONG_FACE : Admission.WRONG_RECIPE;
    }

    static @Nullable Tray firebox(ServerLevel level, BlockPos machine) {
        if (TransportBlockEntity.present(level, machine) instanceof ProcessBuffer tank && tank.hatch != null
                && tank.getBlockState().getBlock() instanceof SteamGeneratorBlock) {
            var tray = tank.hatch.reagent;
            return tray.isEmpty() ? null : tray;
        }
        return null;
    }

    /// A free batch cradle and a working route are both required. A blocked
    /// branch cannot claim another round of ingredients, pump water or power.
    static @Nullable Container output(ServerLevel level, BlockPos machine, Role role, BlockPos target, Item item) {
        if (!TransportBlockEntity.available(level, target)) return null;
        var tank = ProcessBuffer.get(level, machine, false);
        if (tank != null && tank.hatch != null && !tank.hatch.tray(role).isEmpty()) return null;
        var box = MechanicalPressBlock.inventory(level, target);
        if (box != null || tank == null) return box;
        var endpoint = TransportBlockEntity.present(level, target);
        if (endpoint == null && machine.getY() == target.getY() && level.isEmptyBlock(target)
                && TransportBlockEntity.available(level, target.below())) {
            // Only a down-ramp with its inlet exactly on this machine can match.
            var lower = TransportBlockEntity.present(level, target.below());
            if (lower instanceof TransportBlockEntity ramp) endpoint = ramp;
        }
        if (endpoint instanceof TransportBlockEntity line) {
            if (!line.drawsFrom(level, machine, item)) return null;
        } else if (endpoint instanceof ProcessBuffer receiver) {
            var face = MachinePorts.resolve(level, machine, tank.getBlockState()).side(role).getOpposite();
            if (!accepts(level, receiver, face, item.getDefaultInstance(), false)) return null;
        } else return null;
        return tank.workshop().tray(role);
    }

    /// A belt pulls a single part on its own schedule, just as it would from a chest.
    static @Nullable Container source(ServerLevel level, ProcessBuffer tank, Direction face, @Nullable Item filter) {
        if (tank.hatch == null || !(tank.getBlockState().getBlock() instanceof ElectricWorkshopBlock)) return null;
        var ports = MachinePorts.resolve(level, tank.getBlockPos(), tank.getBlockState());
        for (Role role : OUTPUTS) {
            if (ports.side(role) != face) continue;
            var tray = tank.hatch.tray(role);
            if (!tray.isEmpty() && (filter == null || tray.getItem(0).is(filter))) return tray;
        }
        return null;
    }

    /// Adjacent machines take parts directly. A newly attached crate can
    /// collect any remainder left in the hatch after a belt is removed.
    void flush(ServerLevel level) {
        if (main.isEmpty() && side.isEmpty()) return;
        BlockPos pos = owner.getBlockPos();
        var ports = MachinePorts.resolve(level, pos, owner.getBlockState());
        for (Role role : OUTPUTS) {
            var tray = tray(role);
            if (tray.isEmpty()) continue;
            var face = ports.side(role);
            var target = pos.relative(face);
            if (!TransportBlockEntity.available(level, target)) continue;
            var endpoint = TransportBlockEntity.present(level, target);
            var stock = tray.getItem(0);
            if (endpoint instanceof ProcessBuffer receiver) {
                if (accepts(level, receiver, face.getOpposite(), stock, true)) tray.removeItem(0, 1);
            } else if (endpoint instanceof TransportBlockEntity line) {
                line.sideLoad(level, face, tray);
            } else {
                var slot = MechanicalPressBlock.findOutput(level, target, stock.copyWithCount(1));
                if (slot != null && slot.canSetItem(level, target)) {
                    tray.removeItem(0, 1);
                    slot.apply();
                }
            }
        }
    }

    void collect(@Nullable Player player) {
        for (var tray : trays) {
            for (int index = 0; index < tray.getContainerSize(); ++index) {
                var stack = tray.removeItemNoUpdate(index);
                if (stack.isEmpty()) continue;
                if (player != null) player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
                else if (owner.getLevel() instanceof ServerLevel level) Block.popResource(level, owner.getBlockPos(), stack);
            }
            tray.setChanged();
        }
    }

    void store(ValueOutput out) {
        for (var tray : trays) for (int i = 0; i < tray.getContainerSize(); ++i) {
            var slot = tray.getItem(i);
            if (!slot.isEmpty()) out.store(tray.key + i, ItemStack.CODEC, slot);
        }
    }

    static @Nullable WorkshopHatch restore(ProcessBuffer owner, ValueInput input) {
        if (!(owner.getBlockState().getBlock() instanceof ElectricWorkshopBlock)
                && !(owner.getBlockState().getBlock() instanceof SteamGeneratorBlock)) return null;
        var hatch = new WorkshopHatch(owner);
        boolean loaded = false;
        for (var tray : hatch.trays) for (int i = 0; i < tray.getContainerSize(); ++i) {
            var stack = input.read(tray.key + i, ItemStack.CODEC);
            if (stack.isPresent()) {
                tray.setItem(i, stack.get());
                loaded = true;
            }
        }
        return loaded ? hatch : null;
    }
}
