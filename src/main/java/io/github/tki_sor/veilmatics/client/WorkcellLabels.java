package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.FactoryInspection.Row;
import io.github.tki_sor.veilmatics.server.DemandFeederBlock;
import io.github.tki_sor.veilmatics.server.DemandFeederEntity;
import io.github.tki_sor.veilmatics.server.DieDrumBlock;
import io.github.tki_sor.veilmatics.server.DieDrumEntity;
import io.github.tki_sor.veilmatics.server.JigTableEntity;
import io.github.tki_sor.veilmatics.server.LocatorTableEntity;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.PickerArmBlock;
import io.github.tki_sor.veilmatics.server.PickerArmEntity;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.StudyFeed;
import io.github.tki_sor.veilmatics.server.StockCarouselBlock;
import io.github.tki_sor.veilmatics.server.StockCarouselEntity;
import io.github.tki_sor.veilmatics.server.ToolStroke;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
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

    /// One small snapshot per client tick, only for the machine in focus.
    /// The neighbour is read only for a mutually facing, waiting pair.
    /// Never redirect an input warning to another machine's power socket.
    sealed interface Indicator permits Die, Clamp, Wrist {
        int mode();
        @Nullable Role fault();
        Component status(boolean pinned);
        @Nullable Component work(boolean pinned);
        default @Nullable Component draw() { return null; }
    }

    static @Nullable Indicator read(ClientLevel level, BlockPos pos, @Nullable MachinePorts wiring) {
        long now = level.getGameTime();
        return switch (level.getBlockEntity(pos)) {
            case JigTableEntity jig -> Die.read(jig, now, preceding(level, pos, wiring, jig));
            case LocatorTableEntity bed -> Clamp.read(bed, now);
            case PickerArmEntity arm -> new Wrist(arm.phase(), arm.carrying(), arm.pattern(),
                    arm.getBlockState().getValue(PickerArmBlock.ROTARY), arm.rotary());
            case null, default -> null;
        };
    }

    private static @Nullable Clamp preceding(ClientLevel level, BlockPos pos, @Nullable MachinePorts ports,
                                              JigTableEntity jig) {
        if (!jig.paired() || jig.phase() != JigTableEntity.Phase.PARTS || ports == null) return null;
        // Direct loading still works on a paired table. A partially
        // hand-filled die really is waiting for its own empty pockets.
        for (int k = 0; k < 9; k++) if (jig.height(k) != 0) return null;
        var side = ports.side(Role.FEED);
        var first = pos.relative(side);
        if (ChunkView.loaded(level, first) && level.getBlockEntity(first) instanceof LocatorTableEntity bed
                && bed.direction() == side.getOpposite() && bed.product() == jig.product()
                && bed.product() != Items.AIR) return Clamp.read(bed, level.getGameTime());
        return null;
    }

    private static Component progress(int joules, int paid, int total) {
        var power = EngineeringUnits.power(Electrical.watts(joules, JigTableEntity.STEP));
        if (paid <= 0) return tag("drawing", power);
        return tag("drawing", power).copy().append("  ·  ").append(EngineeringUnits.energy(paid))
                .append(" / ").append(EngineeringUnits.energy(total));
    }

    record Wrist(PickerArmEntity.Phase stage, Item holding, Item pattern, boolean installed, boolean inline)
            implements Indicator {
        @Override public @Nullable Component draw() {
            return installed ? Component.translatable("status.veilmatics.picker." + (inline ? "inline" : "corner")) : null;
        }

        @Override public int mode() {
            return switch (stage) {
                case POWER -> ProcessBuffer.UNPOWERED;
                case BLOCKED -> ProcessBuffer.JAMMED;
                case WAIT, FEED, NO_TRAY, CONFLICT -> ProcessBuffer.NO_STOCK;
                case STOP -> ProcessBuffer.PAUSED;
                case AIM, TAKEN, SENT -> ProcessBuffer.RUNNING;
            };
        }

        @Override public @Nullable Role fault() {
            return switch (stage) {
                case POWER -> Role.POWER;
                case BLOCKED -> Role.PRODUCT;
                case FEED, WAIT -> Role.FEED;
                default -> null; // two taught tray slots or a shared face cannot be disambiguated
            };
        }

        @Override public Component status(boolean pinned) {
            // A taught hand also waits for an occupied source pocket or a
            // matching item to reach the end of a belt. Don't claim a shortage.
            if (stage == PickerArmEntity.Phase.WAIT && pattern != Items.AIR && holding == Items.AIR)
                return tag("awaiting_sample", name(pattern));
            return Component.translatable("status.veilmatics.picker." + stage.name().toLowerCase(Locale.ROOT));
        }

        @Override public @Nullable Component work(boolean pinned) {
            if (holding != Items.AIR) return tag("in_jaws", name(holding));
            if (pattern == Items.AIR || stage == PickerArmEntity.Phase.WAIT) return null;
            return tag("grip_filter", name(pattern));
        }
    }

    record Clamp(LocatorTableEntity.Phase stage, Item product, int slot, Item part, int joules, int paid,
                 @Nullable ToolStroke cut)
            implements Indicator {
        static Clamp read(LocatorTableEntity bed, long now) {
            int slot = bed.issue();
            return new Clamp(bed.phase(), bed.product(), slot, slot < 0 ? Items.AIR : bed.print(slot),
                    bed.receivedJ(now), bed.charge(), bed.stroke(now));
        }

        @Override public int mode() {
            if (cut != null) return switch (cut.phase()) {
                case WORK, SENT -> ProcessBuffer.RUNNING;
                case POWER -> ProcessBuffer.UNPOWERED;
                case FULL -> ProcessBuffer.JAMMED;
                case SHORT, WAIT -> ProcessBuffer.NO_STOCK;
            };
            return switch (stage) {
                case NO_DIE, PARTS, EXTRA, UNSAFE -> ProcessBuffer.NO_STOCK;
                case APART, BACKWARDS, OUTLET -> ProcessBuffer.JAMMED;
                case POWER -> ProcessBuffer.UNPOWERED;
                case PAUSE -> ProcessBuffer.PAUSED;
                case CLAMP, SLIDE -> ProcessBuffer.RUNNING;
                case HOLD, DONE -> ProcessBuffer.IDLE;
            };
        }

        @Override public @Nullable Role fault() {
            if (cut != null) return cut.running() < cut.assigned()
                    && (cut.running() > 0 || mode() == ProcessBuffer.UNPOWERED) ? Role.POWER : null;
            return switch (stage) {
                case POWER -> Role.POWER;
                case APART, BACKWARDS -> Role.PRODUCT;
                default -> null;
            };
        }

        @Override public Component status(boolean pinned) {
            if (cut != null) return cut.status();
            String key = "status.veilmatics.locator.";
            if (stage == LocatorTableEntity.Phase.PARTS) {
                if (slot < 0 || part == Items.AIR) return tag("feed");
                return pinned ? Component.translatable(key + "parts", slot + 1, name(part)) : tag("missing", name(part));
            }
            return Component.translatable(key + stage.name().toLowerCase(Locale.ROOT));
        }

        @Override public @Nullable Component work(boolean pinned) {
            return product == Items.AIR ? null : name(product);
        }

        @Override public @Nullable Component draw() {
            if (cut != null) return progress(cut.draw(), cut.assigned() == 1 ? cut.charged() : 0, JigTableEntity.WORK_J);
            return product == Items.AIR && paid == 0 ? null : progress(joules, paid, LocatorTableEntity.WORK_J);
        }
    }

    /// Opening stock is included in quota fulfilment, not production.
    record Die(JigTableEntity.Phase stage, StudyFeed supply, boolean study, Item product, int slot, Item part, int joules,
               int slide, int goal, int filled, int motor, @Nullable Clamp first) implements Indicator {
        static Die read(JigTableEntity jig, long now, @Nullable Clamp first) {
            int slot = jig.issue();
            return new Die(jig.phase(), jig.supply(), jig.studyOrder(), jig.product(), slot, slot < 0 ? Items.AIR : jig.print(slot),
                    jig.receivedJ(now), jig.slide(), jig.dialGoal(), jig.dialFilled(), jig.charge(), first);
        }

        @Override public int mode() {
            if (first != null) return first.mode() == ProcessBuffer.RUNNING ? ProcessBuffer.IDLE : first.mode();
            return switch (stage) {
                case POWER -> ProcessBuffer.UNPOWERED;
                case BLOCKED -> ProcessBuffer.JAMMED;
                case PARTS, EXTRA, UNSAFE -> ProcessBuffer.NO_STOCK;
                case STOP -> ProcessBuffer.PAUSED;
                case SENT, WORK -> ProcessBuffer.RUNNING;
                case BLANK, FILLED, DEFERRED -> ProcessBuffer.IDLE;
            };
        }

        @Override public @Nullable Role fault() {
            return switch (stage) {
                case POWER -> Role.POWER;
                case BLOCKED -> Role.PRODUCT;
                default -> null; // never direct an empty pocket to an unrelated port
            };
        }

        @Override public Component status(boolean pinned) {
            if (supply != StudyFeed.OPEN) return supply.label();
            if (first != null) return tag("waiting_clamp");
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

        @Override public @Nullable Component work(boolean pinned) {
            if (first != null) return first.status(pinned);
            if (product == Items.AIR) return null;
            var text = name(product).copy();
            if (pinned && goal > 0) text.append("  ").append(study
                    ? Component.translatable("status.veilmatics.jig.limit", filled, goal) : tag("die_quota", filled, goal));
            if (pinned && slide > 0) text.append(Component.translatable("status.veilmatics.jig.slide", slide));
            return text;
        }

        @Override public @Nullable Component draw() {
            if (first != null) return product == Items.AIR ? null : name(product);
            return product == Items.AIR && motor == 0 ? null : progress(joules, motor, JigTableEntity.WORK_J);
        }
    }

    /// Small companions have no port editor. Retain the normal header's
    /// measured space, never add independent overlays on top of the camera.
    static @Nullable Component companion(Minecraft mc, @Nullable BlockPos pos, @Nullable BlockState state,
                                         boolean pinned) {
        if (state == null || pos == null || mc.level == null || mc.player == null
                || !(state.getBlock() instanceof DemandFeederBlock || state.getBlock() instanceof DieDrumBlock
                || state.getBlock() instanceof StockCarouselBlock || OrderReadouts.matches(state.getBlock())
                || FreightReadouts.matches(state.getBlock()))
                || !ChunkView.loaded(mc.level, pos) || !mc.player.isWithinBlockInteractionRange(pos, 0)) return null;
        var unit = mc.level.getBlockEntity(pos);
        if (!pinned || OrderReadouts.matches(state.getBlock()) || FreightReadouts.matches(state.getBlock())) {
            var row = auxiliary(unit, false);
            return row == null ? null : row.head();
        }
        if (unit instanceof StockCarouselEntity arm) return arm.read();
        if (unit instanceof DemandFeederEntity feeder) return feeder.read();
        if (!(unit instanceof DieDrumEntity drum)) return null;
        String key = "status.veilmatics.die_drum.";
        Component stage = switch (drum.phase()) {
            case SPARES, LOST, NO_TABLE, UNSUPPORTED ->
                    Component.translatable(key + drum.phase().name().toLowerCase(Locale.ROOT));
            default -> changer(drum, false).head();
        };
        if (drum.sign() == Items.AIR) return stage;
        var label = stage.copy().append("  ·  ").append(name(drum.sign()));
        if (drum.line() >= 0 && drum.line() < drum.length()) label.append("  " + (drum.line() + 1) + "/" + drum.length());
        return label;
    }

    /// Share the same short words in both camera modes. These accessories
    /// have no inspector of their own. Their display packets do not contain
    /// the attached order or any storage slots.
    static @Nullable Row auxiliary(@Nullable BlockEntity unit, boolean details) {
        if (unit instanceof StockCarouselEntity arm) return rotary(arm, details);
        if (unit instanceof DemandFeederEntity feeder) return feeder(feeder, details);
        if (unit instanceof DieDrumEntity drum) return changer(drum, details);
        var freight = FreightReadouts.read(unit, details);
        return freight == null ? OrderReadouts.read(unit, details) : freight;
    }

    private static Row rotary(StockCarouselEntity arm, boolean details) {
        var cargo = details && arm.mark() != Items.AIR ? name(arm.mark()) : null;
        String key = "status.veilmatics.stock_carousel.";
        return switch (arm.stage()) {
            case PARK -> new Row(ProcessBuffer.IDLE, tag("hold"), null);
            case WAIT -> new Row(ProcessBuffer.NO_STOCK, tag("feed"), null);
            case EMPTY -> new Row(ProcessBuffer.NO_STOCK, tag("die_rack"), null);
            case STOP -> new Row(ProcessBuffer.PAUSED, Component.translatable(key + "stop"), null);
            case MOTOR -> new Row(ProcessBuffer.UNPOWERED, Component.translatable(key + "motor"),
                    details ? Component.literal(EngineeringUnits.energy(arm.credit()) + " / "
                            + EngineeringUnits.energy(StockCarouselEntity.COST_J)) : null);
            case STALE -> new Row(ProcessBuffer.JAMMED, tag("return_blocked"), cargo);
            case RETURN, SWING -> new Row(ProcessBuffer.RUNNING,
                    Component.translatable(key + (arm.stage() == StockCarouselEntity.Stage.RETURN ? "return" : "swing")), cargo);
        };
    }

    private static Row feeder(DemandFeederEntity feeder, boolean details) {
        Component target = null;
        if (details) {
            int sets = 1 << feeder.pitch();
            target = feeder.pocket() < 0 ? feeder.target() : tag("feed_slot", feeder.pocket() + 1, sets);
        }
        return switch (feeder.phase()) {
            case READY -> new Row(ProcessBuffer.IDLE, tag(feeder.sampleLine() ? "feed_covered" : "die_ready"), target);
            case IDLE -> new Row(ProcessBuffer.IDLE, tag(feeder.sampleLine() ? "feed_research" : "hold"), target);
            case HOLD -> new Row(ProcessBuffer.PAUSED, tag("pause"), target);
            case RACK -> new Row(ProcessBuffer.NO_STOCK, tag("die_rack"), target);
            case SHORT -> new Row(ProcessBuffer.NO_STOCK,
                    feeder.part() == Items.AIR ? tag("feed") : tag("missing", name(feeder.part())), target);
            case LINE -> new Row(ProcessBuffer.JAMMED, tag("feed_line"), target);
            case STRAY -> new Row(ProcessBuffer.JAMMED, tag(feeder.sampleLine() ? "feed_stray" : "die_extra"), target);
            case CLOSED -> new Row(ProcessBuffer.JAMMED, tag("feed_blocked"), target);
            case DOCK -> new Row(ProcessBuffer.IDLE, tag("feed_dock", name(feeder.part())), target);
            case BUSY -> new Row(ProcessBuffer.IDLE, tag("feed_wait"), target);
            case DRIVE -> new Row(ProcessBuffer.UNPOWERED, tag("rotary_drive"), target);
            case BRAKE -> new Row(ProcessBuffer.JAMMED, tag("rotary_brake"), target);
            case SWING -> new Row(ProcessBuffer.RUNNING, tag("active"), target);
            case SENT -> new Row(ProcessBuffer.RUNNING,
                    feeder.part() == Items.AIR ? tag("active") : tag("die_next", name(feeder.part())), target);
        };
    }

    private static Row changer(DieDrumEntity drum, boolean details) {
        String key = "status.veilmatics.die_drum.";
        int mode = switch (drum.phase()) {
            case TURN, WORK, RETURNING -> ProcessBuffer.RUNNING;
            case EMPTY, BUSY, DONE, READY, DRY -> ProcessBuffer.IDLE;
            case STOP, RESEARCH -> ProcessBuffer.PAUSED;
            case NO_TABLE, CLEAR, SPARES, LOST, UNSUPPORTED, NO_ROOM, NO_BIN, SHELF -> ProcessBuffer.JAMMED;
        };
        if (drum.supply() != StudyFeed.OPEN) mode = switch (drum.supply()) {
            case FULL, LINE -> ProcessBuffer.JAMMED;
            case PAUSED, SWITCHED -> ProcessBuffer.PAUSED;
            default -> ProcessBuffer.IDLE;
        };
        Component line = switch (drum.phase()) {
            case EMPTY -> tag("die_empty");
            case NO_TABLE -> tag("die_line");
            case SPARES -> tag("die_spares");
            case LOST -> tag("die_lost");
            case UNSUPPORTED -> tag("die_check");
            case DONE -> drum.skipped() > 0 ? Component.translatable(key + "skipped", drum.skipped(), drum.length())
                    : drum.stage();
            default -> drum.stage();
        };
        var order = details && drum.line() >= 0 && drum.line() < drum.length() && drum.sign() != Items.AIR
                ? name(drum.sign()).copy().append("  " + (drum.line() + 1) + "/" + drum.length()) : null;
        return new Row(mode, line, order);
    }
}
