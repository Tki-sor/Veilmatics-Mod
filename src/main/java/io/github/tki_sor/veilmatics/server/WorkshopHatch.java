package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.MachinePortsMenu.OutletWait;
import io.github.tki_sor.veilmatics.simulation.CastingRun;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.thermal.AlloyFurnaceRule;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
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
        // A burner holds one fuel and an optional upgrade. The alloy line
        // has a second seat for the quench controller, independent of heat.
        Block machine = owner.getBlockState().getBlock();
        boolean boiler = machine instanceof SteamGeneratorBlock;
        boolean alloy = machine instanceof AlloyFurnaceBlock;
        boolean foundry = machine instanceof BlastFoundryBlock || machine instanceof CharcoalKilnBlock
                || machine instanceof ContinuousCasterBlock;
        boolean mouth=machine instanceof InductionHearth.Mouth;
        reagent = foundry || mouth ? new Tray("fuel", 1) : boiler || alloy ? new Tray("fuel", 2) : new Tray("aux", machine instanceof MachiningPortBlock ? 15 : 4);
        trays = machine instanceof ClayWorks.Washer ? new Tray[]{feed} : machine instanceof ClayWorks.Platen ? new Tray[]{main} : machine instanceof KilnDryingRack ? new Tray[]{feed,main} : machine instanceof GangueScreen ? new Tray[]{main} : machine instanceof LunariumPart.Socket socket ? socket.inlet ? new Tray[]{feed} : new Tray[]{main}
                : machine instanceof FiringTower.Port port ? port.role().equals(FiringTower.BELL) ? new Tray[]{feed} : new Tray[0]
                : machine instanceof FiringTower || machine instanceof FoundryRegenerator ? new Tray[]{reagent} : mouth ? owner.getBlockState().is(ContentRegistry.CHARGE_HATCH.get()) ? new Tray[]{feed, reagent} : new Tray[]{main}
                : foundry ? new Tray[]{feed, reagent, main} : boiler ? new Tray[]{reagent} : alloy ? new Tray[]{feed, reagent, cell, main}
                : new Tray[]{feed, reagent, cell, main, side};
    }

    final class Tray extends SimpleContainer {
        private final String key;
        private int revision;
        private OutletWait lastWait = OutletWait.QUEUED;
        private @Nullable Direction exit;
        private long observed;

        /// Called only after a completed blast-furnace transaction. A belt,
        /// stockpile or manual deposit carries metal but not launder heat.
        boolean pourHeat(int count) {
            if (this != feed || owner.isRemoved() || !(owner.getLevel() instanceof ServerLevel level)
                    || !(owner.getBlockState().getBlock() instanceof ContinuousCasterBlock)) return false;
            owner.casting = CastingRun.receive(owner.casting, level.getGameTime(), count);
            owner.setChanged();
            return true;
        }

        Tray(String key, int size) { super(size); this.key = "work_" + key + "_"; }

        @Override public void setChanged() {
            revision++;
            lastWait = OutletWait.QUEUED;
            if (owner.getLevel() instanceof ServerLevel level && !owner.isRemoved()){
                level.blockEntityChanged(owner.getBlockPos());
                if(owner.getBlockState().getBlock() instanceof KilnDryingRack)KilnDryingRack.wake(level,owner.getBlockPos());
                else if(owner.getBlockState().getBlock() instanceof GravityWash.Deck deck && (this==main||this==side))level.scheduleTick(owner.getBlockPos(),deck,1);
                else if(owner.getBlockState().getBlock() instanceof GangueScreen gate && this==main && !isEmpty())
                    level.scheduleTick(owner.getBlockPos(),gate,1);
                else if(owner.getBlockState().getBlock() instanceof MachiningPortBlock port)
                    level.scheduleTick(owner.getBlockPos(),port,1);
                else if(owner.getBlockState().getBlock() instanceof LunariumPart.Socket socket && !socket.inlet)
                    level.scheduleTick(owner.getBlockPos(),socket,1);
            }
        }

        void held(ServerLevel level, Direction face, OutletWait reason) {
            lastWait = reason;
            observed = level.getGameTime();
            exit = face;
        }

        @Override public int getMaxStackSize() {
            // One finished part can wait in a physical outfeed. A backed-up
            // belt must stop machining rather than turn the hatch into a silo.
            return this==main && (owner.getBlockState().getBlock() instanceof MachiningPortBlock
                    || owner.getBlockState().getBlock() instanceof LunariumPart.Socket) ? 1 : super.getMaxStackSize();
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

    /// Wire drawn by a fitted payoff is a real part. Use the same saveable
    /// inlet pocket that loose wire from the belt would have occupied.
    Tray wireFeed() { return feed; }

    Tray machiningTray(Role role) {return tray(role);}

    boolean loadedProduct() { return !main.isEmpty(); }

    int staged(Role role, Item item) {
        var type = PortStencil.of(owner.getBlockState());
        // CELL remains the internal name and save key. MEDIUM is the
        // physical connector shown on the assembler's wiring sheet.
        int slot = base(type, role == CELL && type == PortStencil.ASSEMBLER ? MEDIUM : role);
        return slot < 0 ? 0 : pocket(slot).countItem(item);
    }

    /// The menu carries only a public item identifier and its quantity, never
    /// inventory stacks, names, coordinates or serialized components.
    static int base(@Nullable PortStencil type, Role role) {
        if (type == null || !type.roles().contains(role)
                || role == MEDIUM && type != PortStencil.ASSEMBLER
                || role == COOLING && type != PortStencil.FURNACE) return -1;
        return switch (role) {
            case FEED -> 0;
            case REAGENT, FUEL -> 1;
            case MEDIUM, COOLING -> 5;
            case CELL -> type == PortStencil.INFUSER ? 5 : -1;
            case PRODUCT -> 6;
            case BYPRODUCT -> 7;
            default -> -1;
        };
    }

    private Tray pocket(int index) {
        return index == 0 ? feed : index < 5 ? reagent : index == 5 ? cell : index == 6 ? main : side;
    }

    private static int local(int index) { return index > 0 && index < 5 ? index - 1 : 0; }

    int packed(int index) {
        var tray = pocket(index);
        int slot = local(index);
        if (slot >= tray.getContainerSize()) return 0;
        var stack = tray.getItem(slot);
        return stack.isEmpty() ? 0 : Item.getId(stack.getItem()) << 8 | stack.getCount();
    }

    int revision(int index) { return pocket(index).revision; }

    /// A menu reuses the last real dispatch. Reading the pockets does not
    /// scan or simulate transfer into neighbouring machines, belts or stores.
    int pocketInfo(int index, MachinePorts ports, long tick) {
        var tray = pocket(index);
        if (tray == main || tray == side) {
            long age = tick - tray.observed;
            var role = tray == main ? PRODUCT : BYPRODUCT;
            return tray.lastWait != OutletWait.QUEUED && tray.exit == ports.side(role)
                    && age >= 0 && age <= Math.max(PowerWindow.TICKS, AlloyFurnaceRule.STEP_TICKS)
                    ? tray.lastWait.ordinal() : OutletWait.QUEUED.ordinal();
        }
        var state = owner.getBlockState();
        if (state.getBlock() instanceof WireMillBlock) {
            var level = owner.getLevel();
            return level == null ? 1 : Math.max(1, WireMillBlock.allowance(level, owner.getBlockPos(), tray.getItem(local(index)).getItem()));
        }
        if (state.getBlock() instanceof MineralMillBlock mill) {
            if (tray == feed) return mill.feedCount();
            if (tray == reagent && mill.reagent() != null) return mill.reagent().count();
        }
        if (state.getBlock() instanceof SwageBlock) return SwageBlock.PIECES;
        if (!(state.getBlock() instanceof ElectricWorkshopBlock machine)) return 1;
        var role = tray == feed ? FEED : tray == cell ? CELL : REAGENT;
        return machine.inletLimit(state, role, tray.getItem(local(index)).getItem());
    }

    /// Only the offered pocket can be removed. Work in progress and power
    /// credit live on the machine and are never part of a withdrawal.
    boolean reclaim(Player viewer, int index) {
        if (index < 0 || index >= SLOT_COUNT || packed(index) == 0) return false;
        var tray = pocket(index);
        int slot = local(index);
        if (!MachinePortsMenu.hasRoom(viewer, tray.getItem(slot))) return false;
        var goods = tray.removeItemNoUpdate(slot);
        tray.setChanged();
        viewer.getInventory().placeItemBackInInventory(goods, Prediction.SERVER_ONLY);
        return true;
    }

    Tray tray(Role role) {
        return switch (role) {
            case FEED -> feed;
            case REAGENT, FUEL -> reagent;
            case CELL, COOLING -> cell;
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
        if (SignalLanes.held(level, pos)) return Admission.PAUSED;
        if (stack.isEmpty()) return Admission.WRONG_RECIPE;
        if (!ItemStack.isSameItemSameComponents(stack, stack.getItem().getDefaultInstance())) return Admission.CUSTOM;
        if(state.getBlock() instanceof KilnDryingRack)return KilnDryingRack.admit(level,target,face,stack,commit);
        if(state.getBlock() instanceof ClayWorks.Washer)return ClayWorks.Washer.admit(level,target,face,stack,commit);
        if(state.getBlock() instanceof GravityWash.Deck)return WashLanding.admit(level,target,face,stack,commit);
        if(state.getBlock() instanceof FiringTower || state.getBlock() instanceof FiringTower.Port port && port.role().equals(FiringTower.BELL))
            return FiringTower.admit(level,target,face,stack,commit);
        if(state.getBlock() instanceof FiringTower.Port)return Admission.WRONG_FACE;
        if(state.getBlock() instanceof FoundryRegenerator)
            return FoundryRegenerator.admit(level,target,face,stack,commit);
        if(state.getBlock() instanceof LunariumPart.Socket socket)return socket.admit(level,target,face,stack,commit);
        if(state.getBlock() instanceof InductionHearth.Mouth mouth)
            return mouth.admit(level,target,face,stack,commit);
        return routed(target, MachinePorts.resolve(level, pos, state), face, stack, commit);
    }

    /// Reuse the validated destination, not its inventory. The later item
    /// still travels the normal way and is admitted again on delivery.
    private static Admission routed(ProcessBuffer target, MachinePorts ports, Direction face,
                                    ItemStack stack, boolean commit) {
        var state = target.getBlockState();
        if (state.getBlock() instanceof MachiningPortBlock) {
            if (!MachiningPortBlock.open(state,face)) return Admission.WRONG_FACE;
            if (stack.is(ContentRegistry.IRON_BLANK.get())) return collect(target,FEED,stack,4,commit);
            // Every admitted material has a reserved physical pocket, including the copper strip.
            // Separate throats keep the original copper slot intact in old saves.
            int slot=stack.is(ContentRegistry.COPPER_STRIP.get())?0:stack.is(ContentRegistry.STEEL_PLATE.get())?1:
                    stack.is(ContentRegistry.IRON_PLATE.get())?2:stack.is(ContentRegistry.SHAFT_ITEM.get())?3:
                    stack.is(Items.COPPER_INGOT)?4:stack.is(ContentRegistry.FLUID_PIPE_ITEM.get())?5:
                    stack.is(ContentRegistry.CONTROL_CIRCUIT.get())?6:stack.is(Items.IRON_BARS)?7:
                    stack.is(ContentRegistry.PRECISION_BEARING.get())?8:stack.is(ContentRegistry.MOTOR_COIL.get())?9:
                    stack.is(ContentRegistry.MOON_LENS_ITEM.get())?10:stack.is(ContentRegistry.MOON_STEEL.get())?11:stack.is(ContentRegistry.PLANT_FRAME_ITEM.get())?12:stack.is(TurnWork.stepped())?13:stack.is(TurnWork.forgedRing())?14:-1;
            if(slot>=0){
                if(!commit && target.hatch==null)return Admission.OPEN;
                var pocket=target.workshop().reagent;var stored=pocket.getItem(slot);
                if(!stored.isEmpty()&&!ItemStack.isSameItemSameComponents(stored,stack) || stored.getCount()>=4)return Admission.OCCUPIED;
                if(commit)pocket.setItem(slot,stack.copyWithCount(stored.getCount()+1));
                return Admission.OPEN;
            }
            return Admission.WRONG_RECIPE;
        }
        if (state.getBlock() instanceof ContinuousCasterBlock caster) {
            var role = caster.accepts(stack.getItem()) ? FEED : BlastFoundryBlock.fuel(stack) ? FUEL : null;
            if (role == null) return Admission.WRONG_RECIPE;
            if (ports.side(role) != face) return Admission.WRONG_FACE;
            if (role == FUEL && (!(target.getLevel() instanceof ServerLevel level)
                    || !ContinuousCasterBlock.carbon(level, target.getBlockPos()))) return Admission.WRONG_RECIPE;
            return collect(target, role, stack, role == FUEL ? 1 : CastingRun.INTAKE, commit);
        }
        if (state.getBlock() instanceof WireMillBlock) {
            if (ports.side(FEED) != face) return Admission.WRONG_FACE;
            var level = target.getLevel();
            if (level == null) return Admission.UNLOADED;
            int cap = WireMillBlock.allowance(level, target.getBlockPos(), stack.getItem());
            return cap == 0 ? Admission.WRONG_RECIPE : collect(target, FEED, stack, cap, commit);
        }
        if (state.getBlock() instanceof SwageBlock) {
            var role = stack.is(Items.IRON_NUGGET) ? FEED : stack.is(Items.COPPER_NUGGET) ? REAGENT : null;
            if (role == null) return Admission.WRONG_RECIPE;
            if (ports.side(role) != face) return Admission.WRONG_FACE;
            return collect(target, role, stack, SwageBlock.PIECES, commit);
        }
        if (state.getBlock() instanceof CharcoalKilnBlock) {
            var role = CharcoalKilnBlock.timber(stack) ? FEED : FurnaceFuelPort.ordinary(stack) ? FUEL : null;
            if (role == null) return Admission.WRONG_RECIPE;
            if (ports.side(role) != face) return Admission.WRONG_FACE;
            if (role == FUEL && state.getValue(CharcoalKilnBlock.RECOVERY)) return Admission.PAUSED;
            var level = target.getLevel();
            if (level == null) return Admission.UNLOADED;
            int room = role == FUEL ? 1 : 1 + Integer.bitCount(KilnChamberBlock.sockets(level, target.getBlockPos()));
            return collect(target, role, stack, room, commit);
        }
        if(state.getBlock() instanceof GlassworksBlock.Mouth){
            if(state.getValue(GlassworksBlock.Mouth.OUTLET)||state.getValue(GlassworksBlock.Mouth.FACING)!=face)return Admission.WRONG_FACE;
            if(!(target.getLevel() instanceof ServerLevel l)||!VoxelPlant.read(l,target.getBlockPos()).formed())return Admission.UNLOADED;
            if(stack.is(Items.SAND))return collect(target,FEED,stack,16,commit);
            if(stack.is(Items.CALCITE))return collect(target,REAGENT,stack,4,commit);
            return Admission.WRONG_RECIPE;
        }
        if (state.getBlock() instanceof BlastFoundryBlock) {
            if (!(target.getLevel() instanceof ServerLevel level)) return Admission.UNLOADED;
            int size = BlastFoundryBlock.capacity(level, target.getBlockPos(), state);
            if (size == 0) return Admission.UNLOADED;
            int filter = state.getValue(BlastFoundryBlock.ORE);
            var role = BlastFoundryBlock.accepts(filter, stack) || BlastFoundryBlock.plate(stack, filter, size)
                    ? FEED : BlastFoundryBlock.fuel(stack) ? FUEL : null;
            if (role == null) return Admission.WRONG_RECIPE;
            if (ports.side(role) != face) return Admission.WRONG_FACE;
            return collect(target, role, stack, role == FUEL ? Math.ceilDiv(size, 4) : size, commit);
        }
        if (state.getBlock() instanceof OpticalSpindleBlock) {
            if (face!=ports.side(FEED)) return Admission.WRONG_FACE;
            if (!stack.is(net.minecraft.world.item.Items.GLASS) && !stack.is(io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.SILICA_PLATE.get()))
                return Admission.WRONG_RECIPE;
            return collect(target,FEED,stack,1,commit);
        }
        if (state.getBlock() instanceof MineralMillBlock mill) {
            var need = mill.reagent();
            if (need != null && stack.is(need.item())) return ports.side(REAGENT) == face
                    ? collect(target, REAGENT, stack, need.count(), commit) : Admission.WRONG_FACE;
            if (ports.side(FEED) != face) return Admission.WRONG_FACE;
            if (mill instanceof BucketDockBlock && target.getLevel() instanceof ServerLevel level
                    && RailWater.attached(level, target.getBlockPos(), ports) != null) return Admission.WRONG_FACE;
            return mill.accepts(stack.getItem())
                    && (!(mill instanceof SalvageBenchBlock) || SalvageBenchBlock.admits(target, stack.getItem()))
                    ? collect(target, FEED, stack, mill.feedCount(), commit) : Admission.WRONG_RECIPE;
        }
        if (state.getBlock() instanceof SteamGeneratorBlock) {
            if (SteamGeneratorBlock.maintenance(state)) return Admission.PAUSED;
            if (ports.side(FUEL) != face) return Admission.WRONG_FACE;
            boolean fuel = FurnaceFuelPort.ordinary(stack);
            if (!fuel && !stack.is(ContentRegistry.ETCHED_CRYSTAL.get())) return Admission.WRONG_RECIPE;
            return receive(target, FUEL, fuel ? 0 : 1, stack, commit);
        }
        if (state.getBlock() instanceof AlloyFurnaceBlock) {
            if (stack.is(ContentRegistry.IRON_PLATE.get())) return ports.side(FEED) == face
                    ? receive(target, FEED, 0, stack, commit) : Admission.WRONG_FACE;
            if (FurnaceFuelPort.ordinary(stack)) return ports.side(FUEL) == face
                    ? receive(target, FUEL, 0, stack, commit) : Admission.WRONG_FACE;
            if (!stack.is(ContentRegistry.ARCANE_CHIP.get())) return Admission.WRONG_RECIPE;
            if (ports.side(FUEL) == face) {
                var offered = receive(target, FUEL, 1, stack, commit);
                if (offered != Admission.OCCUPIED || ports.side(COOLING) != face) return offered;
            }
            return ports.side(COOLING) == face
                    ? receive(target, COOLING, 0, stack, commit) : Admission.WRONG_FACE;
        }
        if (state.getBlock() instanceof CrystalRetortBlock) {
            Role inlet = stack.is(Items.SAND) ? FEED : stack.is(Items.AMETHYST_SHARD) ? REAGENT : null;
            if (inlet == null) return Admission.WRONG_RECIPE;
            if (ports.side(inlet) != face) return Admission.WRONG_FACE;
            var world = target.getLevel();
            if (world == null) return Admission.UNLOADED;
            int layout = CrystalBedBlock.layout(world, target.getBlockPos());
            if (CrystalBedBlock.broken(layout)) return Admission.PAUSED;
            int beds = CrystalBedBlock.count(layout);
            if (beds == 0) return receive(target, inlet, 0, stack, commit);
            if (inlet != FEED) return Admission.WRONG_RECIPE;
            if (!commit && target.hatch == null) return Admission.OPEN;
            var tray = target.workshop().tray(FEED);
            int slot = tray.inlet(stack, CrystalRetortBlock.grains(beds));
            if (slot < 0) return Admission.OCCUPIED;
            if (commit) tray.setItem(slot, stack.copyWithCount(1 + tray.getItem(slot).getCount()));
            return Admission.OPEN;
        }
        if (state.getBlock() instanceof MoonInfuserBlock) {
            Role inlet = MoonInfuserBlock.inlet(state, stack);
            if (inlet == null) return Admission.WRONG_RECIPE;
            return ports.side(inlet) == face ? receive(target, inlet, 0, stack, commit) : Admission.WRONG_FACE;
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

    /// A single visible belt or unfiltered chute links one store to several inlets on the same
    /// face. Do not strand a second set of copper on that last tile while the
    /// crystal needed for the first is still in the very same chest.
    /// No reservations: the actual machine admission still runs on arrival.
    static int mixedSupply(ServerLevel level, ProcessBuffer receiver, Direction face, Container store, int first) {
        if (receiver.hatch == null) return first;
        var state = receiver.getBlockState();
        var block = state.getBlock();
        boolean paired = block instanceof MineralMillBlock mill && mill.reagent() != null;
        if (!(block instanceof ElectricWorkshopBlock || block instanceof SteamGeneratorBlock
                || block instanceof AlloyFurnaceBlock || block instanceof SwageBlock || block instanceof BlastFoundryBlock
                || block instanceof CharcoalKilnBlock || block instanceof ContinuousCasterBlock
                || block instanceof CrystalRetortBlock || paired
                || block instanceof MoonInfuserBlock)) return first;
        var pos = receiver.getBlockPos();
        if (!TransportBlockEntity.available(level, pos)) return first;
        var ports = MachinePorts.resolve(level, pos, state);
        var head = store.getItem(first);
        boolean justFirebox = false;
        if (block instanceof BlastFoundryBlock || block instanceof CharcoalKilnBlock || block instanceof ContinuousCasterBlock) {
            if (ports.side(FEED) != face || ports.side(FUEL) != face) return first;
        } else if (block instanceof SwageBlock || block instanceof CrystalRetortBlock || paired) {
            if (ports.side(FEED) != face || ports.side(REAGENT) != face) return first;
        } else if (block instanceof MoonInfuserBlock) {
            if (ports.side(FEED) != face || ports.side(CELL) != face) return first;
        } else if (block instanceof ElectricWorkshopBlock machine) {
            boolean rear = ports.side(FEED) == face;
            boolean top = ports.side(REAGENT) == face;
            boolean cell = ports.type() == PortStencil.ASSEMBLER && ports.side(MEDIUM) == face
                    && ElectricWorkshopBlock.mayUseSideCells(state.getValue(ElectricWorkshopBlock.ASSEMBLY_RECIPE));
            if (!(rear && top || cell && (rear || top) || top && machine.mixedReagent(state, head.getItem()))) return first;
        } else {
            boolean fuel = ports.side(FUEL) == face;
            boolean sheet = block instanceof AlloyFurnaceBlock && ports.side(FEED) == face;
            boolean quench = block instanceof AlloyFurnaceBlock && ports.side(COOLING) == face;
            if (!fuel && !(sheet && quench)) return first;
            justFirebox = fuel && !sheet && !quench;
        }

        var status = admission(level, receiver, face, head, false);
        // Wrong materials, mismatched faces and tagged samples still follow
        // the normal path. This is not an unrequested sorting filter.
        if (status == Admission.PAUSED || status == Admission.UNLOADED) return -1;
        if (status != Admission.OCCUPIED) return first;
        for (int i = first + 1; i < store.getContainerSize(); ++i) {
            var next = store.getItem(i);
            if (next.isEmpty() || next.is(head.getItem())
                    || !ItemStack.isSameItemSameComponents(next, next.getItem().getDefaultInstance())) continue;
            if (routed(receiver, ports, face, next, false) == Admission.OPEN) return i;
        }
        // A plain firebox can still queue a second coal on the belt.
        // Never queue a duplicate permanent module ahead of later fuel,
        // or a second plate ahead of coal when both share one inlet.
        return justFirebox && FurnaceFuelPort.ordinary(head) ? first : -1;
    }

    static Admission collect(ProcessBuffer target, Role role, ItemStack stack, int limit, boolean commit) {
        if (!commit && target.hatch == null) return Admission.OPEN;
        var pocket = target.workshop().tray(role);
        var staged = pocket.getItem(0);
        if (!staged.isEmpty() && !ItemStack.isSameItemSameComponents(staged, stack)
                || staged.getCount() >= limit) return Admission.OCCUPIED;
        if (commit) pocket.setItem(0, stack.copyWithCount(staged.getCount() + 1));
        return Admission.OPEN;
    }

    private static Admission receive(ProcessBuffer target, Role role, int slot, ItemStack stack, boolean commit) {
        if (!commit && target.hatch == null) return Admission.OPEN;
        var pocket = target.workshop().tray(role);
        if (!pocket.getItem(slot).isEmpty()) return Admission.OCCUPIED;
        if (commit) pocket.setItem(slot, stack.copyWithCount(1));
        return Admission.OPEN;
    }

    static @Nullable Tray reserve(ServerLevel level, BlockPos machine, Role role) {
        if (!(TransportBlockEntity.present(level, machine) instanceof ProcessBuffer tank) || tank.hatch == null)
            return null;
        var tray = tank.hatch.tray(role);
        return tray.isEmpty() ? null : tray;
    }

    static @Nullable Tray firebox(ServerLevel level, BlockPos machine) {
        return reserve(level, machine, FUEL);
    }

    /// A receiver may refuse the very first item, before the source has
    /// a tray to show. Keep only the first real refusal, not the receiver.
    record Refusal(Role role, BlockPos port, OutletWait reason) {
        int matching(MachinePorts ports, ProcessBuffer buffer, int slot) {
            if (buffer.mode() != ProcessBuffer.JAMMED || buffer.faultPort() != role
                    || base(ports.type(), role) != slot || !buffer.getBlockPos().relative(ports.side(role)).equals(port))
                return 0;
            return reason.ordinal();
        }
    }

    private static @Nullable Container refused(ProcessBuffer tank, Role role, BlockPos port, OutletWait reason) {
        if (tank.checkingOutputs && tank.refused == null && reason != OutletWait.QUEUED)
            tank.refused = new Refusal(role, port.immutable(), reason);
        return null;
    }

    private static OutletWait why(Admission decision) {
        return switch (decision) {
            case OPEN -> OutletWait.QUEUED;
            case UNLOADED -> OutletWait.UNLOADED;
            case WRONG_FACE -> OutletWait.FACE;
            case PAUSED -> OutletWait.PAUSED;
            case OCCUPIED -> OutletWait.BUSY;
            case WRONG_RECIPE, CUSTOM -> OutletWait.RECIPE;
        };
    }

    static void full(ServerLevel level, BlockPos machine, Role role, BlockPos port) {
        var buffer = ProcessBuffer.get(level, machine, false);
        if (buffer != null) refused(buffer, role, port, OutletWait.FULL);
    }

    /// A down ramp takes goods one block above its base. Use exactly the same
    /// endpoint for the preflight and when a finished batch waits to transfer.
    private static @Nullable BlockEntity endpoint(ServerLevel level, BlockPos machine, BlockPos target) {
        var receiver = TransportBlockEntity.present(level, target);
        if (receiver != null || machine.getY() != target.getY() || !level.isEmptyBlock(target)) return receiver;
        var below = target.below();
        if (!TransportBlockEntity.available(level, below)) return null;
        var lower = TransportBlockEntity.present(level, below);
        return lower instanceof TransportBlockEntity ramp && ramp.getBlockState()
                .getOptionalValue(TransportBlock.SLOPE).orElse(TransportBlock.Slope.FLAT) == TransportBlock.Slope.DOWN
                ? ramp : null;
    }

    private static OutletWait absent(ServerLevel level, BlockPos target) {
        var state = level.getBlockState(target);
        if (state.isAir()) return OutletWait.MISSING;
        if (state.is(Blocks.CHEST) || WorksCrateBlock.dock(state)) return OutletWait.SHUT;
        return OutletWait.INCOMPATIBLE;
    }

    /// A free batch cradle and a working route are both required. A blocked
    /// branch cannot claim another round of ingredients, pump water or power.
    static @Nullable Container output(ServerLevel level, BlockPos machine, Role role, BlockPos target, Item item) {
        return output(level, machine, role, target, item, 1);
    }

    static @Nullable Container output(ServerLevel level, BlockPos machine, Role role, BlockPos target, Item item, int count) {
        var tank = ProcessBuffer.get(level, machine, false);
        if (!TransportBlockEntity.available(level, target))
            return tank == null ? null : refused(tank, role, target, OutletWait.UNLOADED);
        if (tank != null && tank.hatch != null && !tank.hatch.tray(role).isEmpty()) return null;
        var box = MechanicalPressBlock.inventory(level, target);
        if (box != null || tank == null) return box;
        if (tank.getBlockState().getBlock() instanceof SwageBlock && level.getBlockState(target).getBlock() instanceof FormingDieBlock) {
            var face = MachinePorts.resolve(level,machine,tank.getBlockState()).side(role);
            if (!FormingDieBlock.attached(level.getBlockState(target),face)) return refused(tank,role,target,OutletWait.FACE);
            return throughTool(level,tank,target,face,role,item);
        }
        if (role == PRODUCT && tank.getBlockState().getBlock() instanceof BlastFoundryBlock) {
            var first = level.getBlockState(target);
            if (first.getBlock() instanceof CastingTroughBlock || first.getBlock() instanceof CastingDiverterBlock)
                return tap(level, tank, target, first, item, count);
        }
        var endpoint = endpoint(level, machine, target);
        if (endpoint instanceof TransportBlockEntity line) {
            var status = line.intake(level, machine, item);
            if (status != OutletWait.QUEUED) return refused(tank, role, target, status);
        } else if (endpoint instanceof ProcessBuffer receiver) {
            var face = MachinePorts.resolve(level, machine, tank.getBlockState()).side(role).getOpposite();
            var decision = admission(level, receiver, face, item.getDefaultInstance(), false);
            if (decision != Admission.OPEN) return refused(tank, role, target, why(decision));
            // A contiguous launder receives the entire pour or waits. No
            // temporary ore form exists that a player could pick up twice.
            if (role == PRODUCT && tank.getBlockState().getBlock() instanceof BlastFoundryBlock
                    && receiver.getBlockState().getBlock() instanceof ContinuousCasterBlock caster
                    && caster.accepts(item)) {
                if (receiver.staged(FEED, item) + count > CastingRun.INTAKE)
                    return refused(tank, role, target, OutletWait.FULL);
                return receiver.workshop().feed;
            }
            /// A bolted-on winder seats a whole draw in the same transaction.
            /// Keep the ordinary outlet if only half a strip fits: a leftover
            /// single wire from an ingot still has to be pairable.
            if (role == PRODUCT && item == ContentRegistry.COPPER_WIRE.get()
                    && tank.getBlockState().getBlock() instanceof WireMillBlock
                    && receiver.getBlockState().getBlock() instanceof WireMillBlock
                    && receiver.staged(FEED, item) + count <= WireMillBlock.allowance(level, target, item))
                return receiver.workshop().feed;
        } else {
            return tank.checkingOutputs ? refused(tank, role, target, absent(level, target)) : null;
        }
        return tank.workshop().tray(role);
    }

    /// The cold arm has no inventory. Crates reserve a whole batch, while
    /// a belt takes ingots one by one from the original output cradle.
    private static @Nullable Container mould(ServerLevel level, ProcessBuffer tank, BlockPos valve,
                                             BlockState state, Item item) {
        var side = CastingDiverterBlock.branch(state);
        return throughTool(level,tank,valve,side,PRODUCT,item);
    }
    private static @Nullable Container throughTool(ServerLevel level, ProcessBuffer tank, BlockPos valve,
                                                  Direction side, Role role, Item item) {
        var out = valve.relative(side);
        if (!TransportBlockEntity.available(level, out) || !ComparatorOutput.canNotify(level, out))
            return refused(tank, role, valve, OutletWait.UNLOADED);
        var crate = MechanicalPressBlock.inventory(level, out);
        if (crate != null) return crate;
        var receiver = endpoint(level, valve, out);
        if (receiver instanceof TransportBlockEntity line && line.getBlockState().getBlock() instanceof TransportBlock.Belt) {
            var result = line.intake(level, valve, item);
            return result == OutletWait.QUEUED ? tank.workshop().tray(role) : refused(tank, role, valve, result);
        }
        return refused(tank, role, valve, absent(level, out));
    }

    private static @Nullable Container tap(ServerLevel level, ProcessBuffer tank, BlockPos first,
                                             BlockState state, Item item, int count) {
        var entry = MachinePorts.resolve(level, tank.getBlockPos(), tank.getBlockState()).side(PRODUCT).getOpposite();
        if (!entry.getAxis().isHorizontal()) return refused(tank, PRODUCT, first, OutletWait.FACE);
        boolean diverter = state.getBlock() instanceof CastingDiverterBlock;
        boolean molten = item == Items.IRON_INGOT || item == Items.COPPER_INGOT;
        if (diverter) {
            if (state.getValue(CastingTroughBlock.FACING) != entry.getOpposite())
                return refused(tank, PRODUCT, first, OutletWait.FACE);
            if (!level.isAreaLoaded(first, 2)) return refused(tank, PRODUCT, first, OutletWait.UNLOADED);
            if (!molten || level.hasNeighborSignal(first)) return mould(level, tank, first, state, item);
        } else if (!molten) return refused(tank, PRODUCT, first, OutletWait.RECIPE);
        // A broken or unloaded hot path is never treated as overflow.
        var route = CastingTroughBlock.trace(level, first, entry, null);
        if (route.failure() != null) return refused(tank, PRODUCT, first, route.failure());
        if (!ComparatorOutput.canNotify(level, route.end()))
            return refused(tank, PRODUCT, first, OutletWait.UNLOADED);
        var receiver = ProcessBuffer.get(level, route.end(), false);
        if (receiver == null || !(receiver.getBlockState().getBlock() instanceof ContinuousCasterBlock))
            return refused(tank, PRODUCT, first, OutletWait.MISSING);
        var decision = admission(level, receiver, route.inlet(), item.getDefaultInstance(), false);
        if (decision != Admission.OPEN) {
            if (diverter && (decision == Admission.OCCUPIED || decision == Admission.PAUSED))
                return mould(level, tank, first, state, item);
            return refused(tank, PRODUCT, first, why(decision));
        }
        if (receiver.staged(FEED, item) + count > CastingRun.INTAKE)
            return diverter ? mould(level, tank, first, state, item) : refused(tank, PRODUCT, first, OutletWait.FULL);
        return receiver.workshop().feed;
    }

    /// A belt pulls a single part on its own schedule, just as it would from a chest.
    static @Nullable Container source(ServerLevel level, ProcessBuffer tank, Direction face, @Nullable Item filter) {
        if(tank.getBlockState().getBlock() instanceof MachiningPortBlock){
            if(tank.hatch==null || !MachiningPortBlock.open(tank.getBlockState(),face) ||
                 SignalLanes.held(level,tank.getBlockPos()) || tank.hatch.main.isEmpty())return null;
            return filter==null || tank.hatch.main.getItem(0).is(filter) ? tank.hatch.main : null;
        }
        if (tank.hatch == null || !(tank.getBlockState().getBlock() instanceof MoonInfuserBlock
                || tank.getBlockState().getBlock() instanceof ElectricWorkshopBlock
                || tank.getBlockState().getBlock() instanceof WireMillBlock
                || tank.getBlockState().getBlock() instanceof SwageBlock
                || tank.getBlockState().getBlock() instanceof OpticalSpindleBlock
                || tank.getBlockState().getBlock() instanceof AnnealingRollBlock
                || tank.getBlockState().getBlock() instanceof MineralMillBlock
                || tank.getBlockState().getBlock() instanceof HydroHoistBlock
                || tank.getBlockState().getBlock() instanceof CrystalPanBlock
                || tank.getBlockState().getBlock() instanceof CoppiceMillBlock
                || tank.getBlockState().getBlock() instanceof BlastFoundryBlock
                || tank.getBlockState().getBlock() instanceof CharcoalKilnBlock
                || tank.getBlockState().getBlock() instanceof CrystalRetortBlock
                || tank.getBlockState().getBlock() instanceof AlloyFurnaceBlock)) return null;
        var ports = MachinePorts.resolve(level, tank.getBlockPos(), tank.getBlockState());
        for (Role role : OUTPUTS) {
            var tray = tank.hatch.tray(role);
            if (tray.isEmpty() || ports.side(role) != face) continue;
            if (filter == null || tray.getItem(0).is(filter)) return tray;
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
            if (!TransportBlockEntity.available(level, target)) {
                tray.held(level, face, OutletWait.UNLOADED);
                continue;
            }
            var origin = pos;
            var output = face;
            var outlet = level.getBlockState(target);
            boolean mould = role == PRODUCT && owner.getBlockState().getBlock() instanceof BlastFoundryBlock
                    && outlet.getBlock() instanceof CastingDiverterBlock;
            boolean forming = owner.getBlockState().getBlock() instanceof SwageBlock && outlet.getBlock() instanceof FormingDieBlock;
            if (forming) {
                if (!FormingDieBlock.attached(outlet,face)) { tray.held(level,face,OutletWait.FACE); continue; }
                origin = target;
                target = origin.relative(face);
                if (!TransportBlockEntity.available(level,target)) { tray.held(level,face,OutletWait.UNLOADED); continue; }
            } else if (mould) {
                if (outlet.getValue(CastingTroughBlock.FACING) != face) {
                    tray.held(level, face, OutletWait.FACE);
                    continue;
                }
                origin = target;
                output = CastingDiverterBlock.branch(outlet);
                target = origin.relative(output);
                if (!TransportBlockEntity.available(level, target)) {
                    tray.held(level, face, OutletWait.UNLOADED);
                    continue;
                }
            }
            var endpoint = endpoint(level, origin, target);
            var stock = tray.getItem(0);
            if ((mould || forming) && endpoint instanceof TransportBlockEntity line) {
                var result = line.takeCast(level, origin, output, tray);
                if (!tray.isEmpty()) tray.held(level, face, result);
            } else if (!mould && !forming && endpoint instanceof ProcessBuffer receiver) {
                var result = admission(level, receiver, face.getOpposite(), stock, true);
                if (result == Admission.OPEN) tray.removeItem(0, 1);
                else tray.held(level, face, why(result));
            } else if (endpoint instanceof TransportBlockEntity line) {
                line.sideLoad(level, face, tray);
                if (!tray.isEmpty()) tray.held(level, face, line.intake(level, pos, stock.getItem()));
            } else {
                var crate = MechanicalPressBlock.inventory(level, target);
                var slot = MechanicalPressBlock.findOutput(crate, stock.copyWithCount(1));
                if (slot == null) {
                    tray.held(level, face, crate == null ? absent(level, target) : OutletWait.FULL);
                } else if (!slot.canSetItem(level, target)) {
                    tray.held(level, face, OutletWait.SHUT);
                } else {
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
        if (!(owner.getBlockState().getBlock() instanceof MachiningPortBlock)
                && !(owner.getBlockState().getBlock() instanceof MoonInfuserBlock)
                && !(owner.getBlockState().getBlock() instanceof ElectricWorkshopBlock)
                && !(owner.getBlockState().getBlock() instanceof SteamGeneratorBlock)
                && !(owner.getBlockState().getBlock() instanceof OpticalSpindleBlock)
                && !(owner.getBlockState().getBlock() instanceof AnnealingRollBlock)
                && !(owner.getBlockState().getBlock() instanceof MineralMillBlock)
                && !(owner.getBlockState().getBlock() instanceof HydroHoistBlock)
                && !(owner.getBlockState().getBlock() instanceof CrystalPanBlock)
                && !(owner.getBlockState().getBlock() instanceof CoppiceMillBlock)
                && !(owner.getBlockState().getBlock() instanceof BlastFoundryBlock)
                && !(owner.getBlockState().getBlock() instanceof CharcoalKilnBlock)
                && !(owner.getBlockState().getBlock() instanceof WireMillBlock)
                && !(owner.getBlockState().getBlock() instanceof SwageBlock)
                && !(owner.getBlockState().getBlock() instanceof CrystalRetortBlock)
                && !(owner.getBlockState().getBlock() instanceof AlloyFurnaceBlock)
                && !(owner.getBlockState().getBlock() instanceof GravityWash.Deck)
                && !(owner.getBlockState().getBlock() instanceof ClayWorks.Washer) && !(owner.getBlockState().getBlock() instanceof ClayWorks.Platen)
                && !(owner.getBlockState().getBlock() instanceof KilnDryingRack)
                && !(owner.getBlockState().getBlock() instanceof GangueScreen)
                && !(owner.getBlockState().getBlock() instanceof FiringTower) && !(owner.getBlockState().getBlock() instanceof FiringTower.Port)
                && !(owner.getBlockState().getBlock() instanceof FoundryRegenerator)
                && !(owner.getBlockState().getBlock() instanceof InductionHearth.Mouth)) return null;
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
