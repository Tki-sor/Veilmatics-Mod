package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.PowerWindow;

import io.github.tki_sor.veilmatics.simulation.PressureBank;
import io.github.tki_sor.veilmatics.simulation.SolarOptics;
import io.github.tki_sor.veilmatics.simulation.TowerHead;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import io.github.tki_sor.veilmatics.simulation.CondensingJacket;
import io.github.tki_sor.veilmatics.simulation.WetCurtain;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.HotBlast;
import io.github.tki_sor.veilmatics.simulation.ReserveGlass;
import io.github.tki_sor.veilmatics.simulation.SteamMotion;
import io.github.tki_sor.veilmatics.simulation.ReserveValve;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/// A finite, transaction-aware tank at the machine. Pipe blocks keep neither stock nor a ticker.
public final class ProcessBuffer extends EnergyBuffer {
    @Nullable BlockPos pitDestination;
    @Nullable BlockPos pitOreFace;
    @Nullable PitLift pitLift;
    BurningFloor.@Nullable Load firingLoad;
    int firingFuel;
    @Nullable BlockPos firingLast;
    @Nullable BlockPos lastDryingRack;
    SeismicArray.@Nullable Run seismic;
    int pitBrakeJ;
    PitBackhaul.@Nullable Cargo pitCargo;
    PitBackhaul.@Nullable View pitFreightView;
    public PitBackhaul.@Nullable View pitFreightView(){return pitFreightView;}
    public @Nullable PitLift pitLift(){return pitLift;}
    PressureBank pressure =
            PressureBank.EMPTY;
    public interface Host extends EntityBlock {
        @Override
        default ProcessBuffer newBlockEntity(BlockPos pos, BlockState state) {
            return new ProcessBuffer(pos, state);
        }
        default Role tankPort() { return Role.WATER; }
        default boolean waterFace(BlockState shape,MachinePorts ports,Direction face){return ports!=null&&ports.side(tankPort())==face;}
        default int tankCapacity() { return ProcessWater.CAPACITY_MB; }
        default boolean hasCore() { return false; }
    }

    @Nullable WorkshopHatch hatch;
    int salvageOrder,cleanRinse;
    @Nullable MachiningOrder machiningOrder; // Present only on a shop controller or regional drive.
    private @Nullable PortalTray portalTray;
    PortalTray trayOnPortal(){if(portalTray==null)portalTray=new PortalTray(this);return portalTray;}
    public net.minecraft.world.item.@Nullable Item portalProduct(){return portalTray==null?null:PortalTray.item(portalTray.visible());}
    void portalChanged(){publish();}
    private @Nullable PortalPosition portal;
    int portalCredit;
    int quillDepth,quillPrev,quillCredit,quillCapacity;long quillMoved;
    public int quillReach(){return quillCapacity;}
    public int quillDrop(){return quillDepth;}
    public float quillPose(double now,boolean reduced){
        return (float)(reduced?quillDepth:net.minecraft.util.Mth.lerp(Math.clamp((now-quillMoved)/7d,0,1),quillPrev,quillDepth));
    }
    int toolType;boolean toolReturning;
    @Nullable BlockPos toolDock,toolBin;
    public int borrowedHead(){return toolType;}
    int turretSteps,turretCredit,turretPrevious;long turretMoved;
    public float turretPose(double now,boolean reduced){
        return (float)((reduced?turretSteps:net.minecraft.util.Mth.lerp(Math.clamp((now-turretMoved)/6d,0,1),turretPrevious,turretSteps))/TurretIndex.STEPS);
    }
    public @Nullable PortalPosition portal(){return portal;}
    void setPortal(PortalPosition state){portal=state;publish();}
    @Nullable BlockPos toolCar; // Only a real charging traverse way stores its spindle address.
    int beamCount;@Nullable BlockPos beamEnd,latheTail;int latheRests,latheMarks;
    public int latheProfile(){return latheMarks;}
    public int latheSteadies(){return latheRests;}
    public int latheOrder(){return machiningJob;}
    public @Nullable BlockPos latheCentre(){return latheTail;}
    DrillGrid.@Nullable Path drillPath; @Nullable TurnIndex turn;
    public @Nullable TurnIndex table(){return turn;} TurnIndex turningTable(){if(turn==null)turn=new TurnIndex();return turn;}
    /// Signed directions only, bounded for the client's renderer as well as saved worlds.
    public @Nullable BlockPos beamTail(){
        if(beamCount<=0 || beamEnd==null || worldPosition.getY()!=beamEnd.getY())return null;
        int x=beamEnd.getX()-worldPosition.getX(),z=beamEnd.getZ()-worldPosition.getZ();
        if((x==0)==(z==0))return null;
        return Math.max(Math.abs(x),Math.abs(z))<=VoxelPlant.PART_LIMIT?beamEnd:null;
    }
    boolean unchuck(ServerLevel level){
        if(latheTail!=null){var raw=new ItemStack(CenterLathe.blank(machiningJob),CenterLathe.pieces(machiningJob));latheTail=null;machiningJob=0;store(0);setChanged();Block.popResource(level,worldPosition,raw);if(!isRemoved())publish();return true;}
        if(turn!=null&&turn.hasRing){int work=joules();turn.clear();machiningJob=0;store(0);setChanged();
            var blank=RimHandling.piece(work);if(!blank.isEmpty())Block.popResource(level,worldPosition,blank);if(!isRemoved())publish();return true;}
        if(turn!=null&&turn.engaged()){turn.clear();machiningJob=0;store(0);setChanged();if(!isRemoved())publish();return true;}
        if(drillPath!=null){
            // Stock was never removed from the real crib before final fitting.
            // Detaching only discards this plate setup and its spent spindle work.
            drillPath=null;machiningJob=0;store(0);setChanged();if(!isRemoved())publish();return true;
        }
        int n=beamCount;if(n<=0)return false;
        // The two raw ingredients are required to be plain stacks when charged.
        // Relinquish ownership before spilling; losing the fixture never copies a blank.
        beamCount=0;beamEnd=null;machiningJob=0;store(0);setChanged();
        Block.popResource(level,worldPosition,new ItemStack(ContentRegistry.STEEL_PLATE.get(),2*n));
        Block.popResource(level,worldPosition,new ItemStack(ContentRegistry.SHAFT_ITEM.get(),n));
        if(!isRemoved())publish();return true;
    }
    int machiningJob; // The fixture retains the actual paid operation until the right head returns.
    @Nullable KilnCharge kiln;
    long casting; // Paid carbon, committed mold count and cooling deadline.
    int brine; // Compact FIFO of actual dissolved fractions in a crystallizer.
    int opticalSeats; // Live load for the service gauge; derived again on the next drive window.
    int latheWidth, hobRack, hobSlots; // Physical blanks on the indexed mandrels, not stock in the inlet.
    boolean hobCut; // These blanks have actually become two finished gears each.
    int blastCredit; // Casts still owed by a paid coal charge, not a second fuel inventory.
    SolarField.Map sun = SolarField.Map.CLEAR;
    // One small receiver update replaces individual network updates for all mirrors.
    // It is deliberately absent from saveAdditional: a reloaded field must reheat.
    private long focus;

    /// Solar heat accepted in the last one-second optical sweep. This is
    /// not terminal output: turbine inventory and thermal storage are separate.
    public int collectedW() { return SolarOptics.collected(focus); }

    public boolean reflects(int ray, int step, int height) {
        return collectedW() > 0 && SolarOptics.tracks(focus, ray, step, height);
    }

    public int solarStrength(int ray, int step, int height) {
        return SolarOptics.tracks(focus, ray, step, height) ? SolarOptics.sun(focus) : 0;
    }

    void focus(boolean open, int collected) {
        long next = open ? SolarOptics.exposure(sun.mirrors(), sun.height(), sun.light(), collected) : 0;
        if (next == focus) return;
        focus = next;
        publish();
    }

    // This observation belongs to one real production pass, never a preview
    // or a GUI query. No neighbouring inventories are retained or broadcast.
    boolean checkingOutputs;
    WorkshopHatch.@Nullable Refusal refused;

    /// Local work in progress. Do not expose buffer contents in the client update tag.
    public int staged(Role role, net.minecraft.world.item.Item item) {
        return hatch == null ? 0 : hatch.staged(role, item);
    }

