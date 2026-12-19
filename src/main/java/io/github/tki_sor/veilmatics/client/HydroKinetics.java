package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.AmethystCollectorBlock;
import io.github.tki_sor.veilmatics.server.EnergyBuffer;
import io.github.tki_sor.veilmatics.server.FlywheelStarterBlock;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.SupplyYokeBlock;
import io.github.tki_sor.veilmatics.server.HydraulicDrive;
import io.github.tki_sor.veilmatics.server.MineHead;
import io.github.tki_sor.veilmatics.server.MoonArmature;
import io.github.tki_sor.veilmatics.server.MoonCellGeneratorBlock;
import io.github.tki_sor.veilmatics.server.MoonResonatorBlock;
import io.github.tki_sor.veilmatics.server.ResonatorSlide;
import io.github.tki_sor.veilmatics.server.PoweredMineBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.RidgeDrive;
import io.github.tki_sor.veilmatics.server.RollStandBlock;
import io.github.tki_sor.veilmatics.server.RidgeTurbineBlock;
import io.github.tki_sor.veilmatics.server.RiverPumpBlock;
import io.github.tki_sor.veilmatics.server.RefluxDrive;
import io.github.tki_sor.veilmatics.server.RefluxStillBlock;
import io.github.tki_sor.veilmatics.server.RelayPumpBlock;
import io.github.tki_sor.veilmatics.server.HeadRunnerBlock;
import io.github.tki_sor.veilmatics.server.AlternatorBlock;
import io.github.tki_sor.veilmatics.server.WeirBlock;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.server.CellEnvelope;
import io.github.tki_sor.veilmatics.simulation.WheelMotion;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// Full mechanical strokes on the near bank, coarse radial silhouettes across the mill.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class HydroKinetics implements BlockEntityRenderer<EnergyBuffer, HydroKinetics.State> {
    private static final Direction[] FACES = Direction.values();
    private final DeckIcons stock;
    private final RotorTakeoffWorks takeoff = new RotorTakeoffWorks();

    private HydroKinetics(BlockEntityRendererProvider.Context context) {
        stock = new DeckIcons(context.itemModelResolver());
    }

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.ENERGY_BUFFER.getId(),
                () -> (BlockEntityRendererProvider<EnergyBuffer, State>) HydroKinetics::new);
    }

    public static final class State extends BlockEntityRenderState {
        CompoundTurbineModel.@Nullable Scene train;
        double trainCut,trainTurns;float trainValve,trainLoad;boolean inspectTrain;
        boolean hotCarriage; int carriageStock; float carriageX,carriageZ;
        double plateFlow; int plateGauge,plateSheets; long heatClock; boolean rotary,tailClaws; Direction dynamoOut=Direction.WEST; int dynamoLength; boolean reheating,quenching,forging,bending,directHead,gearing,pneumatic,reciprocating,overshot; Direction.Axis engineAxis=Direction.Axis.X; int[] gearWheels=new int[0],rigging=new int[0],ropePath=new int[0]; double gearTurns;
        boolean alternator, rolls, armature, mine, wheel, wind, starter, runner, weir, yoke, live, show, close, far, relay;
        boolean wide, jaw, reflux;
        boolean builtSail, flywheelPit;
        io.github.tki_sor.veilmatics.simulation.InertiaRotor inertia=io.github.tki_sor.veilmatics.simulation.InertiaRotor.EMPTY;
        io.github.tki_sor.veilmatics.simulation.SailPlan sail=io.github.tki_sor.veilmatics.simulation.SailPlan.EMPTY;
        boolean resonator, rearStop;
        float contactZ;
        RunLight.@Nullable Lens slideLamp, returnStop;
        float extension, filingAge;
        boolean raisedBackup, millDriveLeft; float rollPass,rollApproach=1; int rollStock, rollGap;
        RunLight.Lens rollBearing = RunLight.OFF.still();
        RunLight.@Nullable Lens rollStop;
        float contactA, contactB;
        int gear, takeoffs;
        Port inlet = Port.REAR, outlet = Port.FRONT;
        Port brush = Port.FRONT;
        float yaw, pitch, turns, head, discharge;
        int lamp, releaseMb, ore;
        RunLight.Lens waterLens = RunLight.OFF.still();
        RunLight.Lens hoistLens = RunLight.OFF.still();
        MineHead.Brake brake = MineHead.Brake.RELEASED;
        MineHead.Cargo cargo = MineHead.Cargo.ORE;
        boolean inletStop, runnerStop;
        SolidView eye = SolidView.RELATIVE;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(EnergyBuffer entity) {
        var cell = new AABB(entity.getBlockPos());
        if(entity instanceof io.github.tki_sor.veilmatics.server.SteamTrainRotor e)return e.extent();
        if(entity instanceof io.github.tki_sor.veilmatics.server.MillwheelDrive wheel)return wheel.extent();
        if(entity instanceof io.github.tki_sor.veilmatics.server.RotaryMachine e)return e.bounds();
        if(entity instanceof io.github.tki_sor.veilmatics.server.WalkingHearth h)return h.extent();
        if(entity instanceof io.github.tki_sor.veilmatics.server.QuenchBath b)return b.extent();
        if(entity instanceof io.github.tki_sor.veilmatics.server.ForgingHammer h)return h.extent();
        if(entity instanceof io.github.tki_sor.veilmatics.server.PlateBender b)return b.extent();
        if(entity instanceof io.github.tki_sor.veilmatics.server.EngineShaft e)return e.extent();
        if(entity instanceof io.github.tki_sor.veilmatics.server.GearHead h)return h.extent();
        if(entity instanceof io.github.tki_sor.veilmatics.server.KineticStore)return cell.inflate(6,0,6).expandTowards(0,12,0);
        if (entity instanceof AmethystCollectorBlock.Jaw) {
            var tip = entity.getBlockState().getValue(AmethystCollectorBlock.INTAKE);
            return cell.expandTowards(.75 * tip.getStepX(), .75 * tip.getStepY(), .75 * tip.getStepZ());
        }
        if (entity instanceof AlternatorBlock.CoilBuffer) {
            var back=entity.getBlockState().getValue(AlternatorBlock.FACING).getOpposite();
            return cell.expandTowards(back.getStepX()*AlternatorBlock.MAX_DRUMS,0,back.getStepZ()*AlternatorBlock.MAX_DRUMS).inflate(1);
        }
        if(entity instanceof RidgeDrive b&&entity.getBlockState().getBlock() instanceof io.github.tki_sor.veilmatics.server.SailBearingBlock)return cell.inflate(b.radius()+1);
        if (entity instanceof RollStandBlock.Spindle) {
            var heading=entity.getBlockState().getValue(RollStandBlock.FACING);
            return cell.inflate(1.15,1,1.15).expandTowards(heading.getStepX()*6,-1,heading.getStepZ()*6);
        }
        return RidgeTurbineBlock.wide(entity.getBlockState()) ? cell.inflate(1) : cell;
    }

    @Override public boolean shouldRender(EnergyBuffer entity, Vec3 camera) {
        if(entity instanceof io.github.tki_sor.veilmatics.server.SteamTrainRotor e)return e.extent().minY<=WorkshopCutaway.ceiling()+1L&&e.extent().distanceToSqr(camera)<96*96;
        if(entity instanceof io.github.tki_sor.veilmatics.server.RotaryMachine e)return e.bounds().minY<=WorkshopCutaway.ceiling()+1L&&e.bounds().distanceToSqr(camera)<96*96;
        if(entity instanceof io.github.tki_sor.veilmatics.server.WalkingHearth h)return h.extent().minY<=WorkshopCutaway.ceiling()+1L&&h.extent().distanceToSqr(camera)<96*96;
        if(entity instanceof io.github.tki_sor.veilmatics.server.QuenchBath b)return b.extent().minY<=WorkshopCutaway.ceiling()+1L&&b.extent().distanceToSqr(camera)<96*96;
        if(entity instanceof io.github.tki_sor.veilmatics.server.ForgingHammer h)return h.extent().minY<=WorkshopCutaway.ceiling()+1L&&h.extent().distanceToSqr(camera)<96*96;
        return (entity instanceof io.github.tki_sor.veilmatics.server.PlateBender || entity instanceof io.github.tki_sor.veilmatics.server.MillwheelDrive || entity instanceof io.github.tki_sor.veilmatics.server.EngineShaft || entity instanceof io.github.tki_sor.veilmatics.server.AirWorks && entity.getBlockState().getBlock() instanceof io.github.tki_sor.veilmatics.server.PneumaticBlock.Port || entity instanceof io.github.tki_sor.veilmatics.server.GearHead || entity instanceof io.github.tki_sor.veilmatics.server.KineticStore || entity instanceof AlternatorBlock.CoilBuffer || entity instanceof RollStandBlock.Spindle || entity instanceof MoonArmature || entity instanceof MineHead || entity instanceof HydraulicDrive || entity instanceof RidgeDrive
                || entity instanceof HeadRunnerBlock.Spindle || entity instanceof WeirBlock.Flume || entity instanceof RefluxDrive
                || entity instanceof AmethystCollectorBlock.Jaw
                || entity instanceof ResonatorSlide && camera.y > entity.getBlockPos().getY() + 1
                || entity instanceof FlywheelStarterBlock.Spindle || entity instanceof SupplyYokeBlock.ContactSet)
                && entity.getBlockPos().getY() <= WorkshopCutaway.ceiling()
                && BlockEntityRenderer.super.shouldRender(entity, camera);
    }

    @Override public void extractRenderState(EnergyBuffer entity, State state, float partial, Vec3 camera,
                                            ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partial, camera, overlay);
        state.show = false;
        var world = entity.getLevel();
        if (world == null) return;
        var pos = entity.getBlockPos();
        double distance = pos.distToCenterSqr(camera.x, camera.y, camera.z);
        state.close = distance < 24 * 24;
        state.far = distance > 45 * 45;
        state.yaw = state.pitch = 0;
        state.show = true;
        var block = entity.getBlockState();
        state.wheel = block.is(ContentRegistry.WATER_WHEEL.get());
        long now = world.getGameTime();
        state.train=null;
        if(entity instanceof io.github.tki_sor.veilmatics.server.SteamTrainRotor turbine){
            state.train=CompoundTurbineModel.read(turbine.geometry());
            state.show=state.train!=null;
            state.trainCut=WorkshopCutaway.upperEdge()-pos.getY();
            var mc=net.minecraft.client.Minecraft.getInstance();
            state.inspectTrain=mc.player!=null&&mc.player.isShiftKeyDown()&&LoomDraft.probe(mc)
                    &&mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                    &&hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK&&hit.getBlockPos().equals(pos);
            state.trainLoad=turbine.loadReading(now,partial);
            state.trainValve=turbine.lift(now,partial);
            state.trainTurns=WorkshopMotion.reduced()?0:turbine.turns(now,partial);
            return;
        }
        state.alternator = entity instanceof AlternatorBlock.CoilBuffer;
        state.wind = entity instanceof RidgeDrive;
        state.pneumatic=entity instanceof io.github.tki_sor.veilmatics.server.AirWorks && block.getBlock() instanceof io.github.tki_sor.veilmatics.server.PneumaticBlock.Port;
        state.overshot=entity instanceof io.github.tki_sor.veilmatics.server.MillwheelDrive;
        state.rotary=entity instanceof io.github.tki_sor.veilmatics.server.RotaryMachine;
        state.reheating=entity instanceof io.github.tki_sor.veilmatics.server.WalkingHearth;
        state.quenching=entity instanceof io.github.tki_sor.veilmatics.server.QuenchBath;
        state.forging=entity instanceof io.github.tki_sor.veilmatics.server.ForgingHammer;
        state.bending=entity instanceof io.github.tki_sor.veilmatics.server.PlateBender;
        state.reciprocating=entity instanceof io.github.tki_sor.veilmatics.server.EngineShaft;
        state.gearing=entity instanceof io.github.tki_sor.veilmatics.server.GearHead;
        state.flywheelPit=entity instanceof io.github.tki_sor.veilmatics.server.KineticStore;
        state.runner = entity instanceof HeadRunnerBlock.Spindle;
        state.weir = entity instanceof WeirBlock.Flume;
        state.starter = entity instanceof FlywheelStarterBlock.Spindle;
        state.yoke = entity instanceof SupplyYokeBlock.ContactSet;
        state.mine = entity instanceof MineHead;
        state.jaw = entity instanceof AmethystCollectorBlock.Jaw;
        state.armature = entity instanceof MoonArmature;
        state.rolls = entity instanceof RollStandBlock.Spindle;
        state.resonator = entity instanceof ResonatorSlide;
        state.reflux = entity instanceof RefluxDrive;
        if(state.pneumatic && entity instanceof io.github.tki_sor.veilmatics.server.AirWorks air) {
            Direction d=block.getValue(io.github.tki_sor.veilmatics.server.PneumaticBlock.Port.FACING);
            state.yaw=yaw(d);state.pitch=d==Direction.UP?90:d==Direction.DOWN?-90:0;
            long latest=air.lastMotion();
            float age=latest==Long.MIN_VALUE?10:Math.clamp(now-latest+partial,0,10);
            state.turns=WorkshopMotion.reduced()||age>=10?0:age/10f;
            double theta=Math.toRadians(state.yaw),c=Math.cos(theta),si=Math.sin(theta),dx=16*(camera.x-pos.getX()-.5),dz=16*(camera.z-pos.getZ()-.5);
            state.eye=new SolidView(c*dx-si*dz,16*(camera.y-pos.getY()-.5),si*dx+c*dz).pitched(state.pitch);
            return;
        }
        if(entity instanceof io.github.tki_sor.veilmatics.server.MillwheelDrive e){
            state.engineAxis=block.getValue(io.github.tki_sor.veilmatics.server.MillwheelBlock.Bearing.AXIS);
            state.gearWheels=e.scene();state.show=state.gearWheels.length>0;
            state.gear=Math.clamp((long)WorkshopCutaway.ceiling()-pos.getY(),-1024,1024);
            state.gearTurns=WorkshopMotion.reduced()?0:e.turns(now,partial);
            state.eye=new SolidView(16*(camera.x-pos.getX()-.5),16*(camera.y-pos.getY()-.5),16*(camera.z-pos.getZ()-.5));return;
        }
        if(entity instanceof io.github.tki_sor.veilmatics.server.RotaryMachine e){
            state.tailClaws=e.coupled();state.dynamoOut=e.outward();state.engineAxis=e.outward().getAxis();state.gearWheels=e.rotors();state.dynamoLength=e.length();state.show=state.dynamoLength>0;
            state.gear=Math.clamp((long)WorkshopCutaway.ceiling()-pos.getY(),-1024,1024);
            state.gearTurns=e.angle(now,WorkshopMotion.reduced()?0:partial);
            state.eye=DynamoMotion.inverse(new SolidView(16*(camera.x-pos.getX()-.5),16*(camera.y-pos.getY()-.5),16*(camera.z-pos.getZ()-.5)),state.engineAxis,state.gearTurns);return;
        }
        if(entity instanceof io.github.tki_sor.veilmatics.server.WalkingHearth h){
            state.gearWheels=h.draw();state.show=state.gearWheels.length>0;state.heatClock=now;state.gearTurns=WorkshopMotion.reduced()?-1:partial;
            state.gear=Math.clamp((long)WorkshopCutaway.ceiling()-pos.getY(),-1024,1024);
            state.eye=new SolidView(16*(camera.x-pos.getX()-.5),16*(camera.y-pos.getY()-.5),16*(camera.z-pos.getZ()-.5));return;
        }
        if(entity instanceof io.github.tki_sor.veilmatics.server.QuenchBath b){
            state.gearWheels=b.floor();state.show=state.gearWheels.length>=5;state.gear=Math.clamp((long)WorkshopCutaway.ceiling()-pos.getY(),-1024,1024);
            state.hotCarriage=b.carriage();state.carriageStock=b.carried(now);state.carriageX=(float)(16*b.cartX(now,WorkshopMotion.reduced()?0:partial));state.carriageZ=(float)(16*b.cartZ(now,WorkshopMotion.reduced()?0:partial));
            state.plateGauge=b.shown();state.plateFlow=b.hoist(now,partial,WorkshopMotion.reduced())/100.;state.plateSheets=b.levelBand();
            state.eye=new SolidView(16*(camera.x-pos.getX()-.5),16*(camera.y-pos.getY()-.5),16*(camera.z-pos.getZ()-.5));return;
        }
        if(entity instanceof io.github.tki_sor.veilmatics.server.ForgingHammer h){
            state.rigging=h.ropes();state.ropePath=h.crown();state.gearWheels=h.weights();state.show=state.gearWheels.length>=5;state.gear=Math.clamp((long)WorkshopCutaway.ceiling()-pos.getY(),-1024,1024);
            state.plateFlow=h.position(now,WorkshopMotion.reduced()?0:partial);state.plateGauge=h.blank();
            state.eye=new SolidView(16*(camera.x-pos.getX()-.5),16*(camera.y-pos.getY()-.5),16*(camera.z-pos.getZ()-.5));return;
        }
        if(entity instanceof io.github.tki_sor.veilmatics.server.PlateBender b){
            state.gearWheels=b.pose();state.show=state.gearWheels.length>0;state.gear=Math.clamp((long)WorkshopCutaway.ceiling()-pos.getY(),-1024,1024);
            state.plateFlow=b.forming(now,partial);state.plateSheets=b.sheets();state.plateGauge=b.profile();state.gearTurns=WorkshopMotion.reduced()?0:b.phase(now,partial);
            state.eye=new SolidView(16*(camera.x-pos.getX()-.5),16*(camera.y-pos.getY()-.5),16*(camera.z-pos.getZ()-.5));return;
        }
        if(entity instanceof io.github.tki_sor.veilmatics.server.EngineShaft e){
            state.engineAxis=block.getValue(io.github.tki_sor.veilmatics.server.EngineHouseBlock.Axial.AXIS);
            state.gearWheels=e.scene();state.show=state.gearWheels.length>0;
            state.gear=Math.clamp((long)WorkshopCutaway.ceiling()-pos.getY(),-1024,1024);
            state.gearTurns=WorkshopMotion.reduced()?0:e.turns(now,partial);
            state.eye=new SolidView(16*(camera.x-pos.getX()-.5),16*(camera.y-pos.getY()-.5),16*(camera.z-pos.getZ()-.5));return;
        }
        if(entity instanceof io.github.tki_sor.veilmatics.server.GearHead drive){
            state.gearWheels=drive.scene();state.show=state.gearWheels.length>0;
            state.gear=Math.clamp((long)WorkshopCutaway.ceiling()-pos.getY(),-1024,1024);
            state.gearTurns=WorkshopMotion.reduced()?0:drive.turns(now,partial);
            state.eye=new SolidView(16*(camera.x-pos.getX()-.5),16*(camera.y-pos.getY()-.5),16*(camera.z-pos.getZ()-.5));return;
        }
        if(entity instanceof io.github.tki_sor.veilmatics.server.KineticStore store){
            state.show=store.visible()&&store.rotor().size()>0;state.inertia=store.rotor();
            state.gear=Math.clamp((long)WorkshopCutaway.ceiling()-pos.getY(),0,12);
            state.turns=WorkshopMotion.reduced()?0:store.turns(now,partial);
            double a=state.turns*Math.TAU,c=Math.cos(a),t=Math.sin(a),dx=16*(camera.x-pos.getX()-.5),dz=16*(camera.z-pos.getZ()-.5);
            state.eye=new SolidView(c*dx-t*dz,16*(camera.y-pos.getY()-.5),t*dx+c*dz);return;
        }
        if (entity instanceof AlternatorBlock.CoilBuffer generator) {
            var front=block.getValue(AlternatorBlock.FACING);state.yaw=yaw(front);state.gear=generator.visibleDrums(world,front,now);
            state.turns=WorkshopMotion.reduced()?0:generator.turns(now,partial);
            state.takeoffs=state.close ? takeoff.mask(generator,world,front,state.gear,now) : 0;
        } else if (entity instanceof RefluxDrive still) {
            state.yaw = yaw(block.getValue(RefluxStillBlock.FACING));
            state.turns = still.angle(now, partial);
            state.releaseMb = still.pendingMb();
            state.waterLens = RefluxWorks.pilot(still.phase(now)).at(now, partial, pos);
        } else if (entity instanceof RollStandBlock.Spindle drives) {
            state.yaw = yaw(block.getValue(RollStandBlock.FACING));
            state.raisedBackup = block.getValue(RollStandBlock.LIFTED);
            if(!block.getValue(RollStandBlock.FITTED)){state.show=false;return;}
            state.millDriveLeft=block.getValue(RollStandBlock.DRIVE_LEFT);
            state.gear = block.getValue(RollStandBlock.FINISH) ? 1 : 0;
            state.turns = drives.turns(now, partial);
            state.filingAge = distance < 12 * 12 && WorkDust.enabled() ? drives.contactAge(now, partial) : -1;
            state.live = drives.moving(now);
            var throat = drives.throat(now);
            var incoming=drives.shownPiece(now);
            state.rollStock=incoming==null?0:(incoming==net.minecraft.world.item.Items.COPPER_INGOT
                    ||incoming==io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.COPPER_STRIP.get())?2:1;
            state.rollApproach=drives.approach(now,partial);
            state.rollPass=drives.onOutlet(now)?1:drives.passProgress(now,partial);
            state.rollGap=RollLineFrame.ahead(drives,now);
            state.rollBearing = state.live ? RunLight.WORK.still() : switch (throat) {
                case STOCK, UNAVAILABLE -> RunLight.OFF.still();
                default -> RunLight.IDLE.still();
            };
            state.rollStop = !state.live && throat == RollStandBlock.Spindle.Throat.HELD
                    ? RunLight.BLOCKED.at(now, partial, pos) : null;
        } else if (entity instanceof MoonArmature rotor) {
            state.yaw = yaw(block.getValue(MoonCellGeneratorBlock.FACING));
            state.turns = WorkshopMotion.reduced() ? 0 : rotor.turns(now, partial);
            state.gear = rotor.indicatedJ();
            state.live = rotor.live(now);
            var stop = rotor.refusal(now);
            state.returnStop = !state.live && stop != null ? RunLight.BLOCKED.at(now, partial, pos) : null;
            if (stop != null) state.outlet = stop;
        } else if (entity instanceof WeirBlock.Flume weir) {
            Direction front = block.getValue(WeirBlock.FACING);
            state.yaw = yaw(front);
            int pins = weir.pins();
            state.inlet = CellEnvelope.port(front, Direction.from3DDataValue(pins & 7));
            state.outlet = CellEnvelope.port(front, Direction.from3DDataValue(pins >>> 3 & 7));
            state.brush = CellEnvelope.port(front, Direction.from3DDataValue(pins >>> 6 & 7));
            state.lamp = weir.stage().ordinal();
            state.gear = block.getValue(WeirBlock.MARK);
            state.releaseMb = weir.main(now);
            state.ore = weir.spill(now);
            state.turns = weir.phase(now,partial);
            RunLight pilot = switch (weir.stage()) {
                case OFF -> RunLight.OFF;
                case OUTLET, FULL, RETURN, CROSS, RANGE -> RunLight.BLOCKED;
                default -> state.releaseMb > 0 || state.ore > 0 ? RunLight.WORK : RunLight.IDLE;
            };
            state.waterLens = pilot.at(now, partial, pos);
        } else if (entity instanceof HeadRunnerBlock.Spindle runner) {
            Direction front = block.getValue(HeadRunnerBlock.FACING);
            state.yaw = yaw(front);
            int pins = runner.pins();
            state.inlet = CellEnvelope.port(front, Direction.from3DDataValue(pins & 7));
            state.outlet = CellEnvelope.port(front, Direction.from3DDataValue(pins >>> 3 & 7));
            Direction pickup = Direction.from3DDataValue(pins >>> 6 & 7);
            state.brush = CellEnvelope.port(front,pickup);
            var neighbor = pos.relative(pickup);
            var connected = world.hasChunkAt(neighbor) ? world.getBlockState(neighbor) : null;
            state.directHead = connected != null && connected.is(io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.SHAFT.get())
                    && connected.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS) == pickup.getAxis();
            state.lamp = runner.stage().ordinal();
            state.gear = runner.notches();
            state.turns = runner.turns(now, partial);
            state.releaseMb = runner.lastMb(now);
            RunLight pilot = switch (runner.stage()) {
                case HOLD -> RunLight.OFF;
                case OUTLET, FULL, LOOP, RANGE -> RunLight.BLOCKED;
                default -> state.releaseMb > 0 ? RunLight.WORK : RunLight.IDLE;
            };
            state.runnerStop = pilot == RunLight.BLOCKED;
            state.waterLens = pilot.at(now, partial, pos);
        } else if (entity instanceof AmethystCollectorBlock.Jaw jaw) {
            var intake = block.getValue(AmethystCollectorBlock.INTAKE);
            state.yaw = yaw(intake);
            state.pitch = intake == Direction.DOWN ? 0 : intake == Direction.UP ? 180 : 90;
            CrystalJawWorks.read(state, jaw, intake, now, partial);
        } else if (entity instanceof ResonatorSlide drive) {
            state.yaw = yaw(block.getValue(MoonResonatorBlock.FACING));
            ResonanceWorks.read(state, drive, now, partial);
            if (!state.show) return;
            if (state.close) state.lightCoords = LightCoordsUtil.getLightCoords(world, pos.above());
        } else if (entity instanceof MineHead skip) {
            state.yaw = yaw(block.getValue(PoweredMineBlock.FACING));
            state.turns = skip.phase(now, partial);
            state.discharge = skip.release(now, partial);
            state.ore = skip.units(now);
            state.cargo = skip.cargo();
            boolean sorting = block.getValue(PoweredMineBlock.SORTING);
            if (sorting != (state.cargo != MineHead.Cargo.ORE)) state.ore = 0;
            state.brake = skip.brake();
            if (!sorting && state.brake == MineHead.Brake.TOP) state.brake = MineHead.Brake.RELEASED;
            RunLight hoist = switch (state.brake) {
                case RELEASED -> skip.current(now) ? RunLight.WORK : RunLight.IDLE;
                case OFF -> RunLight.OFF;
                case FRONT, TOP -> RunLight.BLOCKED;
            };
            state.hoistLens = hoist.at(now, partial, pos);
        } else if (entity instanceof SupplyYokeBlock.ContactSet contacts) {
            state.yaw = yaw(block.getValue(SupplyYokeBlock.FACING));
            state.lamp = block.getValue(SupplyYokeBlock.LIVE);
            boolean direct = state.far || WorkshopMotion.reduced();
            state.contactA = direct ? state.lamp & 1 : contacts.angle(now, partial, state.lamp, false);
            state.contactB = direct ? state.lamp >>> 1 : contacts.angle(now, partial, state.lamp, true);
        } else if (entity instanceof FlywheelStarterBlock.Spindle spindle) {
            state.yaw = yaw(block.getValue(FlywheelStarterBlock.FACING));
            state.lamp = block.getValue(FlywheelStarterBlock.STAGE);
            state.turns = spindle.turns(now, partial, state.lamp);
            state.live = spindle.winding(now);
        }
        if (state.alternator || state.rolls || state.armature || state.mine || state.yoke || state.runner || state.weir || state.starter || state.jaw
                || state.resonator || state.reflux) {
            double angle = Math.toRadians(state.yaw);
            double dx = 16 * (camera.x - pos.getX() - .5), dz = 16 * (camera.z - pos.getZ() - .5);
            double sin = Math.sin(angle), cos = Math.cos(angle);
            state.eye = new SolidView(cos * dx - sin * dz, 16 * (camera.y - pos.getY() - .5), sin * dx + cos * dz);
            if (state.jaw) state.eye = state.eye.pitched(state.pitch);
            return;
        }
        if (entity instanceof RidgeDrive hub) {
            Direction front = block.getValue(RidgeTurbineBlock.FACING);
            state.yaw = yaw(front);
            state.wide = RidgeTurbineBlock.wide(block);
            state.builtSail=block.getBlock() instanceof io.github.tki_sor.veilmatics.server.SailBearingBlock;
            if(state.builtSail)state.sail=hub.profile();
            if (state.wide || state.builtSail) {
                var eye = SolidView.facing(camera.x - pos.getX() - .5, camera.y - pos.getY() - .5,
                        camera.z - pos.getZ() - .5, front.getStepX(), front.getStepZ());
                state.eye = new SolidView(eye.x() - 8, eye.y() - 8, eye.z() - 8);
                state.extension = hub.rotor().extension(now, partial);
                if (state.wide && state.extension > 0 && (pos.getY() >= WorkshopCutaway.ceiling()
                        || !RidgeTurbineBlock.airGap(world, pos, front))) state.extension = 0;
            }
            state.turns = hub.rotor().turns(now, partial);
            state.live = hub.rotor().loaded(now);
            return;
        }
        if (!(entity instanceof HydraulicDrive drive)) {
            state.show = false;
            return;
        }
        if (state.wheel) {
            Direction.Axis axis = block.getValue(RotatedPillarBlock.AXIS);
            if (axis == Direction.Axis.X) state.yaw = 90;
            if (axis == Direction.Axis.Y) state.pitch = -90;
            var rim = drive.rim();
            if (rim.needsContact(now)) rim.sample(now, torque(world, pos, axis));
            state.turns = rim.turns(now, partial);
            state.eye = MillWheel.eye(axis, camera.x - pos.getX() - .5, camera.y - pos.getY() - .5,
                    camera.z - pos.getZ() - .5, state.turns);
        } else {
            Direction front = block.getValue(RiverPumpBlock.FACING);
            state.yaw = yaw(front);
            state.relay = block.is(ContentRegistry.RELAY_PUMP.get());
            if (state.relay) {
                var pins = drive.couplings();
                state.gear = block.getValue(RelayPumpBlock.GEAR);
                state.inlet = CellEnvelope.port(front, Direction.from3DDataValue(pins & 7));
                state.outlet = CellEnvelope.port(front, Direction.from3DDataValue(pins >>> 3 & 7));
            }
            state.eye = SolidView.facing(camera.x - pos.getX() - .5, camera.y - pos.getY() - .5,
                    camera.z - pos.getZ() - .5, front.getStepX(), front.getStepZ());
            state.lamp = drive.mode();
            if (!state.relay && !state.far && state.lamp == ProcessBuffer.JAMMED) {
                var side = CellEnvelope.connectedPipe(world, pos, WorkshopCutaway.ceiling());
                state.outlet = side == null ? Port.DOWN : CellEnvelope.port(front, side);
            }
            if (!state.relay) MotorWorks.water(drive, drive.waterSide(), drive.sampleTime(), PowerWindow.TICKS, camera);
            state.turns = drive.crank(now, partial);
            state.head = Math.clamp((float) drive.joules() / Electrical.PUMP_J, 0f, 1f);
            state.discharge = drive.discharge(now, partial);
            state.releaseMb = drive.deliveredMb(now);
            state.inletStop = state.relay && drive.relayPhase() == RelayPumpBlock.Phase.RANGE_IN.ordinal();
            RunLight pilot = switch (state.lamp) {
                case ProcessBuffer.UNPOWERED -> RunLight.OFF;
                case ProcessBuffer.JAMMED -> RunLight.BLOCKED;
                case ProcessBuffer.RUNNING -> !state.relay || state.releaseMb > 0 ? RunLight.WORK : RunLight.IDLE;
                default -> RunLight.IDLE;
            };
            state.waterLens = pilot.at(now, partial, pos);
        }
    }

    private static int yaw(Direction direction) {
        return switch (direction) {
            case EAST -> -90;
            case WEST -> 90;
            case SOUTH -> 180;
            default -> 0;
        };
    }

    /// Same contact test as MechanicalPressBlock.waterWheel. Do not cross an unloaded chunk border.
    static int torque(Level level, BlockPos pos, Direction.Axis axis) {
        if (!axis.isHorizontal()) return 0;
        for (var side : FACES) {
            if (side.getAxis() == axis) continue;
            var point = pos.relative(side);
            var contact = PowerCableBlock.loaded(level, point);
            if (contact == null) continue;
            var flow = contact.getFluidState();
            if (flow.getType() != Fluids.WATER || flow.isSource()) continue;
            // getFlow samples the adjacent horizontal cells. At the streamed edge
            // use the wet contact alone rather than ask for an unloaded neighbour.
            var chunks = level.getChunkSource();
            int x = point.getX(), z = point.getZ();
            boolean ready = ((x & 15) != 0 || chunks.hasChunk((x - 1) >> 4, z >> 4))
                    && ((x & 15) != 15 || chunks.hasChunk((x + 1) >> 4, z >> 4))
                    && ((z & 15) != 0 || chunks.hasChunk(x >> 4, (z - 1) >> 4))
                    && ((z & 15) != 15 || chunks.hasChunk(x >> 4, (z + 1) >> 4));
            var velocity = ready ? flow.getFlow(level, point) : Vec3.ZERO;
            return WheelMotion.impulse(axis == Direction.Axis.X, side.getStepX(), side.getStepY(), side.getStepZ(),
                    velocity.x, velocity.y, velocity.z);
        }
        return 0;
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        draw(state, poses, out);
    }

    static void draw(State state, PoseStack poses, SubmitNodeCollector out) {
        if (!state.show) return;
        if(state.train!=null){
            var mode=state.train.view(state.trainCut,state.inspectTrain);
            CompoundTurbineModel.submit(state.train,mode,!state.far,state.trainCut,state.lightCoords,state.trainTurns,state.trainValve,state.trainLoad,poses,out);
            return;
        }
        poses.pushPose();
        poses.translate(.5f, .5f, .5f);
        if (state.yaw != 0) poses.last().rotateDegrees(Axis.YP, state.yaw);
        if (state.pitch != 0) poses.last().rotateDegrees(Axis.XP, state.pitch);
        poses.scale(1f/16, 1f/16, 1f/16);
        if(state.rotary){
            poses.last().rotateDegrees(switch(state.engineAxis){case X->Axis.XP;case Y->Axis.YP;case Z->Axis.ZP;},(float)state.gearTurns);
            out.submitCustomGeometry(poses,RenderTypes.entitySolid(DynamoMotion.SHEET),(p,sink)->DynamoMotion.draw(p,sink,state));
        }else if(state.reheating){
            out.submitCustomGeometry(poses,RenderTypes.entitySolid(ReheatMotion.SHEET),(p,sink)->ReheatMotion.render(p,sink,state));
        }else if(state.quenching){
            out.submitCustomGeometry(poses,RenderTypes.entitySolid(QuenchMotion.SHEET),(p,sink)->QuenchMotion.render(p,sink,state));
        }else if(state.forging){
            out.submitCustomGeometry(poses,RenderTypes.entitySolid(ForgeMotion.SHEET),(p,sink)->ForgeMotion.draw(p,sink,state));
        }else if(state.bending){
            out.submitCustomGeometry(poses,RenderTypes.entitySolid(PlateRollMotion.SHEET),(p,sink)->PlateRollMotion.draw(p,sink,state));
        }else if(state.overshot){
            out.submitCustomGeometry(poses,RenderTypes.entitySolid(WaterwheelMotion.SHEET),(p,sink)->WaterwheelMotion.draw(p,sink,state));
        }else if(state.reciprocating){
            out.submitCustomGeometry(poses,RenderTypes.entitySolid(PistonEngineMotion.SHEET),(p,sink)->PistonEngineMotion.draw(p,sink,state));
        }else if(state.pneumatic){
            out.submitCustomGeometry(poses,RenderTypes.entitySolid(AirWorksMotion.SHEET),(p,sink)->AirWorksMotion.draw(p,sink,state));
        }else if(state.gearing){
            out.submitCustomGeometry(poses,RenderTypes.entitySolid(GearExhibit.SHEET),(p,sink)->GearExhibit.draw(p,sink,state));
        }else if(state.flywheelPit){
            poses.last().rotateDegrees(Axis.YP,360*state.turns);
            out.submitCustomGeometry(poses,RenderTypes.entitySolid(InertiaWorks.SHEET),(p,sink)->InertiaWorks.draw(p,sink,state));
        }else if (state.alternator) {
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p,sink) -> {
                        AlternatorWheel.draw(p,sink,state);
                        RotorTakeoffWorks.draw(p,sink,state);
                    });
        } else if (state.rolls) {
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> {RollWorks.draw(p,sink,state);if(state.rollGap>0)RollLineFrame.draw(p,sink,state,state.rollGap);});
        } else if (state.resonator) {
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> ResonanceWorks.draw(p, sink, state));
        } else if (state.reflux) {
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> RefluxWorks.draw(p, sink, state));
        } else if (state.armature) {
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> MoonWinding.draw(p, sink, state));
        } else if (state.weir) {
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> WeirWorks.draw(p, sink, state));
        } else if (state.runner) {
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> RunnerWheel.draw(p, sink, state));
        } else if (state.jaw) {
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> CrystalJawWorks.draw(p, sink, state));
        } else if (state.mine) {
            poses.translate(0, MineWorks.AXLE_HEIGHT, MineWorks.AXLE_DEPTH);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(MineWorks.SHEET),
                    (p, sink) -> MineWorks.draw(p, sink, state));
        } else if (state.yoke) {
            poses.translate(0, ContactWorks.RISE, ContactWorks.AXLE);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(ContactWorks.SHEET),
                    (p, sink) -> ContactWorks.draw(p, sink, state));
        } else if (state.starter) {
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(FlywheelWorks.SHEET),
                    (p, sink) -> FlywheelWorks.draw(p, sink, state));
        } else if (state.wind && state.builtSail) {
            poses.last().rotateDegrees(Axis.ZP,360*state.turns);
            out.submitCustomGeometry(poses,RenderTypes.entitySolid(SailRotor.SHEET),(p,sink)->SailRotor.assembled(p,sink,state));
        } else if (state.wind && state.wide) {
            poses.last().rotateDegrees(Axis.ZP, 360 * state.turns);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(SailRotor.SHEET),
                    (p, sink) -> SailRotor.draw(p, sink, state));
        } else if (state.wind) {
            poses.last().rotateDegrees(Axis.ZP, 360 * state.turns);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> RidgeRotor.draw(p, sink, state));
        } else if (state.wheel) {
            poses.last().rotateDegrees(Axis.ZP, 360 * state.turns);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> MillWheel.draw(p, sink, state));
        } else {
            poses.translate(-8, -8, -8);
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p, sink) -> {
                        if (state.relay) RelayWorks.draw(p, sink, state);
                        else PumpJack.draw(p, sink, state);
                    });
        }
        poses.popPose();
    }
}
