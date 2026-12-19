package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.simulation.TowerHead;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.AlloyFurnaceBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.SurgeTankBlock;
import io.github.tki_sor.veilmatics.server.HydroHoistBlock;
import io.github.tki_sor.veilmatics.server.OreCrusherBlock;
import io.github.tki_sor.veilmatics.server.CrusherRollBlock;
import io.github.tki_sor.veilmatics.server.CrystalBedBlock;
import java.util.List;
import net.minecraft.core.BlockPos;
import io.github.tki_sor.veilmatics.server.CrystalRetortBlock;
import io.github.tki_sor.veilmatics.server.OpticalPolisherBlock;
import io.github.tki_sor.veilmatics.server.OpticalSpindleBlock;
import io.github.tki_sor.veilmatics.server.BucketDockBlock;
import io.github.tki_sor.veilmatics.server.PlatingBathBlock;
import io.github.tki_sor.veilmatics.server.GlassKilnBlock;
import io.github.tki_sor.veilmatics.simulation.GlassRun;
import io.github.tki_sor.veilmatics.server.CoppiceMillBlock;
import io.github.tki_sor.veilmatics.simulation.Coppice;
import io.github.tki_sor.veilmatics.server.RiffleBlock;
import io.github.tki_sor.veilmatics.server.MagneticSeparatorBlock;
import io.github.tki_sor.veilmatics.server.CrystalPanBlock;
import io.github.tki_sor.veilmatics.server.GearLatheBlock;
import io.github.tki_sor.veilmatics.server.ContinuousCasterBlock;
import io.github.tki_sor.veilmatics.server.ChillRollBlock;
import io.github.tki_sor.veilmatics.simulation.CastingRun;
import io.github.tki_sor.veilmatics.server.TimberMillBlock;
import io.github.tki_sor.veilmatics.server.BlastFoundryBlock;
import io.github.tki_sor.veilmatics.server.CharcoalKilnBlock;
import io.github.tki_sor.veilmatics.simulation.HotBlast;
import io.github.tki_sor.veilmatics.server.SwageBlock;
import io.github.tki_sor.veilmatics.server.WireMillBlock;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.server.SteamGeneratorBlock;
import io.github.tki_sor.veilmatics.server.CellEnvelope;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import io.github.tki_sor.veilmatics.simulation.AssemblyMotion;
import io.github.tki_sor.veilmatics.simulation.thermal.AlloyFurnaceRule;
import net.minecraft.core.Direction;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class VesselRenderer implements BlockEntityRenderer<ProcessBuffer, VesselRenderer.State> {
    private final DeckIcons icons;
    private final CellTray tray;
    private final AssemblyLoad assembler;

    private VesselRenderer(BlockEntityRendererProvider.Context context) {
        icons = new DeckIcons(context.itemModelResolver());
        tray = new CellTray(icons);
        assembler = new AssemblyLoad(icons);
    }

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.PROCESS_BUFFER.getId(),
                () -> (BlockEntityRendererProvider<ProcessBuffer, State>) VesselRenderer::new);
    }

    private static float portalLane(net.minecraft.world.level.Level level,BlockPos root,Direction run,int oldZ,int z,double part){
        var current=root.relative(run,z);boolean b=level.isLoaded(current)&&level.getBlockState(current).is(ContentRegistry.TWIN_RUNWAY.get());
        if(oldZ==z)return b?1:0;
        var old=root.relative(run,oldZ);boolean a=level.isLoaded(old)&&level.getBlockState(old).is(ContentRegistry.TWIN_RUNWAY.get());
        return (float)((a?1-part:0)+(b?part:0));
    }
    @SubscribeEvent public static void portalMeshes(net.neoforged.neoforge.client.event.ModelEvent.RegisterStandalone e){PortalCar.register(e);}
    public static final class State extends BlockEntityRenderState {
        static final int MOON_CHARGING_DOCK=281;
        static final int PORTAL_BRIDGE=121;
        int sleeveCount;float verticalTravel;int stockLength;int portalWidth;boolean exchangeTool;int loan;boolean turretTool;float indexPose;float jumpRow,jumpColumn,jumpDepth,nearLane,farLane;
        static final int CISTERN = 24, PLATING = 25, COPPICE = 26, KILN = 27, WIRE = 32, MAGNET = 33, GLASS = 34, LATHE = 36, SAWMILL = 37, POLISHER = 38, PAN = 39, BUCKET_DOCK = 40, CASTER = 41, SALVAGE = 43;
        static final int HIDDEN = 0, TANK = 1, BOILER = 2, CELL = 3, ASSEMBLER = 4, FORGE = 5,
                QUENCH = 6, LADLE = 7, RISER = 8, SOLAR = 9, THERMO = 10, RIFFLE = 11, THROTTLE = 12, DRUM = 13, SWAGE = 14, CRANK = 15, BLAST = 16, INFUSER = 17, EXHAUST = 18, CRUSHER = 21, RETORT = 22, HOIST = 23;
        static final int CRUSHER_ROLL = 90, OPTICAL_SPINDLE = 91, BORING_FIXTURE = 96, ZONE_DRIVE = 97, STOCK_PORT = 98, TRAVERSE_CAR = 103;
        static final int FOUNDRY_HEAT = 95;
        static final int MINE_SKIP = 117;
        io.github.tki_sor.veilmatics.server.PitBackhaul.View down;
        float freightY;
        int freightLight;
        List<BlockPos> beds = List.of();
        int kind;
        @Nullable BlockPos formingEnd;
        @Nullable Direction formingHead;
        int towerLinks, pitLanding;
        long hoistWeights;
        int blastCourses, crownLight, stoveCaps, coilCaps;
        public float level, mark, phase, time, shaftAngle;
        float firing, flicker;
        boolean vent;
        RunLight.Lens pilot = RunLight.OFF.still();
        public int mode, recipe, outlets;
        public io.github.tki_sor.veilmatics.simulation.CellMotion.Port crusherFeed=io.github.tki_sor.veilmatics.simulation.CellMotion.Port.REAR;
        net.minecraft.client.renderer.item.@Nullable ItemStackRenderState retired, reclaimed, spare;
        CellMotion.@Nullable Port intake;
        boolean directValve;
        CellTray.@Nullable Frame cargo;
        AssemblyLoad.@Nullable Frame cassette;
        RunLight.Lens cellLens = RunLight.OFF.still();
        boolean effervescent;
        float arrival;
        static final int HEAVY_CRUSHER=216;
        int band, payoff;
        public boolean active, cooling, boosted, ejecting, quartet;
        int[] tableSkew;boolean tableBlank;Direction hobFace;float hobAngle,hobIn;boolean betweenCenters;int centerRests,centerJob,centerProfile;int workPaid,tableX,tableZ;float tableAngle;
        public Direction facing = Direction.NORTH;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(ProcessBuffer entity) {
        var bounds = BlockEntityRenderer.super.getRenderBoundingBox(entity);
        if(entity.getBlockState().is(ContentRegistry.GEAR_LATHE.get())){
            int rack=GearLatheBlock.rack(entity.recipe());
            for(int i=1;i<io.github.tki_sor.veilmatics.server.ToolRackBlock.size(rack);i++){
                int x=io.github.tki_sor.veilmatics.server.ToolRackBlock.x(rack,i);
                int z=io.github.tki_sor.veilmatics.server.ToolRackBlock.z(rack,i);
                bounds=bounds.minmax(new AABB(entity.getBlockPos().offset(x,0,z)));
            }
        }
        var center=entity.latheCentre();if(center!=null)return bounds.expandTowards(center.getX()-entity.getBlockPos().getX(),0,center.getZ()-entity.getBlockPos().getZ());
        var turn=entity.table();if(turn!=null){int reach=turn.envelope();if(reach>0)return bounds.inflate(reach+.45,.5,reach+.45);}
        var tail=entity.beamTail();if(tail!=null)return bounds.expandTowards(tail.getX()-entity.getBlockPos().getX(),.1,tail.getZ()-entity.getBlockPos().getZ());
        var portal=entity.portal();if(portal!=null&&portal.width()>=2){
            var side=entity.getBlockState().getValue(io.github.tki_sor.veilmatics.server.PortalMillBlock.FACING);var forward=side.getClockWise();
            return bounds.expandTowards(side.getStepX()*portal.width(),0,side.getStepZ()*portal.width())
                    .expandTowards(forward.getStepX()*portal.before(),0,forward.getStepZ()*portal.before())
                    .expandTowards(forward.getStepX()*portal.after(),-1-Math.max(entity.quillReach(),entity.quillDrop()),forward.getStepZ()*portal.after());}
        var down=entity.pitFreightView();
        var cable=entity.pitLift();
        if(down!=null)return bounds.expandTowards(down.x(),down.bottom(),down.z())
                .expandTowards(0,Math.max(down.top(),cable==null?0:cable.rise())+1,0);
        if(cable!=null)return bounds.expandTowards(0,cable.rise()+1,0);
        if(entity.getBlockState().getBlock() instanceof io.github.tki_sor.veilmatics.server.InductionHearth.Winding){
            var dir=io.github.tki_sor.veilmatics.server.InductionHearth.coupledBath(entity.recipe());
            return dir==null ? bounds : bounds.expandTowards(dir.getStepX(),dir.getStepY(),dir.getStepZ());
        }
        if (entity.getBlockState().getBlock() instanceof GlassKilnBlock) {
            int reach = GlassRun.rollers(entity.recipe());
            if (reach == 0) return bounds;
            return GlassRun.tubes(entity.recipe()) ? bounds.inflate(reach + 1, 1, reach + 1)
                    : bounds.inflate(reach, 0, reach);
        }
        if (entity.getBlockState().getBlock() instanceof ContinuousCasterBlock) {
            int reach = ChillRollBlock.size(CastingRun.rack(entity.recipe())) - 1;
            return reach == 0 ? bounds : bounds.inflate(reach, 0, reach);
        }
        if (entity.getBlockState().getBlock() instanceof GearLatheBlock) {
            int reach = GearLatheBlock.seats(entity.recipe()) - 1;
            return reach == 0 ? bounds : bounds.inflate(reach, 0, reach);
        }
        if (entity.getBlockState().getBlock() instanceof CrystalRetortBlock && CrystalBedBlock.count(entity.recipe()) > 0)
            return bounds.inflate(CrystalBedBlock.REACH);
        if (entity.getBlockState().getBlock() instanceof HydroHoistBlock) {
            var lift = HydroHoistBlock.profile(entity.recipe());
            if (lift == null) return bounds;
            return bounds.expandTowards(0, lift.tiers() + .0625, 0).inflate(lift.trays() > 0 ? 2 : 0, 0, lift.trays() > 0 ? 2 : 0);
        }
        if (entity.getBlockState().getBlock() instanceof CharcoalKilnBlock) return bounds.inflate(1);
        if (entity.getBlockState().getBlock() instanceof WireMillBlock)
            return bounds.inflate(io.github.tki_sor.veilmatics.simulation.WireRun.payingOff(entity.recipe()) ? 2 : 1);
        if (!(entity.getBlockState().getBlock() instanceof BlastFoundryBlock)) return bounds;
        bounds = bounds.expandTowards(0, Math.min(entity.recipe() & 7, HotBlast.MAX), 0);
        return HotBlast.banks(entity.recipe()) != 0 || HotBlast.coils(entity.recipe()) != 0
                    ? bounds.inflate(1, 0, 1) : bounds;
    }

    /// Distinguish an actual handoff from a charged but parked drive.
    /// Never light a pending, dry, paused or unpowered admission valve.
    private static RunLight.Lens pilot(State s, boolean paid, boolean reserve) {
        if (paid) return RunLight.WORK.still();
        return (reserve && (s.mode == ProcessBuffer.IDLE || s.mode == ProcessBuffer.RUNNING)
                ? RunLight.IDLE : RunLight.OFF).still();
    }

    /// A receipt may outlive its stroke on the client. The drive and the lamp
    /// must stop together, even if no replacement sample arrives at the deadline.
    private static void materialStroke(ProcessBuffer entity, State state, Level world, float partial, int span) {
        long now = world.getGameTime();
        state.mode = entity.mode();
        state.outlets = entity.outlets();
        state.time = state.mode == ProcessBuffer.RUNNING ? now - entity.sampleTick() + partial : span;
        state.active = state.time >= 0 && state.time < span;
        var lamp = switch (state.mode) {
            case ProcessBuffer.UNPOWERED, ProcessBuffer.PAUSED -> RunLight.OFF;
            case ProcessBuffer.JAMMED -> RunLight.BLOCKED;
            default -> state.active ? RunLight.WORK : RunLight.IDLE;
        };
        state.pilot = lamp.at(now, partial, state.blockPos);
    }

    @Override public void extractRenderState(ProcessBuffer entity, State state, float partial, Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partial, camera, overlay);
        state.kind = State.HIDDEN;
        state.retired = state.reclaimed = state.spare = null;
        state.intake = null;
        state.directValve = false;
        state.cargo = null;
        state.down=null;
        state.arrival = 0;
        state.band = -1;
        state.level = state.mark = state.phase = 0;
        state.active = state.cooling = state.boosted = state.ejecting = state.quartet = false;
        if (entity.getBlockPos().getY() > WorkshopCutaway.ceiling()
                &&(entity.pitFreightView()==null||entity.getBlockPos().getY()+entity.pitFreightView().bottom()>WorkshopCutaway.ceiling()))return;
        if(entity.getBlockState().getBlock() instanceof io.github.tki_sor.veilmatics.server.PortalMillBlock.Datum){
            var g=entity.portal();var l=entity.getLevel();if(g==null||l==null||g.width()<2||!entity.getBlockState().getValue(io.github.tki_sor.veilmatics.server.VoxelPlantBlock.FORMED))return;
            state.kind=State.PORTAL_BRIDGE;state.portalWidth=g.width();state.facing=entity.getBlockState().getValue(io.github.tki_sor.veilmatics.server.PortalMillBlock.FACING);
            state.retired=icons.icon(entity.portalProduct(),l);
            var crown=entity.getBlockPos().above();
            state.exchangeTool=l.isLoaded(crown)&&l.getBlockState(crown).is(io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.TOOL_EXCHANGE.get());state.loan=entity.borrowedHead();
            state.turretTool=l.isLoaded(crown)&&l.getBlockState(crown).is(io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.SPINDLE_TURRET.get());
            state.sleeveCount=entity.quillReach();state.verticalTravel=entity.quillPose(l.getGameTime()+partial,WorkshopMotion.reduced());
            state.indexPose=state.turretTool?entity.turretPose(l.getGameTime()+partial,WorkshopMotion.reduced()):0;
            var root=entity.getBlockPos().below();var run=state.facing.getClockWise();
            double part=WorkshopMotion.reduced()?1:Math.clamp((l.getGameTime()+partial-g.moved())/8d,0,1);
            state.nearLane=portalLane(l,root,run,g.prevZ(),g.z(),part);
            state.farLane=portalLane(l,root.relative(state.facing,g.width()),run,g.prevZ(),g.z(),part);
            state.jumpRow=(float)(WorkshopMotion.reduced()?g.z():g.interpolate(false,l.getGameTime()+partial));
            state.jumpColumn=(float)(WorkshopMotion.reduced()?g.x():g.interpolate(true,l.getGameTime()+partial));state.jumpDepth=0;
            var bed=entity.getBlockPos().relative(state.facing,g.x()).relative(state.facing.getClockWise(),g.z()).below(2+entity.quillDrop());
            if(state.jumpRow==g.z()&&state.jumpColumn==g.x()&&l.isLoaded(bed)&&l.getBlockEntity(bed) instanceof ProcessBuffer holder
                    && holder.getBlockState().getBlock() instanceof io.github.tki_sor.veilmatics.server.PrecisionFixtureBlock){
                // Follow the paid machining state on the real table directly underneath.
                // Pausing power freezes the quill. Empty and completed tables retract it.
                float cut=holder.assemblyTicks()/100f;
                if(cut>0&&cut<1)state.jumpDepth=Math.max(0,Math.min(.7f,Math.min(cut,1-cut)*5));}
            return;
        }
        if(entity.getBlockState().getBlock() instanceof io.github.tki_sor.veilmatics.server.PitWorks.Collar){
            var cable=entity.pitLift();var world=entity.getLevel();var down=entity.pitFreightView();if(world==null||(cable==null&&down==null))return;
            double dx=camera.x-state.blockPos.getX()-.5,dz=camera.z-state.blockPos.getZ()-.5;
            if(dx*dx+dz*dz>48*48)return;
            state.kind=State.MINE_SKIP;state.mark=(WorkshopCutaway.ceiling()-(float)state.blockPos.getY()+1)*16;
            if(down!=null){state.down=down;state.freightY=down.y(world.getGameTime()+(WorkshopMotion.reduced()?0:partial));
                state.freightLight=net.minecraft.util.LightCoordsUtil.getLightCoords(world,state.blockPos.offset(down.x(),net.minecraft.util.Mth.floor(state.freightY),down.z()));
                state.spare=icons.icon(net.minecraft.world.item.Item.byId(down.model()),world);}
            if(cable==null){state.towerLinks=0;return;}
            state.towerLinks=cable.rise();state.pitLanding=cable.landing();state.phase=cable.phase(world.getGameTime()+(WorkshopMotion.reduced()?0:partial));
            state.vent=cable.copper();state.mark=(WorkshopCutaway.ceiling()-(float)state.blockPos.getY()+1)*16;
            state.crownLight=net.minecraft.util.LightCoordsUtil.getLightCoords(world,state.blockPos.above((int)(cable.landing()*state.phase)));
            return;
        }
        if (entity.getBlockState().is(ContentRegistry.CISTERN.get())) {
            if (entity.waterMb() > 0 && CisternShell.exposed(entity,camera)) {
                state.kind = State.CISTERN;
                state.level = (float) entity.waterMb() / ProcessWater.RESERVE_MB;
            }
            return;
        }
        if (entity.getBlockState().is(ContentRegistry.RISER_GLASS.get())) {
            state.kind = State.RISER;
            state.towerLinks = TowerWindow.links(entity, true);
            state.level = (float) entity.waterMb() / TowerHead.COURSE_MB;
            return;
        }
        if (entity.getBlockState().getBlock() instanceof SurgeTankBlock) {
            state.kind = State.TANK;
            state.towerLinks = TowerWindow.links(entity, false);
            state.level = (float) entity.waterMb() / ProcessWater.RESERVE_MB;
            state.mark = entity.floorBuckets() / 16f;
            var level = entity.getLevel();
            if (level != null && (state.towerLinks & TowerWindow.UPPER) == 0 && !WorkshopMotion.reduced()) {
                state.facing = Direction.NORTH;
                received(level, state, camera, partial);
            }
            return;
        }
        var world = entity.getLevel();
        if (world == null) return;
        var block = entity.getBlockState();
        if (block.is(ContentRegistry.HEARTH_WINDING.get())) {
            FoundryHeat.sample(entity,state,camera,world);
            return;
        }
        if(block.getBlock() instanceof io.github.tki_sor.veilmatics.server.LunariumPart.Socket
                && block.getValue(io.github.tki_sor.veilmatics.server.VoxelPlantBlock.FORMED)){
            if(state.blockPos.distToCenterSqr(camera)>48*48)return;
            state.kind=State.MOON_CHARGING_DOCK;state.facing=block.getValue(io.github.tki_sor.veilmatics.server.LunariumPart.Socket.FACING);
            state.vent=block.is(ContentRegistry.LUNAR_FEED.get());state.recipe=entity.recipe();
            state.time=(float)Math.clamp(world.getGameTime()-entity.sampleTick()+partial,0,48);
            state.spare=null;
            if(state.vent && (state.recipe==1||state.recipe==2) || !state.vent && state.recipe==3 && state.time<8)
                state.spare=icons.icon(state.vent&&state.time<4&&state.recipe==1?ContentRegistry.MOON_CELL.get():ContentRegistry.CHARGED_MOON_CELL.get(),world);
            return;
        }
        if (block.is(ContentRegistry.WIRE_MILL.get())) {
            double range = state.blockPos.distToCenterSqr(camera);
            if (range > 48 * 48) return;
            state.kind = State.WIRE;
            state.facing = block.getValue(WireMillBlock.FACING);
            materialStroke(entity, state, world, partial, WireMillBlock.CYCLE);
            WireWorks.sample(entity, state, world, range < 28 * 28);
            return;
        }
        if(block.getBlock() instanceof io.github.tki_sor.veilmatics.server.TraverseTrack){
            if(!block.getValue(io.github.tki_sor.veilmatics.server.VoxelPlantBlock.FORMED)
                    || entity.recipe()==0 || state.blockPos.distToCenterSqr(camera)>40*40)return;
            state.kind=State.TRAVERSE_CAR;state.recipe=entity.recipe();
            state.time=WorkshopMotion.reduced()?PowerWindow.TICKS:Math.max(0,world.getGameTime()-entity.sampleTick()+partial);
            state.facing=block.hasProperty(io.github.tki_sor.veilmatics.server.TraverseWayBlock.AXIS)?Direction.fromAxisAndDirection(block.getValue(io.github.tki_sor.veilmatics.server.TraverseWayBlock.AXIS),Direction.AxisDirection.POSITIVE):state.recipe>=4&&state.recipe<=9?Direction.from3DDataValue(state.recipe-4):Direction.EAST;
            return;
        }
        if (block.is(ContentRegistry.MACHINING_PORT.get())) {
            if (!block.getValue(io.github.tki_sor.veilmatics.server.VoxelPlantBlock.FORMED) ||
                    entity.recipe()==0 || state.blockPos.distToCenterSqr(camera)>28*28) return;
            state.kind=State.STOCK_PORT;state.recipe=entity.recipe();return;
        }
        if (block.is(ContentRegistry.MACHINING_DRIVE.get())) {
            if(!block.getValue(io.github.tki_sor.veilmatics.server.VoxelPlantBlock.FORMED)
                    ||state.blockPos.distToCenterSqr(camera)>40*40)return;
            state.kind=State.ZONE_DRIVE;
            materialStroke(entity,state,world,partial,PowerWindow.TICKS);
            float interval=state.active&&!WorkshopMotion.reduced()?1-Math.clamp(state.time/PowerWindow.TICKS,0,1):0;
            state.phase=((entity.recipe()&255)-interval*entity.assemblyTicks())*360f/256f;
            return;
        }
        if (block.getBlock() instanceof io.github.tki_sor.veilmatics.server.PrecisionFixtureBlock) {
            if (!block.getValue(io.github.tki_sor.veilmatics.server.VoxelPlantBlock.FORMED)
                    || state.blockPos.distToCenterSqr(camera)>42*42) return;
            state.kind=State.BORING_FIXTURE;
            materialStroke(entity,state,world,partial,PowerWindow.TICKS);
            state.stockLength=0;
            state.betweenCenters=block.getBlock() instanceof io.github.tki_sor.veilmatics.server.TurningHeadstock;state.centerRests=entity.latheSteadies();state.centerJob=entity.latheOrder();state.centerProfile=entity.latheProfile();
            var tail=state.betweenCenters?entity.latheCentre():entity.beamTail();
            if(tail!=null){
                int x=tail.getX()-state.blockPos.getX(),z=tail.getZ()-state.blockPos.getZ();
                state.stockLength=Math.abs(x)+Math.abs(z);
                state.facing=x==0?(z>0?Direction.SOUTH:Direction.NORTH):(x>0?Direction.EAST:Direction.WEST);
            }
            BoringCut.read(entity,state);
            state.workPaid=entity.joules();var table=entity.table();
            state.tableSkew=table==null?null:table.skewArms();state.tableBlank=table!=null&&table.clampedRing();state.hobFace=table==null?Direction.NORTH:table.hobFace();
            state.hobAngle=table==null?0:table.spindle(world.getGameTime()+partial,WorkshopMotion.reduced());
            state.hobIn=table==null?0:table.infeed(world.getGameTime()+partial,WorkshopMotion.reduced());state.tableX=table==null?0:table.reachX();state.tableZ=table==null?0:table.reachZ();
            state.tableAngle=table==null?0:(float)table.angle(world.getGameTime()+partial,WorkshopMotion.reduced());
            return;
        }
        if (block.is(ContentRegistry.SWAGE_MILL.get())) {
            state.kind = State.SWAGE;
            state.facing = block.getValue(SwageBlock.FACING);
            materialStroke(entity, state, world, partial, SwageBlock.CYCLE);
            state.active &= entity.assemblyTicks() == 1;
            state.recipe = Math.clamp(entity.recipe(), 0, 99);
            state.boosted = entity.accelerated();
            return;
        }
        if (block.is(ContentRegistry.CHARCOAL_KILN.get())) {
            double range = state.blockPos.distToCenterSqr(camera);
            if (range > 48 * 48) return;
            state.kind = State.KILN;
            state.facing = block.getValue(CharcoalKilnBlock.FACING);
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            KilnWorks.sample(entity, state, world, range < 28 * 28);
            return;
        }
        if (block.is(ContentRegistry.BLAST_FOUNDRY.get())) {
            if (state.blockPos.distToCenterSqr(camera) > 48 * 48) return;
            state.kind = State.BLAST;
            state.facing = block.getValue(BlastFoundryBlock.FACING);
            state.level = (float) entity.waterMb() / ProcessWater.CAPACITY_MB;
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            state.recipe = entity.recipe();
            state.ejecting = state.active && (state.recipe & HotBlast.POURED) != 0;
            var batch = HotBlast.load(state.recipe);
            state.phase = Math.clamp((float) entity.joules() / batch.workJ(), 0f, 1f);
            BlastWorks.sample(state, world, state.active && !state.ejecting && batch.makeUpJ() > 0
                    && state.blockPos.distToCenterSqr(camera) < 28 * 28);
            return;
        }
        if (block.is(ContentRegistry.HYDRO_HOIST.get())) {
            double range = state.blockPos.distToCenterSqr(camera);
            if (range > 52 * 52) return;
            state.kind = State.HOIST;
            state.facing = block.getValue(HydroHoistBlock.FACING);
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            HoistWorks.sample(entity, state, world, range < 28 * 28);
            return;
        }
        if (block.is(ContentRegistry.SALVAGE_BENCH.get())) {
            double distance = state.blockPos.distToCenterSqr(camera);
            if (distance > 54 * 54) return;
            state.kind = State.SALVAGE;
            state.facing = block.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            SalvageWorks.extract(entity, state, icons, world, distance < 28 * 28);
            return;
        }
        // In service the captive shaft lies in the lower cradle of the baked model.
        // Don't draw either set of in-place moving rolls over the opened bearing.
        if(block.is(ContentRegistry.CRUSHER_ROLL.get())&&block.getValue(CrusherRollBlock.PULLED))return;
        if ((block.is(ContentRegistry.CRUSHER_ROLL.get())||block.is(ContentRegistry.ORE_CRUSHER.get())) && block.getValue(OreCrusherBlock.TRAINED)) {
            if(state.blockPos.distToCenterSqr(camera)>56*56)return;
            state.kind=State.HEAVY_CRUSHER;
            state.facing=block.getValue(OreCrusherBlock.FACING);
            materialStroke(entity,state,world,partial,PowerWindow.TICKS);
            state.recipe=entity.recipe();state.ejecting=state.active && (state.recipe&OreCrusherBlock.PAID)!=0;
            if(!state.active && (state.recipe&OreCrusherBlock.PAID)!=0)state.recipe=0;
            state.phase=Math.clamp(entity.assemblyTicks()*.01f,0,1);
            state.crusherFeed=entity.crusherFeed();
            state.band=HeavyCrusherWorks.joints(world,state.blockPos,state.facing);
            HeavyCrusherWorks.load(state,icons,world,state.blockPos.distToCenterSqr(camera)<25*25);return;
        }
        if (block.is(ContentRegistry.CRUSHER_ROLL.get())) {
            if (state.blockPos.distToCenterSqr(camera) > 24 * 24) return;
            state.recipe = entity.recipe();
            if (OreCrusherBlock.Feed.read(state.recipe) == null) return;
            state.kind = State.CRUSHER_ROLL;
            state.facing = block.getValue(CrusherRollBlock.FACING);
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            state.active &= block.getValue(CrusherRollBlock.ACTIVE);
            state.ejecting = state.active && (state.recipe & OreCrusherBlock.PAID) != 0;
            if (!state.active && (state.recipe & OreCrusherBlock.PAID) != 0) state.kind = State.HIDDEN;
            return;
        }
        if (block.is(ContentRegistry.ORE_CRUSHER.get())) {
            if (state.blockPos.distToCenterSqr(camera) > 54 * 54) return;
            state.kind = State.CRUSHER;
            state.facing = block.getValue(OreCrusherBlock.FACING);
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            state.recipe = entity.recipe();
            state.ejecting = state.active && (state.recipe & OreCrusherBlock.PAID) != 0;
            if (!state.ejecting && (state.recipe & OreCrusherBlock.PAID) != 0) state.recipe = 0;
            return;
        }
        if (block.is(ContentRegistry.CRYSTAL_PAN.get())) {
            state.kind = State.PAN;
            state.facing = block.getValue(CrystalPanBlock.FACING);
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            PanWorks.extract(entity, state);
            return;
        }
        if (block.is(ContentRegistry.CONTINUOUS_CASTER.get())) {
            state.kind = State.CASTER;
            state.facing = block.getValue(ContinuousCasterBlock.FACING);
            state.level = (float) entity.waterMb() / ProcessWater.CAPACITY_MB;
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            CasterWorks.extract(entity, state, world);
            return;
        }
        if (block.is(ContentRegistry.GEAR_LATHE.get())) {
            state.kind = State.LATHE;
            state.facing = block.getValue(GearLatheBlock.FACING);
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            LatheWorks.extract(entity, state, world);
            return;
        }
        if (block.is(ContentRegistry.TIMBER_MILL.get())) {
            state.kind = State.SAWMILL;
            state.facing = block.getValue(TimberMillBlock.FACING);
            state.level = (float) entity.waterMb() / TimberMillBlock.CAPACITY_MB;
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            state.recipe = entity.recipe();
            boolean done = (state.recipe & TimberMillBlock.PAID) != 0;
            state.ejecting = state.active && done;
            if (done && !state.active) state.recipe = 0;
            state.phase = TimberWorks.phase(entity, state);
            return;
        }
        if (block.is(ContentRegistry.MAGNETIC_SEPARATOR.get())) {
            state.kind = State.MAGNET;
            state.facing = block.getValue(MagneticSeparatorBlock.FACING);
            state.level = (float) entity.waterMb() / MagneticSeparatorBlock.CAPACITY_MB;
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            state.recipe = entity.recipe();
            boolean done = (state.recipe & MagneticSeparatorBlock.PAID) != 0;
            state.ejecting = state.active && done;
            if (done && !state.active) state.recipe = 0;
            state.phase = MagnetWorks.phase(entity, state);
            return;
        }
        if (block.is(ContentRegistry.RIFFLE_TABLE.get())) {
            state.kind = State.RIFFLE;
            state.facing = block.getValue(RiffleBlock.FACING);
            state.level = (float) entity.waterMb() / ProcessWater.CAPACITY_MB;
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            state.recipe = entity.recipe();
            state.ejecting = state.active && (state.recipe & RiffleBlock.PAID) != 0;
            if (!state.ejecting && (state.recipe & RiffleBlock.PAID) != 0) state.recipe = 0;
            state.phase = Math.clamp((float) entity.joules() / RiffleBlock.WORK_J, 0f, 1f);
            return;
        }
        if (block.is(ContentRegistry.COPPICE_MILL.get())) {
            if (state.blockPos.distToCenterSqr(camera) > 46 * 46) return;
            state.kind = State.COPPICE;
            state.facing = block.getValue(CoppiceMillBlock.FACING);
            state.level = (float) entity.waterMb() / ProcessWater.CAPACITY_MB;
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            state.recipe = entity.recipe();
            if ((state.recipe & Coppice.LENS_ACTIVE) != 0
                    && !world.getBlockState(state.blockPos.above()).is(ContentRegistry.CANOPY_OPTIC.get()))
                state.recipe &= ~Coppice.LENS_ACTIVE;
            state.ejecting = state.active && (state.recipe & Coppice.CUT) != 0;
            state.phase = CoppiceWorks.phase(entity, state);
            return;
        }
        if (block.is(ContentRegistry.GLASS_KILN.get())) {
            if (state.blockPos.distToCenterSqr(camera) > 52 * 52) return;
            state.kind = State.GLASS;
            state.facing = block.getValue(GlassKilnBlock.FACING);
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            GlassWorks.extract(entity, state, world);
            return;
        }
        if (block.is(ContentRegistry.BUCKET_DOCK.get())) {
            if (state.blockPos.distToCenterSqr(camera) > 52 * 52) return;
            state.kind = State.BUCKET_DOCK;
            state.facing = block.getValue(BucketDockBlock.FACING);
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            BucketWorks.read(entity, state);
            return;
        }
        if (block.getBlock() instanceof OpticalSpindleBlock) {
            if (state.blockPos.distToCenterSqr(camera) > 44 * 44) return;
            state.kind = State.OPTICAL_SPINDLE;
            state.facing = block.getValue(OpticalSpindleBlock.IN);
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            OpticalSpindleWorks.read(entity, state);
            return;
        }
        if (block.is(ContentRegistry.OPTICAL_POLISHER.get())) {
            if (state.blockPos.distToCenterSqr(camera) > 52 * 52) return;
            state.kind = State.POLISHER;
            state.facing = block.getValue(OpticalPolisherBlock.FACING);
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            PolisherWorks.read(entity, state);
            return;
        }
        if (block.is(ContentRegistry.PLATING_BATH.get())) {
            if (state.blockPos.distToCenterSqr(camera) > 52 * 52) return;
            state.kind = State.PLATING;
            state.facing = block.getValue(PlatingBathBlock.FACING);
            state.level = (float) entity.waterMb() / ProcessWater.CAPACITY_MB;
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            state.recipe = entity.recipe();
            boolean done = (state.recipe & PlatingBathBlock.PAID) != 0;
            state.ejecting = state.active && done;
            if (done && !state.active) state.recipe = 0;
            state.phase = PlatingWorks.phase(entity, state);
            return;
        }
        if (block.is(ContentRegistry.CRYSTAL_RETORT.get())) {
            state.kind = State.RETORT;
            state.facing = block.getValue(CrystalRetortBlock.FACING);
            state.level = (float) entity.waterMb() / ProcessWater.CAPACITY_MB;
            materialStroke(entity, state, world, partial, PowerWindow.TICKS);
            state.recipe = entity.recipe();
            state.ejecting = state.active && (state.recipe & CrystalRetortBlock.CUT) != 0;
            state.phase = Math.clamp((float) entity.joules() / CrystalRetortBlock.WORK_J, 0f, 1f);
            state.beds = List.of();
            int beds = CrystalBedBlock.count(state.recipe);
            if (beds > 0 && (state.phase > 0 || state.ejecting) && state.blockPos.distToCenterSqr(camera) <= 48 * 48) {
                var garden = CrystalBedBlock.GARDEN.read(world, state.blockPos);
                if (garden.active() && garden.parts().size() == beds) state.beds = garden.parts();
            }
            return;
        }
        if (block.is(ContentRegistry.LAVA_LADLE.get()) || block.is(ContentRegistry.ROCK_CONDENSER.get())) {
            state.kind = block.is(ContentRegistry.LAVA_LADLE.get()) ? State.LADLE : State.QUENCH;
            state.facing = block.getValue(BlockStateProperties.HORIZONTAL_FACING);
            materialStroke(entity, state, world, partial, 12);
            state.phase = state.active ? state.time / 12f : 0;
            if (state.kind == State.QUENCH) {
                state.level = (float) entity.waterMb() / ProcessWater.CAPACITY_MB;
                state.mark = (float) entity.lavaMb() / ProcessWater.QUENCH_LAVA_MB;
            }
            return;
        }
        if (block.is(ContentRegistry.STEAM_ENGINE.get())) {
            state.kind = State.CRANK;
            state.facing = block.getValue(SteamGeneratorBlock.FACING);
            state.outlets = entity.outlets();
            state.mode = entity.mode();
            state.active = state.mode == ProcessBuffer.RUNNING;
            state.level = Math.clamp(entity.joules() / (float)io.github.tki_sor.veilmatics.simulation.CrankTravel.GAUGE_J,0,1);
            float elapsed = state.active ? world.getGameTime() - entity.sampleTick() + partial : 10f;
            state.shaftAngle = io.github.tki_sor.veilmatics.simulation.CrankTravel.angle(entity.recipe(), elapsed);
            state.phase = Math.clamp(elapsed / 5f, 0f, 1f);
            state.pilot = pilot(state, state.active && elapsed >= 0 && elapsed < 5, state.level > 0);
            state.boosted = state.active && entity.accelerated();
            return;
        }
        if (block.is(ContentRegistry.STEAM_DRUM.get())) {
            state.kind = State.DRUM;
            state.facing = block.getValue(SteamGeneratorBlock.FACING);
            state.recipe = entity.recipe();
            state.mode = block.getValue(io.github.tki_sor.veilmatics.server.SteamDrumBlock.POLICY);
            state.active = entity.mode() == ProcessBuffer.RUNNING;
            state.boosted = entity.accelerated();
            state.phase = state.active ? Math.clamp((world.getGameTime()-entity.sampleTick()+partial)/6f,0f,1f) : 1f;
            return;
        }
        if (block.is(ContentRegistry.IMPULSE_TURBINE.get()) || block.is(ContentRegistry.EXHAUST_TURBINE.get())) {
            boolean exhaust = block.is(ContentRegistry.EXHAUST_TURBINE.get());
            state.kind = exhaust ? State.EXHAUST : State.THROTTLE;
            state.facing = block.getValue(SteamGeneratorBlock.FACING);
            state.mode = entity.mode();
            state.active = state.mode == ProcessBuffer.RUNNING;
            int capacity = exhaust ? io.github.tki_sor.veilmatics.server.ExhaustTurbineBlock.CAPACITY_J
                    : io.github.tki_sor.veilmatics.simulation.Expansion.EXPANDED_J;
            state.level = Math.clamp(entity.joules() / (float) capacity, 0, 1);
            float age = world.getGameTime() - entity.sampleTick() + partial;
            state.shaftAngle = exhaust && WorkshopMotion.reduced() ? 0 : entity.turbineAngle(age);
            state.pilot = pilot(state, state.active && age >= 0 && age < PowerWindow.TICKS, state.level > 0);
            state.boosted = state.active && entity.accelerated();
            return;
        }
        if (block.is(ContentRegistry.THERMOPILE.get())) {
            state.kind = State.THERMO;
            state.facing = block.getValue(SteamGeneratorBlock.FACING);
            state.level = (float) entity.waterMb() / ProcessWater.CAPACITY_MB;
            state.mark = (float) entity.lavaMb() / ProcessWater.QUENCH_LAVA_MB;
            state.mode = entity.mode();
            state.active = state.mode == ProcessBuffer.RUNNING;
            state.phase = state.active ? (entity.recipe() & 15) / 15f : 0;
            state.pilot = pilot(state, state.phase > 0, entity.joules() > 0 || state.level > 0 && state.mark > 0);
            return;
        }
        if (block.is(ContentRegistry.SUNWELL.get())) {
            state.kind = State.SOLAR;
            state.facing = block.getValue(SteamGeneratorBlock.FACING);
            state.level = (float) entity.waterMb() / ProcessWater.CAPACITY_MB;
            float age = world.getGameTime() - entity.sampleTick() + partial;
            state.mode = entity.mode();
            state.active = state.mode == ProcessBuffer.RUNNING && age >= 0 && age < PowerWindow.TICKS;
            state.pilot = pilot(state, state.active, entity.joules() > 0);
            state.shaftAngle = state.active ? age * (360f / PowerWindow.TICKS) : 0;
            return;
        }
        if (block.getBlock() instanceof MoonInfuserBlock) {
            state.kind = State.INFUSER;
            state.facing = block.getValue(MoonInfuserBlock.FACING);
            state.phase = block.getValue(MoonInfuserBlock.PROGRESS);
            state.mark = block.getValue(MoonInfuserBlock.CHARGE);
            state.recipe = entity.recipe();
            materialStroke(entity, state, world, partial, MoonCycle.STEP);
            return;
        }
        if (block.getBlock() instanceof AlloyFurnaceBlock) {
            state.kind = State.FORGE;
            state.facing = block.getValue(AlloyFurnaceBlock.FACING);
            state.level = (float) entity.waterMb() / ProcessWater.CAPACITY_MB;
            state.phase = block.getValue(AlloyFurnaceBlock.PROGRESS);
            state.mark = block.getValue(AlloyFurnaceBlock.HEAT);
            state.recipe = entity.recipe();
            materialStroke(entity, state, world, partial, AlloyFurnaceRule.STEP_TICKS);
            state.cooling = entity.accelerated() && state.active;
            received(world, state, camera, partial);
            return;
        }
        boolean boiler = block.getBlock() instanceof SteamGeneratorBlock;
        boolean assembly = block.is(ContentRegistry.ARCANE_ASSEMBLER.get());
        if (!boiler && !assembly && !block.is(ContentRegistry.ELECTROLYSIS_CELL.get())) return;
        state.kind = boiler ? State.BOILER : assembly ? State.ASSEMBLER : State.CELL;
        state.facing = block.getValue(boiler ? SteamGeneratorBlock.FACING : ElectricWorkshopBlock.FACING);
        state.level = (float) entity.waterMb() / ProcessWater.CAPACITY_MB;
        state.mode = entity.mode();
        state.recipe = entity.recipe();
        state.outlets = entity.outlets();
        state.cooling = boiler && state.recipe == 1;
        state.boosted = entity.accelerated();
        state.active = state.mode == ProcessBuffer.RUNNING;
        state.time = (float) (world.getGameTime() % 24_000) + partial;
        long age = world.getGameTime() - entity.sampleTick();
        if (assembly) {
            state.active &= age >= 0;
            state.pilot = switch (state.mode) {
                case ProcessBuffer.JAMMED -> RunLight.BLOCKED.at(world.getGameTime(), partial, state.blockPos);
                case ProcessBuffer.RUNNING -> state.active && age < PowerWindow.TICKS
                        ? RunLight.WORK.still() : RunLight.IDLE.still();
                case ProcessBuffer.UNPOWERED, ProcessBuffer.PAUSED -> RunLight.OFF.still();
                default -> RunLight.IDLE.still();
            };
            state.quartet = entity.assemblyTicks() > 0;
            boolean stopped = state.quartet ? state.mode == ProcessBuffer.JAMMED
                    : state.mode == ProcessBuffer.UNPOWERED && entity.joules() > 0;
            state.phase = stopped ? AssemblyMotion.parked(state.boosted, entity.joules(), entity.assemblyTicks())
                    : AssemblyMotion.phase(state.active, state.boosted, entity.joules(), entity.assemblyTicks(), age, partial);
            state.ejecting = AssemblyMotion.ejecting(state.active, entity.joules(), entity.assemblyTicks());
            double range = state.blockPos.distToCenterSqr(camera);
            state.cassette = (state.active || stopped) && range < 34 * 34
                    ? assembler.pose(state, (ElectricWorkshopBlock) block.getBlock(), world, range < 22 * 22) : null;
            return;
        }
        received(world, state, camera, partial);
        if (boiler) {
            float elapsed = age + partial;
            state.shaftAngle = entity.boilerAngle(elapsed);
            /// The grate follows paid work. Only the wheel and embers coast for two ticks.
            boolean stroke = state.active && elapsed >= 0;
            state.active = stroke && elapsed < PowerWindow.TICKS;
            state.time += Math.floorMod(state.blockPos.hashCode(), 48);
            state.firing = stroke ? Math.clamp((PowerWindow.TICKS + 2f - elapsed) * .5f, 0f, 1f)
                    * (.6f + .4f * Math.min(1f, entity.shaftJ() / (float) Electrical.STORAGE_STEP_J)) : 0;
            state.flicker = state.firing > 0 && !WorkshopMotion.reduced() ? state.firing : 0;
            state.vent = state.active && state.blockPos.distToCenterSqr(camera) < 18 * 18 && WorkDust.enabled();
            state.pilot = pilot(state, state.active, entity.joules() > 0);
            state.phase = Math.clamp((float) entity.joules() / Electrical.STEAM_BATCH_J, 0f, 1f);
        } else {
            int work = entity.joules();
            state.phase = state.mode == ProcessBuffer.UNPOWERED
                    ? CellMotion.parked(state.boosted, work)
                    : CellMotion.phase(state.active, state.boosted, work, age, partial);
            state.active &= age >= 0 && age < PowerWindow.TICKS;
            state.ejecting = state.active && work == 0;
            state.cellLens = CellTray.lens(state.mode, world.getGameTime(), partial, state);
            double range = state.blockPos.distToCenterSqr(camera);
            state.effervescent = state.active && range < 20 * 20 && state.level > 0 && !WorkshopMotion.reduced();
            if (state.phase > 0 && range < 36 * 36)
                state.cargo = tray.pose(state, (ElectricWorkshopBlock) block.getBlock(), world, range < 20 * 20);
        }
    }

    /// The coupling itself is chunk geometry. Only read the one adjacent water
    /// terminal while the observer is close enough to see its transient impact.
    private static void received(Level world, State state, Vec3 camera, float partial) {
        if (state.level <= 0 || state.blockPos.distToCenterSqr(camera) >= 20 * 20) return;
        var impact = SightGlass.deliveryInto(world, state.blockPos, WorkshopCutaway.ceiling(), partial);
        if (impact == null) return;
        state.intake = CellEnvelope.port(state.facing, impact.side());
        state.arrival = impact.strength();
        state.directValve = impact.directValve();
        state.band = impact.band();
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if(state.kind==State.PORTAL_BRIDGE){PortalCar.draw(state,poses,out);return;}
        if(state.kind==State.STOCK_PORT){PortCargo.draw(state,poses,out,camera);return;}
        if(state.kind==State.TRAVERSE_CAR){TraverseCar.draw(state,poses,out);return;}
        if (state.kind==State.ZONE_DRIVE) {
            FeedMotorWheel.submit(state,poses,out,camera);return;
        }
        if (state.kind==State.BORING_FIXTURE) {
            if(state.betweenCenters){if(state.stockLength>0)PortalCar.turnShaft(state,poses,out);return;}
            PortalCar.indexing(state,poses,out);if(state.tableBlank)PortalCar.hob(state,poses,out);
            if(state.tableBlank||state.recipe>=37&&state.recipe<=52)TurnCasting.draw(state,poses,out);
            if(state.stockLength>0)PortalCar.longStock(state,poses,out);
            else if(state.recipe>=29&&state.recipe<=36)TemplateCut.draw(state,poses,out);
            else if(state.recipe<17)BoringCut.submit(state,poses,out,camera);
            return;
        }
        if (state.kind == State.FOUNDRY_HEAT) {
            FoundryHeat.submit(state,poses,out,camera);
            return;
        }
        if(state.kind==State.MOON_CHARGING_DOCK){LunarChargingDisplay.socket(state,poses,out);return;}
        if (state.kind == State.WIRE) {
            WireWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.SWAGE) {
            SwageWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.KILN) {
            KilnWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.BLAST) {
            BlastWorks.submit(state, poses, out, camera);
            return;
        }
        if(state.kind==State.MINE_SKIP){if(state.towerLinks>0)PitSkipView.submit(state,poses,out,camera);if(state.down!=null)PitFreightView.submit(state,poses,out,camera);return;}
        if (state.kind == State.HOIST) {
            HoistWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.SALVAGE) {
            SalvageWorks.submit(state, poses, out, camera);
            return;
        }
        if(state.kind==State.HEAVY_CRUSHER){HeavyCrusherWorks.submit(state,poses,out,camera);return;}
        if (state.kind == State.CRUSHER_ROLL) {
            CrusherRollWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.CRUSHER) {
            CrusherWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.COPPICE) {
            CoppiceWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.GLASS) {
            GlassWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.BUCKET_DOCK) {
            BucketWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.OPTICAL_SPINDLE) {
            OpticalSpindleWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.POLISHER) {
            PolisherWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.PLATING) {
            PlatingWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.RETORT) {
            RetortWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.PAN) {
            PanWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.CASTER) {
            CasterWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.LATHE) {
            LatheWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.SAWMILL) {
            TimberWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.MAGNET) {
            MagnetWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.RIFFLE) {
            RiffleWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.LADLE) {
            LadleWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.QUENCH) {
            QuenchWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.CRANK) {
            CrankWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.DRUM) {
            DrumWorks.submit(state,poses,out,camera);
            return;
        }
        if (state.kind == State.THROTTLE || state.kind == State.EXHAUST) {
            ImpulseWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.THERMO) {
            ThermopileWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.SOLAR) {
            SunDrum.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.INFUSER) {
            InfusionWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.FORGE) {
            AlloyWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.BOILER) {
            BoilerWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.CELL) {
            ElectrolysisWorks.submit(state, poses, out, camera);
            return;
        }
        if (state.kind == State.ASSEMBLER) {
            AssemblyWorks.submit(state, poses, out, camera);
            return;
        }
        boolean riser = state.kind == State.RISER;
        boolean cistern = state.kind == State.CISTERN;
        if ((!riser && !cistern && state.kind != State.TANK) || state.level <= 0 && state.mark <= 0) return;
        int light = state.lightCoords;
        float fill = state.level, mark = state.mark;
        int links = state.towerLinks;
        var pos = state.blockPos;
        var eye = new SolidView(camera.pos.x-pos.getX(), camera.pos.y-pos.getY(), camera.pos.z-pos.getZ());
        boolean close = pos.distToCenterSqr(camera.pos) < 20 * 20;
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (pose, sink) -> {
                    if (cistern) {
                        CisternShell.draw(eye,pose,sink,light,fill,close);
                        return;
                    }
                    if (riser) TowerWindow.draw(eye,pose,sink,light,fill,close,links);
                    else ReserveWindow.draw(eye,pose,sink,light,fill,mark,close,(links & TowerWindow.UPPER) != 0);
                    if (state.intake != null) ReserveWindow.pour(eye,pose,sink,light,fill,state.intake,
                            state.arrival,state.band,state.directValve);
                    if ((links & TowerWindow.AT_STOP) != 0) TowerWindow.stop(eye,pose,sink,light);
                });
    }
}
