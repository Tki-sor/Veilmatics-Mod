package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.CellRackBlock;
import io.github.tki_sor.veilmatics.server.GalleryStepsBlock;
import io.github.tki_sor.veilmatics.server.GalleryTrussBlock;
import io.github.tki_sor.veilmatics.server.PickerArmBlock;
import io.github.tki_sor.veilmatics.server.TransferTrayBlock;
import io.github.tki_sor.veilmatics.server.ServiceDeckBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import io.github.tki_sor.veilmatics.server.SpanMastBlock;
import io.github.tki_sor.veilmatics.server.MoonLensBlock;
import io.github.tki_sor.veilmatics.server.MoonPath;
import io.github.tki_sor.veilmatics.server.RidgeTurbineBlock;
import io.github.tki_sor.veilmatics.server.YardLightBlock;
import io.github.tki_sor.veilmatics.simulation.YardBeam;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gizmos.CircleGizmo;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class WorkshopOverlay {
    private static final GizmoStyle TOWER_GUIDE = GizmoStyle.strokeAndFill(0x98b7d3ee, 1.35f, 0);
    private static final GizmoStyle BARREL_GUIDE = GizmoStyle.strokeAndFill(0x9cdeb988, 1.35f, 0);
    private static final GizmoStyle ASSEMBLER_GUIDE = GizmoStyle.strokeAndFill(0xab9ac2ff, 1.35f, 0);
    private static final AABB UPRIGHT = new AABB(5 / 16.0, 0, 5 / 16.0, 11 / 16.0, 1, 11 / 16.0);
    private static List<WorkshopPlan.Cell> submitted;

    /// A regular placement has no copied port map, so show its facing as
    /// before. A nonnegative mask is authoritative, including no flow mark.
    static final int SHOW_CASING = -1;
    private static final Direction[] FACES = Direction.values();

    private WorkshopOverlay() {}

    // 此时 pick 已结束，原版正在收集本帧 Gizmos。世界坐标由原版减去相机位置后再转 float。
    @SubscribeEvent
    public static void draw(RenderFrameEvent.Pre event) {
        submitted = null;
        CanopyDraft.frame(false);
        RollDraft.frame(false);
        BeltTurnDraft.frame(false);
        EqualizerGuide.begin();
        ModuleOverlay.begin();
        var mc = Minecraft.getInstance();
        var frame = mc.gameRenderer.gameRenderState();
        if (!frame.shouldRenderLevel || mc.isPaused() || mc.gui.hud.isHidden()
                || !CameraController.controlsActive() || !CameraController.projectionReady()) return;
        var module = ModulePlanner.current();
        if (module != null) { ModuleOverlay.draw(module); return; }
        boolean conduit = LoomGhost.draw(mc);
        if (LoomDraft.sketch() != null) {
            if (conduit && CameraController.planning()) submitted = WorkshopPlan.preview();
            return;
        }
        var level = mc.level;
        var target = WorkshopPicking.target();
        if (!conduit && target != null && level.isInWorldBounds(target) && level.getChunkSource().hasChunk(
                SectionPos.blockToSectionCoord(target.getX()), SectionPos.blockToSectionCoord(target.getZ()))) {
            var state = level.getBlockState(target);
            if (device(state)) {
                highlight(target, state);
                SolarSetout.inspect(level, target, state);
            }
            else if (state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) BucketPointer.mark(mc, target);
        }

        var path = WorkshopPlan.preview();
        if(path.size()!=1)PlantPlacementPreview.clear();
        int roof = 0, stands = 0, surveyed = 0;
        var frustum = frame.levelRenderState.cameraRenderState.cullFrustum;
        boolean visible = false;
        Vec3 previous = null;
        int index = 0;
        for (var cell : path) {
            int rgb = switch (cell.status()) {
                case READY -> 0x31ffcd;
                case BLOCKED -> 0xff2751;
                case FAR -> 0xffe24a;
                case MISSING -> 0xff761b;
                case SUPPORT_NEEDED -> 0xd79aff;
                case PENDING -> 0x369fff;
                case BUILT -> 0xadc7dc;
            };
            boolean belt = cell.state().is(ContentRegistry.BELT.get());
            boolean rail = WorkshopPlan.track() != null && RailSketch.accepts(cell.state().getBlock());
            if (belt && cell.status() == WorkshopPlan.Status.READY) rgb = 0x68ffed;
            boolean endpoint = index == 0 || index == path.size() - 1;
            if (frustum.isVisible(new AABB(cell.pos()).expandTowards(0, 0.5, 0))) {
                if (CanopyDraft.active()) { CanopyDraft.tile(cell, rgb); roof++; }
                else if (rail) RailGhost.draw(cell, rgb, endpoint);
                else if (RollDraft.active()) { RollDraft.draw(cell, rgb); stands++; }
                else if (belt) {
                    BeltGhost.draw(path, index, rgb);
                    if (BeltTurnDraft.active()) {
                        var centre = BeltGhost.top(cell);
                        if (frustum.isVisible(new AABB(centre, centre).inflate(.01))) surveyed++;
                    }
                }
                else if(path.size()!=1 || !PlantPlacementPreview.draw(mc,cell) && !WorkshopMotionQuote.draw(mc,cell))
                    ghost(cell.pos(), cell.state(), rgb, endpoint, cell.status() == WorkshopPlan.Status.SUPPORT_NEEDED);
                visible = true;
            }
            if (CanopyDraft.active()) continue;
            Vec3 node = Vec3.atCenterOf(cell.pos()).add(0, 0.78, 0);
            boolean pipe = PipeGhost.shows(cell.state());
            if (!RunwayDraft.active() && !belt && !pipe && !rail && previous != null && !previous.equals(node) && !PlanPlacement.verticalTransport(cell.state().getBlock())
                    && !WorkshopPlan.invalidBelt()) {
                Gizmos.line(previous, node, 0xbb102432, 5).setAlwaysOnTop();
                Gizmos.arrow(previous, node, 0xff000000 | rgb, 2.5f).setAlwaysOnTop();
            }
            if (!RunwayDraft.active() && !belt && !pipe && !rail && endpoint && path.size() > 1) {
                Gizmos.point(node, 0xffffffff, 10).setAlwaysOnTop();
                Gizmos.point(node, 0xff000000 | rgb, 7).setAlwaysOnTop();
            }
            previous = node;
            index++;
        }
        RunwayDraft.draw();
        if (stands == 2) RollDraft.frame(true);
        if (surveyed > 0) BeltTurnDraft.frame(surveyed == path.size());
        if (roof > 0) CanopyDraft.frame(roof == path.size());
        CanopyDraft.draw();
        if (visible && CameraController.planning()) {
            submitted = path;
            if (path.size() == 1 && WorkshopPlan.anchorCount() == 1 && !WorkshopPlan.confirmed()) {
                windMineGuide(mc, path.getFirst());
                var first = path.getFirst();
                if (RidgeTurbineBlock.wide(first.state())) {
                    sailGuide(mc, first.pos(), first.state().getValue(RidgeTurbineBlock.FACING));
                }
                hoistGuide(mc, path.getFirst());
                recoveryGuide(mc, path.getFirst());
                EqualizerGuide.draft(first);
                if (first.status() == WorkshopPlan.Status.READY && first.state().is(ContentRegistry.FREIGHT_DISPATCHER.get()))
                    DispatchSurvey.draw(level, first.pos(), first.state(), false);
                if (first.status() == WorkshopPlan.Status.READY && first.state().is(ContentRegistry.RESTOCK_GAUGE.get()))
                    StockSurvey.draw(level, first.pos(), first.state(), false);
            }
        }
    }

    /// 只画电解槽右侧的共桶、回锭机和成品桶。施工计划仍只有电解槽。
    private static void recoveryGuide(Minecraft mc, WorkshopPlan.Cell cell) {
        if (cell.status() != WorkshopPlan.Status.READY || !cell.state().is(ContentRegistry.ELECTROLYSIS_CELL.get())
                || !mc.player.getMainHandItem().is(ContentRegistry.ELECTROLYSIS_CELL_ITEM.get())
                || !mc.player.getOffhandItem().is(ContentRegistry.ARCANE_ASSEMBLER_ITEM.get())
                || cell.pos().getY() != CameraController.layer()) return;
        var right = cell.state().getValue(BlockStateProperties.HORIZONTAL_FACING).getClockWise();
        var shared = cell.pos().relative(right);
        var assembler = shared.relative(right);
        var output = assembler.relative(right);
        var border = mc.level.getWorldBorder();
        if (!mc.level.isInWorldBounds(cell.pos().below()) || !mc.level.isInWorldBounds(assembler.above())
                || !mc.level.isInWorldBounds(output) || !border.isWithinBounds(cell.pos())
                || !border.isWithinBounds(shared) || !border.isWithinBounds(assembler) || !border.isWithinBounds(output)) return;

        Gizmos.cuboid(shared, BARREL_GUIDE).setAlwaysOnTop();
        Gizmos.cuboid(assembler, ASSEMBLER_GUIDE).setAlwaysOnTop();
        facingArrow(Vec3.atCenterOf(assembler), right, ASSEMBLER_GUIDE.stroke());
        Gizmos.cuboid(output, BARREL_GUIDE).setAlwaysOnTop();
    }

    /// A single placement has a thin swept envelope, not six phantom machines.
    /// It can also be checked with a mine in hand and a foldwing off hand.
    private static void sailGuide(Minecraft mc, BlockPos head, Direction front) {
        var world = mc.level;
        if (world == null || !world.isAreaLoaded(head, 2)) return;
        boolean open = RidgeTurbineBlock.airGap(world, head, front)
                && !RidgeTurbineBlock.overlap(world, head, front);
        Direction side = front.getClockWise();
        int contour = open ? 0xb073e4c8 : 0xe8ff6755;
        Vec3 hub = Vec3.atCenterOf(head).relative(front, -.38);
        Vec3 last = hub.add(0, 1.21, 0);
        for (int step = 1; step <= 24; step++) {
            double phase = step * Math.TAU / 24;
            Vec3 rim = hub.relative(side, 1.21 * Math.sin(phase)).add(0, 1.21 * Math.cos(phase), 0);
            Gizmos.line(last, rim, contour, 2).setAlwaysOnTop();
            if (step % 8 == 0) {
                int foil = step == 24 && open ? 0xfff3b456 : contour;
                Gizmos.line(hub, rim, foil, 3.5f).setAlwaysOnTop();
            }
            last = rim;
        }
        if (open) return;
        for (int i = -1; i <= 1; i += 2) {
            for (int y = -1; y <= 1; y++) {
                var clash = head.relative(side, i).above(y);
                if (!world.isEmptyBlock(clash)) Gizmos.cuboid(clash, GizmoStyle.fill(0x55ff4d46)).setAlwaysOnTop();
            }
        }
    }

    /// 副手风机只打开装配参考。六个空心轮廓不属于施工清单。
    private static void windMineGuide(Minecraft mc, WorkshopPlan.Cell cell) {
        boolean deploy = mc.player.getOffhandItem().is(ContentRegistry.FOLDWING_TURBINE_ITEM.get());
        if (!cell.state().is(ContentRegistry.POWERED_MINE.get())
                || !mc.player.getMainHandItem().is(ContentRegistry.POWERED_MINE_ITEM.get())
                || !deploy && !mc.player.getOffhandItem().is(ContentRegistry.RIDGE_TURBINE_ITEM.get())
                || mc.level.dimension() != Level.OVERWORLD || cell.pos().getY() != CameraController.layer()) return;
        var mine = cell.pos();
        var front = cell.state().getValue(BlockStateProperties.HORIZONTAL_FACING);
        var wind = mine.relative(front.getOpposite());
        var barrel = mine.relative(front);
        var border = mc.level.getWorldBorder();
        if (!mc.level.isInWorldBounds(mine.below(3)) || !mc.level.isInWorldBounds(wind.above())
                || !mc.level.isInWorldBounds(barrel) || !border.isWithinBounds(mine)
                || !border.isWithinBounds(wind) || !border.isWithinBounds(barrel)) return;

        Gizmos.cuboid(wind, TOWER_GUIDE).setAlwaysOnTop();
        if (deploy) sailGuide(mc, wind, front);
        Gizmos.cuboid(barrel, BARREL_GUIDE).setAlwaysOnTop();
        var top = Vec3.atCenterOf(wind).add(0, 0.52, 0);
        Gizmos.arrow(top.relative(front, -0.28), top.relative(front, 0.38), TOWER_GUIDE.stroke(), 2).setAlwaysOnTop();
        for (int depth = 1; depth <= 2; depth++) {
            Gizmos.cuboid(UPRIGHT.move(mine.below(depth)), TOWER_GUIDE).setAlwaysOnTop();
            Gizmos.cuboid(UPRIGHT.move(wind.below(depth)), TOWER_GUIDE).setAlwaysOnTop();
        }
    }

    // 在原版完成绘制后才允许确认，不能把排队中的图元或已被替换的快照当成已显示。
    @SubscribeEvent
    public static void afterFrame(RenderFrameEvent.Post event) {
        ModuleOverlay.finish();
        if (submitted != null && submitted == WorkshopPlan.preview()) WorkshopPlan.markShown();
        submitted = null;
    }

    private static boolean device(BlockState state) {
        return Veilmatics.MOD_ID.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace());
    }

    private static void highlight(BlockPos pos, BlockState state) {
        if (RainGuide.draw(pos, state)) return;
        EqualizerGuide.inspect(pos, state);
        var shape = state.getShape(EmptyBlockGetter.INSTANCE, pos);
        var fill = GizmoStyle.fill(0x30ffbf33);
        shape.forAllBoxes((x, y, z, u, v, w) ->
                Gizmos.cuboid(new AABB(x, y, z, u, v, w).move(pos).inflate(0.003), fill).setAlwaysOnTop());
        Vec3 origin = Vec3.atLowerCornerOf(pos);
        shape.forAllEdges((x, y, z, u, v, w) -> {
            Vec3 from = origin.add(x, y, z);
            Vec3 to = origin.add(u, v, w);
            Gizmos.line(from, to, 0x65ff9200, 7).setAlwaysOnTop();
            Gizmos.line(from, to, 0xffffbf33, 3.2f).setAlwaysOnTop();
        });
        if (PlanPlacement.transport(state) || state.is(ContentRegistry.SLUICE.get())) {
            var mc = Minecraft.getInstance();
            var stack = mc.player.getMainHandItem();
            if (state.is(ContentRegistry.BELT.get()) && !state.getValue(TransportBlock.OCCUPIED)
                    && stack.is(Items.COMPASS) && stack.getComponentsPatch().isEmpty()
                    && !mc.player.isSecondaryUseActive() && !WorkshopMode.combat()
                    && mc.player.isWithinBlockInteractionRange(pos, 0)) {
                // This is a deliberate, single-tile edit, not the route reversal key.
                BeltGhost.reversal(pos, TransportBlock.Belt.reversed(state));
            } else if (!state.is(ContentRegistry.BELT.get()) || CameraController.planning()
                    || pos.equals(WorkshopTarget.blockPosition(mc))
                    || mc.player.getMainHandItem().is(ContentRegistry.POWER_PROBE.get())
                    || mc.player.getOffhandItem().is(ContentRegistry.POWER_PROBE.get())) {
                outputArrow(Vec3.atCenterOf(pos), state, 0xffffbf33);
            }
        } else if (OpticalGuide.part(state)) {
            if (WorkshopPlan.preview().isEmpty()) OpticalGuide.hover(pos, state);
        } else if (state.getBlock() instanceof SpanMastBlock) {
            overhead(pos, state, false);
        } else if (state.getBlock() instanceof YardLightBlock || state.getBlock() instanceof YardLightBlock.Receiver) {
            beamGuide(pos, state, false);
        } else if (PlanPlacement.frontOutputMachine(state)) {
            facingArrow(Vec3.atCenterOf(pos), state.getValue(BlockStateProperties.HORIZONTAL_FACING), 0xffffbf33);
        }
    }

    private static void outputArrow(Vec3 center, BlockState state, int color) {
        var slope = state.getValueOrElse(TransportBlock.SLOPE, Slope.FLAT);
        if (slope != Slope.FLAT) {
            var facing = state.getValue(TransportBlock.FACING);
            double rise = slope == Slope.UP ? 0.4 : -0.4;
            var start = center.relative(facing, -0.4).add(0, 0.53 - rise, 0);
            var tip = center.relative(facing, 0.4).add(0, 0.53 + rise, 0);
            Gizmos.line(start, tip, 0xb0102432, 5).setAlwaysOnTop();
            Gizmos.arrow(start, tip, color, 3).setAlwaysOnTop();
        } else if (state.hasProperty(TransportBlock.FACING)) {
            facingArrow(center.add(0, -0.5, 0), state.getValue(TransportBlock.FACING), color);
        } else {
            verticalArrow(center, TransportBlock.output(state), color);
        }
    }

    static void verticalArrow(Vec3 center, Direction output, int color) {
        var start = center.relative(output, -0.41);
        var tip = center.relative(output, 0.41);
        Gizmos.line(start, tip, 0xb0102432, 5).setAlwaysOnTop();
        Gizmos.arrow(start, tip, color, 3).setAlwaysOnTop();
    }

    // 碰撞阶梯只用于拾取。以两端实际交接高度连接成一张连续带面。
    // 只读预览状态。按模型的 1/16 格尺寸保留主要轮廓，避免每个虚影重建完整模型。
    /// Sketch only a possible single span, not a line of ghosts in the
    /// construction queue. A shaft or a wall cuts the guides off immediately.
    /// The same sight check powers the reflector and the planning ray.
    /// Draw on a prospective part, never across a running yard at rest.
    private static void beamGuide(BlockPos pos, BlockState state, boolean placing) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        Direction face = state.getValue(YardLightBlock.FACING);
        boolean dish = state.getBlock() instanceof YardLightBlock.Receiver;
        int reach = YardLightBlock.reach(level, pos, face, dish);
        Vec3 base = Vec3.atCenterOf(pos).add(0, .085, 0);
        facingArrow(Vec3.atCenterOf(pos), face, reach > 0 ? 0xff77eacc : 0xffffc16c);
        if (!placing && reach <= 0) return;
        int distance = reach == 0 ? YardBeam.REACH : Math.abs(reach);
        int color = reach > 0 ? 0xd070e7c8 : reach < 0 ? 0xaadc815c : 0xbfecc884;
        Vec3 end = base.relative(face, distance);
        Gizmos.line(base.relative(face, .4), end.relative(face, -.32), color, 1.75f);
        if (reach != 0) {
            Gizmos.cuboid(new AABB(end.add(-.3, -.3, -.3), end.add(.3, .3, .3)), GizmoStyle.strokeAndFill(color, 1.4f, 0));
        }
        if (dish) facingArrow(base.relative(face, -.54), face.getOpposite(), 0xffec7054);
    }

    /// Sketch the actual optical route, not a projected power line. Only
    /// the active port is coloured; a closed switch cannot illuminate both.
    private static void moonGuide(BlockPos pos, BlockState state, boolean single) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        var start = Vec3.atCenterOf(pos);
        var side = MoonLensBlock.side(level, pos, state, MoonLensBlock.receiver(level, pos));
        if (!single) {
            facingArrow(start, side, 0xffeac384);
            return;
        }
        var link = MoonLensBlock.look(level, pos, state);
        var route = link.track();
        int ink = link.linked() ? 0xddd7bdff : link.blank() ? 0x99c5b5a0 : 0xddf07d65;
        facingArrow(start, side, ink);
        for (int leg = 0; leg < route.legs(); leg++) {
            var axis = MoonPath.ray(route, leg);
            boolean tip = leg == route.legs()-1;
            double run = tip && link.blank() ? Math.min(2.5, route.span(leg)) : route.span(leg);
            var end = start.relative(axis, run);
            if (end.y >= WorkshopCutaway.ceiling() + 1.0) return;
            var from = start.relative(axis, .32);
            var to = end.relative(axis, -.32);
            if (link.linked()) {
                if (link.indoorEnd()) Gizmos.arrow(from, to, ink, 2);
                else Gizmos.arrow(to, from, ink, 2);
            } else Gizmos.line(from, to, ink, 1.5f);
            start = end;
        }
    }

    private static void overhead(BlockPos pos, BlockState state, boolean building) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        var beam = state.getValue(SpanMastBlock.FACING).getOpposite();
        var tap = SpanMastBlock.tap(state);
        boolean receiver = state.getValue(SpanMastBlock.RECEIVE);
        var core = Vec3.atCenterOf(pos);
        var socket = core.relative(tap, .78);
        int colour = receiver ? 0xff8bead2 : 0xffffbb67;
        Gizmos.arrow(receiver ? core : socket, receiver ? socket : core, colour, 2).setAlwaysOnTop();
        if (!building) return;
        var run = SpanMastBlock.survey(level, pos, state, false);
        double length = run.linked() ? run.length() - .31 : Math.min(run.length() - .48, 2.0);
        var crossarm = core.add(0, beam.getAxis() == Direction.Axis.X ? .39 : .16, 0);
        int ink = run.linked() ? 0xda7af6d2 : run.aligned() ? 0xdaf16b53 : 0x9aceb08a;
        for (int side = -1; side <= 1; side += 2) {
            var pin = crossarm.relative(beam.getClockWise(), side * .266);
            Gizmos.line(pin.relative(beam, .31), pin.relative(beam, length), ink, 1.5f);
        }
    }

    /// A held stack of guides shows its real vertical reach. Do not invent a
    /// completed tower, place anything from the off hand or draw through roofs.
    private static void hoistGuide(Minecraft mc, WorkshopPlan.Cell cell) {
        if (cell.status() != WorkshopPlan.Status.READY || !cell.state().is(ContentRegistry.GRAVITY_WINCH.get())
                || !mc.player.getMainHandItem().is(ContentRegistry.GRAVITY_WINCH_ITEM.get())) return;
        var frames = mc.player.getOffhandItem();
        if (!frames.is(ContentRegistry.WEIGHT_FRAME_ITEM.get())) return;
        int count = Math.min(frames.getCount(), io.github.tki_sor.veilmatics.simulation.GravityRule.LEVELS);
        var foot = cell.pos();
        int shown = 0;
        for (int i = 1; i <= count; i++) {
            var cellPos = foot.above(i);
            if (!WorkshopPicking.loaded(mc.level, cellPos) || !mc.level.getWorldBorder().isWithinBounds(cellPos)
                    || !mc.level.isEmptyBlock(cellPos)) break;
            shown = i;
            Gizmos.cuboid(new AABB(.05,0,.05,.95,.09,.95).move(cellPos), TOWER_GUIDE);
        }
        if (shown == 0) return;
        var corner = Vec3.atLowerCornerOf(foot.above());
        for (int i = 0; i < 4; i++) {
            var start = corner.add((i & 1) == 0 ? .1 : .9, 0, (i & 2) == 0 ? .1 : .9);
            Gizmos.line(start,start.add(0,shown,0),TOWER_GUIDE.stroke(),1.5f);
        }
        Gizmos.cuboid(new AABB(.03,.85,.03,.97,1,.97).move(foot.above(shown)), BARREL_GUIDE);
    }

    /// The outline is the same static voxel profile that picking uses. It
    /// keeps the air under a deck, the gap between stair treads, or a rack
    /// open without tessellating models, reading inventories or updating
    /// blocks in the world. Return the roof height for the direction cue.
    private static double profile(BlockPos pos, BlockState state, GizmoStyle style, boolean through) {
        var outline = state.getShape(EmptyBlockGetter.INSTANCE, pos);
        if (outline.isEmpty() || outline == Shapes.block()) {
            var box = Gizmos.cuboid(pos, style);
            if (through) box.setAlwaysOnTop();
            return 1;
        }
        outline.forAllBoxes((x,y,z,u,v,w) -> {
            var box = Gizmos.cuboid(new AABB(x,y,z,u,v,w).move(pos), style);
            if (through) box.setAlwaysOnTop();
        });
        return outline.max(Direction.Axis.Y);
    }

    static void ghost(BlockPos pos, BlockState state, int rgb, boolean endpoint, boolean supportNeeded) {
        ghost(pos, state, rgb, endpoint, supportNeeded, SHOW_CASING, HydroGhost.NEW_PART);
    }

    static void ghost(BlockPos pos, BlockState state, int rgb, boolean endpoint, boolean supportNeeded,
                      int outlets, int inlet) {
        boolean casing = outlets == SHOW_CASING;
        double height = 1;
        var style = GizmoStyle.strokeAndFill((endpoint || supportNeeded ? 0xff000000 : 0xd8000000) | rgb,
                (endpoint ? 2.7f : 1.45f) + (supportNeeded ? 0.7f : 0), (endpoint ? 0x4c000000 : 0x35000000) | rgb);
        Vec3 center = Vec3.atCenterOf(pos);
        if (HoistGhost.draw(center, state, style)) return;
        if (PipeGhost.shows(state)) PipeGhost.draw(pos, state, style, endpoint, inlet != HydroGhost.NEW_PART);
        else if (state.is(ContentRegistry.WEIGHT_FRAME.get()) || state.is(ContentRegistry.GRAVITY_WINCH.get())) {
            profile(pos, state, style, false);
            if (casing && state.is(ContentRegistry.GRAVITY_WINCH.get()))
                facingArrow(center, state.getValue(BlockStateProperties.HORIZONTAL_FACING), style.stroke());
        } else if (PlanPlacement.transport(state) || state.is(ContentRegistry.POWER_CABLE.get())
                || state.is(ContentRegistry.SHAFT_ELBOW.get())
                || state.is(ContentRegistry.SHAFT_CLUTCH.get())) {
            profile(pos, state, style, true);
            if (PlanPlacement.transport(state) && !WorkshopPlan.invalidBelt()) outputArrow(center, state, style.stroke());
        } else if (OpticalGuide.part(state)) {
            profile(pos, state, style, true);
            if (WorkshopPlan.preview().size() == 1) OpticalGuide.aim(pos, state);
        } else if (SolarSetout.part(state)) {
            height = profile(pos, state, style, false);
            if (WorkshopPlan.preview().size() == 1) SolarSetout.draw(Minecraft.getInstance().level, pos, state);
        } else if (state.is(ContentRegistry.SHAFT_FORK.get())) {
            profile(pos, state, style, false);
            Direction nose = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            facingArrow(center, nose.getClockWise(), style.stroke());
            facingArrow(center, nose.getCounterClockWise(), style.stroke());
        } else if (CellRackBlock.hardware(state)) {
            ExchangeGhost.draw(pos, center, state, style, inlet);
        } else if (state.is(ContentRegistry.PHASE_LENS.get()) || state.is(ContentRegistry.SAMPLE_CAROUSEL.get())
                || state.is(ContentRegistry.SAMPLE_TRACK.get())) {
            profile(pos, state, style, false);
        } else if (state.is(ContentRegistry.DUSK_GLASS.get()) || state.is(ContentRegistry.DEMAND_WATCH.get())
                || state.is(ContentRegistry.MOON_LENS.get())) {
            profile(pos, state, style, false);
            if (state.is(ContentRegistry.MOON_LENS.get())) moonGuide(pos, state, WorkshopPlan.preview().size() == 1);
            else facingArrow(center, state.getValue(BlockStateProperties.HORIZONTAL_FACING), style.stroke());
        } else if (state.getBlock() instanceof SpanMastBlock) {
            profile(pos, state, style, true);
            overhead(pos, state, WorkshopPlan.preview().size() == 1);
        } else if (state.getBlock() instanceof YardLightBlock || state.getBlock() instanceof YardLightBlock.Receiver) {
            profile(pos, state, style, false);
            beamGuide(pos, state, WorkshopPlan.preview().size() == 1);
        } else if (CircuitGhost.shows(state)) {
            height = CircuitGhost.draw(center, state, style, inlet);
            outlets = CircuitGhost.outputs(state, outlets);
        } else if (RackGhost.shows(state)) {
            height = RackGhost.draw(center, state, style, inlet, outlets);
            if (casing) outlets = RackGhost.standard(state);
        } else if (state.getBlock() instanceof PickerArmBlock || state.getBlock() instanceof TransferTrayBlock) {
            height = BenchGhost.draw(center, state, style);
            if (casing && !state.is(ContentRegistry.TRANSFER_TRAY.get()))
                nose(center.add(0,height-1,0), state.getValue(BlockStateProperties.HORIZONTAL_FACING), style.stroke());
        } else if (HydroGhost.shows(state)) {
            outlets = HydroGhost.draw(center, state, style, outlets, inlet);
        } else if (state.getBlock() instanceof GalleryStepsBlock || state.getBlock() instanceof ServiceDeckBlock) {
            GalleryGhost.floor(pos, state, style);
        } else if (state.getBlock() instanceof GalleryTrussBlock) {
            GalleryGhost.truss(center, state, style);
        } else if (state.is(ContentRegistry.STEAM_GENERATOR.get())) {
            generator(center, state.getValue(BlockStateProperties.HORIZONTAL_FACING), style, casing);
        } else if (state.is(ContentRegistry.ELECTROLYSIS_CELL.get())) {
            bath(center, state.getValue(BlockStateProperties.HORIZONTAL_FACING), style, casing);
        } else if (state.is(ContentRegistry.MECHANICAL_PRESS.get())) {
            press(center, state.getValue(BlockStateProperties.HORIZONTAL_FACING), style, casing);
        } else if (state.is(ContentRegistry.ELECTRIC_MOTOR.get())) {
            motor(center, state.getValue(BlockStateProperties.HORIZONTAL_FACING), style);
        } else if (state.is(ContentRegistry.MOON_INFUSER.get()) || state.is(ContentRegistry.SLUICE.get())) {
            boolean sluice = state.is(ContentRegistry.SLUICE.get());
            Gizmos.cuboid(new AABB(center.add(-0.43, -0.5, -0.43), center.add(0.43, 0.05, 0.43)), style)
                    .setAlwaysOnTop();
            Gizmos.cuboid(new AABB(center.add(-0.5, 0.05, -0.5), center.add(0.5, 0.19, 0.5)), style)
                    .setAlwaysOnTop();
            if (sluice) {
                outputArrow(center, state, style.stroke());
            } else {
                for (int x : new int[]{-1, 1}) {
                    for (int z : new int[]{-1, 1}) {
                        Vec3 corner = center.add(x * 0.405, 0.19, z * 0.405);
                        Gizmos.cuboid(new AABB(corner.add(-0.09, 0, -0.09), corner.add(0.09, 0.25, 0.09)), style)
                                .setAlwaysOnTop();
                    }
                }
                if (casing) facingArrow(center, state.getValue(BlockStateProperties.HORIZONTAL_FACING), style.stroke());
            }
        } else if (state.is(ContentRegistry.SHAFT.get()) || state.is(ContentRegistry.WATER_WHEEL.get())) {
            var axis = state.getValue(BlockStateProperties.AXIS);
            var direction = axis.getPositive();
            Vec3 start = center.relative(direction, -0.5);
            Vec3 end = center.relative(direction, 0.5);
            var shaft = new AABB(start, end).inflate(2 / 16.0);
            Gizmos.cuboid(shaft.intersect(new AABB(pos)), style).setAlwaysOnTop();
            if (state.is(ContentRegistry.WATER_WHEEL.get())) {
                wheel(center, axis, style);
            } else {
                for (int sign = -1; sign <= 1; sign += 2) {
                    Vec3 collar = center.relative(direction, sign * 6.0 / 16);
                    Vec3 corner = collar.relative(direction, -0.1875);
                    Gizmos.rect(corner.add(-0.1875, -0.1875, -0.1875),
                            corner.add(0.1875, 0.1875, 0.1875), direction, style).setAlwaysOnTop();
                }
            }
        } else {
            height = profile(pos, state, style, true);
            if (casing) {
                var facing = state.getValueOrElse(BlockStateProperties.HORIZONTAL_FACING, null);
                if (facing == null) facing = state.getValueOrElse(BlockStateProperties.FACING, null);
                if (state.is(Blocks.CRAFTER) && state.hasProperty(BlockStateProperties.ORIENTATION))
                    facing = state.getValue(BlockStateProperties.ORIENTATION).front();
                if (facing == null) return;
                if (facing.getAxis().isHorizontal()) facingArrow(center.add(0, height-1, 0), facing, style.stroke());
                else verticalArrow(center, facing, style.stroke());
            }
        }
        if (outlets > 0) {
            for (var side : FACES) {
                if ((outlets & (1 << side.ordinal())) == 0) continue;
                if (side.getAxis().isHorizontal()) nose(center.add(0, height-1, 0), side, style.stroke());
                else verticalArrow(center, side, style.stroke());
            }
        }
    }

    private static void wheel(Vec3 center, Direction.Axis axis, GizmoStyle style) {
        var plane = switch (axis) {
            case X -> CircleGizmo.Plane.YZ;
            case Y -> CircleGizmo.Plane.XZ;
            case Z -> CircleGizmo.Plane.XY;
        };
        Gizmos.circle(center, 0.5f, plane, style).setAlwaysOnTop();
        // 交叉辐条和桨板宽度让侧视的轮缘仍可辨认。
        var axle = axis.getPositive();
        for (var spoke : Direction.Axis.values()) {
            if (spoke == axis) continue;
            var radial = spoke.getPositive();
            Vec3 a = center.relative(radial, -0.5);
            Vec3 b = center.relative(radial, 0.5);
            Gizmos.line(a, b, style.stroke(), style.strokeWidth()).setAlwaysOnTop();
            Gizmos.line(a.relative(axle, -0.1875), a.relative(axle, 0.1875), style.stroke(), 3).setAlwaysOnTop();
            Gizmos.line(b.relative(axle, -0.1875), b.relative(axle, 0.1875), style.stroke(), 3).setAlwaysOnTop();
        }
    }

    /// Reuse the north-facing model's 16 px coordinates. A few large parts
    /// are legible in a translucent preview; tracing every bolt isn't.
    static void part(Vec3 center, Direction facing, GizmoStyle style,
                             double x0, double y0, double z0, double x1, double y1, double z1) {
        var right = facing.getClockWise();
        var a = center.relative(right, (x0-8)/16).relative(facing, (8-z0)/16).add(0,(y0-8)/16,0);
        var b = center.relative(right, (x1-8)/16).relative(facing, (8-z1)/16).add(0,(y1-8)/16,0);
        Gizmos.cuboid(new AABB(a,b), style).setAlwaysOnTop();
    }

    private static void motor(Vec3 center, Direction facing, GizmoStyle style) {
        part(center,facing,style, 0,0,2, 5,2,16);
        part(center,facing,style, 11,0,2, 16,2,16);
        part(center,facing,style, 2,2,4, 14,13,15);
        part(center,facing,style, 3,4,2, 13,12,4);
        part(center,facing,style, 5,5,0, 11,11,2);
        facingArrow(center, facing, style.stroke());
    }

    private static void press(Vec3 center, Direction facing, GizmoStyle style, boolean casing) {
        part(center,facing,style, 0,0,0, 16,3,16);
        part(center,facing,style, 1,3,5, 3.75,12.25,11);
        part(center,facing,style, 12.25,3,5, 15,12.25,11);
        part(center,facing,style, .48,12.25,4.18, 15.52,15.9,5.98);
        part(center,facing,style, .48,12.25,10.02, 15.52,15.9,11.82);
        part(center,facing,style, 6.09,12.37,6.09, 9.91,15.64,9.91);
        if (casing) nose(center, facing, style.stroke());
    }

    private static void bath(Vec3 center, Direction facing, GizmoStyle style, boolean casing) {
        part(center,facing,style, 0,0,0, 16,2.6,16);
        part(center,facing,style, 1,2.6,1, 15,10.3,11);
        part(center,facing,style, .75,2.6,11.47, 15.25,13,14.51);
        // Two independent shoes leave the sight line into the bath open.
        for (int axis = 4; axis <= 12; axis += 8) {
            part(center,facing,style, axis-1.18,12.17,7.05, axis+1.18,15.81,12.41);
            part(center,facing,style, axis-1.64,13.28,2.54, axis+1.64,15.29,7.05);
        }
        if (casing) nose(center, facing, style.stroke());
    }

    private static void generator(Vec3 center, Direction facing, GizmoStyle style, boolean casing) {
        part(center,facing,style, 0,0,0, 16,4,16);
        part(center,facing,style, .66,4,3.5, 7.34,10.66,12.5);
        part(center,facing,style, 8.28,4,3.06, 15.72,12.72,12.94);
        part(center,facing,style, 11.04,12.72,5.29, 12.96,14.04,7.21);
        part(center,facing,style, 11.04,14.04,5.29, 12.96,15.96,10.54);
        part(center,facing,style, 3.04,14.04,8.62, 11.04,15.96,10.54);
        part(center,facing,style, 3.04,10.66,8.62, 4.96,14.04,10.54);
        if (casing) nose(center, facing, style.stroke());
    }

    /// Keep the direction cue on the front lip rather than across a moving
    /// press head, an open bath or the elbow between the turbine and boiler.
    private static void nose(Vec3 center, Direction facing, int color) {
        facingArrow(center, facing, color, .17, .44);
    }

    static void facingArrow(Vec3 center, Direction facing, int color) {
        facingArrow(center, facing, color, -.27, .39);
    }

    private static void facingArrow(Vec3 center, Direction facing, int color, double tail, double nose) {
        Vec3 top = center.add(0, 0.52, 0);
        Vec3 start = top.relative(facing, tail);
        Vec3 tip = top.relative(facing, nose);
        Gizmos.line(start, tip, 0xb0102432, 5).setAlwaysOnTop();
        Gizmos.arrow(start, tip, color, 3).setAlwaysOnTop();
    }
}
