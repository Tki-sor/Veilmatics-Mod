package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.simulation.FittingMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.BarrelBlock;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/// The first two parts are hand recipes. Only the gantry shows a machine:
/// two live stock positions feeding the same five-pocket press plan as the mill.
final class FabricationPreview {
    private FabricationPreview() {}

    static ResearchScene.Layout layout(String name) {
        if (name.equals("assembly_outfeed")) return new ResearchScene.Layout(-54, 25, 2.3F, 3F, 2.35F);
        return name.equals("assembly_gantry") ? new ResearchScene.Layout(-24, 30, 3, 1.76F, 2)
                : new ResearchScene.Layout(-14, 34, 1.13F, .78F, .81F, .04F);
    }

    static void draw(String name, BenchRenderer.Canvas canvas, float tick, DeckIcons icons) {
        if (name.equals("assembly_outfeed")) {
            shipping(canvas,icons,WorkshopMotion.reduced() ? 43 : tick % 62);
        } else if (name.equals("assembly_gantry")) {
            machine(canvas, icons, WorkshopMotion.reduced() ? 22 : tick * .63F % 49);
        } else {
            parts(canvas, icons, name.equals("precision_bearing"), WorkshopMotion.reduced() ? 45 : (tick + 32) % 78);
        }
    }

    /// The two finished pieces separate above the laid-out bill. Keep a
    /// readable cutaway even when the player freezes all automatic movement.
    private static void parts(BenchRenderer.Canvas canvas, DeckIcons icons, boolean bearing, float t) {
        float lift = ease((t - 11) / 16) * ease((78 - t) / 11);
        float spread = ease((t - 20) / 11) * ease((70 - t) / 12);
        var pose = canvas.pose();
        pose.pushPose();
        pose.rotateDegrees(Axis.YP, 180);
        float y = .02F - lift * .30F;
        var center = bearing ? COPPER_STRIP.get() : ETCHED_CRYSTAL.get();
        var lower = bearing ? SHAFT_ITEM.get() : SILICA_PLATE.get();
        var side = bearing ? STEEL_PLATE.get() : COPPER_STRIP.get();
        var output = bearing ? PRECISION_BEARING.get() : CONTROL_CIRCUIT.get();
        show(canvas, icons, center, 0, y, .21F, .34F, 0);
        show(canvas, icons, lower, 0, y, -.21F, .34F, 0);
        for (int sign = -1; sign <= 1; sign += 2) {
            show(canvas, icons, side, sign * .42F, y, bearing ? .21F : -.21F, .34F, 0);
            if (lift > .015F) show(canvas, icons, output, sign * (.23F * lift + .05F * spread),
                    y + .51F * lift, 0, .45F * lift, 44 * lift);
        }
        pose.popPose();
    }

    private static void show(BenchRenderer.Canvas c, DeckIcons icons, Item item,
                             float x, float y, float z, float width, float tilt) {
        var icon = icons.icon(item, Minecraft.getInstance().level);
        if (icon == null) return;
        c.pose().pushPose();
        c.pose().translate(x, y, z);
        CarriedPart.hold(icon, c.pose(), c.out(), LightCoordsUtil.FULL_BRIGHT, width, .14F, tilt);
        c.pose().popPose();
    }

    /// Same three-edge turn/riser as a legal small cell. The last shelf
    /// sits a floor above the die; the shaft really fits through the throat.
    private static void shipping(BenchRenderer.Canvas c, DeckIcons icons, float tick) {
        var beam = KITTING_RAIL.get().defaultBlockState();
        float x=.5F, z=.5F;
        c.block(LOCATOR_TABLE.get().defaultBlockState().setValue(HORIZONTAL_FACING, Direction.EAST),x,-.94,z,1);
        c.block(JIG_TABLE.get().defaultBlockState().setValue(HORIZONTAL_FACING, Direction.EAST),x-1,-.94,z,1);
        c.block(ASSEMBLY_GANTRY.get().defaultBlockState().setValue(HORIZONTAL_FACING,Direction.EAST).setValue(SOUTH,true),x,.06,z,1);
        c.block(beam.setValue(NORTH,true).setValue(UP,true),x,.06,z-1,1);
        c.block(beam.setValue(DOWN,true).setValue(EAST,true),x,1.06,z-1,1);
        boolean away = tick >= 5 && tick < 56;
        c.block(ASSEMBLY_OUTFEED.get().defaultBlockState().setValue(io.github.tki_sor.veilmatics.server.AssemblyOutfeedBlock.AWAY, away).setValue(WEST,true).setValue(DOWN,true),x-1,1.06,z-1,1);
        c.block(WORKS_CRATE.get().defaultBlockState().setValue(BarrelBlock.FACING,Direction.UP),x-1,.06,z-1,1);
        if (!away) return;
        boolean fetch = tick < 30;
        float move = fetch ? Math.max(0, 26-tick) : tick-30;
        float south = Math.clamp(move/7,0F,1F), rise=Math.clamp((move-7)/7,0F,1F);
        float east = Math.clamp((move-14)/7,0F,1F), drop=Math.clamp((move-21)/5,0F,1F);
        c.pose().pushPose();
        c.pose().translate(x-east,.23F+rise,z-south);
        c.pose().rotateDegrees(Axis.YP,180);
        c.pose().scale(.0625F,.0625F,.0625F);
        var state = new AssemblyOutfeedRenderer.State();
        state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        state.lower = fetch ? 0 : drop;
        state.axisX = move >= 14;
        state.riser = move >= 7 && move < 14;
        state.fetching = fetch;
        state.stagedX = -16*east; state.stagedZ = -16*south;
        state.stagedY = -16*rise - 2F*Math.clamp((30-tick)/4,0F,1F);
        state.moving = true;
        state.eye = new SolidView(-150*Math.sin(Math.toRadians(c.yaw())),110,150*Math.cos(Math.toRadians(c.yaw())));
        state.parcel = icons.icon(SHAFT_ITEM.get(),Minecraft.getInstance().level);
        state.upright = CarriedPart.upright(SHAFT_ITEM.get(),state.parcel);
        AssemblyOutfeedRenderer.trolley(state,c.pose(),c.out());
        c.pose().popPose();
    }

