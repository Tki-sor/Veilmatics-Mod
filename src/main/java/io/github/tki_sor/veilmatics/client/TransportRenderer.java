package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.server.DispatchSlip;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.BandingBlock;
import io.github.tki_sor.veilmatics.server.BandingEntity;
import io.github.tki_sor.veilmatics.server.CellDockEntity;
import io.github.tki_sor.veilmatics.server.ConveyorGeometry;
import io.github.tki_sor.veilmatics.server.JigTableBlock;
import io.github.tki_sor.veilmatics.server.JigTableEntity;
import io.github.tki_sor.veilmatics.server.LandingHeadBlock;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.PickerArmBlock;
import io.github.tki_sor.veilmatics.server.BeltCrown;
import io.github.tki_sor.veilmatics.server.SpurArmBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import io.github.tki_sor.veilmatics.server.TwinOutfeedEntity;
import io.github.tki_sor.veilmatics.server.TwinOutfeedBlock;
import io.github.tki_sor.veilmatics.server.RopeLoaderBlock;
import io.github.tki_sor.veilmatics.server.RopeLoaderEntity;
import io.github.tki_sor.veilmatics.server.WeighPanBlock;
import io.github.tki_sor.veilmatics.server.WeighPanEntity;
import io.github.tki_sor.veilmatics.simulation.CableFeed;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import io.github.tki_sor.veilmatics.simulation.LiftKinematics;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class TransportRenderer implements BlockEntityRenderer<TransportBlockEntity, TransportRenderer.State> {
    private static final float SCALE = .4F;
    private static final float WING_GAP = .5F - TwinOutfeedRenderer.REACH / 16F;
    private final DeckIcons icons;
    private final ChuteFace.Reader chutes = new ChuteFace.Reader();

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.TRANSPORT.getId(),
                () -> (BlockEntityRendererProvider<TransportBlockEntity, State>) TransportRenderer::new);
    }

    private TransportRenderer(BlockEntityRendererProvider.Context context) {
        icons = new DeckIcons(context.itemModelResolver());
    }

    /// FIXED halves most block models. The load and the machinery that
    /// grips it must agree on the footprint between the guide rails.
    static float cargoScale(float span) {
        if (!(span > .001F)) return SCALE;
        return Math.min(.8F, Math.clamp(span * SCALE, 5.5F / 16F, 6.75F / 16F) / span);
    }

    public static final class State extends BlockEntityRenderState {
        ConduitRenderer.@org.jspecify.annotations.Nullable View network;
        boolean underDeck;
        DispatchSlip slip = DispatchSlip.NONE;
        @org.jspecify.annotations.Nullable ItemStackRenderState item;
        float x, y, z, tiltX, tiltZ, span, height;
        float stopLift, advance;
        float bearing;
        int pressStock;
        io.github.tki_sor.veilmatics.simulation.RolledSection millSection;
        boolean millCopper;
        boolean fine;
        @org.jspecify.annotations.Nullable BeltSkin rollers;
        RunLight.@org.jspecify.annotations.Nullable Lens shoe;
        BeltContact.@org.jspecify.annotations.Nullable Carrier waiting;
        RunLight.Lens brake = RunLight.OFF.still();
        @org.jspecify.annotations.Nullable PairingDrumFace drum;
        @org.jspecify.annotations.Nullable LotGateFace lot;
        @org.jspecify.annotations.Nullable ChuteFace chute;
        @org.jspecify.annotations.Nullable SplitterFace guide;
        SplitterFace.@org.jspecify.annotations.Nullable CoalLever stoker;
        int stopSlope;
        Direction stopDirection;
        Direction pusher;
        float throwDistance, hubY, ejectLift;
        boolean push, upright;
        @org.jspecify.annotations.Nullable LiftCarriage carriage;
        LandingTicket ticket;
        Direction stamped;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(TransportBlockEntity entity, State state, float partialTicks,
                                   Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partialTicks, camera, overlay);
        state.underDeck = false;
        state.item = null;
        state.slip = entity.slip();
        state.stopLift = 0;
        state.bearing = 0;
        state.pressStock = 0;
        state.millSection=null;state.millCopper=false;
        state.waiting = null;
        state.shoe = null;
        state.rollers = null;
        state.brake = RunLight.OFF.still();
        state.advance = 0;
        state.drum = null;
        state.lot = null;
        state.chute = null;
        state.guide = null;
        state.stoker = null;
        state.push = false;
        state.ejectLift = 0;
        state.carriage = null;
        if (state.ticket != null) state.ticket.clear();
        state.stamped = null;
        var level = entity.getLevel();
        if (level == null || entity.getBlockPos().getY() > WorkshopCutaway.ceiling()) return;
        if (entity.getBlockState().getValueOrElse(TransportBlock.UNDER, false) && !entity.conduits().parts().isEmpty()) {
            if (state.network == null) state.network = new ConduitRenderer.View();
            ConduitRenderer.extract(entity.conduits(), state.network, partialTicks, camera);
            state.underDeck = true;
        }
        var key = entity.intakeMark();
        if ((key != null || entity.getBlockState().getBlock() instanceof LandingHeadBlock)
                && entity.getBlockPos().closerToCenterThan(camera, 18)) {
            var sample = key != null ? key : entity.landingSample();
            if (key != null) state.stamped = TransportBlock.output(entity.getBlockState());
            if (sample != null) {
                if (state.ticket == null) state.ticket = new LandingTicket();
                state.ticket.extract(sample, icons, level, TransportBlock.output(entity.getBlockState()));
            }
        }
        var plain = entity.plainCargo();
        var custom = plain == null ? entity.cargo() : ItemStack.EMPTY;
        boolean loaded = plain != null || !custom.isEmpty();
        if (entity.fuelStroke() != null)
            state.stoker = SplitterFace.CoalLever.capture(entity, camera, level.getGameTime(), partialTicks);
        if (entity.getBlockState().is(ContentRegistry.PAIRING_DRUM.get())) {
            state.drum = PairingDrumFace.capture(entity, camera, loaded, level.getGameTime(), partialTicks);
        }
        if (entity.getBlockState().is(ContentRegistry.LOT_GATE.get()))
            state.lot = LotGateFace.capture(entity, camera, loaded, level.getGameTime(), partialTicks);
        if (entity.getBlockState().is(ContentRegistry.CHUTE.get()))
            state.chute = chutes.capture(entity, camera, loaded, level.getGameTime(), partialTicks, icons);
        // Only the four-high crown draws a captured workpiece. Items still
        // travelling on the bed, bypass cargo and completed stock remain here.
        if (plain != null && entity.getBlockState().is(ContentRegistry.BELT.get())
                && entity.getBlockPos().getY() < WorkshopCutaway.ceiling()
                && level.getBlockEntity(entity.getBlockPos().above()) instanceof io.github.tki_sor.veilmatics.server.RollStandBlock.Spindle stand
                && stand.shownPiece(level.getGameTime()) != null) return;
        if(plain!=null && entity.millProduct() && entity.getBlockState().is(ContentRegistry.BELT.get())){
            state.millCopper=plain==ContentRegistry.COPPER_STRIP.get();
            state.millSection=state.millCopper?io.github.tki_sor.veilmatics.simulation.RolledSection.COPPER_STRIP:
                    plain==ContentRegistry.IRON_BLANK.get()?io.github.tki_sor.veilmatics.simulation.RolledSection.BLANK:
                    plain==ContentRegistry.IRON_PLATE.get()?io.github.tki_sor.veilmatics.simulation.RolledSection.PLATE:null;
        }
        state.item = plain != null ? icons.icon(plain, level) : icons.parcel(custom, level);
        if (state.item == null) return;
        var kind = plain != null ? plain : custom.getItem();

        /// 分流器到交割时才选出口，货物从真实入口移至盘心等待。
        boolean splitter = entity.getBlockState().is(ContentRegistry.SPLITTER.get())
                || BeltCrown.centered(level, entity.getBlockPos(), entity.getBlockState());
        Direction entry = entity.entrySide();
        Direction exit = TransportBlock.output(entity.getBlockState());
        float age = (level.getGameTime() - entity.receivedAt()) + partialTicks;
        float progress = Math.clamp(age / entity.travelTicks(), 0F, 1F);
        var block = entity.getBlockState();
        if(block.is(ContentRegistry.BELT.get())&&!splitter
                &&block.getValue(TransportBlock.SLOPE)==TransportBlock.Slope.FLAT
                &&exit.getAxis().isHorizontal()&&entry==exit.getOpposite()){
            if(plain==Items.IRON_INGOT){
                var near=entity.getBlockPos().relative(exit);
                if(ChunkView.loaded(level,near)&&PressBedStockPath.takesFrom(level.getBlockState(near),exit.getOpposite()))
                    state.pressStock=1;
            }else if(plain==ContentRegistry.IRON_PLATE.get()&&entity.pressRollerArrival())state.pressStock=2;
        }
        boolean bucketChute = false;
        boolean fromSorter = false, fromPress = false, fromWing = false, sidePush = false;
        float lateral = 0;
        boolean placed = false, fromCellDock = false;
        CellDockEntity lunar = null;
        float loaderY = Float.NaN;
        boolean freight = false;
        JigTableEntity die = null;
        WeighPanEntity scaleBed = null;
        BandingEntity bander = null;
        if (progress < 1 && entry.getAxis().isHorizontal()) {
            var source = entity.getBlockPos().relative(entry);
            if (grade(block, entry) > 0) source = source.above();
            var feeder = level.getBlockState(source);
            bucketChute = block.is(ContentRegistry.CHUTE.get()) && feeder.is(ContentRegistry.BUCKET_ELEVATOR_HEAD.get())
                    && feeder.getValue(io.github.tki_sor.veilmatics.server.PalletFrameBlock.FACE) == entry.getOpposite();
            placed = feeder.getBlock() instanceof PickerArmBlock && block.is(ContentRegistry.BELT.get());
            fromCellDock = feeder.is(ContentRegistry.CELL_DOCK.get()) && grade(block, entry) == 0
                    && (kind == ContentRegistry.MOON_CELL.get() || kind == ContentRegistry.CHARGED_MOON_CELL.get());
            if (fromCellDock && progress < .5F && level.getBlockEntity(source) instanceof CellDockEntity dock
                    && dock.phase().ships() && dock.gate() == entry.getOpposite()
                    && dock.started() == entity.receivedAt()) lunar = dock;
            if (progress < .5F && feeder.getBlock() instanceof JigTableBlock
                    && level.getBlockEntity(source) instanceof JigTableEntity table
                    && table.dispatchedAt() == entity.receivedAt() && table.product() == kind
                    && table.outfeed() == entry.getOpposite())
                die = table;
            if (progress < .5F && feeder.getBlock() instanceof WeighPanBlock
                    && entry == exit.getOpposite() && grade(block, entry) == 0
                    && (block.is(ContentRegistry.BELT.get()) || block.is(ContentRegistry.SPLITTER.get()))
                    && level.getBlockEntity(source) instanceof WeighPanEntity platform)
                scaleBed = platform;
            if (progress < .5F && feeder.getBlock() instanceof BandingBlock
                    && grade(block, entry) == 0 && (block.is(ContentRegistry.BELT.get()) || block.is(ContentRegistry.SPLITTER.get()))
                    && level.getBlockEntity(source) instanceof BandingEntity press
                    && press.pickedUp(entry.getOpposite(), entity.receivedAt()))
                bander = press;
            freight = feeder.is(ContentRegistry.FREIGHT_GATE.get()) && grade(block, entry) == 0
                    && feeder.getValue(TransportBlock.FACING) == entry.getOpposite();
            if (freight) loaderY = 9F / 16F;
            if (feeder.getBlock() instanceof RopeLoaderBlock
                    && feeder.getValue(RopeLoaderBlock.FACING) == entry.getOpposite()
                    && level.getBlockEntity(source) instanceof RopeLoaderEntity dock)
                loaderY = CableFeed.pan(WorkshopMotion.reduced() ? dock.displayed()
                        : dock.scale(level.getGameTime(), partialTicks)) / 16F;
            if (feeder.getBlock() instanceof TwinOutfeedBlock
                    && level.getBlockEntity(source) instanceof TwinOutfeedEntity table) {
                fromWing = true;
                if (table.guide(1) == table.guide(2))
                    lateral = (table.releasedMask() == 1 || table.loadMask() == 2 ? -1 : 1) * TwinOutfeedRenderer.TWIN_OFFSET / 16F;
            }
            var head = BeltCrown.head(level, source, feeder);
            fromSorter = feeder.getBlock() instanceof TransportBlock.Splitter || head != null;
            sidePush = head != null && SpurArmBlock.sideTo(head, entry.getOpposite());
            // Keep custom side outlets legal: only an open throat shows the lower die.
            fromPress = feeder.getBlock() instanceof MechanicalPressBlock
                    && feeder.getValue(MechanicalPressBlock.FACING).getAxis() == entry.getAxis()
                    && kind == ContentRegistry.IRON_PLATE.get();
        }
        float remainder = 1 - progress;
        float grip = placed ? Math.max(0, 1 - 2 * progress) : 0;
        grip *= grip * (3 - 2 * grip);
        progress = placed ? ConveyorMotion.setDown(progress, splitter)
                : fromPress || fromCellDock ? ConveyorMotion.discharge(progress, splitter)
                : ConveyorMotion.position(progress, fromSorter || state.pressStock==2 || Float.isFinite(loaderY), splitter);
        float seat = 0;
        if (fromWing) {
            // The receiving belt now owns the article, but its centre is
            // still on the shoe. Keep the ordinary exit speed and tick.
            progress -= WING_GAP * remainder * remainder;
            seat = Math.clamp((.25F - progress) / (.25F + WING_GAP), 0F, 1F);
            seat *= seat * (3 - 2 * seat);
        }
        state.tiltX = state.tiltZ = 0F;
        var box = state.item.getModelBoundingBox();
        float width = (float) box.getXsize(), height = (float) box.getYsize(), depth = (float) box.getZsize();
        state.upright = CarriedPart.upright(kind, box);
        boolean flat = state.upright || ConveyorMotion.laidFlat(width, height, depth);
        float length = flat ? depth : height;
        float span = Math.max(width, length);
        float scale = cargoScale(span);
        if (fromPress && progress < 0) scale = Mth.lerp(-2 * progress, scale, SCALE + .16F);
        float pan = progress < 0 && Float.isFinite(loaderY) ? -2 * progress : 0;
        if (pan > 0 && span > .001F)
            scale = Mth.lerp(pan, scale, Math.min(9F, (freight ? FreightGateRenderer.WIDTH : CableFeed.TRAY) / span) / 16F);
        state.span = span > .001F ? span * scale : SCALE;
        state.height = (flat ? height : depth) * scale;
        if (pan > 0)
            state.height = Mth.lerp(pan, state.height, Math.min(state.height, CableFeed.HEADROOM / 16F));
        if (seat > 0) {
            state.span = Mth.lerp(seat, state.span, TwinOutfeedRenderer.LOAD_WIDTH / 16F);
            state.height = Mth.lerp(seat, state.height, TwinOutfeedRenderer.LOAD_HEIGHT / 16F);
            if (span > .001F) scale = state.span / span;
        }
        float halfX = scale * width / 2, halfZ = scale * length / 2;
        boolean raised = entry == Direction.DOWN
                && level.getBlockState(entity.getBlockPos().below()).getBlock() instanceof TransportBlock.Lift;
        if (raised || block.getBlock() instanceof TransportBlock.Lift || block.getBlock() instanceof LandingHeadBlock)
            state.height = Math.min(state.height, LiftKinematics.CLEARANCE);
        if (block.getBlock() instanceof LandingHeadBlock) {
            var lamp = (age >= 0 && age < entity.travelTicks() ? RunLight.WORK : RunLight.OFF).still();
            // The landing, not the lift, knows the selected floor after a successful
            // hand-off. Carry the parcel from the actual shaft out over the rollers.
            var receiverPos = entity.getBlockPos().relative(exit);
            var receiver = level.getBlockState(receiverPos);
            boolean through = receiver.getBlock() instanceof TransportBlock
                    && ConveyorGeometry.admits(receiver, exit, false, false);
            float extent = exit.getAxis() == Direction.Axis.X ? halfX : halfZ;
            float offset = LiftKinematics.catchOffset(progress);
            if (!through) {
                float contact = ConveyorMotion.terminal(extent);
                offset = ConveyorMotion.coast(offset + .5F, contact) - .5F;
                state.stopDirection = exit;
                state.stopSlope = 0;
                state.stopLift = ConveyorMotion.rollerLift(age, entity.travelTicks());
                // The head owns the parcel only once the shaft motor paid
                // for it. A raised detent means this *outlet* is waiting.
                if (state.stopLift > 0)
                    state.brake = ChunkView.loaded(level, receiverPos)
                            ? BeltContact.pressure(level.getGameTime(), partialTicks, entity.getBlockPos(),
                                    age, entity.travelTicks()) : RunLight.OFF.still();
            }
            state.carriage = LiftCarriage.fork(camera, entity.getBlockPos(), exit, offset, lamp);
            state.x = .5F + offset * exit.getStepX();
            state.y = LiftKinematics.forkHeight(offset);
            state.z = .5F + offset * exit.getStepZ();
            if (through && offset > .25F) {
                int next = grade(receiver, exit.getOpposite());
                if (next > 0) incline(state, exit, extent, .5F-offset, 0, next);
            }
            return;
        }
        if (fromPress && progress < .25F) {
            float radius = entry.getAxis() == Direction.Axis.X ? halfX : halfZ;
            float lift = ConveyorMotion.ejectLift(progress, radius);
            float release = ConveyorMotion.ejectReturn(progress);
            state.pusher = entry.getOpposite();
            state.hubY = ConveyorMotion.DIE + (grade(block, entry) > 0 ? 1 : 0);
            state.throwDistance = Math.min(.35F, progress + .5F) * release;
            state.ejectLift = lift * release;
        }
        if (fromSorter && !sidePush && progress < .2F) {
            // Drive only the outlet that actually accepted this item. Adjacent sorters
            // can select different branches in the same tick. No new packet or timer.
            state.pusher = entry.getOpposite();
            state.hubY = ConveyorMotion.DECK + (grade(block, entry) > 0 ? 1 : 0);
            state.push = true;
            state.throwDistance = progress + .5F;
        }
        boolean horizontal = exit.getAxis().isHorizontal() && entry.getAxis().isHorizontal();
        boolean bend = !splitter && horizontal && entry.getAxis() != exit.getAxis();
        if (progress < 0F) {
            state.bearing = Mth.wrapDegrees(-entry.getOpposite().toYRot()) * (fromWing || pan > 0 ? 1 : 1 + 2 * progress);
            float reach = .5F - progress - (freight ? 0 : pan * ((8 - CableFeed.PAN_Z) / 16F));
            state.x = .5F + entry.getStepX() * reach;
            state.z = .5F + entry.getStepZ() * reach;
            int entryGrade = grade(block, entry);
            state.y = ConveyorMotion.DECK + (entryGrade > 0 ? 1F : 0F);
            if (fromPress) state.y = state.hubY + state.ejectLift;
            if (lunar != null && lunar.rack().getAxis().isHorizontal() && !WorkshopMotion.reduced())
                CellRackRenderer.release(state, lunar.rack(), lunar.seat(), progress);
            if (freight) state.y = loaderY + .01F / 16 - .004F;
            else if (pan > 0) state.y += CableFeed.seated(progress, halfZ) * (loaderY - ConveyorMotion.DECK - (.004F - .01F / 16));
            if (entryGrade != 0) {
                if (-progress < halfZ) incline(state, entry.getOpposite(), halfZ, -progress, 0, -entryGrade);
            }
            if (seat > 0) wing(state, entry, seat, lateral);
            return;
        }
        if (exit == Direction.DOWN) {
            state.x = state.z = .5F;
            if (entry.getAxis().isHorizontal()) {
                if(bucketChute){
                    // bucketMouth has transferred exactly one real item to this chute.
                    // Start at the tipped scoop, slide down the crown sill and only
                    // then join the ordinary vertical drop; no second cargo instance.
                    float t=Math.clamp(age/entity.travelTicks(),0F,1F);
                    float sill=.44F;
                    float offset;
                    if(t<sill){
                        float f=t/sill;
                        offset=1F-.5F*f;
                        state.y=.80F-.22F*f;
                        float grow=.35F+.65F*f*f;
                        state.span*=grow;state.height*=grow;
                    }else{
                        float f=(t-sill)/(1-sill);
                        offset=ConveyorMotion.chuteOffset(f);
                        state.y=.58F*(1-2*ConveyorMotion.chuteOffset(1-f));
                    }
                    state.bearing=-entry.getOpposite().toYRot();
                    state.x+=entry.getStepX()*offset;state.z+=entry.getStepZ()*offset;
                    return;
                }
                float offset = ConveyorMotion.chuteOffset(progress);
                state.bearing = -entry.getOpposite().toYRot();
                state.x += entry.getStepX() * offset;
                state.z += entry.getStepZ() * offset;
                state.y = ConveyorMotion.DECK * (1 - 2 * ConveyorMotion.chuteOffset(1 - progress));
                if (seat > 0) wing(state, entry, seat, lateral);
            } else state.y = 1 - progress;
            return;
        }
        if (block.is(ContentRegistry.SPLITTER.get()))
            state.guide = SplitterFace.capture(entity, camera, level.getGameTime(), partialTicks, age);
        if (bend) progress = ConveyorMotion.turn(progress);
        float pickup = 0;
        boolean dock = false;
        boolean moving = age < entity.travelTicks();
        boolean belt = block.is(ContentRegistry.BELT.get()) && !splitter;
        if (progress >= .5F && (belt
                || block.is(ContentRegistry.LOT_GATE.get())
                || entity.getBlockState().is(ContentRegistry.PAIRING_DRUM.get()))) {
            int rise = grade(entity.getBlockState(), exit);
            var next = entity.getBlockPos().relative(exit);
            if (rise > 0) next = next.above();
            var outlet = level.getBlockState(next);
            boolean down = outlet.isAir();
            var receiver = down ? level.getBlockState(next.below()) : outlet;
            if (state.lot != null && state.lot.order().paused()) {
                progress = ConveyorMotion.coast(progress, Math.max(.5F, .88F - halfZ));
            } else if (!(receiver.getBlock() instanceof TransportBlock) || !ConveyorGeometry.admits(receiver, exit, down, false)) {
                boolean jaw = belt && rise <= 0 && !down && receiver.getBlock() instanceof PickerArmBlock;
                if (bend && !jaw) {
                    dock = true;
                    progress = ConveyorMotion.squareUp(progress);
                } else {
                    // The jaws meet the load four pixels before the seam,
                    // even on a quarter circle (cos(2π/6) = 1/2).
                    if (jaw) pickup = Math.min(1, 2 * progress - 1);
                    float stop = state.pressStock==1?PressBedStockPath.BILLET_BELT_STOP:
                            jaw?(bend?2F/3F:.75F):ConveyorMotion.terminal(halfZ);
                    progress = ConveyorMotion.coast(progress, stop);
                    moving &= progress < stop;
                }
                state.stopDirection = exit;
                state.stopSlope = rise;
                state.stopLift = ConveyorMotion.rollerLift(age, entity.travelTicks());
                if (state.stopLift > 0) {
                    if (state.drum != null) state.brake = state.drum.lamp();
                    else if (state.lot != null) state.brake = state.lot.lamp();
                    else if (belt && ChunkView.loaded(level, next)) {
                        state.brake = BeltContact.mouth(level, next, outlet, entity, age - entity.travelTicks())
                                .at(level.getGameTime(), partialTicks, entity.getBlockPos());
                    }
                }
            }
        }
        // Dogs and counters follow the actual path, including a late
        // handoff from the preceding hub or a stop short of the seam.
        state.advance = progress;
        if (block.is(ContentRegistry.BELT.get())) {
            double range = entity.getBlockPos().distToCenterSqr(camera);
            state.fine = range < 16 * 16;
            if (moving && age >= 0 && range < 26 * 26) {
                var skin = BeltSkin.moving(level, entity.getBlockPos(), block);
                if (skin != null) state.rollers = skin.from(entry);
            }
            boolean mouth = state.rollers != null ? state.rollers.lift : raised
                    || block.getValue(TransportBlock.SLOPE) != TransportBlock.Slope.DOWN
                    && level.getBlockState(entity.getBlockPos().below()).getBlock() instanceof TransportBlock.Lift;
            if (mouth)
                state.carriage = LiftCarriage.crown(camera, entity.getBlockPos(), exit,
                        block.getValue(TransportBlock.SLOPE) == TransportBlock.Slope.UP, raised ? progress : .5F);
            if (belt && (entry.getAxis().isHorizontal() || progress >= .5F))
                state.shoe = (moving ? RunLight.WORK : RunLight.OFF).still();
        }
        if (exit.getAxis().isHorizontal())
            state.bearing = BeltContact.bearing(entry, exit, progress, bend, splitter);
        if (belt && entry == Direction.UP && progress < ConveyorMotion.CHUTE_CONTACT) {
            state.shoe = null;
            float offset = ConveyorMotion.chuteOffset(1 - progress);
            state.x = .5F + exit.getStepX() * offset;
            state.z = .5F + exit.getStepZ() * offset;
            state.y = ConveyorMotion.DECK + (1 - ConveyorMotion.DECK) * 2 * ConveyorMotion.chuteOffset(progress);
            return;
        }
        Direction side = splitter || progress < 0.5F ? entry : exit;
        float offset = Math.abs(progress - 0.5F);
        float beltHeight = ConveyorMotion.DECK;
        float center = exit.getAxis().isVertical() ? 0.5F : beltHeight;
        state.x = 0.5F + side.getStepX() * offset;
        state.z = 0.5F + side.getStepZ() * offset;
        float radius = halfZ;
        if (bend) {
            // Quarter circle tangent to both belt centres at the shared block boundaries.
            float a = ConveyorMotion.cornerOffset(progress);
            float b = ConveyorMotion.cornerOffset(1F - progress);
            // At a ramp the parcel must rock on the actual lip of the curve, not
            // on a straight track travelling at the same fraction of a step.
            float along = progress < .5F ? a : b;
            float other = progress < .5F ? b : a;
            radius = halfZ * (1 - 2 * other) + halfX * (1 - 2 * along);
            if (dock) b = ConveyorMotion.dockOffset(a, b, halfZ);
            offset = dock ? b : along;
            state.x = .5F + entry.getStepX() * a + exit.getStepX() * b;
            state.z = .5F + entry.getStepZ() * a + exit.getStepZ() * b;
        }
        float edge = switch (side) {
            case UP -> 1F;
            case DOWN -> 0F;
            default -> beltHeight;
        };
        state.y = center + (edge - center) * offset * 2F;
        if (exit == Direction.UP) {
            state.y = entry == Direction.DOWN ? LiftKinematics.rise(progress, raised, true)
                    : LiftKinematics.seat(progress);
            RunLight.Lens lamp;
            if (entity.liftBlocked())
                lamp = RunLight.BLOCKED.at(level.getGameTime(), partialTicks, entity.getBlockPos());
            else if (age < 0 || age >= entity.travelTicks()) lamp = RunLight.OFF.still();
            else lamp = (raised ? RunLight.WORK : RunLight.IDLE).still();
            state.carriage = LiftCarriage.shaft(camera, entity.getBlockPos(), state.y, lamp);
            return;
        }
        if (side == Direction.DOWN && raised) {
            boolean incline = block.is(ContentRegistry.BELT.get()) && grade(block, exit) > 0;
            state.y = LiftKinematics.receive(progress, incline);
            if (incline) {
                float pitch = LiftKinematics.inclination(progress);
                state.tiltX = -pitch * exit.getStepZ();
                state.tiltZ = pitch * exit.getStepX();
            }
        } else if (side == Direction.DOWN && block.is(ContentRegistry.BELT.get()) && grade(block, exit) > 0) {
            float rise = progress * 2F;
            state.y = (beltHeight + .5F) * rise;
            state.tiltX = -45F * rise * exit.getStepZ();
            state.tiltZ = 45F * rise * exit.getStepX();
        } else if (side.getAxis().isHorizontal() && exit.getAxis().isHorizontal()) {
            int grade = grade(block, side);
            if (grade != 0) state.y += .5F + grade * offset;
            float distance = .5F - offset;
            int next = grade;
            if (distance < radius) {
                var seam = entity.getBlockPos().relative(side);
                next = nextGrade(level, grade > 0 ? seam.above() : seam, side);
            }
            incline(state, side, radius, distance, grade, next);
        }
        if (seat > 0) wing(state, entry, seat, lateral);
        if (freight && progress < .5F) {
            /// The lip is two pixels above the belt. Clear it before settling.
            float slip = Math.clamp((progress - halfZ) / .22F, 0, 1);
            state.y = Math.max(state.y, Mth.lerp(slip * slip * (3 - 2 * slip),
                    loaderY + .01F / 16 - .004F, ConveyorMotion.DECK));
        }
        if (die != null) BeltContact.receive(state, die, entry, age, entity.travelTicks());
        if (scaleBed != null)
            BeltContact.takeOff(state, scaleBed, entry, level.getGameTime(), partialTicks,
                    age / entity.travelTicks(), splitter);
        if (bander != null)
            BeltContact.unload(state, bander.getBlockState().getValue(BandingBlock.FACING), entry,
                    age / entity.travelTicks(), BandingRenderer.seat(bander), kind == ContentRegistry.PARCEL.get());
        if (grip > 0) BeltContact.grasp(state, entry, grip, false, bend || splitter);
        if (pickup > 0) BeltContact.grasp(state, exit, pickup * pickup * (3 - 2 * pickup), true, bend);
    }

    private static void wing(State state, Direction entry, float seat, float lateral) {
        state.y += seat * ((TwinOutfeedRenderer.deckY(0) + TwinOutfeedRenderer.SEAT) / 16F - ConveyorMotion.DECK);
        if (entry.getStepX() == 0) state.x += lateral * seat;
        else state.z += lateral * seat;
    }

    private static void incline(State state, Direction side, float radius, float distance, int grade, int next) {
        float tangent = grade;
        if (next != grade) {
            // Bridge a valley on both edges or pivot on a crest, even at a sorting hub.
            tangent = ConveyorMotion.edge(radius, distance, grade, next);
            state.y += ConveyorMotion.rise(radius, distance, grade, next, tangent);
        }
        if (tangent == 0F) return;
        float angle = (float) Math.toDegrees(Math.atan(tangent));
        state.tiltX = -angle * side.getStepZ();
        state.tiltZ = angle * side.getStepX();
    }

    private static int grade(BlockState block, Direction side) {
        var slope = block.getValueOrElse(TransportBlock.SLOPE, TransportBlock.Slope.FLAT);
        if (slope == TransportBlock.Slope.FLAT) return 0;
        Direction exit = block.getValue(TransportBlock.FACING);
        if (exit.getAxis() != side.getAxis()) return 0;
        return (exit == side) == (slope == TransportBlock.Slope.UP) ? 1 : -1;
    }

    private static int nextGrade(BlockGetter world, BlockPos seam, Direction side) {
        var adjacent = world.getBlockState(seam);
        if (adjacent.isAir()) return Math.min(0, grade(world.getBlockState(seam.below()), side));
        return Math.max(0, grade(adjacent, side));
    }

    @Override
    public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.underDeck && state.network != null) ConduitRenderer.submit(state.network, state.lightCoords, poses, collector);
        if (state.stamped != null) showStencil(state, poses, collector);
        else if (state.ticket != null) state.ticket.draw(poses, collector, state.lightCoords);
        if (state.drum != null) state.drum.draw(poses, collector, state.lightCoords, state.advance);
        if (state.lot != null) state.lot.draw(poses, collector, state.lightCoords, state.advance);
        if (state.chute != null) state.chute.draw(poses, collector, state.lightCoords, state.y);
        if (state.stoker != null) state.stoker.draw(poses, collector, state.lightCoords);
        if (state.item == null) return;
        if (state.rollers != null) state.rollers.roll(poses, collector, state.lightCoords, state.fine);
        if (state.carriage != null) state.carriage.submit(poses, collector, state.lightCoords);
        if (state.ejectLift > .002F) fingerLift(state, poses, collector);
        if (state.push) shuttle(state, poses, collector);
        if (state.guide != null) state.guide.draw(poses, collector, state.lightCoords);
        if (state.stopLift > 0) detent(state, poses, collector);
        if (state.waiting != null) state.waiting.draw(state, poses, collector);
        poses.pushPose();
        poses.translate(state.x, state.y, state.z);
        if (state.tiltX != 0F) poses.rotateDegrees(Axis.XP, state.tiltX);
        if (state.tiltZ != 0F) poses.rotateDegrees(Axis.ZP, state.tiltZ);
        if(state.pressStock!=0){
            if(state.pressStock==2)poses.scale(PressBedStockPath.PLATE_SCALE,PressBedStockPath.PLATE_SCALE,PressBedStockPath.PLATE_SCALE);
            poses.translate(-.5,0,-.5);
            PressHallMotion.drawStock(poses,collector,state.pressStock,1,state.lightCoords,false);
            poses.popPose();
            return;
        }
        if (state.bearing != 0) poses.rotateDegrees(Axis.YP, state.bearing);
        if(state.millSection!=null){
            var sec=state.millSection;
            poses.scale(1F/16,1F/16,1F/16);
            collector.submitCustomGeometry(poses,net.minecraft.client.renderer.rendertype.RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (p,o)->RollWorks.carried(p,o,state.lightCoords,sec,state.millCopper));
            poses.popPose();return;
        }
        if (state.shoe != null && state.waiting == null) BeltContact.tread(state, poses, collector);
        poses.translate(0, state.shoe == null ? .004F : .008F, 0);
        CarriedPart.bed(state.item, poses, collector, state.lightCoords, state.span, state.height, state.upright);
        poses.popPose();
    }

    /// The two rails under the press open into lifting fingers. Their path comes
    /// from this accepted delivery. A blocked outlet never pumps the fingers.
    private static void fingerLift(State state, PoseStack poses, SubmitNodeCollector collector) {
        float h = state.ejectLift, z = state.throwDistance;
        int light = state.lightCoords;
        poses.pushPose();
        poses.translate(.5F, state.hubY, .5F);
        poses.rotateDegrees(Axis.YP, -state.pusher.toYRot());
        poses.translate(0, 0, -1);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, out) -> {
            for (int i = -1; i <= 1; i += 2) {
                float x = i * .108F;
                LiquidMesh.volume(pose, out, light, x - .026F, -.012F, z - .084F, x + .026F, h * .83F, z + .026F,
                        0xFF839FA4, 0xFF546C76, 0xFF293C4D);
                LiquidMesh.volume(pose, out, light, x - .038F, h * .83F, z - .108F, x + .038F, h, z + .092F,
                        0xFFF6C08F, 0xFFAF6744, 0xFF653B2F);
            }
        });
        poses.popPose();
    }

    /// Enamel tab on the intake lip. Unlike cargo, a stencil is fixed
    /// beside the roller and scaled to a little less than four texels.
    private static void showStencil(State state, PoseStack poses, SubmitNodeCollector collector) {
        int light = state.lightCoords;
        poses.pushPose();
        poses.translate(.5F, .4375F, .5F);
        poses.rotateDegrees(Axis.YP, -state.stamped.toYRot());
        poses.translate(-.363F, 0, -.286F);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, out) -> {
            LiquidMesh.volume(pose, out, light, -.135F, -.04F, -.17F, .135F, .034F, .18F,
                    0xFFD49050, 0xFF915135, 0xFF533531);
            LiquidMesh.volume(pose, out, light, -.12F, .034F, -.146F, .12F, .052F, .11F,
                    0xFF273941, 0xFF17242B, 0xFF0D1A23);
            LiquidMesh.volume(pose, out, light, -.058F, .034F, .126F, .058F, .05F, .154F,
                    0xFFFFE3A5, 0xFFD99B51, 0xFF7A4832);
        });
        state.ticket.drawAt(poses, collector, light, 0, .053F, -.018F, .221F);
        poses.popPose();
    }

    /// The shoes belong to the previous block's table, not to the destination ramp.
    private static void shuttle(State state, PoseStack poses, SubmitNodeCollector collector) {
        float t = state.throwDistance;
        float h = .082F * Math.clamp(Math.min((t + .04F) * 8, (.70F - t) * 5), 0F, 1F);
        float z = Math.min(.36F, t - .225F);
        int light = state.lightCoords;
        poses.pushPose();
        poses.translate(.5F, state.hubY, .5F);
        poses.rotateDegrees(Axis.YP, -state.pusher.toYRot());
        poses.translate(0, 0, -1);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, out) -> {
            for (int i = -1; i <= 1; i += 2) {
                float x = i * .135F;
                LiquidMesh.volume(pose, out, light, x-.06F,0,z-.09F,x+.06F,h,z,
                        0xFFE59F64,0xFF966046,0xFF543B36);
                LiquidMesh.volume(pose, out, light, x-.043F,h,z-.07F,x+.043F,h+.012F,z-.025F,
                        0xFF92F1CF,0xFF50887B,0xFF315044);
            }
        });
        poses.popPose();
    }

    /// A pair of copper catches rises at the actual full outlet. Backed-up cargo stays on
    /// the slipping rollers. No polling of a remote chest, timer packet or item entity.
    private static void detent(State state, PoseStack poses, SubmitNodeCollector collector) {
        float height = ConveyorMotion.DECK + (state.stopSlope == 0 ? 0 : .5F + state.stopSlope * .405F);
        float top = height + state.stopLift * .165F;
        int light = state.lightCoords;
        var lens = state.brake;
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.rotateDegrees(Axis.YP, -state.stopDirection.toYRot());
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, out) -> {
            for (int i = -1; i <= 1; i += 2) {
                float x = i * .34F;
                LiquidMesh.volume(pose, out, light, x-.075F,height-.05F,.337F,x+.075F,top,.465F,
                        0xff89624b, 0xff61433a, 0xff362e2f);
                LiquidMesh.volume(pose, out, lens.light(light), x-.055F,top,.344F,x+.055F,top+.036F,.451F,
                        lens.top(), lens.side(), lens.shade());
            }
        });
        poses.popPose();
    }
}
