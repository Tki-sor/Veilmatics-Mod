package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import io.github.tki_sor.veilmatics.server.PowerCableBlock.Link;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.FeederShare;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// A demand follows the same bounded search as an ordinary probe. Consecutive generators
/// may split a delivery but are debited against the same shared trunk and consumer budget.
final class PowerDispatch implements PowerCableBlock.SourceVisitor {
    private final ServerLevel level;
    private final @Nullable PowerCircuit grid;
    private final BlockPos load;
    private final BlockPos inventoryOwner;
    private final @Nullable SlotChange reserved;
    private final long now;
    private final long owner;
    private final int demand;
    private final int rating;
    private final int priority;
    private final boolean windOnly, steamOnly, surplusOnly, yardCharging, winding;
    private @Nullable Long2IntOpenHashMap yardPreview, lunarPreview, rotorPreview;
    final int coilMask;
    private final boolean charging;
    private final boolean commit;
    private @Nullable Long2IntOpenHashMap preview;
    private @Nullable Int2ObjectOpenHashMap<Long2IntOpenHashMap> channelPreview;
    private int received;
    private boolean metGovernor;
    private long branch;
    private int quota;
    private int governedLength;

    @Override
    public void metGovernor() {
        metGovernor = true;
    }

    /// Start at the source. Between it and the first governor, count one
    /// protected branch, even if the player has nested several governors.
    /// All are still independent local ceilings. Below the first, preserve
    /// ordinary machine-to-machine sharing and low-priority storage charging.
    private void elect(Link link) {
        governedLength = Integer.MAX_VALUE;
        if (!metGovernor || priority < 0) return;
        for (var p = link; p != null && p.length() > 0; p = p.previous()) {
            if (!FeederGovernorBlock.regulates(p.state())) continue;
            int limit = FeederGovernorBlock.limit(p.state());
            governedLength = p.length();
            branch = p.pos().asLong();
            quota = grid == null ? Math.min(demand, limit)
                    : grid.branchJ(p.pos(), now, owner, demand, limit);
            return;
        }
    }

    PowerDispatch(ServerLevel level, BlockPos load, int demand, int rating, boolean commit) {
        this(level, load, demand, rating, commit, load, null);
    }

    PowerDispatch(ServerLevel level, BlockPos load, int demand, int rating, boolean commit,
                  BlockPos inventoryOwner, @Nullable SlotChange reserved) {
        this.inventoryOwner = inventoryOwner;
        this.reserved = reserved;
        this.level = level;
        this.grid = PowerCircuit.of(level, commit);
        this.now = level.getGameTime();
        this.load = load;
        this.owner = load.asLong();
        this.demand = Math.min(demand, PowerWindow.LINE_J);
        this.rating = Math.min(rating, PowerWindow.LINE_J);
        var destination = level.getBlockState(load).getBlock();
        boolean lifting = destination instanceof GravityWinchBlock;
        this.charging = lifting || destination instanceof PowerAccumulatorBlock || destination instanceof SwitchyardBlock.Incoming;
        /// A pole transports power, not permission to mix sources. Keep the original
        /// storage inlet and background priority on both sides of the span.
        var client = destination instanceof SpanMastBlock ? PowerCableBlock.loaded(level, inventoryOwner) : null;
        this.yardCharging=destination instanceof SwitchyardBlock.Incoming || client!=null&&client.getBlock() instanceof SwitchyardBlock.Incoming;
        this.winding=destination instanceof InertiaBlock.Spindle||client!=null&&client.getBlock() instanceof InertiaBlock.Spindle;
        this.windOnly = lifting || client != null && client.getBlock() instanceof GravityWinchBlock;
        boolean accumulator = destination instanceof PowerAccumulatorBlock
                || client != null && client.getBlock() instanceof PowerAccumulatorBlock;
        this.coilMask = accumulator || destination instanceof MoonResonatorBlock
                || client != null && client.getBlock() instanceof MoonResonatorBlock
                ? SurplusCoilBlock.mounts(level, inventoryOwner) : 0;
        this.surplusOnly = coilMask != 0;
        this.steamOnly = accumulator && !surplusOnly;
        this.priority = windOnly || steamOnly || surplusOnly || yardCharging || winding ? -1 : 0;
        this.commit = commit;
    }

    boolean full() { return received >= demand; }

    int finish() {
        if (commit && !charging) {
            grid.record(load, now, owner, rating, demand, received, priority);
            if (received > 0) ShiftClockEntity.joules(level, load, received);
            if (received < demand && !surplusOnly) GridObservers.shortfall(level, load, demand - received);
        }
        return received;
    }

    private int allowed(BlockPos pos, int limit, boolean protectedSpur, int lane) {
        int room = grid == null ? Math.min(limit, rating)
                : protectedSpur ? grid.available(pos, now, branch, quota, limit, FeederShare.PROTECTED, lane)
                : grid.available(pos, now, owner, rating, limit, priority, lane);
        var debits = lane == 0 ? preview : channelPreview == null ? null : channelPreview.get(lane);
        return debits == null ? room : Math.max(0, room - debits.get(pos.asLong()));
    }

