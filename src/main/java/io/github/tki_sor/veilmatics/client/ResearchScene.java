package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.server.BlastSectionBlock;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock;
import io.github.tki_sor.veilmatics.server.FinBankBlock;
import io.github.tki_sor.veilmatics.server.HoistFrameBlock;
import io.github.tki_sor.veilmatics.server.HydroHoistBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import io.github.tki_sor.veilmatics.simulation.HotBlast;
import io.github.tki_sor.veilmatics.simulation.HydraulicLift;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

import static net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION;

/// The workshop camera looks north into a model. Positions here use normal world
/// axes; only the handoff to the workbench changes the sign of X and Z.
final class ResearchScene {
    record Layout(float yaw, float pitch, float width, float height, float depth, float lift) {
        Layout(float yaw, float pitch, float width, float height, float depth) {
            this(yaw, pitch, width, height, depth, 0);
        }

        /// Keep the same magnification while orbiting until a long girder or
        /// conveyor would leave the frame. Explicit wheel zoom still wins.
        float fit(int w, int h, float heading, float elevation) {
            double home = .92 * span(w, h, yaw, pitch);
            if (heading == yaw && elevation == pitch) return (float) home;
            return (float) Math.min(home, .965 * span(w, h, heading, elevation));
        }

        private double span(int w, int h, float heading, float elevation) {
            double a = Math.toRadians(heading), b = Math.toRadians(Math.abs(elevation));
            double cos = Math.abs(Math.cos(a)), sin = Math.abs(Math.sin(a));
            double across = width * cos + depth * sin;
            double tall = height * Math.cos(b) + (depth * cos + width * sin) * Math.sin(b);
            return Math.min(w / across, h / tall);
        }
    }

    private final ItemStack icon, item;
    private final String name;
    private final Layout layout;
    private final AnalyzerPreview analyzer;
    private final DeckIcons icons = new DeckIcons(Minecraft.getInstance().getItemModelResolver());
    private final CellTray tray = new CellTray(icons);
    private final AssemblyLoad assembling = new AssemblyLoad(icons);

    ResearchScene(String techId, ItemStack stack, boolean explicit) {
        icon = stack.copy();
        item = explicit ? icon : specimen(techId, icon);
        var key = BuiltInRegistries.ITEM.getKey(item.getItem());
        name = key.getNamespace().equals(Veilmatics.MOD_ID) ? key.getPath() : key.toString();
        analyzer = name.equals("industrial_analyzer") ? new AnalyzerPreview(icons) : null;
        layout = switch (name) {
            case "precision_bearing", "control_circuit", "assembly_gantry" -> FabricationPreview.layout(name);
            case "splitter" -> new Layout(16, 51, 2.55f, .62f, 2.55f, .25f);
            case "bridge_crane" -> new Layout(-18, 18, 4, 3, 1, .025f);
            case "ropeway_station" -> new Layout(13, 24, 5, 2, 1, .05f);
            case "freight_hub" -> new Layout(-25, 42, 3, .62f, 3, -.18f);
            case "electrolysis_cell" -> new Layout(-28, 42, 1, .94f, 1, .125f);
            case "impulse_turbine" -> new Layout(-53, 26, 1, 1, 2, .08f);
            case "steam_generator" -> new Layout(42, 25, 1, 1, 1);
            case "electric_motor", "mechanical_press" -> new Layout(-24, 24, 3, 1, 1, .045f);
            case "ore_crusher" -> new Layout(-34, 30, 1, 1, 1, .08f);
            case "powered_mine" -> new Layout(-28, 28, 1, 1, 1, .09f);
            case "moon_resonator" -> new Layout(-16, 38, 3, 1, 1, .05f);
            case "roll_stand" -> new Layout(66, 27, 1, 1.69f, 3);
            case "hydro_hoist" -> new Layout(-28, 23, 3, 2, 1);
            case "exhaust_turbine" -> new Layout(21, 25, 3, 2, 1, .12f);
            case "industrial_analyzer" -> new Layout(-16, 29, 6, 2, 1, .09f);
            case "blast_foundry" -> new Layout(-31, 19, 1, 2, 1);
            case "crystal_retort" -> new Layout(24, 28, 2, 1, 2, .10f);
            default -> new Layout(-34, 30, 1, 1, 1);
        };
    }

    /// Use the catalog's display model independently of the map icon and unlock
    /// order. A removed optional model must never make a technology unreadable.
    static ItemStack specimen(String techId, ItemStack icon) {
        var tech = TechTree.find(techId);
        if (tech == null) return icon;
        var ref = tech.preview();
        var id = Identifier.tryParse(ref.contains(":") ? ref : Veilmatics.MOD_ID + ":" + ref);
        if (id == null || id.equals(BuiltInRegistries.ITEM.getKey(icon.getItem()))) return icon;
        var candidate = BuiltInRegistries.ITEM.getValue(id);
        var shown = candidate == null ? ItemStack.EMPTY : candidate.getDefaultInstance();
        return shown.isEmpty() ? icon : shown;
    }

