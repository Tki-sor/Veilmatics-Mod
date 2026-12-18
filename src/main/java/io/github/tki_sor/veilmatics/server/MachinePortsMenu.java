package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Coppice;
import io.github.tki_sor.veilmatics.simulation.HotBlast;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.WetCurtain;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class MachinePortsMenu extends AbstractContainerMenu {
    public static final MenuType<MachinePortsMenu> TYPE = IMenuTypeExtension.create(
            (id,inventory,buffer) -> {
                var menu = new MachinePortsMenu(id,null,BlockPos.ZERO,null,0,TurbineSurvey.read(buffer));
                menu.roof = RainSurvey.read(buffer);
                if (CanopySurvey.present(buffer)) {
                    menu.canopy = new CanopySurvey();
                    menu.addDataSlots(menu.canopy);
                }
                return menu;
            });
    private static final PortStencil[] MACHINES = PortStencil.values();
    private static final Direction[] FACES = Direction.values();
    private static final int MODEL = 0, FRONT = 1, DRAWING = 2, SERIAL = 4, MAY_EDIT = 5,
            WATER = 6, LAVA = 7, PROGRAM = 8, LOAD = 9, DEMAND = 11, STOCK = 13, FLOOR = 15, HEAT = 16,
            AIR = 18, INTAKE = 19, DELIVERY = 21, SIGNAL = 23, HATCH = 24;
    private static final int FLOOR_REQUEST = 0xF000, GEAR_REQUEST = 0xF020, MARK_REQUEST = 0xF030,
            BANK_REQUEST = 0xF040, BLAST_REQUEST = 0xF050;
    /// The service tank carries only water. Its second fluid word holds the bank.
    private static final int CISTERN = LAVA;
    // A relay has neither its own inlet tank nor a cooling jacket.
    private static final int DRAW_BUDGET = INTAKE, RECEIVING_SPACE = HEAT;
    // Neither the cooling jacket nor its fin controls are present in a mirror field.
    private static final int MIRRORS_LOW = HEAT, MIRRORS_HIGH = AIR;
    private static final int PROCESS = HATCH + 2 * WorkshopHatch.SLOT_COUNT;
    private static final int ASSEMBLY = 0xF200, STRIP_ORDER = 0xF400;
    private AssemblyProgram.@Nullable Station station;
    private static final int TAKE = 0xF100, RECEIPT = PROCESS + 1;
    private static final int POCKET_NOTE = RECEIPT + WorkshopHatch.SLOT_COUNT;
    private static final int COURSES = POCKET_NOTE + WorkshopHatch.SLOT_COUNT, COLUMN = COURSES + 1;
    private static final int CURTAINS = COLUMN + 1, EVAPORATED = CURTAINS + 1, REJECTED = EVAPORATED + 1;
    private static final int SALVAGE = REJECTED + 1;
    private final SimpleContainerData data = new SimpleContainerData(SALVAGE + 2);
    private final int[] revisions = new int[WorkshopHatch.SLOT_COUNT];
    private @Nullable WorkshopHatch shown;
    private final @Nullable ServerPlayer owner;
    private final BlockPos site;
    private final @Nullable ServerLevel origin;
    private final @Nullable MachinePorts starting;
    private @Nullable MachinePorts seen;
    private @Nullable RainSurvey roof;
    private @Nullable CanopySurvey canopy;
    private final @Nullable TurbineSurvey turbines;
    private long nextReading;
    private ItemStack display = ItemStack.EMPTY;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.MENU,Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"machine_ports"),() -> TYPE);
    }

    public static boolean open(ServerPlayer player, BlockPos pos, Supplier<Component> status) {
        return open(player,pos);
    }

    public static boolean open(ServerPlayer player, BlockPos pos) {
        return openAt(player, pos, 0, false);
    }

    static boolean openAt(ServerPlayer player, BlockPos pos, int row) {
        return openAt(player, pos, row, true);
    }

    private static boolean openAt(ServerPlayer player, BlockPos pos, int row, boolean direct) {
        var level = player.level();
        if (!level.hasChunkAt(pos) || !player.isWithinBlockInteractionRange(pos,0)) return false;
        var state = level.getBlockState(pos);
        var ports = MachinePorts.resolve(level,pos,state);
        if (ports.type() == null || row < 0 || row >= ports.type().roles().size()) return false;
        var meters = ports.type() == PortStencil.EXHAUST && MachinePorts.permitted(player,level,pos)
                ? new TurbineSurvey(pos) : null;
        return player.openMenu(new SimpleMenuProvider((id,inv,who) ->
                new MachinePortsMenu(id, player, pos, ports, direct ? row | 0x40 : row, meters),state.getBlock().getName()) {
            @Override public void writeClientSideData(ServerPlayer viewer, AbstractContainerMenu menu,
                                                      RegistryFriendlyByteBuf out) {
                if (meters != null && viewer == player) {
                    meters.write(out);
                    return;
                }
                if (menu instanceof MachinePortsMenu bench && viewer == player && bench.canopy != null) {
                    bench.canopy.write(out);
                    return;
                }
                // One compact snapshot for a permitted tank only. Never poll
                // 25 columns from collect(), which also runs on ordinary pumps.
                if (menu instanceof MachinePortsMenu bench && viewer == player
                        && bench.machine() == PortStencil.TANK && bench.editable()) {
                    var survey = RainSurvey.take(level, pos, bench.courses());
                    if (survey != null) survey.write(out);
                }
            }
        }).isPresent();
    }

    private MachinePortsMenu(int id, @Nullable ServerPlayer owner, BlockPos pos, @Nullable MachinePorts ports,
                             int row, @Nullable TurbineSurvey turbines) {
        super(TYPE,id);
        this.owner = owner;
        this.origin = owner == null ? null : owner.level();
        this.site = pos.immutable();
        this.starting = ports;
        this.turbines = turbines;
        if (ports != null && ports.type() == PortStencil.COPPICE) canopy = new CanopySurvey();
        if (ports != null) {
            // One initial data word: the requested row is delivered only with
            // the actual opened menu, never held over for the next machine.
            data.set(MODEL, (row << 8) | (ports.type().ordinal() + 1));
            data.set(FRONT,ports.front().ordinal());
            collect();
        }
        addDataSlots(data);
        if (turbines != null) addDataSlots(turbines);
        if (canopy != null) addDataSlots(canopy);
    }

    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

    @Override
    public boolean stillValid(Player viewer) {
        if (owner == null) return true;
        if (viewer != owner || viewer.level() != origin || starting == null || !viewer.isAlive() || !viewer.isWithinBlockInteractionRange(site,0)) return false;
        var level = owner.level();
        return level.hasChunkAt(site) && PortStencil.of(level.getBlockState(site)) == starting.type();
    }

    /// One compare-and-set, including when a six-role plan is applied in full.
    @Override
    public boolean clickMenuButton(Player viewer, int request) {
        if (owner == null || request < 0 || !stillValid(viewer) || viewer.containerMenu != this) return false;
        var level = owner.level();
        if (!MachinePorts.permitted(owner,level,site)) return false;
        var state = level.getBlockState(site);
        var now = MachinePorts.resolve(level,site,state);
        int code = request & 0xFFFF;
        boolean take = code >= TAKE && code < TAKE + WorkshopHatch.SLOT_COUNT;
        if (request >>> 16 != data.get(take ? RECEIPT + code - TAKE : SERIAL) || !now.equals(seen) || now.type() == null
                || now.type() == PortStencil.SALVAGE && SalvageBenchBlock.selection(level, site) != salvageOrder()
                || now.type() == PortStencil.TANK && ProcessBuffer.valve(level, site).floorBuckets() != floorBuckets()
                || now.type() == PortStencil.WEIR && state.getValue(WeirBlock.MARK) != weirMark()
                || now.type() == PortStencil.DRUM && state.getValue(SteamDrumBlock.POLICY) != drumPolicy()
                || now.type() == PortStencil.BLAST && state.getValue(BlastFoundryBlock.GENTLE) != blastGentle()
                || now.type() == PortStencil.RELAY && state.getValue(RelayPumpBlock.GEAR) != relayGear()) {
            broadcastChanges();
            return false;
        }
        if (code >= ASSEMBLY && code < ASSEMBLY + 512) {
            if (station == null) return false;
            var actual = AssemblyProgram.inspect(owner, site);
            boolean changed = actual.equals(station) && actual.apply(owner, code - ASSEMBLY);
            broadcastChanges();
            return changed;
        }
        if (take) {
            var buffer = ProcessBuffer.get(level, site, false);
            int slot = code - TAKE;
            // Recheck the identity and the item. Even replacing a machine or
            // refilling an identical stack in the same tick voids the receipt.
            boolean moved = shown != null && buffer != null && shown == buffer.hatch
                    && !buffer.isRemoved() && shown.revision(slot) == revisions[slot]
                    && shown.packed(slot) == read(HATCH + slot * 2) && shown.reclaim(viewer, slot);
            broadcastChanges();
            return moved;
        }
        if (now.type() == PortStencil.SALVAGE && code >= STRIP_ORDER) {
            if (!SalvageBenchBlock.change(level, site, code - STRIP_ORDER)) return false;
            broadcastChanges();
            return true;
        }
        if (now.type() == PortStencil.TANK && code >= FLOOR_REQUEST && code <= FLOOR_REQUEST + 16) {
            if (!ProcessBuffer.adjustValve(level, site, code - FLOOR_REQUEST)) return false;
            broadcastChanges();
            return true;
        }
        if (now.type() == PortStencil.DRUM && code >= BANK_REQUEST && code <= BANK_REQUEST + 2) {
            if (!SteamDrumBlock.adjust(level,site,state,code-BANK_REQUEST)) return false;
            broadcastChanges();
            return true;
        }
        if (now.type() == PortStencil.RELAY && code >= GEAR_REQUEST && code <= GEAR_REQUEST + 2) {
            if (!RelayPumpBlock.shift(level, site, state, code - GEAR_REQUEST)) return false;
            broadcastChanges();
            return true;
        }
        if (now.type() == PortStencil.WEIR && code >= MARK_REQUEST && code <= MARK_REQUEST + 3) {
            if (!level.setBlockAndUpdate(site,state.setValue(WeirBlock.MARK,code - MARK_REQUEST))) return false;
            broadcastChanges();
            return true;
        }
        if (now.type() == PortStencil.BLAST && code >= BLAST_REQUEST && code <= BLAST_REQUEST + 1) {
            if (!level.setBlockAndUpdate(site,state.setValue(BlastFoundryBlock.GENTLE, code != BLAST_REQUEST))) return false;
            broadcastChanges();
            return true;
        }
        if (!PortPlan.valid(now.type(),code)) return false;
        var next = new PortPlan(now.type(),code).facing(now.front());
        if(now.type()==PortStencil.HALL_PRESS_BED&&next.side(MachinePorts.Role.FEED)!=now.side(MachinePorts.Role.FEED)
                &&PressBedSeat.stagedAt(level,site)){
            owner.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("status.veilmatics.press_bed.transfer.mouth_busy"));
            return false;
        }
        if (!next.write(level,site,state)) return false;
        broadcastChanges();
        return true;
    }

    @Override public void broadcastChanges() {
        collect();
        super.broadcastChanges();
    }

    private void collect() {
        if (owner == null || !stillValid(owner)) return;
        var level = owner.level();
        var state = level.getBlockState(site);
        var current = MachinePorts.resolve(level,site,state);
        // Another operator may adjust a gear or the cold reserve without moving a connection.
        // Give both controls the same optimistic lock, but never invalidate an edit because the water level moved.
        boolean rewired = !current.equals(seen);
        if (current.type() == PortStencil.LOCATOR || current.type() == PortStencil.JIG) {
            var pair = AssemblyProgram.inspect(owner, site);
            rewired |= !pair.equals(station);
            station = pair;
            data.set(PROGRAM, pair.state().ordinal());
        }
        if (current.type() == PortStencil.WIRE) data.set(SALVAGE+1,WindingCharge.instrument(level,site));
        if (current.type() == PortStencil.SALVAGE) {
            int cut = SalvageBenchBlock.selection(level, site);
            rewired |= cut != salvageOrder();
            data.set(SALVAGE, cut);
        }
        if (rewired || current.type() == PortStencil.TANK
                && ProcessBuffer.valve(level, site).floorBuckets() != floorBuckets()
                || current.type() == PortStencil.WEIR && state.getValue(WeirBlock.MARK) != weirMark()
                || current.type() == PortStencil.DRUM && state.getValue(SteamDrumBlock.POLICY) != drumPolicy()
                || current.type() == PortStencil.BLAST && state.getValue(BlastFoundryBlock.GENTLE) != blastGentle()
                || current.type() == PortStencil.RELAY && state.getValue(RelayPumpBlock.GEAR) != relayGear()) {
            data.set(FRONT,current.front().ordinal());
            put(DRAWING,PortPlan.of(current).code());
            data.set(SERIAL,data.get(SERIAL) % 0x7FFF + 1);
            seen = current;
        }
        var load = PowerCircuit.instrument(level,site,state);
        put(LOAD,load.paid());
        put(DEMAND,load.demand());
        if (state.getBlock() instanceof GravityWinchBlock && TransportBlockEntity.present(level, site) instanceof Counterweight winch) {
            var rack = winch.rack(level);
            var phase = winch.state(level, rack);
            data.set(PROGRAM, phase.encode(rack));
            put(STOCK, winch.joules());
            int lifting = winch.liftW(level.getGameTime());
            if (lifting > 0) {
                put(LOAD, lifting);
                put(DEMAND, lifting);
            }
        } else put(STOCK,EnergyBuffer.storedJ(level,site,state));
        data.set(MAY_EDIT,MachinePorts.permitted(owner,level,site) ? 1 : 0);
        if (state.getBlock() instanceof TwinOutfeedBlock && level.getBlockEntity(site) instanceof TwinOutfeedEntity splitter)
            data.set(PROGRAM, splitter.coupled() ? 1 : 0);
        if (state.getBlock() instanceof ShuttleValveBlock)
            data.set(PROGRAM, state.getValue(ShuttleValveBlock.POWERED) ? 1 : 0);
        if (state.getBlock() instanceof PickerArmBlock)
            data.set(PROGRAM, !state.getValue(PickerArmBlock.ROTARY) ? 0
                    : PickerArmBlock.inline(state, current) ? 1 : 2);
        if (state.getBlock() instanceof MechanicalPressBlock)
            data.set(PROGRAM, MechanicalPressBlock.program(level, site, state, data.get(MAY_EDIT) != 0));
        if (state.getBlock() instanceof WeirBlock && TransportBlockEntity.present(level,site) instanceof WeirBlock.Flume weir) {
            data.set(FLOOR,state.getValue(WeirBlock.MARK));
            data.set(PROGRAM,weir.stage().ordinal());
            long now = level.getGameTime();
            put(INTAKE,weir.main(now));
            put(DELIVERY,weir.spill(now));
        }
        if (state.getBlock() instanceof HeadRunnerBlock
                && TransportBlockEntity.present(level, site) instanceof HeadRunnerBlock.Spindle rotor) {
            // A runner has no own water, heat or reserve slots. Hold the
            // source sample on the same frame as its earned work.
            int amount = rotor.lastMb(level.getGameTime());
            put(INTAKE, rotor.sourceMb);
            put(DELIVERY, amount);
            data.set(FLOOR, rotor.reserveMb);
            data.set(AIR, rotor.delta16 + 2048);
            data.set(HEAT, amount > 0 ? rotor.earnedUnits() : 0);
            data.set(PROGRAM, rotor.stage().ordinal() | rotor.stepCount() << 4);
        }
        if (state.getBlock() instanceof RefluxStillBlock
                && TransportBlockEntity.present(level, site) instanceof RefluxDrive drive) {
            var view = RefluxStillBlock.TOWER.read(level, site);
            long now = level.getGameTime();
            var phase = view.active() ? drive.phase(now) : RefluxStillBlock.Phase.of(view);
            data.set(PROCESS, phase.mode | (phase.ordinal() << 4) | (phase.faultRow() << 12));
            data.set(WATER, drive.pendingMb());
            data.set(PROGRAM, drive.tiers(view) | (view.parts().size() << 4));
            put(INTAKE, drive.recent(now, true));
            put(DELIVERY, drive.recent(now, false));
        }
        boolean relay = state.getBlock() instanceof RelayPumpBlock;
        if (relay || state.getBlock() instanceof RiverPumpBlock) {
            var drive = TransportBlockEntity.present(level, site) instanceof HydraulicDrive unit ? unit : null;
            int process = drive == null ? 0 : drive.mode();
            if (relay) {
                data.set(FLOOR, state.getValue(RelayPumpBlock.GEAR));
                put(DRAW_BUDGET, drive == null ? -1 : drive.drawBudget);
                put(RECEIVING_SPACE, drive == null ? -1 : drive.receivingSpace);
                data.set(AIR,drive==null?0:drive.liftWork);
                var phase = RelayPumpBlock.Phase.byCode(drive == null ? 0 : drive.relayPhase());
                process |= (phase.ordinal() << 4) | (phase.faultRow() << 12);
            }
            data.set(PROCESS, process);
            data.set(PROGRAM, drive == null ? 0 : drive.meter());
            put(DELIVERY, drive == null ? 0 : drive.recent(level.getGameTime()));
        }
        if (state.getBlock() instanceof ProcessBuffer.Host) {
            var buffer = ProcessBuffer.get(level, site, false);
            if (state.getBlock() instanceof MoonInfuserBlock || state.getBlock() instanceof ElectricWorkshopBlock
                    || state.getBlock() instanceof SteamGeneratorBlock
                    || state.getBlock() instanceof WireMillBlock
                    || state.getBlock() instanceof SwageBlock
                    || state.getBlock() instanceof MineralMillBlock || state.getBlock() instanceof HydroHoistBlock
                    || state.getBlock() instanceof CrystalPanBlock || state.getBlock() instanceof CoppiceMillBlock
                    || state.getBlock() instanceof CharcoalKilnBlock
                    || state.getBlock() instanceof BlastFoundryBlock
                    || state.getBlock() instanceof CrystalRetortBlock
                    || state.getBlock() instanceof AlloyFurnaceBlock) {
                var hatch = buffer != null && data.get(MAY_EDIT) != 0 ? buffer.hatch : null;
                for (int i = 0; i < WorkshopHatch.SLOT_COUNT; i++) {
                    int item = hatch == null ? 0 : hatch.packed(i);
                    int revision = hatch == null ? 0 : hatch.revision(i);
                    int note = item == 0 ? 0 : hatch.pocketInfo(i, current, level.getGameTime());
                    if (i >= 6 && item == 0 && buffer != null && buffer.refused != null && data.get(MAY_EDIT) != 0)
                        note = buffer.refused.matching(current, buffer, i);
                    data.set(POCKET_NOTE + i, note);
                    if (item != read(HATCH + i * 2) || item != 0 && (hatch != shown || rewired || revisions[i] != revision)) {
                        put(HATCH + i * 2, item);
                        data.set(RECEIPT + i, data.get(RECEIPT + i) % 0x7FFF + 1);
                    }
                    revisions[i] = revision;
                }
                shown = hatch;
            }
            data.set(PROCESS, buffer == null ? 0 : processWord(current.type(), buffer));
            if (state.getBlock() instanceof BucketDockBlock) {
                // Pressure budget, not a local tank. Don't traverse the line every menu tick.
                int direction = recipe() & BucketDockBlock.PROGRAM;
                if (level.getGameTime() >= nextReading || data.get(PROGRAM) != direction || rewired) {
                    nextReading = level.getGameTime() + 10;
                    data.set(PROGRAM, direction);
                    data.set(WATER, BucketDockBlock.allowance(level, site, current, direction));
                }
            } else data.set(WATER, buffer == null ? 0 : buffer.waterMb());
            data.set(LAVA, buffer == null ? 0 : buffer.lavaMb());
            if (!(state.getBlock() instanceof ExhaustTurbineBlock)) {
                data.set(FLOOR, buffer == null ? 0 : buffer.floorBuckets());
                put(INTAKE, buffer == null ? 0 : buffer.recent(level.getGameTime(), true));
                put(DELIVERY, buffer == null ? 0 : buffer.recent(level.getGameTime(), false));
            }
            data.set(SIGNAL, SurgeTankBlock.paused(level, site) ? 1 : 0);
            if (state.getBlock() instanceof SurgeTankBlock && buffer != null) {
                var stack = buffer.column(level);
                data.set(COURSES, stack == null ? 0 : stack.rows());
                // The overhead value (0..32000 mB) fits the signed menu protocol.
                data.set(COLUMN, stack == null ? 0 : stack.overhead());
                data.set(CISTERN, CisternBlock.reading(level, site));
                var jacket = buffer.jacket(level);
                put(HEAT, jacket.heatJ());
                // Tanks have no recipe: six low bits mark exchanger positions, then their shared air paths.
                data.set(PROGRAM, buffer.finRoots() | (jacket.ducts() << 6));
                data.set(AIR, readJacket(level, site));
                collectCurtains(level, buffer);
                data.set(SIGNAL, data.get(SIGNAL) | (RecuperatorBlock.reserve(level, site) << 1));
            }
            if (state.getBlock() instanceof SteamGeneratorBlock)
                data.set(PROGRAM, buffer == null ? 0 : buffer.boilerFeed(level.getGameTime()));
            if (state.getBlock() instanceof SunwellBlock) {
                var survey = buffer == null ? SolarField.Map.CLEAR : buffer.sun;
                data.set(PROGRAM, survey.code());
                put(MIRRORS_LOW, (int) survey.mirrors());
                data.set(MIRRORS_HIGH, (int) (survey.mirrors() >>> 32));
            }
            if (state.getBlock() instanceof SteamDrumBlock) {
                var bank=SteamDrumBlock.reserve(level,site);
                data.set(PROGRAM,bank.packed());
                data.set(FLOOR,state.getValue(SteamDrumBlock.POLICY));
                data.set(SIGNAL,PowerDispatch.terminalOpen(level,site) ? 0 : 1);
                put(STOCK,bank.energyJ());
            }
            if (state.getBlock() instanceof ExhaustTurbineBlock && level.getGameTime() >= nextReading) {
                nextReading = level.getGameTime() + 5;
                var bank = ExhaustBank.inspect(level, site);
                data.set(PROGRAM, bank.code());
                data.set(FLOOR, bank.capacityJ());
                put(HEAT, bank.grossNameplate());
                var station = bank.meter(level, turbines());
                put(INTAKE, 2 * station.actualJ());
                put(DELIVERY, 2 * station.requestedJ());
            }
            if (state.getBlock() instanceof ImpulseTurbineBlock || state.getBlock() instanceof SteamEngineBlock)
                data.set(PROGRAM, ImpulseTurbineBlock.inspect(level, site, state).ordinal());
            if (state.getBlock() instanceof MoonInfuserBlock) data.set(PROGRAM, MoonInfuserBlock.dial(state));
            if (state.getBlock() instanceof AlloyFurnaceBlock)
                data.set(PROGRAM, AlloyFurnaceBlock.pipedQuench(level, site) ? 0x20 : 0);
            if (state.getBlock() instanceof WireMillBlock || state.getBlock() instanceof GearLatheBlock)
                data.set(PROGRAM, buffer == null ? 0 : buffer.recipe());
            if (state.getBlock() instanceof ContinuousCasterBlock) {
                int code = buffer == null ? 0 : buffer.recipe();
                int rack = io.github.tki_sor.veilmatics.simulation.CastingRun.rack(code);
                data.set(PROGRAM, (code & 0x7ff) | ChillRollBlock.size(rack) << 11
                        | (ContinuousCasterBlock.carbon(level, site) ? 0x4000 : 0));
            }
            // Leave the low recipe bits intact for the material labels.
            // Only the kiln renderer needs the intervening path bits.
            if (state.getBlock() instanceof GlassKilnBlock)
                data.set(PROGRAM, buffer == null ? 0 : (buffer.recipe() & 255) | (buffer.recipe() >>> 25) << 8);
            if (state.getBlock() instanceof CharcoalKilnBlock) {
                var charge = buffer == null ? null : buffer.kiln;
                data.set(PROGRAM, charge == null ? 0 : charge.stage());
                data.set(AIR, KilnChamberBlock.sockets(level, site)
                        | (state.getValue(CharcoalKilnBlock.HEAT) << 6)
                        | (state.getValue(CharcoalKilnBlock.RECOVERY) ? 512 : 0)
                        | (charge == null ? 0 : 1024));
            }
            if (state.getBlock() instanceof BlastFoundryBlock) {
                var hot = BlastFoundryBlock.column(level, site, state);
                int gear = hot.ready() ? Math.max(0, BlastStoveBlock.mounts(level, site, hot.courses())) : 0;
                data.set(SIGNAL, data.get(SIGNAL) & 1 | (gear & 0xfff) << 1);
                // The tank row slot is unused for this machine. Retain all
                // twelve positions, not just their sum, for the JEI drawing.
                data.set(COURSES, gear >>> 12);
                int mask = buffer == null ? 0 : buffer.recipe();
                data.set(PROGRAM, hot.pack(buffer == null ? 0 : buffer.blastCredit, mask,
                        buffer != null && buffer.mode() == ProcessBuffer.RUNNING && (mask & HotBlast.POURED) != 0,
                        (mask & HotBlast.DROP) != 0) | state.getValue(BlastFoundryBlock.ORE) << 12);
            }
            if (state.getBlock() instanceof CrystalPanBlock)
                data.set(PROGRAM, CrystalPanBlock.sample(level, site, current, buffer));
            if (state.getBlock() instanceof HydroHoistBlock) {
                int rig = HydroHoistBlock.survey(level, site, current);
                data.set(PROGRAM, rig & 0xfff);
                data.set(SIGNAL, (data.get(SIGNAL) & 1) | rig >>> HydroHoistBlock.WEIGHT_SHIFT << 1);
            }
            if (state.getBlock() instanceof CoppiceMillBlock) {
                if (canopy != null && !editable()) canopy.clear();
                int orchard = canopy != null && editable() ? canopy.read(level, site)
                        : CoppiceMillBlock.exposure(level, site);
                data.set(PROGRAM, orchard & 0x1fff);
                data.set(SIGNAL, (data.get(SIGNAL) & 1) | (orchard >>> Coppice.LIGHT) << 1);
                var hub = site.above();
                if (CanopyOpticBlock.fitted(level, hub, true)) {
                    put(LOAD, PowerCircuit.actualW(level, site) + PowerCircuit.actualW(level, hub));
                    put(DEMAND, PowerCircuit.requestedW(level, site) + PowerCircuit.requestedW(level, hub));
                }
            }
            if (state.getBlock() instanceof RiffleBlock)
                data.set(PROGRAM, state.getValue(PoweredMineBlock.SORTING_ROUTE).ordinal());
            if (state.getBlock() instanceof CrystalRetortBlock) {
                var tank = ProcessBuffer.cooling(level, site.relative(current.side(Role.COOLING)));
                data.set(PROGRAM, CrystalBedBlock.layout(level, site) | CrystalRetortBlock.circuit(tank));
                put(HEAT, tank == null ? 0 : tank.heatJ());
                put(INTAKE, tank == null ? 0 : tank.capacityJ());
            }
            if (state.getBlock() instanceof RockCondenserBlock) data.set(PROGRAM,
                    RockCondenserBlock.sources(level, site, state));
        }
    }

    private void put(int index,int value) {
        data.set(index,value & 0xFFFF);
        data.set(index+1,value >>> 16);
    }

    private int read(int index) {
        return (data.get(index) & 0xFFFF) | (data.get(index+1) << 16);
    }

    public int kilnSockets() { return machine() == PortStencil.KILN ? data.get(AIR) & 63 : 0; }
    public int kilnHeat() { return machine() == PortStencil.KILN ? data.get(AIR) >>> 6 & 7 : 0; }
    public boolean kilnRecoveryOnly() { return machine() == PortStencil.KILN && (data.get(AIR) & 512) != 0; }
    public boolean kilnOccupied() { return machine() == PortStencil.KILN && (data.get(AIR) & 1024) != 0; }

    public int initialRow() { return (data.get(MODEL) >>> 8) & 0x3F; }

    /// An explicit port pick, even row zero, opens the wiring sheet rather than the instruments.
    public boolean directPort() { return (data.get(MODEL) & 0x4000) != 0; }

    public @Nullable PortStencil machine() {
        int index = (data.get(MODEL) & 0xFF) - 1;
        return index < 0 || index >= MACHINES.length ? null : MACHINES[index];
    }
    public @Nullable MachinePorts ports() {
        var machine = machine();
        if (machine == null || data.get(SERIAL) == 0) return null;
        return new PortPlan(machine,read(DRAWING)).facing(FACES[data.get(FRONT)]);
    }
    public int request(PortPlan plan) {
        if (plan.machine() != machine()) throw new IllegalArgumentException("Drawing does not fit this machine");
        return data.get(SERIAL) << 16 | plan.code();
    }
    public AssemblyProgram.State assemblyState() {
        if (machine() != PortStencil.LOCATOR && machine() != PortStencil.JIG) return AssemblyProgram.State.MISSING;
        return AssemblyProgram.State.decode(data.get(PROGRAM));
    }

    public int requestAssembly(Item item) {
        return requestAssembly(item, BuiltInRegistries.ITEM.getKey(item).getPath());
    }

    public int requestAssembly(Item item, String page) {
        int code = AssemblyProgram.index(item, page);
        if (!editable() || assemblyState() != AssemblyProgram.State.READY || code < 0) return -1;
        return data.get(SERIAL) << 16 | ASSEMBLY + code;
    }

    public ItemStack displayItem() {
        var model = machine();
        if (display.isEmpty() && model != null) display = new ItemStack(BuiltInRegistries.ITEM.getValue(model.id()));
        return display;
    }
    public static int stagedSlots(Role role) {
        return role == Role.REAGENT ? 4 : role == Role.FUEL ? 2 : 1;
    }

    private int hatchSlot(Role role) {
        return WorkshopHatch.base(machine(), role);
    }

    /// Do not dump a part at the player's feet if the bag filled in the
    /// meantime. Count ordinary storage only; never rely on a spare hand.
    public static boolean hasRoom(Player viewer, ItemStack goods) {
        var bag = viewer.getInventory();
        int remaining = goods.getCount();
        for (int i = 0; i < net.minecraft.world.entity.player.Inventory.INVENTORY_SIZE; ++i) {
            var current = bag.getItem(i);
            if (!current.isEmpty() && !ItemStack.isSameItemSameComponents(current, goods)) continue;
            if (bag.canPlaceItem(i, goods)) remaining -= Math.max(0, bag.getMaxStackSize(goods) - current.getCount());
            if (remaining <= 0) return true;
        }
        return false;
    }

    /// A reason from the last real outlet check or dispatch, never a prediction.
    /// Normal waits (including travel time) deliberately carry no warning.
    public enum OutletWait {
        QUEUED("machine_ports.veilmatics.in_tray"),
        BELT("machine_ports.veilmatics.line_busy"),
        REVERSED("machine_ports.veilmatics.line_wrong"),
        UNLOADED("status.veilmatics.transport.unloaded"),
        BUSY("status.veilmatics.transport.port_occupied"),
        PAUSED("status.veilmatics.transport.port_paused"),
        FACE("status.veilmatics.transport.port_face"),
        RECIPE("status.veilmatics.transport.port_recipe"),
        MISSING("machine_ports.veilmatics.no_receiver"),
        COVERED("status.veilmatics.transport.overhead"),
        LOCKED("status.veilmatics.transport.chute_hold"),
        FILTER("machine_ports.veilmatics.chute_mismatch"),
        BAD_SAMPLE("status.veilmatics.transport.chute_invalid"),
        BAD_SPLITTER("status.veilmatics.transport.invalid_splitter"),
        DRIVE("machine_ports.veilmatics.lift_idle"),
        FULL("machine_ports.veilmatics.store_full"),
        SHUT("machine_ports.veilmatics.store_shut"),
        INCOMPATIBLE("machine_ports.veilmatics.no_intake"),
        LOT_STOP("status.veilmatics.transport.lot_stop"),
        LOT_FILTER("status.veilmatics.transport.lot_filter");

        private final String label;
        OutletWait(String label) { this.label = label; }
        public String label() { return label; }
    }
    private static final OutletWait[] WAITS = OutletWait.values();

    public OutletWait outletWait(Role role) {
        int offset = hatchSlot(role);
        if (offset < 6) return OutletWait.QUEUED;
        int code = data.get(POCKET_NOTE + offset);
        return code >= 0 && code < WAITS.length ? WAITS[code] : OutletWait.QUEUED;
    }

    /// Current direct-feed capacity for the *actual* item already inside this
    /// inlet. Zero means a recipe change left the pocket out of circuit.
    public int inputLimit(Role role, int slot) {
        int base = hatchSlot(role);
        if (base < 0 || base >= 6 || slot < 0 || slot >= stagedSlots(role)) return 0;
        return data.get(POCKET_NOTE + base + slot);
    }

    public int pickup(Role role, int position) {
        int base = hatchSlot(role);
        if (base < 0 || position < 0 || position >= stagedSlots(role) || !editable()
                || read(HATCH + 2 * (base + position)) == 0) return -1;
        int slot = base + position;
        return (data.get(RECEIPT + slot) << 16) | (TAKE + slot);
    }

    public ItemStack staged(Role role, int slot) {
        int base = hatchSlot(role);
        if (base < 0 || slot < 0 || slot >= stagedSlots(role)) return ItemStack.EMPTY;
        int packed = read(HATCH + 2 * (base + slot));
        return packed == 0 ? ItemStack.EMPTY : new ItemStack(Item.byId(packed >>> 8), packed & 255);
    }

    public boolean occupied(Role role) {
        int base = hatchSlot(role);
        if (base < 0) return false;
        int size = stagedSlots(role);
        for (int i = 0; i < size; ++i) if (read(HATCH + 2 * (base + i)) != 0) return true;
        return false;
    }

    /// Use the spare nibble of the existing word. Each machine has at most
    /// six rows. An old snapshot has zero here and needs no version conversion.
    static int processWord(@Nullable PortStencil type, ProcessBuffer machine) {
        int row = type == null || machine.faultPort() == null ? 0 : type.roles().indexOf(machine.faultPort()) + 1;
        return (machine.mode() & 7) | (machine.accelerated() ? 8 : 0)
                | (type == PortStencil.THROTTLE || type == PortStencil.EXHAUST || type == PortStencil.DRUM || type == PortStencil.CRANK ? 0 : (machine.recipe() & 0xFF) << 4) | row << 12;
    }

    static @Nullable Role faultPort(@Nullable PortStencil type, int value) {
        int row = (value >>> 12 & 15) - 1;
        return type == null || row < 0 || row >= type.roles().size() ? null : type.roles().get(row);
    }

    public @Nullable Role faultPort() { return faultPort(machine(), data.get(PROCESS)); }
    public int mode() { return data.get(PROCESS) & 7; }
    public boolean accelerated() { return (data.get(PROCESS) & 8) != 0; }
    public int recipe() { return (data.get(PROCESS) >>> 4) & 0xFF; }
    public boolean editable() { return data.get(MAY_EDIT) == 1; }
    public int floorBuckets() { return machine() == PortStencil.TANK ? data.get(FLOOR) : 0; }
    public int retortCapacityJ() { return machine() == PortStencil.RETORT ? read(INTAKE) : 0; }
    public int jacketHeatJ() { return machine() == PortStencil.RELAY ? 0 : read(HEAT); }
    /// Stable direction order if two boilers share this tank. Only examine
    /// the same six neighbours used by the thermometer. No stock inspection.
    static int readJacket(ServerLevel level, BlockPos tank) {
        int air = 0;
        Direction dock = null;
        for (var face : FACES) {
            var pos = tank.relative(face);
            var state = PowerCableBlock.loaded(level, pos);
            if (state == null) continue;
            if (state.isAir()) air |= 1 << face.ordinal();
            else if (dock == null && state.getBlock() instanceof SteamGeneratorBlock
                    && MachinePorts.resolved(level, pos, Role.COOLING, Direction.DOWN) == face.getOpposite())
                dock = face;
        }
        return JacketFaces.pack(air, dock);
    }

    /// The jacket already looked at all six neighbours. Only its seated,
    /// horizontal evaporators need a meter. Four seats × 4 kJ × 4 shots
    /// fit an unsigned menu short; there is no idle telemetry packet.
    private void collectCurtains(ServerLevel level, ProcessBuffer tank) {
        int seats = tank.wetSeats(), flags = 0, spent = 0, rejected = 0;
        boolean sampled = true;
        if (seats != 0) for (Direction face : Direction.Plane.HORIZONTAL) {
            if ((seats & 1 << face.ordinal()) == 0) continue;
            var pos = site.relative(face);
            var part = PowerCableBlock.loaded(level, pos);
            if (part == null || !WetTowerBlock.seated(part, face.getOpposite())) continue;
            var meter = WetTowerBlock.meter(level, pos, part);
            if (meter.status() == WetCurtain.Status.UNBOUND) continue;
            int bit = 1 << (face.ordinal() - 2);
            flags |= bit;
            if (meter.status() == WetCurtain.Status.ACTIVE) flags |= bit << 4;
            if (part.getValue(WetTowerBlock.FLUSH)) flags |= bit << 8;
            if (meter.status() == WetCurtain.Status.CLOSED || meter.status() == WetCurtain.Status.BLOCKED) flags |= bit << 12;
            sampled &= meter.fullWindow();
            spent += meter.waterMb();
            rejected += meter.heatJ();
        }
        data.set(CURTAINS, flags);
        data.set(EVAPORATED, sampled && flags != 0 ? spent | 1 << 10 : spent);
        data.set(REJECTED, rejected);
    }

    private int mask(int shift) {
        return machine() == PortStencil.TANK ? (data.get(CURTAINS) >>> shift & 15) << 2 : 0;
    }
    public int jacketMistMask() { return mask(0); }
    public int jacketSprayMask() { return mask(4); }
    public int jacketFlushMask() { return mask(8); }
    public int jacketClosedMask() { return mask(12); }
    public boolean jacketMeasured() { return (data.get(EVAPORATED) & 1024) != 0; }
    public int jacketWaterUsed() { return data.get(EVAPORATED) & 1023; }
    public int jacketReleasedJ() { return data.get(REJECTED) & 0xFFFF; }

    public int jacketVentMask() { return data.get(AIR) & 63; }
    public int jacketFinMask() { return machine() == PortStencil.TANK ? programCode() & 63 : 0; }
    public int jacketDucts() { return machine() == PortStencil.TANK ? programCode() >>> 6 & 63 : 0; }
    public int jacketFinDiagram() { return JacketFaces.diagram((data.get(AIR) & ~63) | jacketFinMask()); }
    public int jacketDiagram() { return JacketFaces.diagram(data.get(AIR)); }
    public int weirMark() { return machine() == PortStencil.WEIR ? data.get(FLOOR) : -1; }
    public int weirMain() { return machine() == PortStencil.WEIR ? read(INTAKE) : 0; }
    public int weirSpill() { return machine() == PortStencil.WEIR ? read(DELIVERY) : 0; }
    public WeirBlock.Stage weirStage() { return WeirBlock.Stage.decode(programCode()); }
    public int requestMark(int mark) {
        if (machine() != PortStencil.WEIR || !editable() || mark<0 || mark>3) return -1;
        return (data.get(SERIAL)<<16) | MARK_REQUEST + mark;
    }
    public int runnerSourceMb() { return machine() == PortStencil.RUNNER ? read(INTAKE) : -1; }
    public int runnerReserveMb() { return machine() == PortStencil.RUNNER ? data.get(FLOOR) : 0; }
    public int runnerDelta16() { return machine() == PortStencil.RUNNER ? data.get(AIR) - 2048 : 8; }
    public int runnerCredit() { return machine() == PortStencil.RUNNER ? data.get(HEAT) : 0; }
    public int runnerHead() { return machine() == PortStencil.RUNNER ? programCode() >>> 4 : 0; }
    public HeadRunnerBlock.Stage runnerStage() { return HeadRunnerBlock.Stage.decode(programCode() & 15); }
    public int drumPolicy() { return machine()==PortStencil.DRUM ? data.get(FLOOR) : -1; }
    public int requestPolicy(int policy) {
        if (machine()!=PortStencil.DRUM || !editable() || policy<0 || policy>2) return -1;
        return data.get(SERIAL)<<16 | (BANK_REQUEST + policy);
    }
    public int relayGear() { return machine() == PortStencil.RELAY ? data.get(FLOOR) : -1; }
    public int relayWorkPerMb(){return machine()==PortStencil.RELAY?Math.max(0,data.get(AIR)):0;}
    public int drawBudgetMb() { return machine() == PortStencil.RELAY ? read(DRAW_BUDGET) : -1; }
    public int receivingSpaceMb() { return machine() == PortStencil.RELAY ? read(RECEIVING_SPACE) : -1; }
    public int windingMandrel() {return data.get(SALVAGE+1);}
    public int salvageOrder() { return data.get(SALVAGE); }

    public int requestSalvage(int order) {
        if (machine() != PortStencil.SALVAGE || !editable() || !SalvageBenchBlock.valid(order)
                || order == salvageOrder() || order > 0xFFFF - STRIP_ORDER) return -1;
        return (data.get(SERIAL) << 16) | (STRIP_ORDER + order);
    }

    public boolean blastGentle() { return machine() == PortStencil.BLAST && (programCode() & HotBlast.GENTLE) != 0; }
    public int requestBlast(boolean gentle) {
        if (machine() != PortStencil.BLAST || !editable() || gentle == blastGentle()) return -1;
        return (data.get(SERIAL) << 16) | (BLAST_REQUEST + (gentle ? 1 : 0));
    }
    public int requestGear(int index) {
        if (machine() != PortStencil.RELAY || !editable() || index < 0 || index > 2) return -1;
        return (data.get(SERIAL) << 16) | (GEAR_REQUEST + index);
    }
    public int intakeMb() { return machine() == PortStencil.RELAY ? deliveryMb() : read(INTAKE); }
    public int deliveryMb() { return read(DELIVERY); }
    public boolean paused() { return (data.get(SIGNAL) & 1) != 0; }
    public int regenerators() { return (data.get(SIGNAL) >> 1) & 7; }
    public int hotPlates() { return (data.get(SIGNAL) >> 4) & 31; }
    public int freePlates() { return (data.get(SIGNAL) >> 9) & 31; }
    public int requestFloor(int buckets) {
        if (machine() != PortStencil.TANK || buckets < 0 || buckets > 16) return -1;
        return data.get(SERIAL) << 16 | (FLOOR_REQUEST + buckets);
    }
    public boolean pipedQuench() { return machine() == PortStencil.FURNACE && (programCode() & 0x20) != 0; }
    public long mirrorSites() {
        return machine() == PortStencil.SOLAR ? Integer.toUnsignedLong(read(MIRRORS_LOW))
                | ((long) data.get(MIRRORS_HIGH) & 0xFFFF) << 32 : 0;
    }
    public @Nullable TurbineSurvey turbines() { return editable() ? turbines : null; }
    public int installedW() { return machine() == PortStencil.EXHAUST ? read(HEAT) : 0; }
    public int exhaustCapacityJ() {
        return machine() == PortStencil.EXHAUST ? Math.max(ExhaustTurbineBlock.CAPACITY_J, data.get(FLOOR)) : 0;
    }
    public int stationW() { return machine() == PortStencil.EXHAUST ? read(INTAKE) : 0; }
    public int stationDemandW() { return machine() == PortStencil.EXHAUST ? read(DELIVERY) : 0; }
    public int programCode() {
        if (machine() == PortStencil.HOIST)
            return data.get(PROGRAM) & 0xfff | (data.get(SIGNAL) >>> 1 & 31) << HydroHoistBlock.WEIGHT_SHIFT;
        if (machine() == PortStencil.COPPICE)
            return data.get(PROGRAM) | (data.get(SIGNAL) >>> 1) << Coppice.LIGHT;
        if (machine() == PortStencil.BLAST)
            return data.get(PROGRAM) & 0x7fff | HotBlast.equipment((data.get(SIGNAL) >>> 1 & 0xfff) | blastJackets() << 12);
        return data.get(PROGRAM);
    }
    public boolean pickerTandem() { return machine() == PortStencil.PICKER && programCode() == 1; }
    public boolean pickerFolded() { return machine() == PortStencil.PICKER && programCode() == 2; }
    public int crankJ() { return programCode() % Electrical.PUMP_J; }
    public int releaseMark() { return programCode() / Electrical.PUMP_J; }
    public @Nullable CanopySurvey canopy() { return editable() ? canopy : null; }
    public @Nullable RainSurvey roof() {
        return roof != null && editable() && machine() == PortStencil.TANK
                && roof.plan().courses() == courses() ? roof : null;
    }
    public int blastJackets() { return machine() == PortStencil.BLAST ? data.get(COURSES) & 0xfff : 0; }
    public int courses() { return machine() == PortStencil.TANK ? data.get(COURSES) : 0; }
    public int overheadMb() { return machine() == PortStencil.TANK ? data.get(COLUMN) : 0; }
    public int waterMb() { return data.get(WATER); }
    public int lavaMb() { return machine() == PortStencil.TANK ? 0 : data.get(LAVA); }
    public int cisternSections() { return machine() == PortStencil.TANK ? data.get(CISTERN) >>> 9 : 0; }
    public int cisternMb() { return machine() == PortStencil.TANK ? (data.get(CISTERN) & 511) * 1_000 : 0; }
    public int watts() { return read(LOAD); }
    public int demandW() { return read(DEMAND); }
    public int storedJ() { return read(STOCK); }
}