    WorkshopHatch workshop() {
        if (hatch == null) hatch = new WorkshopHatch(this);
        return hatch;
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (latheWidth > 0 && state.getBlock() instanceof GearLatheBlock && level instanceof ServerLevel shop) {
            var stack = new ItemStack(hobCut ? ContentRegistry.STEEL_GEAR.get() : ContentRegistry.STEEL_PLATE.get(),
                    latheWidth * (hobCut ? GearLatheBlock.PAIR : 1));
            latheWidth=0; hobRack=0; hobSlots=0; hobCut=false;
            Block.popResource(shop,pos,stack);
        }
        if(toolType>0&&level instanceof ServerLevel mill)ToolExchange.drop(this,mill,pos);
        if((beamCount>0||latheTail!=null||turn!=null&&turn.hasRing)&&level instanceof ServerLevel shop)unchuck(shop);
        if(firingLoad!=null && level instanceof ServerLevel server){var old=firingLoad;firingLoad=null;old.drop(server,pos);}
        if (pitCargo != null && level instanceof ServerLevel mine) PitBackhaul.drop(mine,this);
        if(portalTray!=null&&level instanceof ServerLevel server){var load=portalTray;portalTray=null;load.drop(server,pos);}
        if (kiln != null && level instanceof ServerLevel server) {
            var load = kiln;
            kiln = null;
            load.drop(server, pos);
        }
        if (hatch != null && level instanceof ServerLevel) hatch.collect(null);
        super.preRemoveSideEffects(pos, state);
    }

    private final Chamber supply;
    private final @Nullable Chamber core;
    private ReserveValve valve = ReserveValve.OPEN;
    private int heat, openings, finDucts, finRoots, wetSeats;
    private WetCurtain.Ledger @Nullable [] curtains;

    WetCurtain.Ledger curtain(Direction side) {
        if (curtains == null) curtains = new WetCurtain.Ledger[6];
        int index = side.ordinal();
        if (curtains[index] == null) curtains[index] = new WetCurtain.Ledger();
        return curtains[index];
    }
    void detach(Direction side) {
        if (curtains != null && curtains[side.ordinal()] != null) curtains[side.ordinal()].detach();
    }
    int wetSeats() { return wetSeats; }
    private long cooledAt;
    private boolean reserved;
    private int wetFace = -1, riserMb;
    @Nullable BlockPos bankBell;
    private boolean balancing;