    boolean displays(ItemStack other) { return ItemStack.isSameItemSameComponents(icon, other); }
    boolean presents(ItemStack other) { return ItemStack.isSameItemSameComponents(item, other); }
    Layout layout() { return layout; }

    /// Open on an identifiable operation, including when motion is disabled:
    /// an ore bucket between decks, for example, rather than behind its station.
    float keyframe() {
        return switch (name) {
            case "bridge_crane", "ropeway_station", "roll_stand", "powered_mine" -> 24;
            case "freight_hub", "electrolysis_cell" -> 17;
            case "industrial_analyzer" -> 5;
            case "electric_motor", "mechanical_press", "hydro_hoist" -> 32;
            case "crystal_retort", "power_accumulator" -> 54;
            case "moon_resonator" -> 8;
            default -> 0;
        };
    }

    void draw(BenchRenderer.Canvas canvas, float tick) {
        var pose = canvas.pose();
        pose.pushPose();
        pose.translate(0, layout.lift(), 0);
        render(canvas, tick);
        pose.popPose();
    }

    private void render(BenchRenderer.Canvas canvas, float tick) {
        if (analyzer != null) {
            analyzer.draw(canvas, tick);
            return;
        }
        switch (name) {
            case "precision_bearing", "control_circuit", "assembly_gantry" -> {
                FabricationPreview.draw(name, canvas, tick, icons);
                return;
            }
        }
        if (!(item.getItem() instanceof BlockItem block)) {
            var icon = icons.parcel(item, Minecraft.getInstance().level);
            if (icon == null) return;
            canvas.pose().pushPose();
            canvas.pose().rotateDegrees(Axis.YP, 180);
            CarriedPart.hold(icon, canvas.pose(), canvas.out(), LightCoordsUtil.FULL_BRIGHT, 1, .7f, 65);
            canvas.pose().popPose();
            return;
        }
        var state = block.getBlock().defaultBlockState();
        switch (name) {
            case "splitter" -> new FreightPreview(canvas, icons).splitter(tick);
            case "bridge_crane" -> new FreightPreview(canvas, icons).crane(tick);
            case "ropeway_station" -> new FreightPreview(canvas, icons).crossing(tick);
            case "freight_hub" -> new FreightPreview(canvas, icons).junction(tick);
            case "electric_motor", "mechanical_press" -> DrivePreview.coupling(canvas, tick, icons);
            case "power_accumulator" -> DrivePreview.power(canvas, tick);
            case "roll_stand", "powered_mine", "moon_resonator" -> DrivePreview.shaft(canvas, name, tick, icons);
            case "hydro_hoist" -> {
                canvas.block(ContentRegistry.HOIST_FRAME.get().defaultBlockState(), 0, .5, 0, 1);
                for (var tray : TRAYS) {
                    var side = tray.getX() > 0 ? Direction.EAST : Direction.WEST;
                    var frame = ContentRegistry.RETURN_TRAY.get().defaultBlockState()
                            .setValue(HoistFrameBlock.Tray.FACING, side);
                    canvas.block(frame, -tray.getX(), .5, 0, 1);
                }
                machine(canvas, state, 0, -.5f, 0, tick);
            }
            case "impulse_turbine" -> {
                machine(canvas, ContentRegistry.STEAM_GENERATOR.get().defaultBlockState(), 0, 0, .5f, tick);
                machine(canvas, state, 0, 0, -.5f, tick);
            }
            case "exhaust_turbine" -> {
                var turbine = ContentRegistry.IMPULSE_TURBINE.get().defaultBlockState();
                machine(canvas, turbine, -1, -.5f, 0, tick);
                machine(canvas, turbine, 1, -.5f, 0, tick);
                canvas.block(ContentRegistry.FIN_BANK.get().defaultBlockState().setValue(FinBankBlock.DRAFT, 2), 0, .5, 0, 1);
                machine(canvas, state, 0, -.5f, 0, tick);
            }
            case "blast_foundry" -> {
                var section = ContentRegistry.BLAST_SECTION.get().defaultBlockState()
                        .setValue(BlastSectionBlock.COURSE, 1).setValue(BlastSectionBlock.CROWN, true);
                canvas.block(section, 0, .5, 0, 1);
                machine(canvas, state, 0, -.5f, 0, tick);
            }
            case "crystal_retort" -> {
                for (var pos : GARDEN) {
                    var bed = ContentRegistry.CRYSTAL_BED.get().defaultBlockState();
                    for (var join : PROPERTY_BY_DIRECTION.entrySet()) {
                        var adjacent = pos.relative(join.getKey());
                        bed = bed.setValue(join.getValue(), adjacent.equals(BlockPos.ZERO) || GARDEN.contains(adjacent));
                    }
                    canvas.block(bed, .5f - pos.getX(), 0, .5f - pos.getZ(), 1);
                }
                machine(canvas, state, -.5f, 0, -.5f, tick);
            }
            default -> machine(canvas, state, 0, 0, 0, tick);
        }
    }

