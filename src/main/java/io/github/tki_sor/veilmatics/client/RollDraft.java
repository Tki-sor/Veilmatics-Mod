package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.WorkshopDock.label;
import static io.github.tki_sor.veilmatics.server.ModuleIssue.CLEAR;
import static io.github.tki_sor.veilmatics.server.ModuleIssue.STOCK;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Cell;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Status;
import io.github.tki_sor.veilmatics.server.RollPermit;
import io.github.tki_sor.veilmatics.server.RollPermit.Fit;
import io.github.tki_sor.veilmatics.server.RollPermit.Pair;
import io.github.tki_sor.veilmatics.server.RollPermit.Reply;
import io.github.tki_sor.veilmatics.server.RollStandBlock;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

/// The belt fixes the working direction. G pins stock entry, R moves the
/// pair one bed downstream or back without rotating the conveyor below it.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class RollDraft {
    private static @Nullable RollDraft job;
    private static int sequence;

    private final BlockPos inlet;
    private boolean reserve, placing, inView;
    private int request, clock, sent = -10;
    private @Nullable Pair layout;
    private @Nullable Reply offer, sampled, shown;
    private List<Cell> preview = List.of();

    private RollDraft(BlockPos inlet, boolean reserve) {
        this.inlet = inlet.immutable();
        this.reserve = reserve;
    }

    @SubscribeEvent static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(Reply.TYPE, (reply, ctx) -> {
            var d = job;
            if (d == null || d.request != reply.id()) return;
            if (d.placing && reply.issue() == CLEAR) {
                WorkshopPlan.completed(d.layout.cost());
                return;
            }
            d.placing = false;
            d.offer = reply;
            d.shown = null;
        });
    }

    static boolean active() { return job != null; }
    static boolean submitted() { return job != null && job.placing; }
    static boolean editable() { return job != null && !job.placing && job.onLayer(); }
    static void cancel() { job = null; }
    static boolean spaced() { return job != null && job.reserve; }

    static boolean start(ClientLevel level, BlockPos pos) {
        if (job != null && job.placing || !RollPermit.holds(Minecraft.getInstance().player.getMainHandItem())
                || !level.hasChunkAt(pos)) return false;
        var inlet = RollPermit.bed(level.getBlockState(pos)) ? pos : pos.below();
        var compact = RollPermit.survey(level, inlet, false);
        if (compact == null) return false;
        // An installed B points to its A, not to a new line starting at B.
        var first = level.getBlockState(inlet.above());
        if (first.getBlock() instanceof RollStandBlock && first.getValue(RollStandBlock.FINISH)) {
            var earlier = RollPermit.survey(level, inlet.relative(compact.forward().getOpposite()), false);
            if (earlier != null && earlier.finish().fit() == Fit.KEEP && earlier.finish().at().below().equals(inlet)) {
                inlet = earlier.inlet();
                compact = earlier;
            }
        }
        var longer = compact.dock() && compact.clear() ? RollPermit.survey(level, inlet, true) : null;
        boolean reserve = longer != null && longer.fits() && (!compact.fits() || longer.plates() > compact.plates());
        job = new RollDraft(inlet, reserve);
        // Reveal anything already sitting on the bed before asking to build.
        if (CameraController.layer() == inlet.getY()) CameraController.scrollLayer(1, level);
        return true;
    }

    static void shift() {
        if (editable()) job = new RollDraft(job.inlet, !job.reserve);
    }

    private boolean onLayer() { return CameraController.layer() == inlet.getY() + 1; }

    private void send(long ticket) {
        do { request = ++sequence; } while (request == 0);
        sent = clock;
        placing = ticket != 0;
        shown = offer = null;
        ClientPacketDistributor.sendToServer(new RollPermit.Ask(request, inlet, layout.seal(), ticket));
    }

    static @Nullable Object quote() { return ready() ? job.shown : null; }

    static boolean ready() {
        var d = job;
        return d != null && !d.placing && d.inView && d.onLayer()
                && d.shown != null && d.shown == d.offer && d.offer.issue() == CLEAR && d.offer.ticket() != 0;
    }

    static void confirm() {
        if (!ready()) return;
        var d = job;
        if (Objects.equals(d.layout, RollPermit.survey(Minecraft.getInstance().level, d.inlet, d.reserve)))
            d.send(d.offer.ticket());
        else d.shown = null;
    }

    static void frame(boolean both) { if (job != null) job.inView = both; }
    static void markShown() {
        if (job != null && job.inView && job.sampled == job.offer && job.preview == WorkshopPlan.preview())
            job.shown = job.sampled;
    }

    static List<Cell> tick(ClientLevel level) {
        var d = job;
        int age = ++d.clock - d.sent;
        if (d.placing && age > 120) {
            WorkshopPlan.clear();
            return List.of();
        }
        if (!d.onLayer()) {
            d.shown = null;
            return List.of();
        }
        if (!d.placing) {
            var pair = RollPermit.survey(level, d.inlet, d.reserve);
            if (!Objects.equals(d.layout, pair)) {
                d.request = 0;
                d.layout = pair;
                d.shown = d.offer = d.sampled = null;
                d.preview = List.of();
            }
            if (pair == null) return List.of();
            if (pair.fits() && pair.cost() > 0 && age >= 3
                    && (d.request == 0 || age >= (d.offer == null ? 100 : d.offer.issue() == CLEAR ? 76 : 20)))
                d.send(0);
        }
        if (d.preview.isEmpty() || d.sampled != d.offer) {
            d.sampled = d.offer;
            d.preview = List.of(d.cell(0), d.cell(1));
        }
        return d.preview;
    }

    private Cell cell(int stage) {
        var seat = layout.seat(stage);
        int required = stage == 0 || layout.rough().fit() == Fit.KEEP ? 1 : 2;
        var status = !seat.legal() || reserve && !layout.clear() ? Status.BLOCKED
                : seat.fit() == Fit.KEEP ? Status.BUILT
                : sampled == null ? Status.PENDING
                : sampled.issue() == CLEAR ? Status.READY
                : sampled.issue() == STOCK && required > layout.cost() - sampled.missing() ? Status.MISSING
                : (sampled.bad() & 1 << stage) != 0 && sampled.issue() != STOCK ? Status.BLOCKED : Status.PENDING;
        return new Cell(seat.at(), layout.stand(stage).setValue(RollStandBlock.LIFTED,seat.fit()==Fit.LIFTED), status);
    }

    static Component title() { return label(spaced() ? "roll_spaced" : "roll_compact"); }

    static Component total() {
        var pair = job.layout;
        if (pair == null || !pair.fits()) return label("roll_tooling");
        if (pair.cost() == 0) return label("roll_done");
        return label("roll_bill", pair.cost(), EngineeringUnits.power(pair.watts()), pair.plates());
    }

    static Component hint() {
        var d = job;
        if (!d.onLayer()) return label("roll_layer", d.inlet.getY() + 1);
        var pair = d.layout;
        var r = WorkshopDock.Tool.BEND.cue();
        if (pair == null) return label("roll_start", WorkshopDock.Tool.PIN.cue());
        if (!pair.fits()) {
            if (d.reserve && !pair.clear()) return label("roll_return", r);
            var bad = !pair.rough().legal() ? pair.rough().fit() : pair.finish().fit();
            var at = (!pair.rough().legal() ? pair.rough() : pair.finish()).at();
            if (bad == Fit.LIFTED) return Component.translatable("status.veilmatics.roll_stand.no_backup",at.toShortString());
            if (bad == Fit.TURN) return Component.translatable("status.veilmatics.roll_stand.align_nip",at.below().toShortString(),RollStandBlock.nipDirection(pair.forward()));
            return label(switch (bad) {
                case HOIST -> "roll_hoist";
                case OCCUPIED -> "roll_blocked";
                default -> "roll_align";
            });
        }
        if (d.placing) return label("roll_work");
        if (pair.cost() == 0) return label("roll_power");
        if (d.sampled == null) return label("roll_check");
        return switch (d.sampled.issue()) {
            case CLEAR -> d.inView ? label("roll_ready", r, WorkshopDock.Tool.BUILD.cue())
                    : label("roll_frame");
            case STOCK -> label("roll_short", d.sampled.missing());
            default -> Component.translatable(d.sampled.issue().title());
        };
    }

    /// Hollow cheeks and work rolls leave the real item visible. One
    /// engraved line marks the first pass, two mark the finishing pass.
    static void draw(Cell cell, int rgb) {
        var p = cell.pos();
        var forward = cell.state().getValue(RollStandBlock.FACING);
        var cross = forward.getClockWise();
        boolean finish = cell.state().getValue(RollStandBlock.FINISH);
        int ink = switch (cell.status()) {
            case READY, PENDING, BUILT -> finish ? 0x54ebdd : 0xffb151;
            default -> rgb;
        };
        var style = GizmoStyle.strokeAndFill(0xe8000000 | rgb, 1.45f, 0x28000000 | rgb);
        var hub = Vec3.atCenterOf(p);
        var bed=hub.add(0,RollWorks.BED/16.0,0);
        for (int sign : new int[]{-1,1}) {
            var end=hub.relative(cross,sign*.394);
            for(int edge : new int[]{-1,1})
                Gizmos.cuboid(box(end.relative(forward,edge*.287).add(0,-.72,0),cross,.07,.085,.66),style);
            Gizmos.cuboid(box(end.add(0,-.1,0),cross,.083,.35,.082),style);
        }
        var roller=GizmoStyle.strokeAndFill(0xf0000000|ink,1.2f,0x60000000|ink);
        double work=RollWorks.WORK/16d,back=RollWorks.BACK/16d,gap=(finish?.78:1.37)/16;
        double lift = cell.state().getValue(RollStandBlock.LIFTED) ? io.github.tki_sor.veilmatics.simulation.MillTooling.YOKE_LIFT/16d : 0;
        double[] ys={-2*work-back,-work,gap+work,gap+2*work+back+lift};
        for(int i=0;i<4;i++){
            double r=i==0||i==3?back:work;
            Gizmos.cuboid(box(bed.add(0,ys[i],0),cross,.34,r*.82,r*.82),roller);
        }
        for (int i = 0; i < (finish ? 2 : 1); i++) {
            var mark = hub.add(0, .425, 0).relative(forward, finish ? .08 * (2*i-1) : 0);
            Gizmos.line(mark.relative(cross, -.32), mark.relative(cross, .32), 0xff000000 | ink, 3).setAlwaysOnTop();
        }
        if (!finish && spaced()) {
            var feed = Vec3.atBottomCenterOf(job.inlet).add(0, .43, 0);
            Gizmos.arrow(feed.relative(forward, -.38), feed.relative(forward, .38), 0xffb7eee9, 2).setAlwaysOnTop();
        }
    }

    private static AABB box(Vec3 p, Direction cross, double width, double length, double height) {
        boolean east = cross.getAxis() == Direction.Axis.X;
        double x = east ? width : length, z = east ? length : width;
        return new AABB(p.x - x, p.y - height, p.z - z, p.x + x, p.y + height, p.z + z);
    }
}