    /// A reserve wettens only the side actually connected and only while the valve can release water.
    /// Port changes and redstone transitions are infrequent; no pipe gets a ticker or block entity.
    void updateDischarge(ServerLevel server, boolean publishChange) {
        int face = !isRemoved() && valve.available(stock(server)) > 0 && !SurgeTankBlock.paused(server, worldPosition)
                ? MachinePorts.resolved(server, worldPosition, Role.WATER, Direction.DOWN).ordinal() : -1;
        if (wetFace == face) return;
        wetFace = face;
        if (publishChange) {
            var state = getBlockState();
            server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    private void showDischarge() {
        if (level != null && level.isClientSide() && getBlockState().getBlock() instanceof SurgeTankBlock)
            GlassPulse.discharge(level, worldPosition, wetFace, waterMb() + riserMb);
    }

    @Override public void setRemoved() {
        // onLoad can follow the first scheduled discharge of a just-placed
        // tank. Clear on removal, never after that first real payment.
        curtains = null;
        if (level instanceof ServerLevel server) FloatSwitch.wake(server, worldPosition);
        if (level != null && level.isClientSide() && getBlockState().getBlock() instanceof SurgeTankBlock)
            GlassPulse.discharge(level, worldPosition, -1, 0);
        super.setRemoved();
    }
    // Display-only state. Never run work from these values or persist a running lease.
    private int lamp, program;
    private static final Role[] PORTS = Role.values();
    private @Nullable Role faultPort;
    private int outlets = CellMotion.Port.DEFAULT;
    private CellMotion.Port crusherFeed = CellMotion.Port.REAR;
    public CellMotion.Port crusherFeed() { return crusherFeed; }
    private int assemblyTicks;
    private boolean boosted;
    private long sampleTick, shaftTick = Long.MIN_VALUE;
    private int shaftJ;

    // Server-only provenance of a partly used boiler charge. A player
    // fitting an expansion stage midway through a small-set charge must
    // not be paid for heat which already went to a saddle or was lost.
    private boolean highSteam, wetSteam;
    boolean admittingSteam;
    private long pressurePath, pressureAt;

    /// Only the turbine announces a real transfer, in its existing update.
    /// Not a saved network and never sent on every length of steam line.
    void passage(long path, long now) {
        pressurePath = path;
        pressureAt = now;
    }

    boolean highSteam() { return highSteam; }

    boolean wetSteam() { return wetSteam; }

    void startBatch(boolean high, boolean wet) {
        if (highSteam == high && wetSteam == wet) return;
        highSteam = high;
        wetSteam = wet;
        setChanged();
    }
    public static final int IDLE = 0, RUNNING = 1, NO_STOCK = 2, DRY = 3, UNPOWERED = 4, JAMMED = 5, PAUSED = 6;

    public static void signal(ServerLevel level, BlockPos pos, int mode, int recipe, boolean accelerated) {
        signal(level, pos, mode, recipe, accelerated, CellMotion.Port.DEFAULT);
    }

    static void signal(ServerLevel level, BlockPos pos, int mode, int recipe, boolean accelerated, @Nullable Role fault) {
        signal(level, pos, mode, recipe, accelerated, CellMotion.Port.DEFAULT, 0, fault);
    }

    static void signal(ServerLevel level, BlockPos pos, int mode, int recipe, boolean accelerated, int outlets) {
        signal(level, pos, mode, recipe, accelerated, outlets, 0);
    }

    static void signal(ServerLevel level, BlockPos pos, int mode, int recipe,
                       boolean accelerated, int outlets, int assemblyTicks) {
        signal(level, pos, mode, recipe, accelerated, outlets, assemblyTicks, null);
    }

    static void signal(ServerLevel level, BlockPos pos, int mode, int recipe,
                       boolean accelerated, int outlets, int assemblyTicks, @Nullable Role faultPort) {
        var unit = get(level, pos, false);
        if (unit == null || mode < 0 || mode > PAUSED) return;
        if (mode != RUNNING && mode == unit.lamp && unit.program == recipe && unit.boosted == accelerated
                && unit.outlets == outlets && unit.faultPort == faultPort && unit.assemblyTicks == assemblyTicks) return;
        long now = level.getGameTime();
        if (unit.sampleTick == now && unit.lamp == RUNNING && mode != RUNNING) return;
        // No new delivery interval spans a change of stock, water, redstone or a jam.
        // A real but limited power feed may still deliver steadily at a slower rate.
        if (mode != RUNNING && mode != UNPOWERED && unit.output != null) unit.output.interrupt();
        unit.sampleTick = now;
        unit.lamp = mode;
        unit.faultPort = faultPort;
        unit.outlets = outlets;
        unit.assemblyTicks = assemblyTicks;
        unit.program = recipe;
        unit.boosted = accelerated;
        // Multiple draws and fluid insertions within a tick share one final state packet.
        var state = unit.getBlockState();
        level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
    }

    public int mode() {
        return lamp == RUNNING && level != null && level.getGameTime() - sampleTick > 12 ? IDLE : lamp;
    }

    /// Only the first blocked socket is exposed. No stack, filter or stock count.
    public @Nullable Role faultPort() { return faultPort; }
    public int recipe() { return program; }
    static boolean tracksRefusal(BlockState state) {
        return state.getBlock() instanceof ElectricWorkshopBlock || state.getBlock() instanceof MoonInfuserBlock
                || state.getBlock() instanceof HydroHoistBlock || state.getBlock() instanceof CrystalPanBlock
                || state.getBlock() instanceof CoppiceMillBlock;
    }

    static boolean thermalOutlet(BlockState state) {
        var block = state.getBlock();
        return block instanceof AlloyFurnaceBlock || block instanceof RockCondenserBlock || block instanceof LavaLadleBlock;
    }

    /// Read the same tap for a stalled, working or newly loaded machine.
    public int outlets() {
        if (!(level instanceof ServerLevel server) || !thermalOutlet(getBlockState())) return outlets;
        var front = getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        var ports = MachinePorts.resolve(server, worldPosition, getBlockState());
        // A tempering furnace has no byproduct. Use those same three bits
        // for its charge face so the probe follows custom turns, too.
        var feed = getBlockState().getBlock() instanceof AlloyFurnaceBlock
                ? CellEnvelope.port(front, ports.side(Role.FEED)) : CellMotion.Port.RIGHT;
        return CellEnvelope.port(front, ports.side(Role.PRODUCT)).pack(feed, false);
    }

    public int assemblyTicks() { return assemblyTicks; }
    public boolean accelerated() { return boosted; }
    public long sampleTick() { return sampleTick; }

    void deliverSteam(long now, int deliveredJ) {
        shaftJ = SteamMotion.stroke(shaftJ, now - shaftTick, deliveredJ);
        shaftTick = now;
    }

    public int shaftJ() {
        // A direct legacy draw bypasses partial dispatch and consumes one whole step.
        return shaftTick == sampleTick ? shaftJ : io.github.tki_sor.veilmatics.simulation.Electrical.STORAGE_STEP_J;
    }

    // Lazily materialized only by the client renderer. Not saved or synced.
    private SteamMotion.@Nullable Flywheel gaugeWheel;

    public float boilerAngle(float age) {
        if (mode() != RUNNING) {
            gaugeWheel = null;
            return SteamMotion.radians(joules(), 0, 0);
        }
        if (gaugeWheel == null) gaugeWheel = new SteamMotion.Flywheel();
        return gaugeWheel.angle(sampleTick, joules(), shaftJ(), age);
    }

    public float turbineAngle(float age) {
        if (mode() != RUNNING) {
            gaugeWheel = null;
            return SteamMotion.radians(io.github.tki_sor.veilmatics.simulation.Electrical.STEAM_W - recipe(), 0, 0);
        }
        if (gaugeWheel == null) gaugeWheel = new SteamMotion.Flywheel();
        return gaugeWheel.turbine(sampleTick, recipe(), shaftJ(), age);
    }

    private @Nullable FlowLog flow;
    private FlowLog flowLog() {
        if (flow == null) flow = new FlowLog();
        return flow;
    }

    void condensed(long now, int amount) {
        var view = flowLog();
        view.cooledAt = now;
        view.returnedMb = amount;
    }

    int condensate(long now) {
        return flow != null && flow.cooledAt >= 0 && flow.cooledAt <= now && now - flow.cooledAt < 15
                ? flow.returnedMb : 0;
    }

    int boilerFeed(long now) { return flow == null ? 0 : SteamMotion.feedStamp(now, flow.boilerFeedAt); }
    boolean thermal() { return heat > 0; }
    int recent(long now, boolean intake) { return flow == null ? 0 : flow.recent(now, intake); }

    public ProcessBuffer(BlockPos pos, BlockState state) {
        super(ContentRegistry.PROCESS_BUFFER.get(), pos, state);
        Host host = (Host) state.getBlock();
        supply = new Chamber(false, host.tankCapacity());
        core = host.hasCore() ? new Chamber(true, ProcessWater.QUENCH_LAVA_MB) : null;
    }

    public static void capabilities(RegisterCapabilitiesEvent registry) {
        registry.registerBlock(Capabilities.Fluid.BLOCK,(world,p,s,be,face)->world instanceof ServerLevel level?AqueductCell.terminal(level,p,face):null,ContentRegistry.AQUEDUCT.get());
        registry.registerBlock(Capabilities.Fluid.BLOCK,(l,p,s,e,f)->l instanceof ServerLevel server?EtchingGallery.intake(server,p,f):null,ContentRegistry.ETCHING_RINSE.get());
        registry.registerBlock(Capabilities.Fluid.BLOCK,(l,p,s,e,f)->l instanceof ServerLevel server?EtchSettlingTank.drain(server,p,f):null,ContentRegistry.ETCHING_SETTLER.get());
        registry.registerBlock(Capabilities.Fluid.BLOCK,(l,p,s,e,f)->l instanceof ServerLevel server?DistillationBody.tap(server,p,f):null,ContentRegistry.DESAL_PORT.get());
        registry.registerBlock(Capabilities.Fluid.BLOCK,(level,pos,state,be,face)->level instanceof ServerLevel l?ReservoirEntity.intake(l,pos,face):null,ContentRegistry.DAM_INTAKE.get());
        registry.registerBlock(Capabilities.Fluid.BLOCK,(world,pos,state,entity,side)->world instanceof ServerLevel l && entity instanceof WellGalleryEntity e?e.handle(l,side):null,ContentRegistry.WELL_HEAD.get(),ContentRegistry.WELL_RECHARGE.get());
        registry.registerBlock(Capabilities.Fluid.BLOCK, (level,pos,state,entity,face) ->
                level instanceof ServerLevel server ? CondenserBody.drain(server,pos,face) : null, ContentRegistry.CONDENSER_DRAIN.get());
        registry.registerBlock(Capabilities.Fluid.BLOCK,(l,p,s,e,f)->l instanceof ServerLevel server?SteamTrainCondenser.port(server,p,f):null,ContentRegistry.TRAIN_RETURN_TAP.get());
        registry.registerBlock(Capabilities.Fluid.BLOCK,(world,pos,state,entity,side) ->
                world instanceof ServerLevel server ? FoundryTuyere.port(server,pos,side) : null, ContentRegistry.FOUNDRY_TUYERE.get());
        registry.registerBlock(Capabilities.Fluid.BLOCK,(world,pos,state,entity,side) ->
                world instanceof ServerLevel server && (side==null || state.getValue(WaterworksBlock.Port.FACING)==side)
                        ?new WaterworksEntity.WallHandle(server,pos.immutable(),side):null,
                ContentRegistry.VESSEL_PORT.get());
        registry.registerBlock(Capabilities.Fluid.BLOCK, (world, pos, state, entity, side) -> {
            if (!(world instanceof ServerLevel server)) return null;
            var buffer = get(server, pos, true);
            return buffer == null ? null : buffer.handler(side, false);
        }, ContentRegistry.QUARRY_WATER_BOX.get(), ContentRegistry.GEOTHERMAL_WELLHEAD.get(), ContentRegistry.WASH_HEADWORKS.get(), ContentRegistry.GLASSWORKS_MOUTH.get(), ContentRegistry.ELECTROLYSIS_CELL.get(), ContentRegistry.STEAM_GENERATOR.get(), ContentRegistry.SUNWELL.get(),
                ContentRegistry.BLAST_FOUNDRY.get(), ContentRegistry.INDUCTION_HEARTH.get(), ContentRegistry.RIFFLE_TABLE.get(), ContentRegistry.MAGNETIC_SEPARATOR.get(), ContentRegistry.ROCK_CONDENSER.get(), ContentRegistry.THERMOPILE.get(),
                ContentRegistry.BUCKET_DOCK.get(), ContentRegistry.OPTICAL_POLISHER.get(), ContentRegistry.TIMBER_MILL.get(), ContentRegistry.GEAR_LATHE.get(), ContentRegistry.CONTINUOUS_CASTER.get(), ContentRegistry.GLASS_KILN.get(), ContentRegistry.CRYSTAL_RETORT.get(), ContentRegistry.PLATING_BATH.get(), ContentRegistry.COPPICE_MILL.get(),
                ContentRegistry.HYDRO_HOIST.get(),
                ContentRegistry.ALLOY_FURNACE.get(), ContentRegistry.SURGE_TANK.get());
        registry.registerBlock(Capabilities.Fluid.BLOCK, (world, pos, state, entity, side) ->
                world instanceof ServerLevel server ? new PipeTap(server, pos.immutable(), side) : null,
                ContentRegistry.FLUID_PIPE.get(), ContentRegistry.CONDUIT.get(), ContentRegistry.CISTERN_VALVE.get(), ContentRegistry.INDUCTION_COIL.get());
        registry.registerBlock(Capabilities.Fluid.BLOCK, (world, pos, state, entity, side) ->
                world instanceof ServerLevel server && Conduits.is(state) ? PipeTap.hosted(server, pos, side) : null,
                ContentRegistry.BELT.get(), ContentRegistry.SLEEVED_PIER.get(), ContentRegistry.PLANT_SERVICE_FRAME.get());
    }

    /// Existing saves may have an old machine block without data. Never allocate storage for a probe.
    static @Nullable ProcessBuffer get(ServerLevel level, BlockPos pos, boolean write) {
        if (!PowerCableBlock.activePosition(level, pos)) return null;
        var entity = write ? level.getBlockEntity(pos) : TransportBlockEntity.present(level, pos);
        return entity instanceof ProcessBuffer buf && !buf.isRemoved() ? buf : null;
    }

    public static int water(ServerLevel level, BlockPos pos) {
        var buffer = get(level, pos, false);
        return buffer == null ? 0 : buffer.supply.amount;
    }

    public static int lava(ServerLevel level, BlockPos pos) {
        var buffer = get(level, pos, false);
        return buffer == null || buffer.core == null ? 0 : buffer.core.amount;
    }

    public static ReserveValve valve(ServerLevel level, BlockPos pos) {
        var buffer = get(level, pos, false);
        return buffer == null ? ReserveValve.OPEN : buffer.valve;
    }

    public static boolean adjustValve(ServerLevel level, BlockPos pos, int floorBuckets) {
        if (floorBuckets < 0 || floorBuckets > ReserveValve.STEPS || !(level.getBlockState(pos).getBlock() instanceof SurgeTankBlock))
            return false;
        var buffer = get(level, pos, true);
        if (buffer == null || buffer.supply.isInTransaction()) return false;
        if (buffer.valve.floorBuckets() != floorBuckets) {
            buffer.valve = new ReserveValve(floorBuckets);
            CisternBlock.awake(level, buffer.bankBell);
            buffer.publish();
        }
        return true;
    }

    /// Only the base exposes a capability. Each use discovers contiguous, loaded
    /// cells anew, including when another mod holds an older port reference.
    /// There are at most four extra reads and none traverse horizontal chunks.
    @Nullable Column column(ServerLevel level) {
        if (!(getBlockState().getBlock() instanceof SurgeTankBlock) || !RiserGlassBlock.over(level, worldPosition))
            return null;
        var cells = new ProcessBuffer[TowerHead.COURSES + 1];
        cells[0] = this;
        int rows = 0;
        for (int i = 1; i <= TowerHead.COURSES; i++) {
            var pos = worldPosition.above(i);
            var cell = get(level, pos, false);
            if (cell == null || !(cell.getBlockState().getBlock() instanceof RiserGlassBlock)) break;
            cells[++rows] = cell;
        }
        return rows == 0 ? null : new Column(cells, rows);
    }

    private boolean settleGlass, settleRisers;

    /// Deliver one final exact level for sub-division strokes using the
    /// already-scheduled relief tick, rather than one packet per mB.
    void settleGlass(ServerLevel level) {
        if (settleRisers) {
            settleRisers = false;
            var stack = column(level);
            if (stack != null) for (int row = 1; row <= stack.rows(); row++) {
                var riser = stack.cells()[row];
                if (riser.settleGlass) riser.publish();
            }
        }
        if (settleGlass) {
            settleGlass = false;
            var state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    int stock(ServerLevel level) {
        var stack = column(level);
        return stack == null ? waterMb() : waterMb() + stack.overhead();
    }

    record Column(ProcessBuffer[] cells, int rows) {
        int capacity() { return TowerHead.capacity(rows); }
        int overhead() {
            int extra = 0;
            for (int i = 1; i <= rows; i++) extra += cells[i].waterMb();
            return extra;
        }
        int volume() { return cells[0].waterMb() + overhead(); }

        /// Deposit bottom-up; draw top-down. The original chamber journals
        /// participate in the original transfer, including simulated buckets.
        int transfer(int request, boolean put, TransactionContext tx) {
            int left = request;
            for (int n = 0; n <= rows && left > 0; ++n) {
                var cell = cells[put ? n : rows - n];
                if (cell.reserved) break;
                var glass = cell.supply;
                int part = Math.min(left, put ? glass.capacity - glass.amount : glass.amount);
                if (part <= 0) continue;
                glass.updateSnapshots(tx);
                glass.amount += put ? part : -part;
                left -= part;
            }
            return request - left;
        }

        /// Rejoin a broken shaft only outside fluid transactions. Commit the
        /// entire rebase before notifying comparators. A gravity rearrangement
        /// is internal, not a second intake on the four-second chart.
        boolean settle(ServerLevel level) {
            if (Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return false;
            for (int i = 0; i <= rows; ++i)
                if (cells[i].reserved || cells[i].supply.isInTransaction()) return false;
            int total = volume(), changed = 0;
            for (int i = 0; i <= rows; ++i) {
                int target = TowerHead.slice(total, i);
                if (cells[i].waterMb() == target) continue;
                cells[i].supply.amount = target;
                changed |= 1 << i;
            }
            for (int i = 0; i <= rows; i++) {
                if ((changed & 1 << i) == 0) continue;
                var cell = cells[i];
                if (cell.isRemoved()) continue;
                cell.publish();
                FloatSwitch.wake(level, cell.worldPosition);
                if (ComparatorOutput.canNotify(level, cell.worldPosition))
                    ComparatorOutput.update(level, cell.worldPosition, cell.getBlockState().getBlock());
            }
            return true;
        }
    }

    void columnChanged(ServerLevel level) {
        var stack = column(level);
        if (stack != null && !stack.settle(level)) {
            RiserGlassBlock.settleSoon(level, worldPosition.above());
            return;
        }
        if (!isRemoved()) {
            CisternBlock.awake(level, bankBell);
            publish();
        }
    }

    private void riserChanged(ServerLevel level, int before) {
        var root = RiserGlassBlock.base(level, worldPosition);
        if (root != null) {
            CisternBlock.awake(level, root.bankBell);
            if (!root.balancing) root.flowLog().note(level.getGameTime(), waterMb() - before);
        }
        if (RiserGlassBlock.analog(before) != RiserGlassBlock.analog(waterMb())
                && ComparatorOutput.canNotify(level, worldPosition))
            ComparatorOutput.update(level, worldPosition, getBlockState().getBlock());
        if (root == null || ReserveGlass.changed(2 * before, 2 * waterMb())) {
            publish();
            if (root != null && !root.isRemoved()) root.publish();
        } else {
            settleGlass = root.settleGlass = root.settleRisers = true;
            ((SurgeTankBlock) root.getBlockState().getBlock()).wake(level, root.worldPosition);
        }
    }


    /// Transfer the stored water through the existing tower journals. A full
    /// receiver, changed valve or aborted operation cannot consume one side.
    void exchange(ProcessBuffer cell, int dose) {
        if (Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return;
        var head = new Port(null, false, supply);
        var bank = cell.new Port(null, false, cell.supply);
        var from = dose > 0 ? head : bank;
        var to = dose > 0 ? bank : head;
        int amount = Math.abs(dose);
        var water = FluidResource.of(Fluids.WATER);
        try (var tx = Transaction.openRoot()) {
            if (from.extract(0, water, amount, tx) != amount || to.insert(0, water, amount, tx) != amount) return;
            balancing = true;
            tx.commit();
        } finally {
            balancing = false;
        }
    }

    public int waterMb() { return supply.amount; }
    public int lavaMb() { return core == null ? 0 : core.amount; }
    public int floorBuckets() { return valve.floorBuckets(); }

    static boolean bucket(ItemStack stack) {
        return stack.is(Items.BUCKET) || stack.is(Items.WATER_BUCKET);
    }

    static InteractionResult interact(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                      Player player, InteractionHand hand, Direction face) {
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer actor) || !MachinePorts.permitted(actor, server, pos)
                || !stack.getComponentsPatch().isEmpty() || !ItemStack.matches(stack, actor.getItemInHand(hand))
                || Transaction.getLifecycle() != Transaction.Lifecycle.NONE) return InteractionResult.FAIL;
        var tank = get(server, pos, true);
        if (tank == null || tank.getBlockState() != state) return InteractionResult.FAIL;
        boolean hot = stack.is(Items.LAVA_BUCKET) || stack.is(Items.BUCKET) && tank.core != null
                && MachinePorts.resolve(server, pos, state).side(Role.MEDIUM) == face && tank.lavaMb() > 0;
        var chamber = hot ? tank.core : tank.supply;
        if (chamber == null || chamber.capacity <= 0) return InteractionResult.FAIL;
        var handler = tank.new Port(null, true, chamber);
        boolean moved = FluidUtil.interactWithFluidHandler(actor, hand, pos, handler, null);
        actor.sendOverlayMessage(Component.translatable("status.veilmatics.buffer." +
                (moved ? hot ? "lava" : "water" : stack.is(Items.BUCKET) ? "draw" : "room"),
                EngineeringUnits.volume(handler.volume()), EngineeringUnits.volume(handler.capacity())));
        return InteractionResult.SUCCESS;
    }

    /// Hold a real batch of water while material operations recheck their inputs.
    /// A failed output never consumes liquid. Reentrant extraction is refused during hand-off.
    public static @Nullable Debit reserveWater(ServerLevel level, BlockPos pos, int amount) {
        var tank = get(level, pos, false);
        if (tank == null || tank.reserved || tank.supply.isInTransaction() || amount <= 0 || tank.supply.amount < amount) return null;
        tank.reserved = true;
        return tank.new Debit(amount, 0);
    }

    /// Lock both journals before changing a terminal balance. Neither side
    /// of the exchanger can draw against somebody else's pending injection.
    boolean pairReady() {
        return !reserved && core != null && !supply.isInTransaction() && !core.isInTransaction();
    }

    @Nullable Debit reservePair(int waterMb, int lavaMb) {
        if (!pairReady() || core == null
                || waterMb <= 0 || lavaMb <= 0 || supply.amount < waterMb || core.amount < lavaMb) return null;
        reserved = true;
        return new Debit(waterMb, lavaMb);
    }

    public final class Debit implements AutoCloseable {
        private final int amount, hot;
        private boolean closed;
        private Debit(int amount, int hot) { this.amount = amount; this.hot = hot; }
        public void commit() {
            if (closed) throw new IllegalStateException("Cooling reservation is already closed");
            int before = supply.amount;
            int previousCore = lavaMb();
            if (hot != 0 && core != null) core.amount -= hot;
            supply.amount -= amount;
            if (amount == ProcessWater.STEAM_MB && getBlockState().getBlock() instanceof SteamGeneratorBlock
                    && level instanceof ServerLevel server)
                flowLog().boilerFeedAt = server.getGameTime();
            close();
            supply.onRootCommit(before);
            if (hot != 0 && core != null) core.onRootCommit(previousCore);
        }
        @Override public void close() {
            if (!closed) {
                reserved = false;
                closed = true;
            }
        }
    }

    static @Nullable CondensingJacket cooling(ServerLevel level, BlockPos pos) {
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null || !(state.getBlock() instanceof SurgeTankBlock)) return null;
        var tank = get(level, pos, false);
        return tank == null ? new CondensingJacket(0, 0, 0) : tank.jacket(level);
    }

    int finRoots() { return finRoots; }

    CondensingJacket jacket(ServerLevel server) {
        long now = server.getGameTime();
        if (heat > 0 && cooledAt != 0) heat = new CondensingJacket(waterMb(), heat, openings, finDucts).afterTicks(now - cooledAt);
        int count = 0;
        finDucts = finRoots = wetSeats = 0;
        for (var side : Direction.values()) {
            var at = worldPosition.relative(side);
            var neighbor = PowerCableBlock.loaded(server, at);
            if (neighbor == null) continue;
            if (neighbor.isAir()) count++;
            else if (WetTowerBlock.seated(neighbor, side.getOpposite())) wetSeats |= 1 << side.ordinal();
            else if (FinBankBlock.seated(neighbor, side.getOpposite())) {
                finRoots |= 1 << side.ordinal();
                finDucts += FinBankBlock.draft(server, at, side, neighbor, heat > 0);
            }
        }
        openings = count;
        cooledAt = now;
        return new CondensingJacket(waterMb(), heat, openings, finDucts);
    }

    static boolean absorb(ServerLevel level, BlockPos pos) {
        var tank = get(level, pos, false);
        if (tank == null || !(tank.getBlockState().getBlock() instanceof SurgeTankBlock)
                || !tank.jacket(level).canAccept()) return false;
        // A committed charge goes to one capsule or to the jacket, never both.
        if (RecuperatorBlock.pickUp(level, pos)) return true;
        tank.heat += CondensingJacket.HEAT_PER_BATCH_J;
        tank.armCurtains(level);
        if (tank.heat == CondensingJacket.HEAT_PER_BATCH_J && tank.finRoots != 0) tank.jacket(level);
        tank.publish();
        return true;
    }

    /// Only a committed charge or a tank service tick can start the pump.
    /// Sampling a thermometer or previewing a generator never requests water.
    void armCurtains(ServerLevel level) {
        if (wetSeats == 0) return;
        for (var side : Direction.Plane.HORIZONTAL) {
            if ((wetSeats & 1 << side.ordinal()) == 0) continue;
            var pos = worldPosition.relative(side);
            WetTowerBlock.arm(level, pos, PowerCableBlock.loaded(level, pos));
        }
    }

    /// The same top-first withdrawal used by the reserve valve. Commit heat
    /// before comparator notifications, so another facade cannot re-spend it.
    boolean evaporate(ServerLevel server, Direction side, boolean flush) {
        if (!(getBlockState().getBlock() instanceof SurgeTankBlock) || !thermal()
                || Transaction.getLifecycle() != Transaction.Lifecycle.NONE
                || !PowerCableBlock.activePosition(server, worldPosition)) return false;
        long now = server.getGameTime();
        var dial = curtain(side);
        if (!dial.ready(now)) return false;
        int dose = WetCurtain.draw(jacket(server), flush, stock(server), valve.floorMb());
        if (dose == 0) return false;
        var supplyPort = handler(null, false);
        if (supplyPort == null) return false;
        try (var tx = Transaction.openRoot()) {
            if (supplyPort.extract(0, supply.liquid(), dose, tx) != dose) return false;
            int before = heat;
            heat = WetCurtain.after(heat, dose);
            dial.post(now, dose, before - heat);
            tx.commit();
        }
        setChanged();
        return true;
    }

    /// A full jacket can drain another complete batch if a cold capsule arrives.
    /// Settle all previous passive air losses first; never round a partial charge up.
    static void scavenge(ServerLevel level, BlockPos pos) {
        var source = PowerCableBlock.loaded(level, pos);
        if (source == null || !(source.getBlock() instanceof SurgeTankBlock)
                || !PowerCableBlock.activePosition(level, pos)) return;
        var tank = get(level, pos, false);
        if (tank == null || !tank.thermal()) return;
        var before = tank.jacket(level);
        if (!before.primed() || before.heatJ() < CondensingJacket.HEAT_PER_BATCH_J
                || !RecuperatorBlock.pickUp(level, pos)) return;
        tank.heat -= CondensingJacket.HEAT_PER_BATCH_J;
        tank.publish();
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server && getBlockState().getBlock() instanceof CrystalPanBlock pan
                && (brine != 0 || hatch != null && hatch.loadedProduct() || (program & CrystalPanBlock.LANDED) != 0))
            server.scheduleTick(worldPosition, pan, PowerWindow.TICKS);
        if (level instanceof ServerLevel server && hatch != null && hatch.loadedProduct()
                && getBlockState().getBlock() instanceof AnnealingRollBlock table)
            server.scheduleTick(worldPosition, table, 1);
        if (level instanceof ServerLevel server && getBlockState().getBlock() instanceof GangueScreen screen && hatch!=null && hatch.loadedProduct())
            server.scheduleTick(worldPosition,screen,1);
        if (level instanceof ServerLevel server) FloatSwitch.wake(server, worldPosition);
        showDischarge();
        if (level instanceof ServerLevel server && getBlockState().getBlock() instanceof ThermopileBlock head)
            head.wake(server, worldPosition);
        if (level instanceof ServerLevel server && getBlockState().getBlock() instanceof SurgeTankBlock tank) {
            RiserGlassBlock.settleSoon(server, worldPosition.above());
            CisternBlock.changed(server, worldPosition);
            jacket(server);
            updateDischarge(server, false);
            if (waterMb() > 0 || heat > 0) tank.wake(server, worldPosition);
        } else if (level instanceof ServerLevel server && getBlockState().getBlock() instanceof RiserGlassBlock) {
            RiserGlassBlock.settleSoon(server, worldPosition);
        } else if (level instanceof ServerLevel server && getBlockState().getBlock() instanceof CisternBlock) {
            CisternBlock.awake(server, worldPosition);
        }
    }

    private void publish() {
        settleGlass = false;
        setChanged();
        if (level instanceof ServerLevel server && !isRemoved()) {
            var state = getBlockState();
            if(turn!=null && state.getBlock() instanceof PrecisionFixtureBlock)RimExchange.report(server,this);
            if (state.getBlock() instanceof SurgeTankBlock tank) {
                updateDischarge(server, false);
                tank.wake(server, worldPosition);
            }
            server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    private final class Chamber extends SnapshotJournal<Integer> {
        final boolean hot;
        final int capacity;
        int amount;
        Chamber(boolean hot, int capacity) { this.hot = hot; this.capacity = capacity; }
        FluidResource liquid() { return FluidResource.of(hot ? Fluids.LAVA : Fluids.WATER); }
        @Override protected Integer createSnapshot() { return amount; }
        @Override protected void revertToSnapshot(Integer count) { amount = count; }
        @Override protected void onRootCommit(Integer before) {
            if (before == amount || !(level instanceof ServerLevel server) || isRemoved()) return;
            setChanged();
            FloatSwitch.wake(server, worldPosition);
            if (!hot && getBlockState().getBlock() instanceof RiserGlassBlock) {
                riserChanged(server, before);
                return;
            }
            if (getBlockState().getBlock() instanceof CisternBlock section) {
                if (SurgeTankBlock.comparator(before) != SurgeTankBlock.comparator(amount)
                        && ComparatorOutput.canNotify(server, worldPosition))
                    ComparatorOutput.update(server, worldPosition, section);
                CisternBlock.awake(server, worldPosition);
                publish();
                return;
            }
            if (!hot && !balancing) flowLog().note(server.getGameTime(), amount - before);
            if (getBlockState().getBlock() instanceof ThermopileBlock head)
                head.wake(server, worldPosition);
            if (getBlockState().getBlock() instanceof SurgeTankBlock tank) {
                tank.changed(server, worldPosition, before, amount);
                CisternBlock.awake(server, bankBell);
                if (ReserveGlass.changed(before, amount) || (before > valve.floorMb()) != (amount > valve.floorMb()))
                    publish();
                else {
                    settleGlass = true;
                    tank.wake(server, worldPosition);
                }
            } else if (capacity > 0 && (before * 16 / capacity != amount * 16 / capacity || (before == 0) != (amount == 0))) {
                publish();
            }
        }
    }

    public @Nullable ResourceHandler<FluidResource> handler(@Nullable Direction side, boolean manual) {
        if (!(level instanceof ServerLevel server) || isRemoved()) return null;
        Host host = (Host) getBlockState().getBlock();
        if (side==null && (host instanceof GeothermalWell || host instanceof QuarryCoolant) || host instanceof RiserGlassBlock || host instanceof CisternBlock) return null;
        var ports = MachinePorts.resolve(server, worldPosition, getBlockState());
        if (supply.capacity > 0 && (side == null || host.waterFace(getBlockState(),ports,side))) return new Port(side, manual, supply);
        if (core != null && ports.side(Role.MEDIUM) == side) return new Port(side, manual, core);
        return null;
    }

    /// A specific lane has already selected its chamber. A generic capability
    /// still exposes at most one resource per face, including on this machine.
    @Nullable ResourceHandler<FluidResource> pipeHandler(Direction face, boolean hot) {
        if (!hot) return handler(face, false);
        if (core == null || !(level instanceof ServerLevel server) || isRemoved()) return null;
        var ports = MachinePorts.resolve(server, worldPosition, getBlockState());
        return ports.side(Role.MEDIUM) == face ? new Port(face, false, core, true) : null;
    }

    private final class Port implements ResourceHandler<FluidResource> {
        final @Nullable Direction side;
        final boolean manual;
        final Chamber held;
        final boolean bound;
        Port(@Nullable Direction side, boolean manual, Chamber held) {
            this(side, manual, held, false);
        }
        Port(@Nullable Direction side, boolean manual, Chamber held, boolean bound) {
            this.bound = bound;
            this.side = side;
            this.manual = manual;
            this.held = held;
        }
        private boolean usable(int slot) {
            if (slot != 0 || !(level instanceof ServerLevel server) || isRemoved()
                    || TransportBlockEntity.present(server, worldPosition) != ProcessBuffer.this) return false;
            if (side == null) return true;
            var ports = MachinePorts.resolve(server, worldPosition, getBlockState());
            var role = ((Host) getBlockState().getBlock()).tankPort();
            return held.hot ? ports.side(Role.MEDIUM) == side && (bound || ports.side(role) != side) : ((Host)getBlockState().getBlock()).waterFace(getBlockState(),ports,side);
        }
        @Override public int size() { return 1; }
        private @Nullable Column tower() {
            return !held.hot && level instanceof ServerLevel server ? column(server) : null;
        }
        private int volume() {
            var stack = tower();
            return stack == null ? held.amount : stack.volume();
        }
        private int capacity() {
            var stack = tower();
            return stack == null ? held.capacity : stack.capacity();
        }
        @Override public FluidResource getResource(int slot) {
            return usable(slot) && volume() > 0 ? held.liquid() : FluidResource.EMPTY;
        }
        @Override public long getAmountAsLong(int slot) { return usable(slot) ? volume() : 0; }
        @Override public long getCapacityAsLong(int slot, FluidResource fluid) { return isValid(slot, fluid) ? capacity() : 0; }

        @Override public boolean isValid(int slot, FluidResource fluid) {
            return usable(slot) && (fluid.isEmpty() || held.liquid().equals(fluid));
        }
        @Override public int insert(int slot, FluidResource resource, int amount, TransactionContext tx) {
            TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
            if (!isValid(slot, resource) || reserved) return 0;
            var stack = tower();
            if (stack != null) return stack.transfer(amount, true, tx);
            int n = Math.min(amount, held.capacity - held.amount);
            if (n > 0) {
                held.updateSnapshots(tx);
                held.amount += n;
            }
            return n;
        }
        @Override public int extract(int slot, FluidResource resource, int amount, TransactionContext tx) {
            TransferPreconditions.checkNonEmptyNonNegative(resource, amount);
            if (!isValid(slot, resource) || reserved) return 0;
            var stack = tower();
            if (!manual && getBlockState().getBlock() instanceof SurgeTankBlock && level instanceof ServerLevel server) {
                if (SurgeTankBlock.paused(server, worldPosition)) return 0;
                amount = Math.min(amount, valve.available(stack == null ? held.amount : stack.volume()));
            }
            if (stack != null) return stack.transfer(amount, false, tx);
            int n = Math.min(amount, held.amount);
            if (n > 0) {
                held.updateSnapshots(tx);
                held.amount -= n;
            }
            return n;
        }
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        if(getBlockState().getBlock() instanceof FiringTower){
            firingFuel=Math.clamp(input.getIntOr("firing_fuel",0),0,FiringTower.KELP_BLOCK_UNITS-1);
            firingLast=input.getLong("firing_last").map(BlockPos::of).orElse(null);
            lastDryingRack=input.getLong("drying_last_tray").map(BlockPos::of).orElse(null);
        }
        if(getBlockState().getBlock() instanceof FiringTower.Port p && p.role().equals(FiringTower.DRAW))
            firingLoad=BurningFloor.Load.read(input);
        if(getBlockState().getBlock() instanceof SeismicArray)seismic=SeismicArray.Run.load(input);
        cleanRinse=Math.clamp(input.getIntOr("clean_rinse_mb",0),0,RinseTrains.DRUM);
        if(getBlockState().getBlock() instanceof PitWorks.Collar){
            // Long galleries and tall hoists may exceed a small machine's 32 kJ
            // persisted cap; restore only this collar's already-paid work.
            int held=input.getIntOr("joules",0);
            if(held>io.github.tki_sor.veilmatics.simulation.Electrical.STEAM_BATCH_J)
                store(Math.min(held,4_000+VoxelPlant.PART_LIMIT*(500+MineDrifts.HAUL_J)+200));
            pitLift=PitLift.read(input);
            pitBrakeJ=Math.clamp(input.getIntOr("pit_brake_j",0),0,PitBackhaul.MAX_WORK);
            pitCargo=PitBackhaul.Cargo.load(input);pitFreightView=PitBackhaul.View.read(input);
            pitOreFace=input.getBooleanOr("pit_has_face",false)?BlockPos.of(input.getLongOr("pit_ore_face",0L)):null;
            pitDestination=input.getBooleanOr("pit_has_target",false)?BlockPos.of(input.getLongOr("pit_target",0L)):null;
        }
        if(getBlockState().getBlock() instanceof PortalMillBlock.Datum){toolType=Math.clamp(input.getIntOr("borrowed_tool",0),0,2);
            toolReturning=input.getBooleanOr("tool_return",false);
            toolDock=input.getLong("tool_dock").isPresent()?BlockPos.of(input.getLongOr("tool_dock",0)):null;
            toolBin=input.getLong("tool_bin").isPresent()?BlockPos.of(input.getLongOr("tool_bin",0)):null;
            turretSteps=Math.clamp(input.getIntOr("turret_step",0),0,TurretIndex.STEPS);
            turretPrevious=Math.clamp(input.getIntOr("turret_prev",turretSteps),0,TurretIndex.STEPS);
            turretCredit=Math.clamp(input.getIntOr("turret_chuck_j",0),0,TurretIndex.STEP_J);
            turretMoved=input.getLongOr("turret_moved",0L);
            quillDepth=Math.clamp(input.getIntOr("quill_depth",0),0,VoxelPlant.PART_LIMIT);
            quillPrev=Math.clamp(input.getIntOr("quill_prev",quillDepth),0,VoxelPlant.PART_LIMIT);
            quillCapacity=Math.clamp(input.getIntOr("quill_length",0),0,VoxelPlant.PART_LIMIT);
            quillCredit=Math.clamp(input.getIntOr("quill_motor_j",0),0,GantryQuill.LOADED_J);quillMoved=input.getLongOr("quill_moved",0);
            portal=PortalPosition.read(input);portalTray=PortalTray.from(this,input);portalCredit=Math.clamp(input.getIntOr("portal_motor_j",0),0,100+40*VoxelPlant.PART_LIMIT);}
        machiningOrder=getBlockState().getBlock() instanceof MachiningControl?MachiningOrder.load(input):null;
        hatch = WorkshopHatch.restore(this, input);
        toolCar=getBlockState().getBlock() instanceof TraverseTrack && input.getBooleanOr("has_tool_car",false)
                ?BlockPos.of(input.getLongOr("tool_car",0L)):null;
        machiningJob = getBlockState().getBlock() instanceof PrecisionFixtureBlock
                ? Math.clamp(input.getIntOr("machining_job",input.getBooleanOr("profile_job",false)?1:0),0,CenterLathe.GROOVE) : 0;
        turn=getBlockState().getBlock() instanceof PrecisionFixtureBlock?TurnIndex.read(input):null;
        latheTail=null;latheMarks=input.getIntOr("lathe_marks",0)&262143;latheRests=input.getIntOr("lathe_rests",0)&1022;
        if(CenterLathe.job(machiningJob)&&input.getBooleanOr("chucked_shaft",false)){
            var end=BlockPos.of(input.getLongOr("center_pos",worldPosition.asLong()));int dx=Math.abs(end.getX()-worldPosition.getX()),dz=Math.abs(end.getZ()-worldPosition.getZ());
            if(dx+dz>=2&&dx+dz<=CenterLathe.MAX&&(dx==0||dz==0)&&end.getY()==worldPosition.getY())latheTail=end;
        }drillPath=DrillGrid.Path.load(worldPosition,machiningJob,input);
        beamCount=machiningJob==FormedBoring.BEAM?Math.clamp(input.getIntOr("beam_count",0),0,BeamRun.LIMIT):0;
        beamEnd=beamCount>0?BlockPos.of(input.getLongOr("beam_end",worldPosition.asLong())):null;
        kiln = getBlockState().getBlock() instanceof CharcoalKilnBlock ? KilnCharge.restore(input) : null;
        casting = getBlockState().getBlock() instanceof ContinuousCasterBlock
                ? Math.max(0L, input.getLongOr("cast_bank", 0L))
                : getBlockState().is(ContentRegistry.CASTING_TAP.get())?Math.clamp(input.getIntOr("cast_outlet",0),0,6):0L;
        brine = getBlockState().getBlock() instanceof CrystalPanBlock
                ? CrystalPanBlock.restore(input.getIntOr("pan_brine", 0)) : 0;
        latheWidth = getBlockState().getBlock() instanceof GearLatheBlock
                ? Math.clamp(input.getIntOr("hob_blanks", 0), 0, IndexingHeadBlock.MAX) : 0;
        hobRack = latheWidth == 0 ? 0 : input.getIntOr("hob_fixture",0) & 4095;
        hobSlots = latheWidth == 0 ? 0 : input.getIntOr("hob_slots",(1<<latheWidth)-1) & 15;
        hobCut = latheWidth > 0 && input.getBooleanOr("hob_cut", false);
        blastCredit = getBlockState().getBlock() instanceof BlastFoundryBlock || getBlockState().getBlock() instanceof FoundryRegenerator
                ? Math.clamp(input.getIntOr("blast_credit", 0), 0, HotBlast.MAX_CREDIT) : 0;
        highSteam = input.getBooleanOr("steam_high", false);
        wetSteam = highSteam && input.getBooleanOr("steam_open", false);
        supply.amount = Math.clamp(input.getIntOr("process_water", 0), 0, supply.capacity);
        if (core != null) core.amount = Math.clamp(input.getIntOr("core_lava", 0), 0, core.capacity);
        valve = new ReserveValve(input.getIntOr("valve_b", 0));
        if (getBlockState().getBlock() instanceof SalvageBenchBlock) {
            int cut = input.getIntOr("strip_order", 0);
            salvageOrder = SalvageBenchBlock.valid(cut) ? cut : -1;
        }
        heat = Math.clamp(input.getIntOr("jacket_j", 0), 0, CondensingJacket.MAX_HEAT_J);
        cooledAt = 0;
        lamp = input.getIntOr("lamp", IDLE);
        focus = input.getLongOr("sun_optics", 0L);
        int fault = input.getByteOr("fault_port", (byte)-1);
        faultPort = fault >= 0 && fault < PORTS.length ? PORTS[fault] : null;
        program = input.getIntOr("program", 0);
        if (getBlockState().getBlock() instanceof SteamDrumBlock) {
            pressure = PressureBank.read(input.getIntOr("steam_bank",program),
                    input.getLongOr("steam_pre",Long.MIN_VALUE),input.getLongOr("steam_last",Long.MIN_VALUE),
                    input.getIntOr("steam_return", 0));
            program=pressure.packed();
        }
        outlets = input.getByteOr("outlets", (byte) CellMotion.Port.DEFAULT);
        crusherFeed=CellMotion.Port.product(input.getByteOr("roll_feed",(byte)CellMotion.Port.REAR.ordinal()));
        assemblyTicks = input.getByteOr("assembly_t", (byte) 0);
        boosted = input.getBooleanOr("boost", false);
        sampleTick = input.getLongOr("sample_tick", 0L);
        if (level!=null && level.isClientSide() && (getBlockState().getBlock() instanceof ImpulseTurbineBlock
                || getBlockState().getBlock() instanceof SteamDrumBlock || getBlockState().getBlock() instanceof SteamEngineBlock))
            SteamMain.show(level,worldPosition,input.getLongOr("pressure_path",0L),sampleTick);
        shaftJ = input.getIntOr("shaft_j", 0);
        shaftTick = shaftJ > 0 ? sampleTick : Long.MIN_VALUE;
        riserMb = Math.clamp(input.getIntOr("head_mb", 0), 0, TowerHead.MAX_MB - TowerHead.BASE_MB);
        wetFace = input.getIntOr("wet_face", -1);
        showDischarge();
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if(firingLoad!=null)firingLoad.save(output);
        if(firingFuel>0)output.putInt("firing_fuel",firingFuel);
        if(firingLast!=null)output.putLong("firing_last",firingLast.asLong());
        if(lastDryingRack!=null)output.putLong("drying_last_tray",lastDryingRack.asLong());
        if(seismic!=null)seismic.save(output);
        if(cleanRinse>0)output.putInt("clean_rinse_mb",cleanRinse);
        if(pitBrakeJ>0)output.putInt("pit_brake_j",pitBrakeJ);
        if(pitCargo!=null)pitCargo.save(output);
        if(pitOreFace!=null){output.putBoolean("pit_has_face",true);output.putLong("pit_ore_face",pitOreFace.asLong());}
        if(pitDestination!=null){output.putBoolean("pit_has_target",true);output.putLong("pit_target",pitDestination.asLong());}
        if(toolType>0){output.putInt("borrowed_tool",toolType);output.putBoolean("tool_return",toolReturning);
            if(toolDock!=null)output.putLong("tool_dock",toolDock.asLong());if(toolBin!=null)output.putLong("tool_bin",toolBin.asLong());}
        if(portalTray!=null&&portalTray.visible()>0)output.putInt("portal_workpiece",portalTray.visible());
        if(portal!=null && (quillDepth!=0||quillCredit!=0||quillCapacity!=0)){
            output.putInt("quill_depth",quillDepth);output.putInt("quill_motor_j",quillCredit);output.putInt("quill_length",quillCapacity);}
        if(portal!=null){if(turretSteps!=0)output.putInt("turret_step",turretSteps);
            if(turretCredit>0)output.putInt("turret_chuck_j",turretCredit);portal.store(output);if(portalCredit>0)output.putInt("portal_motor_j",portalCredit);}
        if(machiningOrder!=null && getBlockState().getBlock() instanceof MachiningControl)machiningOrder.save(output);
        if (hatch != null) hatch.store(output);
        if (kiln != null) kiln.save(output);
        if (toolCar!=null && getBlockState().getBlock() instanceof TraverseTrack){
            output.putBoolean("has_tool_car",true);output.putLong("tool_car",toolCar.asLong());
        }
        if(machiningJob==FormedBoring.BEAM&&beamEnd!=null&&beamCount>0){
            output.putInt("beam_count",beamCount);output.putLong("beam_end",beamEnd.asLong());}
        if(turn!=null)turn.save(output);
        if(latheTail!=null&&CenterLathe.job(machiningJob)){output.putBoolean("chucked_shaft",true);output.putLong("center_pos",latheTail.asLong());output.putInt("lathe_rests",latheRests);output.putInt("lathe_marks",latheMarks);}
        if(drillPath!=null&&joules()>0)drillPath.save(worldPosition,output);
        if (machiningJob!=0 && (joules()>0||beamCount>0||latheTail!=null||turn!=null&&turn.engaged()) && getBlockState().getBlock() instanceof PrecisionFixtureBlock)output.putInt("machining_job",machiningJob);
        if (casting != 0 && getBlockState().getBlock() instanceof ContinuousCasterBlock)
            output.putLong("cast_bank", casting);
        if(casting>0 && casting<=6 && getBlockState().is(ContentRegistry.CASTING_TAP.get()) && hatch!=null
                && !hatch.tray(MachinePorts.Role.PRODUCT).isEmpty())output.putInt("cast_outlet",(int)casting);
        if (brine != 0 && getBlockState().getBlock() instanceof CrystalPanBlock)
            output.putInt("pan_brine", brine);
        if (latheWidth > 0 && getBlockState().getBlock() instanceof GearLatheBlock) {
            output.putInt("hob_blanks",latheWidth);
            output.putInt("hob_fixture",hobRack);
            output.putInt("hob_slots",hobSlots);
            output.putBoolean("hob_cut",hobCut);
        }
        if (blastCredit > 0 && (getBlockState().getBlock() instanceof BlastFoundryBlock || getBlockState().getBlock() instanceof FoundryRegenerator))
            output.putInt("blast_credit", blastCredit);
        if (getBlockState().getBlock() instanceof SteamDrumBlock) {
            if (pressure.strokes()>0) output.putInt("steam_bank",pressure.packed());
            if (pressure.wetMask()!=0) output.putInt("steam_return",pressure.wetMask());
            if (pressure.previous()!=Long.MIN_VALUE) output.putLong("steam_pre",pressure.previous());
            if (pressure.latest()!=Long.MIN_VALUE) output.putLong("steam_last",pressure.latest());
        }
        if (highSteam && getBlockState().getBlock() instanceof SteamGeneratorBlock
                && getBlockState().getValue(SteamGeneratorBlock.CHARGE) > 0) {
            output.putBoolean("steam_high", true);
            if (wetSteam) output.putBoolean("steam_open", true);
        }
        if (supply.amount != 0) output.putInt("process_water", supply.amount);
        if (core != null && core.amount != 0) output.putInt("core_lava", core.amount);
        if (salvageOrder != 0) output.putInt("strip_order", salvageOrder);
        if (valve.floorBuckets() != 0) output.putInt("valve_b", valve.floorBuckets());
        if (heat > 0) {
            int current = level instanceof ServerLevel server && cooledAt != 0
                    ? new CondensingJacket(waterMb(), heat, openings, finDucts).afterTicks(server.getGameTime() - cooledAt) : heat;
            if (current > 0) output.putInt("jacket_j", current);
        }
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /// A refusal belongs to the old socket. An accepted stroke still finishes on its original rail.
    private int visibleMode() {
        int current = mode();
        if (current != JAMMED || faultPort == null || !(level instanceof ServerLevel server)
                || !tracksRefusal(getBlockState())) return current;
        var ports = MachinePorts.resolve(server, worldPosition, getBlockState());
        var now = CellEnvelope.port(ports.front(), ports.side(faultPort));
        return now == CellMotion.Port.blocked(outlets) ? JAMMED : IDLE;
    }

    /// Do not send inventories, their components or private filters with a water-level update.
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("process_water", waterMb());
        if(latheTail!=null){tag.putInt("machining_job",machiningJob);tag.putBoolean("chucked_shaft",true);tag.putLong("center_pos",latheTail.asLong());tag.putInt("lathe_rests",latheRests);tag.putInt("lathe_marks",latheMarks);}
        if(beamCount>0&&beamEnd!=null){tag.putInt("machining_job",FormedBoring.BEAM);
            tag.putInt("beam_count",beamCount);tag.putLong("beam_end",beamEnd.asLong());}
        if(toolType>0){tag.putInt("borrowed_tool",toolType);tag.putBoolean("tool_return",toolReturning);}
        if(portalTray!=null&&portalTray.visible()>0)tag.putInt("portal_workpiece",portalTray.visible());
        if(portal!=null && (quillDepth!=0||quillPrev!=0||quillCapacity!=0)){
            tag.putInt("quill_depth",quillDepth);tag.putInt("quill_prev",quillPrev);tag.putInt("quill_length",quillCapacity);tag.putLong("quill_moved",quillMoved);}
        if(turn!=null)turn.sync(tag);
        if(portal!=null){portal.sync(tag);tag.putInt("turret_step",turretSteps);
            if(turretMoved!=0){tag.putInt("turret_prev",turretPrevious);tag.putLong("turret_moved",turretMoved);}}
        if(pitLift!=null)pitLift.write(tag);
        if(pitCargo!=null)PitBackhaul.viewTag(this,tag);
        if (level instanceof ServerLevel server && getBlockState().getBlock() instanceof SurgeTankBlock) {
            var stack = column(server);
            if (stack != null) tag.putInt("head_mb", stack.overhead());
        }
        if (wetFace >= 0) tag.putInt("wet_face", wetFace);
        if (lavaMb() > 0) tag.putInt("core_lava", lavaMb());
        if (floorBuckets() > 0) tag.putInt("valve_b", floorBuckets());
        int work = joules();
        if (getBlockState().getBlock() instanceof SteamGeneratorBlock)
            work %= io.github.tki_sor.veilmatics.simulation.Electrical.STORAGE_STEP_J;
        if (work > 0) tag.putInt("joules", work);
        int visible = visibleMode();
        if (visible != IDLE) tag.putInt("lamp", visible);
        if (focus != 0) tag.putLong("sun_optics", focus);
        if (program != 0) tag.putInt("program", program);
        if (visible != IDLE && faultPort != null) tag.putByte("fault_port", (byte)faultPort.ordinal());
        if (level instanceof ServerLevel server && getBlockState().getBlock() instanceof SteamEngineBlock)
            tag.putByte("outlets", SteamEngineBlock.connections(server, worldPosition, getBlockState()));
        else {
            int current = outlets();
            if (current != CellMotion.Port.DEFAULT) tag.putByte("outlets", (byte) current);
        }
        if (level instanceof ServerLevel server && getBlockState().getBlock() instanceof OreCrusherBlock && getBlockState().getValue(OreCrusherBlock.TRAINED)) {
            var ports=MachinePorts.resolve(server,worldPosition,getBlockState());
            var side=CellEnvelope.port(ports.front(),ports.side(MachinePorts.Role.FEED));
            if(side!=CellMotion.Port.REAR) tag.putByte("roll_feed",(byte)side.ordinal());
        }
        if (boosted) tag.putBoolean("boost", true);
        if (assemblyTicks > 0 && (visible == RUNNING || visible == JAMMED))
            tag.putByte("assembly_t", (byte) assemblyTicks);
        if (visible==IDLE && getBlockState().getBlock() instanceof TraverseTrack && program>=2 && program<=9)
            tag.putLong("sample_tick",sampleTick);
        if (visible == RUNNING) {
            tag.putLong("sample_tick", sampleTick);
            if (pressureAt==sampleTick && pressurePath!=0) tag.putLong("pressure_path",pressurePath);
            if (getBlockState().getBlock() instanceof SteamGeneratorBlock
                    || getBlockState().getBlock() instanceof ImpulseTurbineBlock
                    || getBlockState().getBlock() instanceof ExhaustTurbineBlock) tag.putInt("shaft_j", shaftJ());
        }
        return tag;
    }
}