    private static final List<BlockPos> TRAYS = List.of(BlockPos.ZERO.above().east(), BlockPos.ZERO.above().west());
    private static final HydraulicLift LIFT = new HydraulicLift(1, TRAYS.size());
    private static final List<BlockPos> GARDEN = List.of(BlockPos.ZERO.east(), BlockPos.ZERO.south(), BlockPos.ZERO.east().south());

    private void machine(BenchRenderer.Canvas canvas, BlockState state, float x, float y, float z, float tick) {
        canvas.block(state, -x, y, -z, 1);
        var poses = canvas.pose();
        poses.pushPose();
        poses.rotateDegrees(Axis.YP, 180);
        poses.translate(x - .5f, y - .5f, z - .5f);
        var camera = observer(canvas);
        vessel(canvas, state, poses, camera, tick);
        poses.popPose();
    }

    static CameraRenderState observer(BenchRenderer.Canvas canvas) {
        var camera = new CameraRenderState();
        double a = Math.toRadians(canvas.yaw()), b = Math.toRadians(canvas.pitch());
        double horizontal = 10 * Math.cos(b);
        camera.pos = new Vec3(.5 + horizontal * Math.sin(a), .5 + 10 * Math.sin(b), .5 - horizontal * Math.cos(a));
        return camera;
    }

    private void vessel(BenchRenderer.Canvas canvas, BlockState state, PoseStack poses, CameraRenderState camera, float tick) {
        var s = new VesselRenderer.State();
        s.blockPos = BlockPos.ZERO;
        s.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        s.outlets = CellMotion.Port.DEFAULT;
        s.mode = ProcessBuffer.RUNNING;
        s.recipe = 1;
        s.active = true;
        s.pilot = s.cellLens = RunLight.WORK.still();
        s.level = .72f;
        s.phase = tick % 40 / 40;
        s.time = tick % 10;
        s.ejecting = s.phase >= .75f;
        s.shaftAngle = tick * .21f;
        var out = canvas.out();
        String machine = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        switch (machine) {
            case "hydro_hoist" -> {
                s.towerLinks = LIFT.tiers();
                s.crownLight = s.lightCoords;
                s.beds = TRAYS;
                s.phase = tick % 64 / 64;
                s.ejecting = s.phase >= .86f;
                s.recipe = LIFT.pack() << 3 | HydroHoistBlock.IRON;
                HoistWorks.submit(s, poses, out, camera);
            }
            case "electrolysis_cell" -> {
                s.effervescent = !WorkshopMotion.reduced();
                s.cargo = tray.pose(s, (ElectricWorkshopBlock) state.getBlock(), Minecraft.getInstance().level, true);
                ElectrolysisWorks.submit(s, poses, out, camera);
            }
            case "arcane_assembler" -> {
                s.cassette = assembling.pose(s, (ElectricWorkshopBlock) state.getBlock(), Minecraft.getInstance().level, true);
                AssemblyWorks.submit(s, poses, out, camera);
            }
            case "steam_generator" -> {
                s.firing = s.flicker = 1;
                s.vent = !WorkshopMotion.reduced();
                s.time = tick;
                BoilerWorks.submit(s, poses, out, camera);
            }
            case "ore_crusher" -> {
                s.ejecting = tick % 20 >= 10;
                CrusherWorks.submit(s, poses, out, camera);
            }
            case "blast_foundry" -> {
                s.recipe = new HotBlast(1, false).pack(4, HotBlast.IRON, s.ejecting, false);
                s.blastCourses = 1;
                s.crownLight = s.lightCoords;
                BlastWorks.submit(s, poses, out, camera);
            }
            case "crystal_retort" -> {
                s.recipe = GARDEN.size() << 3;
                s.beds = GARDEN;
                s.phase = tick % 80 / 80;
                s.ejecting = s.phase >= .875f;
                RetortWorks.submit(s, poses, out, camera);
            }
            case "impulse_turbine", "exhaust_turbine" -> {
                s.kind = machine.equals("exhaust_turbine") ? VesselRenderer.State.EXHAUST : VesselRenderer.State.THROTTLE;
                ImpulseWorks.submit(s, poses, out, camera);
            }
        }
    }
}