    private void book(BlockPos pos, int amount, boolean protectedSpur, int lane) {
        if (commit) {
            if (protectedSpur) grid.record(pos, now, branch, quota, quota, amount, FeederShare.PROTECTED, lane);
            else grid.record(pos, now, owner, rating, demand, amount, priority, lane);
        } else if (amount > 0 && received + amount < demand) {
            if (lane != 0) {
                if (channelPreview == null) channelPreview = new Int2ObjectOpenHashMap<>();
                var debits = channelPreview.get(lane);
                if (debits == null) channelPreview.put(lane, debits = new Long2IntOpenHashMap());
                debits.addTo(pos.asLong(), amount);
            } else {
                if (preview == null) preview = new Long2IntOpenHashMap();
                preview.addTo(pos.asLong(), amount);
            }
        }
    }

    @Override
    public boolean visit(Link link, BlockPos pos, BlockState source, Direction output) {
        if (source.getBlock() instanceof WindFootBlock) {
            if (!WindFootBlock.outlet(level,pos,source,output))return false;
            for (var head:WindFarm.heads(level,pos)) {
                if (visitOne(link,pos,level.getBlockState(head),output,head))return true;
            }
            return false;
        }
        return visitOne(link,pos,source,output,pos);
    }

    private boolean visitOne(Link link,BlockPos pos,BlockState source,Direction output,BlockPos physical) {
        boolean plinth=!physical.equals(pos);
        boolean wind=source.getBlock() instanceof RidgeTurbineBlock;
        if((winding||steamOnly||yardCharging)&&source.getBlock() instanceof AlternatorBlock&&AlternatorBlock.secondary(level,physical,source))return false;
        if(yardCharging && (PowerCableBlock.storageHead(source) || source.getBlock() instanceof CapacitorTapBlock
                || source.getBlock() instanceof SwitchyardBlock.Feeder))return false;
        if (windOnly && !wind && !SpanMastBlock.supplies(source)) return false;
        if (steamOnly && !PowerCableBlock.chargingSource(source)) return false;
        if (surplusOnly && !SurplusCoilBlock.accepts(source)) return false;
        int sourceJ = wind ? RidgeTurbineBlock.stepJ(level,physical,source,now)
                : source.getBlock() instanceof ExhaustTurbineBlock ? ExhaustTurbineBlock.limitJ(level, pos)
                : source.getBlock() instanceof PowerPlant plant ? plant.installedCeilingJ(level,pos,source) : PowerWindow.LINE_J;
        elect(link);
        boolean protectedSource = governedLength != Integer.MAX_VALUE;
        int available = Math.min(demand - received, allowed(physical, sourceJ, protectedSource, 0));
        for (var step = link; step != null && step.length() > 0; step = step.previous()) {
            int capacity = metGovernor ? FeederGovernorBlock.limit(step.state()) : PowerWindow.LINE_J;
            available = Math.min(available, allowed(step.pos(), capacity, step.length() > governedLength, step.lane()));
        }
        if(plinth)available=Math.min(available,allowed(pos,PowerWindow.LINE_J,protectedSource,0));
        int supplied = 0;
        if (available > 0) {
            if (wind) {
                if (plinth ? RidgeTurbineBlock.phase(level,physical,source) == RidgeTurbineBlock.Phase.READY
                        : RidgeTurbineBlock.canDraw(level,pos,output)) supplied = available;
            } else if (SpanMastBlock.supplies(source)) {
                supplied = SpanMastBlock.deliver(level, pos, source, output, available,
                        commit, inventoryOwner, reserved);
            } else if (!commit && source.getBlock() instanceof CapacitorTapBlock tap
                    && (preview != null || available + received < demand)) {
                if (preview == null) preview = new Long2IntOpenHashMap();
                supplied = tap.quote(level, pos, source, output, available, preview);
            } else if (source.getBlock() instanceof SwitchyardBlock.Feeder) {
                var yard=Switchyard.rack(level,pos);
                if(yard!=null){
                    long shared=yard.shape().core().asLong();
                    int reserved=yardPreview==null?0:yardPreview.get(shared);
                    supplied=Switchyard.send(level,pos,source,output,available,false,commit,reserved);
                    if(!commit&&supplied>0){if(yardPreview==null)yardPreview=new Long2IntOpenHashMap();yardPreview.addTo(shared,supplied);}
                }
            } else if (!commit && source.getBlock() instanceof LunarGridTapBlock tap) {
                var rack=LunarGridTapBlock.rack(level,pos,output);
                if(rack!=null && tap.canServe(level,pos,source,output)){
                    long shared=rack.shape().core().asLong();
                    int reserved=lunarPreview==null?0:lunarPreview.get(shared);
                    supplied=rack.store().electrical(level,rack.shape(),available,reserved,false,false);
                    if(supplied>0 && supplied+received<demand){
                        if(lunarPreview==null)lunarPreview=new Long2IntOpenHashMap();
                        lunarPreview.addTo(shared,supplied);
                    }
                }
            } else if (!commit && source.getBlock() instanceof RotaryParts.Brush brush) {
                // Optional brush boxes expose one rotor. Quotes walking two
                // paths must not count the same crank impulse twice.
                var rotor=RotaryMachine.at(level,pos);
                if(rotor!=null && rotor.generating() && brush.canServe(level,pos,source,output)){
                    long id=rotor.getBlockPos().asLong();int earlier=rotorPreview==null?0:rotorPreview.get(id);
                    int joint=rotor.generate(level,Math.min(PowerWindow.LINE_J,earlier+available),false,false);
                    supplied=Math.min(available,Math.max(0,joint-earlier));
                    if(supplied>0 && received+supplied<demand){
                        if(rotorPreview==null)rotorPreview=new Long2IntOpenHashMap();
                        rotorPreview.addTo(id,supplied);
                    }
                }
            } else if (source.getBlock() instanceof PowerPlant plant) {
                supplied = plant.serve(level, pos, source, output, available, false, commit);
            } else if (source.getBlock() instanceof GravityWinchBlock) {
                supplied = GravityWinchBlock.release(level, pos, source, output, available, false, commit);
            } else if (source.getBlock() instanceof PowerAccumulatorBlock) {
                supplied = PowerAccumulatorBlock.release(level, pos, source, output, available, commit);
            } else {
                supplied = fromGenerator(pos, source, output, available);
            }
        }
        if (supplied > 0 || available == 0) {
            if (commit) {
                if (wind && supplied > 0) RidgeDrive.delivered(level, physical, false);
                GridObservers.paid(level, pos, link, supplied);
            }
            book(physical, supplied, protectedSource, 0);
            if(plinth)book(pos,supplied,protectedSource,0);
            BlockPos upstream = pos;
            for (var step = link; step != null && step.length() > 0; step = step.previous()) {
                book(step.pos(), supplied, step.length() > governedLength, step.lane());
                if (commit && supplied > 0 && step.part() != null)
                    step.live(level, upstream);
                else if (commit && supplied > 0 && step.state().getBlock() instanceof FeederGovernorBlock)
                    FeederGovernorBlock.paid(level, step.pos(), step.state());
                else if (commit && supplied > 0 && step.state().getBlock() instanceof ThermalBreakerBlock)
                    ThermalBreakerBlock.paid(level, step.pos(), supplied);
                else if (commit && supplied > 0 && step.state().getBlock() instanceof WireBridgeBlock)
                    WireBridgeBlock.paid(level, step.pos(), step.state());
                else if (commit && supplied > 0 && step.state().getBlock() instanceof SupplyYokeBlock)
                    SupplyYokeBlock.paid(level, step.pos(), step.state(), upstream, supplied);
                upstream = step.pos();
            }
            received += supplied;
        }
        return received >= demand;
    }

