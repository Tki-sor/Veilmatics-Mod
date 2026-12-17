package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer.Canvas;
import io.github.tki_sor.veilmatics.server.CellDockBlock;
import io.github.tki_sor.veilmatics.server.CellDockEntity;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.simulation.BeltTransfer;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import io.github.tki_sor.veilmatics.simulation.PhaseWheel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

/// One full cell takes the straight lane while one empty cell comes
/// back around the controller. Each rack keeps its other two cells.
/// Nothing in this exhibit charges or discharges a battery.
final class DockPreview {
    private static final int STEP = BeltTransfer.STANDARD_TICKS;
    private static final int CLAMP = CellDockEntity.STROKE;
    private static final int LIGHT = LightCoordsUtil.FULL_BRIGHT;
    private static final int SEAT = 0;

    private DockPreview() {}

    static void draw(Canvas c, DeckIcons icons, float tick) {
        float t = tick % (3 * STEP + 4 * CLAMP) - CLAMP;
        var eye = ResearchScene.observer(c).pos;
        end(c, icons, t, eye, -1, 3 * STEP);
        end(c, icons, t, eye, 1, STEP);
        belt(c, icons, 0, 0, WEST, EAST, t, true, true);
        belt(c, icons, 1, -1, SOUTH, WEST, t, true, false);
        belt(c, icons, 0, -1, EAST, WEST, t - STEP, false, false);
        belt(c, icons, -1, -1, EAST, SOUTH, t - 2 * STEP, false, true);
    }

    private static void start(Canvas c, int x, int z) {
        c.pose().pushPose();
        c.pose().rotateDegrees(Axis.YP, 180);
        c.pose().translate(x - .5f, -.5f, z - .5f);
    }

    private static void end(Canvas c, DeckIcons icons, float t, Vec3 eye, int x, int arrival) {
        boolean full = x < 0;
        float receive = t - arrival;
        float deposit = receive - CLAMP;
        c.block(CELL_RACK.get().defaultBlockState(), -x, 0, -1, 1);
        var s = new CellRackRenderer.State();
        s.lightCoords = LIGHT;
        s.close = true;
        s.eye = new SolidView((eye.x - x - .5)*16, eye.y*16, (eye.z - 1.5)*16);
        int fixed = full ? 0x0C : 0xCC;
        s.previous = fixed;
        s.seats = t < 0 ? PhaseWheel.place(fixed, SEAT, full)
                : deposit < 0 ? fixed : PhaseWheel.place(fixed, SEAT, !full);
        s.stroke = deposit < 0 ? 1 : Math.min(1, deposit / CLAMP);
        if (s.stroke < 1) CellRackRenderer.stow(s, NORTH, SEAT, false);
        start(c, x, 1);
        CellRackRenderer.draw(s, c.pose(), c.out());
        c.pose().popPose();

        c.block(CELL_DOCK.get().defaultBlockState().setValue(CellDockBlock.EXPORT_FULL, full), -x, 0, 0, 1);
        var stage = t >= 0 && t < CLAMP ? CellDockEntity.State.SHIPPING
                : receive >= 0 && deposit < 0 ? CellDockEntity.State.ACCEPTING
                : deposit >= 0 && deposit < CLAMP ? CellDockEntity.State.STORING : CellDockEntity.State.IDLE;
        if (!stage.working()) return;
        var dock = new CellDockRenderer.State();
        dock.lightCoords = LIGHT;
        dock.lamp = RunLight.WORK.still();
        dock.near = true;
        boolean loaded = stage == CellDockEntity.State.ACCEPTING;
        if (loaded) {
            dock.kind = full ? MOON_CELL.get() : CHARGED_MOON_CELL.get();
            dock.load = icons.icon(dock.kind, Minecraft.getInstance().level);
        }
        float age = stage.ships() ? t : loaded ? receive : deposit;
        CellDockRenderer.pose(dock, stage, full ? NORTH : WEST, loaded, age / CLAMP);
        start(c, x, 0);
        CellDockRenderer.draw(dock, c.pose(), c.out(), eye.x - x - .5, eye.y, eye.z - .5);
        c.pose().popPose();
    }

    private static void belt(Canvas c, DeckIcons icons, int x, int z, Direction in, Direction out,
                             float age, boolean first, boolean last) {
        var state = BELT.get().defaultBlockState().setValue(TransportBlock.FACING, out);
        c.belt(state, out, in, -x, 0, -z);
        if (age < 0 || age >= STEP) return;
        var item = z == 0 ? CHARGED_MOON_CELL.get() : MOON_CELL.get();
        var icon = icons.icon(item, Minecraft.getInstance().level);
        if (icon == null) return;
        var box = icon.getModelBoundingBox();
        boolean upright = CarriedPart.upright(item, box);
        float w = (float) box.getXsize(), h = (float) box.getYsize(), d = (float) box.getZsize();
        boolean flat = upright || ConveyorMotion.laidFlat(w, h, d);
        float length = flat ? d : h, span = Math.max(w, length);
        float scale = TransportRenderer.cargoScale(span);
        float radius = length * scale / 2;
        float t = first ? ConveyorMotion.discharge(age / STEP, false) : age / STEP;
        var p = new TransportRenderer.State();
        p.y = ConveyorMotion.DECK + .008f;
        if (t < 0) {
            p.bearing = Mth.wrapDegrees(-in.getOpposite().toYRot()) * (1 + 2 * t);
            p.x = in.getStepX() * (.5F - t);
            p.z = in.getStepZ() * (.5F - t);
            CellRackRenderer.release(p, SOUTH, SEAT, t);
        } else if (in.getAxis() != out.getAxis()) {
            t = ConveyorMotion.turn(t);
            if (last && t >= .5F) t = ConveyorMotion.squareUp(t);
            float a = ConveyorMotion.cornerOffset(t);
            float b = ConveyorMotion.cornerOffset(1 - t);
            if (last && t >= .5F) b = ConveyorMotion.dockOffset(a, b, radius);
            p.x = in.getStepX() * a + out.getStepX() * b;
            p.z = in.getStepZ() * a + out.getStepZ() * b;
            p.bearing = BeltContact.bearing(in, out, t, true, false);
        } else {
            if (last && t >= .5F) t = ConveyorMotion.coast(t, ConveyorMotion.terminal(radius));
            p.x = out.getStepX() * (t - .5F);
            p.z = out.getStepZ() * (t - .5F);
            p.bearing = -out.toYRot();
        }
        start(c, x, z);
        c.pose().translate(.5F + p.x, p.y, .5F + p.z);
        c.pose().rotateDegrees(Axis.YP, p.bearing);
        CarriedPart.bed(icon, c.pose(), c.out(), LIGHT, span * scale, (flat ? h : d) * scale, upright);
        c.pose().popPose();
    }
}
