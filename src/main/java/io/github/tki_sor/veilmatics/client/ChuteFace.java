package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.SignalLanes;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/// A brake bar spans the mouth at rest. A refused part closes the two
/// copper jaws instead. The moving shoes ride the guides outside the bore.
record ChuteFace(SolidView eye, Gate gate, @Nullable ItemStackRenderState sample, RunLight.Lens lens) {
    private enum Gate { CLEAR, FALLING, BRAKED, REJECTED, QUEUED, END, UNKNOWN }

    static final class Reader {
        private final WeakHashMap<TransportBlockEntity, Contact> stops = new WeakHashMap<>();
        private static final Direction[] FEEDS = { Direction.UP, Direction.NORTH, Direction.SOUTH,
                Direction.WEST, Direction.EAST };

        private static final class Contact {
            long tick = Long.MIN_VALUE;
            @Nullable Item sample;
            boolean loaded;
            Gate gate = Gate.UNKNOWN;
        }

        @Nullable ChuteFace capture(TransportBlockEntity chute, Vec3 camera, boolean loaded,
                                     long now, float partial, DeckIcons icons) {
            var p = chute.getBlockPos();
            double distance = camera.distanceToSqr(p.getX() + .5, p.getY() + .5, p.getZ() + .5);
            var level = chute.getLevel();
            if (distance > 32 * 32 || level == null) return null;
            var mark = chute.chuteMark();
            Gate gate = Gate.FALLING;
            if (!loaded || chute.waitingForOutput(now)) {
                var contact = stops.computeIfAbsent(chute, ignored -> new Contact());
                if (contact.tick != now || contact.sample != mark || contact.loaded != loaded) {
                    contact.tick = now;
                    contact.sample = mark;
                    contact.loaded = loaded;
                    contact.gate = inspect(level, p, chute, mark, loaded, now);
                }
                gate = contact.gate;
            }
            var sample = distance < 15 * 15 && mark != null && mark != Items.AIR ? icons.icon(mark, level) : null;
            if (sample == null && (gate == Gate.CLEAR || gate == Gate.UNKNOWN)) return null;
            var lens = switch (gate) {
                case FALLING -> RunLight.WORK.still();
                case REJECTED -> RunLight.FULL.still();
                case QUEUED -> RunLight.IDLE.still();
                case END -> BeltContact.pressure(now, partial, p, now - chute.receivedAt() + partial,
                        chute.travelTicks());
                default -> RunLight.OFF.still();
            };
            var eye = new SolidView((camera.x - p.getX()) * 16, (camera.y - p.getY()) * 16,
                    (camera.z - p.getZ()) * 16);
            return new ChuteFace(eye, gate, sample, lens);
        }

        /// Only inspect a stopped, loaded neighbourhood, once per game tick.
        /// A splitter still owns its choice, so it cannot trip this gauge.
        private static Gate inspect(Level level, BlockPos p, TransportBlockEntity chute,
                                    @Nullable Item mark, boolean loaded, long now) {
            if (mark == Items.AIR || loaded && mark != null && !chute.matchesChuteMark(mark)) return Gate.REJECTED;
            if (!ChunkView.loaded(level, p, 2)) return Gate.UNKNOWN;
            if (SignalLanes.held(level, p)) return Gate.BRAKED;
            if (loaded) {
                var down = level.getBlockState(p.below());
                return down.is(ContentRegistry.CHUTE.get()) && down.getValue(TransportBlock.OCCUPIED)
                        ? Gate.QUEUED : Gate.END;
            }
            if (mark != null) for (var side : FEEDS) {
                var from = p.relative(side);
                var state = level.getBlockState(from);
                if (!state.is(side == Direction.UP ? ContentRegistry.CHUTE.get() : ContentRegistry.BELT.get())
                        || !state.getValue(TransportBlock.OCCUPIED) || TransportBlock.output(state) != side.getOpposite()
                        || state.getValueOrElse(TransportBlock.SLOPE, TransportBlock.Slope.FLAT) != TransportBlock.Slope.FLAT)
                    continue;
                if (level.getBlockEntity(from) instanceof TransportBlockEntity source
                        && source.waitingForOutput(now - TransportBlock.INTERVAL)
                        && !source.matchesChuteMark(mark)
                        && (side != Direction.UP || !SignalLanes.held(level, from)))
                    return Gate.REJECTED;
            }
            return Gate.CLEAR;
        }
    }

    void draw(PoseStack poses, SubmitNodeCollector collector, int light, float y) {
        poses.pushPose();
        poses.scale(.0625F, .0625F, .0625F);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            if (gate == Gate.BRAKED) {
                LiquidMesh.solid(eye, m, out, light, 3.9F, 14.2F, 7, 12.1F, 15.6F, 9,
                        0xff80919a, 0xff405663, 0xff20333b);
                LiquidMesh.solid(eye, m, out, light, 7, 14, 6.8F, 9, 15.85F, 9.2F,
                        0xffc28a54, 0xff965b38, 0xff53372e);
            } else if (gate == Gate.REJECTED) {
                LiquidMesh.solid(eye, m, out, light, 3.9F, 14.2F, 6, 7.25F, 15.6F, 10, lens);
                LiquidMesh.solid(eye, m, out, light, 8.75F, 14.2F, 6, 12.1F, 15.6F, 10, lens);
            } else if (gate == Gate.FALLING || gate == Gate.END || gate == Gate.QUEUED) {
                float shoe = Math.clamp(y * 16 + .4F, 2.6F, 12.75F);
                LiquidMesh.solid(eye, m, out, light, 1.35F, shoe, 2.15F, 2.45F, shoe + 1.3F, 3.85F, lens);
                LiquidMesh.solid(eye, m, out, light, 13.55F, shoe, 12.15F, 14.65F, shoe + 1.3F, 13.85F, lens);
            }
            if (sample != null) LiquidMesh.solid(eye, m, out, light, .1F, 11.1F, 12.85F, 2.92F, 12.1F, 15.9F,
                    0xff38505a, 0xff9e643d, 0xff20313a);
        });
        if (sample != null) {
            poses.translate(1.22F, 12.13F, 14.76F);
            CarriedPart.rest(sample, poses, collector, light, 2F, .45F);
        }
        poses.popPose();
    }
}
