package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.DemandFeederBlock;
import io.github.tki_sor.veilmatics.server.DemandFeederEntity;
import io.github.tki_sor.veilmatics.server.DieDrumBlock;
import io.github.tki_sor.veilmatics.server.DieDrumEntity;
import io.github.tki_sor.veilmatics.server.JigTableEntity;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.StockCarouselBlock;
import io.github.tki_sor.veilmatics.server.StockCarouselEntity;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Read what the machines physically display. No inventory, work order,
/// signed ticket or packet is requested in order to draw an inspection.
final class WorkcellLabels {
    private WorkcellLabels() {}

    private static Component tag(String id, Object... args) {
        return Component.translatable("factory.veilmatics." + id, args);
    }

    private static Component name(Item item) {
        return item.getDefaultInstance().getHoverName();
    }

    /// One small snapshot per client tick, only for the plate in focus.
    /// Opening stock is included in quota fulfilment, not production.
    record Die(JigTableEntity.Phase stage, Item product, int slot, Item part, int joules,
               int slide, int goal, int filled, int motor) {
        static Die read(JigTableEntity jig, long now) {
            int slot = jig.issue();
            return new Die(jig.phase(), jig.product(), slot, slot < 0 ? Items.AIR : jig.print(slot),
                    jig.receivedJ(now), jig.slide(), jig.dialGoal(), jig.dialFilled(), jig.charge());
        }

        int mode() {
            return switch (stage) {
                case POWER -> ProcessBuffer.UNPOWERED;
                case BLOCKED -> ProcessBuffer.JAMMED;
                case PARTS, EXTRA, UNSAFE -> ProcessBuffer.NO_STOCK;
                case STOP -> ProcessBuffer.PAUSED;
                case SENT, WORK -> ProcessBuffer.RUNNING;
                case BLANK, FILLED -> ProcessBuffer.IDLE;
            };
        }

        @Nullable Role fault() {
            return switch (stage) {
                case POWER -> Role.POWER;
                case BLOCKED -> Role.PRODUCT;
                default -> null; // never direct an empty pocket to an unrelated port
            };
        }

        Component status(boolean pinned) {
            String key = "status.veilmatics.jig.";
            return switch (stage) {
                case BLANK -> tag("die_blank");
                case PARTS -> pinned && slot >= 0 && part != Items.AIR
                        ? Component.translatable(key + "parts", slot + 1, name(part)) : tag("feed");
                case EXTRA -> pinned && slot >= 0 ? Component.translatable(key + "extra", slot + 1) : tag("die_extra");
                case UNSAFE -> tag("die_check");
                default -> Component.translatable(key + stage.name().toLowerCase(Locale.ROOT));
            };
        }

        @Nullable Component work(boolean pinned) {
            if (product == Items.AIR) return null;
            var text = name(product).copy();
            if (pinned && goal > 0) text.append("  ").append(tag("die_quota", filled, goal));
            if (pinned && slide > 0) text.append(Component.translatable("status.veilmatics.jig.slide", slide));
            return text;
        }

        @Nullable Component draw() {
            if (product == Items.AIR) return null;
            var text = tag("drawing", EngineeringUnits.power(Electrical.watts(joules, JigTableEntity.STEP))).copy();
            if (motor > 0) text.append("  ·  ").append(EngineeringUnits.energy(motor))
                    .append(" / ").append(EngineeringUnits.energy(JigTableEntity.WORK_J));
            return text;
        }
    }

    /// Small companions have no port editor. Retain the normal header's
    /// measured space, never add independent overlays on top of the camera.
    static @Nullable Component companion(Minecraft mc, @Nullable BlockPos pos, @Nullable BlockState state,
                                         boolean pinned) {
        if (state == null || pos == null || mc.level == null || mc.player == null
                || !(state.getBlock() instanceof DemandFeederBlock || state.getBlock() instanceof DieDrumBlock
                || state.getBlock() instanceof StockCarouselBlock)
                || !mc.level.hasChunkAt(pos) || !mc.player.isWithinBlockInteractionRange(pos, 0)) return null;
        var unit = mc.level.getBlockEntity(pos);
        if (unit instanceof StockCarouselEntity arm) {
            if (pinned) return arm.read();
            return switch (arm.stage()) {
                case EMPTY -> tag("die_rack");
                case WAIT -> tag("feed");
                case MOTOR -> tag("power");
                case PARK -> tag("hold");
                case STOP -> tag("pause");
                case STALE -> tag("die_extra");
                case RETURN, SWING -> arm.read();
            };
        }
        if (unit instanceof DemandFeederEntity feeder) {
            if (pinned) return feeder.read();
            return switch (feeder.phase()) {
                case READY -> tag("die_ready");
                case SWING -> tag("active");
                case BRAKE -> tag("die_extra");
                case DRIVE -> tag("power");
                case SHORT -> tag("feed");
                case RACK -> tag("die_rack");
                case LINE -> tag("die_line");
                case IDLE -> tag("hold");
                case HOLD -> tag("pause");
                case STRAY -> tag("die_extra");
                case CLOSED, BUSY -> tag("awaiting_pickup");
                case SENT -> feeder.part() == Items.AIR ? tag("active") : tag("die_next", name(feeder.part()));
            };
        }
        if (!(unit instanceof DieDrumEntity drum)) return null;
        String key = "status.veilmatics.die_drum.";
        if (drum.phase() == DieDrumEntity.Phase.DONE && drum.skipped() != 0)
            return Component.translatable(key + "skipped", drum.skipped(), drum.length());
        Component stage = switch (drum.phase()) {
            case EMPTY -> tag("die_empty");
            case SPARES -> pinned ? Component.translatable(key + "spares") : tag("die_spares");
            case LOST -> pinned ? Component.translatable(key + "lost") : tag("die_lost");
            case UNSUPPORTED -> pinned ? Component.translatable(key + "unsupported") : tag("die_check");
            default -> Component.translatable(key + drum.phase().name().toLowerCase(Locale.ROOT));
        };
        if (drum.sign() == Items.AIR) return stage;
        var label = stage.copy().append("  ·  ").append(name(drum.sign()));
        if (pinned) label.append("  " + (drum.line() + 1) + "/" + drum.length());
        return label;
    }
}