    /// A step that has already left the boiler / moon cell can be delivered even
    /// if another release would have to wait for fuel, a return slot, or pressure.
    static boolean terminalOpen(ServerLevel level, BlockPos pos) {
        return level.isAreaLoaded(pos, 2) && !level.hasNeighborSignal(pos);
    }

    static int terminalJ(ServerLevel level, BlockPos pos, BlockState state) {
        return EnergyBuffer.storedJ(level, pos, state) % Electrical.STORAGE_STEP_J;
    }

    /// A release is still atomic at the boiler or cell exchanger. Undelivered joules
    /// stay at its terminals, including the final fraction after the source is empty.
    private int fromGenerator(BlockPos pos, BlockState state, Direction output, int amount) {
        if (!terminalOpen(level, pos)) return 0;
        int reserve = terminalJ(level, pos, state);
        if (reserve < amount) {
            boolean released;
            if (state.getBlock() instanceof SteamGeneratorBlock)
                released = commit ? SteamGeneratorBlock.draw(level, pos, output) : SteamGeneratorBlock.canDraw(level, pos, output);
            else if (state.getBlock() instanceof MoonCellGeneratorBlock)
                released = MoonCellGeneratorBlock.supplyTerminal(level, pos, output, inventoryOwner, commit, reserved);
            else return 0;
            if (released) reserve += Electrical.STORAGE_STEP_J;
        }
        int delivered = Math.min(amount, reserve);
        if (commit && delivered > 0) {
            var live = level.getBlockState(pos);
            if (!live.is(state.getBlock()) || !EnergyBuffer.storeRemainder(level, pos, live, reserve - delivered)) return 0;
            // A 2 kW load takes four draws to spend one 4 kJ release. Keep the
            // shaft live for each paid draw, not for probes or an idle reserve.
            if (live.getBlock() instanceof MoonCellGeneratorBlock
                    && level.getBlockEntity(pos) instanceof MoonArmature rotor) rotor.deliver(level, now, delivered);
            if (live.getBlock() instanceof SteamGeneratorBlock
                    && level.getBlockEntity(pos) instanceof ProcessBuffer boiler) {
                boiler.deliverSteam(now, delivered);
                if (boiler.sampleTick() != now || boiler.mode() != ProcessBuffer.RUNNING)
                    ProcessBuffer.signal(level, pos, ProcessBuffer.RUNNING, boiler.recipe(), false);
            }
        }
        return delivered;
    }
}