    private static final float BED = -.35F;

    private static void machine(BenchRenderer.Canvas c, DeckIcons icons, float t) {
        c.block(ASSEMBLY_GANTRY.get().defaultBlockState().setValue(HORIZONTAL_FACING, Direction.EAST)
                .setValue(SOUTH, true), 0, BED + 1, .5F, 1);
        c.block(KITTING_RAIL.get().defaultBlockState().setValue(NORTH, true).setValue(EAST, true)
                .setValue(WEST, true), 0, BED + 1, -.5F, 1);
        for (int x = -1; x <= 1; x += 2) {
            c.block((x == -1 ? STOCK_GRIP.get() : PREASSEMBLY_HEAD.get()).defaultBlockState().setValue(DOWN, true)
                    .setValue(x == -1 ? EAST : WEST, true), -x, BED + 1, -.5F, 1);
            c.block(WORKS_CRATE.get().defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP),
                    -x, BED, -.5F, 1);
        }
        c.block(LOCATOR_TABLE.get().defaultBlockState().setValue(HORIZONTAL_FACING, Direction.EAST),
                0, BED, .5F, 1);
        c.block(JIG_TABLE.get().defaultBlockState().setValue(HORIZONTAL_FACING, Direction.EAST),
                -1, BED, .5F, 1);
        var locator = state(c, false);
        var die = state(c, true);
        float received = t - 14, stamped = received - 20;
        locator.carriage = ease((t - 4) / 10) * ease((21 - t) / 7);
        locator.arrival = Math.max(0, 4 - t);
        if (t >= 4 && received < 0) locator.pickup = t - 4;
        locator.drive = (received < 0 ? RunLight.WORK : RunLight.IDLE).still();
        if (received >= 0 && received < 7) {
            var dock = FittingMotion.dock(received, 0);
            die.docking = true;
            die.dz = -16 * dock.remaining();
            die.dy = dock.height();
        }
        if (stamped < 0) {
            var bed = received < 0 ? locator : die;
            put(bed, icons, 1, SHAFT_ITEM.get(), Direction.WEST);
            put(bed, icons, 3, IRON_PLATE.get(), Direction.WEST);
            put(bed, icons, 4, PRECISION_BEARING.get(), Direction.EAST);
            put(bed, icons, 5, IRON_PLATE.get(), Direction.WEST);
            put(bed, icons, 7, MACHINE_CASING.get(), Direction.EAST);
        } else {
            var product = MECHANICAL_PRESS_ITEM.get();
            die.finished = icons.icon(product, Minecraft.getInstance().level);
            die.upright = CarriedPart.upright(product, die.finished);
            die.cargoAge = stamped;
            die.open = FittingMotion.Lip.open(stamped);
        }
        die.drive = (received >= 0 && stamped < 6 ? RunLight.WORK : RunLight.IDLE).still();
        die.outlet = (stamped < 0 ? RunLight.OFF : RunLight.FULL).still();
        die.lip = FittingMotion.lip(0, 0, 1);
        die.punchSlot = 7;
        float paid = received >= 0 && stamped < 0 ? Math.clamp(received / 20, .5F, 1F) : 0;
        die.head = FittingMotion.sample(0b010_111_010, paid, paid, stamped / 10, received / 10);
        submit(c, locator, 0);
        submit(c, die, 1);
    }

    private static void put(TransferTrayRenderer.State bed, DeckIcons icons, int i, Item material, Direction branch) {
        bed.icons[i] = icons.icon(material, Minecraft.getInstance().level);
        if (bed.arrival > 0) {
            bed.hints |= 1 << i;
            bed.carriers |= 1 << i;
            bed.paths[i] = (Direction.SOUTH.get3DDataValue() + 1L) << 3 | (branch.get3DDataValue() + 1L);
        } else bed.heights |= 1 << (2 * i);
    }

    private static TransferTrayRenderer.State state(BenchRenderer.Canvas c, boolean jig) {
        var s = new TransferTrayRenderer.State();
        s.blockPos = BlockPos.ZERO;
        s.preview = s.near = true;
        s.jig = jig;
        s.locating = !jig;
        s.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        s.pickup = s.quota = s.fleckAge = -1;
        s.issue = -1;
        s.turn = -Direction.EAST.toYRot();
        double a = Math.toRadians(c.yaw()), b = Math.toRadians(c.pitch());
        double x = 160 * Math.sin(a) * Math.cos(b) - (jig ? 16 : 0);
        double z = -160 * Math.cos(a) * Math.cos(b) + 8;
        double y = 160 * Math.sin(b) - 16 * BED + (jig ? 0 : 2);
        s.eye = new SolidView(-z, y, x);
        s.railEye = new SolidView(x, y, z);
        return s;
    }

    private static void submit(BenchRenderer.Canvas c, TransferTrayRenderer.State state, int x) {
        c.pose().pushPose();
        c.pose().rotateDegrees(Axis.YP, 180);
        c.pose().translate(x - .5F, BED - .5F, -1);
        TransferTrayRenderer.draw(state, c.pose(), c.out());
        c.pose().popPose();
    }

    private static float ease(float x) {
        x = Math.clamp(x, 0F, 1F);
        return x * x * (3 - 2 * x);
    }
}
