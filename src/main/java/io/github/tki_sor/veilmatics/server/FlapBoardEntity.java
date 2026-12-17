package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.DemandWatch;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.WetCurtain;
import io.github.tki_sor.veilmatics.simulation.ShiftBook;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;

/// A chain of up to four signs reads the instrument itself. Signs never
/// repeat another sign's digits; detached and circular chains lose contact.
/// Neither readings nor link coordinates belong in a save file.
public final class FlapBoardEntity extends BlockEntity {
    private static final int LIMIT = 4;
    private static final int REFRESH = Electrical.TICKS_PER_SECOND / 2;

    enum Feed { NONE, CLOCK, WATER, TALLY, DOSE, GATE, JOB, LOT, JIG, ROUTE, PAIR, DEMAND, CURTAIN, VANE, HOT_VANE, RESERVE }
    private static final Feed[] FEEDS = Feed.values();

    /// The face has five wheels, five scale lamps and a fifteen-notch bar.
    /// A large total is divided by a thousand per lamp; the local probe
    /// still shows the full, unrounded count.
    public record Face(int number, int thousands, int bar, int icon, boolean alarm) {
        public static final Face BLANK = new Face(0, 0, 0, 0, false);

        public boolean connected() { return icon != 0; }

        public int digit(int place) {
            if (!connected()) return 10;
            if (number < place && place > 1) return 11;
            return number / place % 10;
        }

        private int encode() {
            // Preserve the first seven instruments and the existing alarm
            // bit. Additional colour banks occupy the unused high nibble.
            return number | thousands << 17 | bar << 20 | (icon & 7) << 24
                    | (alarm ? 1 << 27 : 0) | (icon >>> 3) << 28;
        }

        private static Face decode(int bits) {
            int icon = (bits >>> 24 & 7) | (bits >>> 28) << 3;
            if (icon == 0 || icon >= FEEDS.length) return BLANK;
            return new Face(Math.min(99_999, bits & 0x1FFFF), Math.min(5, bits >>> 17 & 7),
                    bits >>> 20 & 15, icon, (bits & 1 << 27) != 0);
        }
    }

    record Reading(Feed feed, int page, long value, int level, boolean alarm) {
        static final Reading OFF = new Reading(Feed.NONE, 0, 0, 0, false);

        /// Never compare an unprimed rate or a disconnected drive as zero.
        int series() { return feed == Feed.NONE || value < 0 ? 0 : 1 + page + 4 * feed.ordinal(); }

        Face face() {
            if (feed == Feed.NONE || value < 0) return Face.BLANK;
            int scale = 0;
            long n = value;
            while (n >= 100_000) {
                n /= 1000;
                scale++;
            }
            return new Face((int)n, scale, Math.clamp(level, 0, 15), feed.ordinal(), alarm);
        }

        Component message() {
            if (value < 0 && feed != Feed.NONE) return FlapBoardBlock.text("warming");
            if (feed == Feed.NONE) return FlapBoardBlock.text("empty");
            var label = feed.name().toLowerCase(java.util.Locale.ROOT) + "." + page;
            var display = switch (feed) {
                case DEMAND -> EngineeringUnits.power(value);
                case CURTAIN -> switch (page) {
                    case 1 -> EngineeringUnits.energy(value);
                    case 2 -> EngineeringUnits.flowPerMinute(value);
                    case 3 -> EngineeringUnits.power(value);
                    default -> EngineeringUnits.volume(Math.toIntExact(value));
                };
                default -> Long.toString(value);
            };
            return FlapBoardBlock.text(label, display);
        }
    }

    private Face current = Face.BLANK, previous = Face.BLANK;
    private long changeTick = Long.MIN_VALUE;
    private boolean primed;

    public FlapBoardEntity(BlockPos pos, BlockState state) {
        super(ContentRegistry.FLAP_REGISTER.get(), pos, state);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    void tick(ServerLevel server) {
        sample(server);
        server.scheduleTick(worldPosition, getBlockState().getBlock(),
                current.connected() ? REFRESH : Electrical.TICKS_PER_SECOND);
    }

    void sample(ServerLevel server) {
        var next = reading(server).face();
        if (next.equals(current)) return;
        current = next;
        var state = getBlockState();
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    Component status(ServerLevel server) { return reading(server).message(); }

    public Face current() { return current; }
    public Face previous() { return previous; }

    public float age(long tick, float partial) {
        return changeTick == Long.MIN_VALUE ? REFRESH : Math.clamp(tick - changeTick, 0, REFRESH) + partial;
    }

    private Reading reading(ServerLevel server) {
        var state = getBlockState();
        var cursor = worldPosition;
        int page = state.getValue(FlapBoardBlock.PAGE);
        for (int hop = 0; hop < LIMIT; hop++) {
            cursor = cursor.relative(state.getValue(FlapBoardBlock.FACING));
            if (!PowerCableBlock.activePosition(server, cursor)) return Reading.OFF;
            var linked = PowerCableBlock.loaded(server, cursor);
            if (linked == null || !FlapBoardBlock.accepts(linked)) return Reading.OFF;
            state = linked;
            if (state.is(ContentRegistry.FLAP_BOARD.get())) continue;
            return tap(server, cursor, state, page);
        }
        return Reading.OFF;
    }

    /// Take the value at the shaft, not a rounded, interpolating wheel.
    /// A nearby display retains its own page. Direct shafts use the page
    /// selected on the relay. No recursion through comparisons or signs.
    static Reading tap(ServerLevel server, BlockPos cursor, int page) {
        if (!PowerCableBlock.activePosition(server, cursor)) return Reading.OFF;
        BlockState state = PowerCableBlock.loaded(server, cursor);
        if (state == null || !FlapBoardBlock.accepts(state)) return Reading.OFF;
        if (state.is(ContentRegistry.FLAP_BOARD.get())) {
            if (TransportBlockEntity.present(server, cursor) instanceof FlapBoardEntity board && !board.isRemoved()
                    && board.getBlockState() == state) return board.reading(server);
            return Reading.OFF;
        }
        return tap(server, cursor, state, page);
    }

    private static Reading tap(ServerLevel server, BlockPos cursor, BlockState state, int page) {
        if (state.is(ContentRegistry.INDICATOR_ROD.get())) {
            var run = IndicatorRodBlock.follow(server, cursor, state);
            if (!run.ready()) return Reading.OFF;
            cursor = run.position();
            state = run.source();
        }
        // Spray receipts belong to this exact tank port, never to the
        // whole tank or to its other towers. The cooler has no entity.
        if (state.is(ContentRegistry.WET_TOWER.get())) {
            var meter = WetTowerBlock.meter(server, cursor, state);
            if (meter.status() == WetCurtain.Status.UNBOUND) return Reading.OFF;
            if (page >= 2 && !meter.fullWindow()) return new Reading(Feed.CURTAIN, page, -1, 0, false);
            int seconds = WetCurtain.WINDOW_TICKS / Electrical.TICKS_PER_SECOND;
            int value = switch (page) {
                case 1 -> meter.heatJ();
                // 50 mB in four seconds is 12.5 mB/s; display the exact
                // integer minute rate rather than rounding down to 12.
                case 2 -> meter.waterMb() * 60 / seconds;
                case 3 -> meter.heatJ() / seconds;
                default -> meter.waterMb();
            };
            boolean alarm = switch (meter.status()) {
                case BLOCKED, DRY, CLOSED -> true;
                default -> false;
            };
            return new Reading(Feed.CURTAIN, page, value,
                    15 * meter.heatJ() / (WetCurtain.POWER_W * seconds), alarm);
        }
        var host = TransportBlockEntity.present(server, cursor);
        if (host == null || host.isRemoved() || host.getBlockState().getBlock() != state.getBlock())
            return Reading.OFF;
        return from(server, host, page);
    }

    private static Reading from(ServerLevel server, BlockEntity host, int page) {
        if (host instanceof ShiftClockEntity clock) {
            var book = clock.book();
            if (book.mark() == ShiftBook.IDLE) return Reading.OFF;
            long value = switch (page) {
                case 1 -> book.goal();
                case 2 -> Math.max(0, book.goal() - book.count());
                case 3 -> Math.ceilDiv(ShiftBook.PERIOD - book.age(), Electrical.TICKS_PER_SECOND);
                default -> book.count();
            };
            return new Reading(Feed.CLOCK, page, value, book.comparator(),
                    book.mark() == ShiftBook.SHORT || book.mark() == ShiftBook.LOST);
        }
        if (host instanceof ProcessBuffer tank && tank.getBlockState().is(ContentRegistry.SURGE_TANK.get())) {
            var column = tank.column(server);
            int total = column == null ? tank.waterMb() : column.volume();
            int space = column == null ? ProcessWater.RESERVE_MB : column.capacity();
            int draw = ProcessBuffer.valve(server, host.getBlockPos()).available(total);
            int value = switch (page) {
                case 1 -> space;
                case 2 -> space - total;
                case 3 -> draw;
                default -> total;
            };
            return new Reading(Feed.WATER, page, value, total * 15 / space, draw == 0);
        }
        if (host instanceof TallyCounterEntity tally) {
            long value = switch (page) {
                case 1 -> tally.lot();
                case 2 -> tally.lot() - tally.position();
                case 3 -> tally.position();
                default -> tally.total();
            };
            return new Reading(Feed.TALLY, page, value, tally.signal(), false);
        }
        if (host instanceof FlowVane meter) {
            var eye = meter.sample(server);
            if (eye == io.github.tki_sor.veilmatics.simulation.VaneWindow.Sample.BLANK) return Reading.OFF;
            var fluid = eye.hot() ? Feed.HOT_VANE : Feed.VANE;
            if (!eye.ready()) return new Reading(fluid, page, -1, 0, false);
            long value = switch (page) {
                case 1 -> eye.incoming();
                case 2 -> eye.outgoing();
                case 3 -> eye.sum() * 60 / io.github.tki_sor.veilmatics.simulation.VaneWindow.SECONDS;
                default -> eye.sum();
            };
            return new Reading(fluid, page, value, eye.strength(), host.getBlockState().getValue(FlowVaneBlock.POWERED));
        }
        if (host instanceof DoseMeter meter) {
            long value = switch (page) {
                case 1 -> meter.stepMb();
                case 2 -> meter.total(true);
                case 3 -> meter.pending();
                default -> meter.total(false);
            };
            return new Reading(Feed.DOSE, page, value, meter.signal(), false);
        }
        if (host instanceof StockGateEntity gate) {
            int stock = gate.dialQuantity();
            if (stock < 0) return Reading.OFF;
            int value = switch (page) {
                case 1 -> gate.dialReserve();
                case 2 -> Math.max(0, stock - gate.dialReserve());
                case 3 -> gate.lot();
                default -> stock;
            };
            return new Reading(Feed.GATE, page, value, gate.marks() * 15 / 8,
                    gate.phase() == StockGateEntity.Phase.LOW || gate.phase() == StockGateEntity.Phase.PAUSED);
        }
        if (host instanceof TransportBlockEntity gate && host.getBlockState().is(ContentRegistry.LOT_GATE.get())) {
            var lot = gate.ticket();
            int value = switch (page) {
                case 1 -> lot.goal();
                case 2 -> lot.left();
                case 3 -> lot.signal();
                default -> lot.shipped();
            };
            return new Reading(Feed.LOT, page, value, lot.signal(), lot.paused());
        }
        if (host instanceof DemandDial dial) {
            var at = host.getBlockPos().below();
            var core = PowerCableBlock.activePosition(server, at) ? PowerCableBlock.loaded(server, at) : null;
            var watch = dial.watch();
            if (DemandDial.storage(core)) {
                if (!watch.reserve() || watch.incomplete()) return Reading.OFF;
                int reserve = switch (page) {
                    case 1 -> watch.peak();
                    case 2 -> watch.threshold();
                    case 3 -> Math.max(0, watch.reading() - watch.threshold());
                    default -> watch.reading();
                };
                return new Reading(Feed.RESERVE, page, DemandWatch.percent(reserve), watch.comparator(), watch.shed());
            }
            if (watch.reserve()) return Reading.OFF;
            boolean linked = core != null && dial.connected(core);
            // A retained needle and a setting remain legible with the
            // cable disconnected; do not invent zero measured consumption.
            if (!linked && (page == 0 || page == 3)) return Reading.OFF;
            int value = switch (page) {
                case 1 -> watch.peak();
                case 2 -> watch.threshold();
                case 3 -> Math.max(0, watch.threshold() - watch.watts());
                default -> watch.watts();
            };
            return new Reading(Feed.DEMAND, page, value, linked ? watch.comparator() : 0, !linked || watch.shed());
        }
        if (host instanceof JigTableEntity jig) {
            int opening = jig.dialOpening(), goal = jig.dialGoal(), filled = jig.dialFilled();
            if (opening < 0 || goal <= 0) return Reading.OFF;
            int value = switch (page) {
                case 1 -> goal;
                case 2 -> Math.max(0, goal - filled);
                case 3 -> opening;
                default -> filled;
            };
            boolean stalled = filled < goal && switch (jig.phase()) {
                case PARTS, EXTRA, UNSAFE, STOP, BLOCKED -> true;
                default -> false;
            };
            return new Reading(Feed.JIG, page, value, (int) (15L * filled / goal), stalled);
        }
        if (host instanceof RouteFlagEntity unit) {
            var a = unit.side(false);
            var b = unit.side(true);
            // Do not present an incomplete sweep as zero alarms.
            int count = a.posts() + b.posts(), selected = a.matches() + b.matches();
            if (count == 0 || a.partial() || b.partial()) return Reading.OFF;
            int value = switch (page) {
                case 1 -> count;
                case 2 -> a.matches();
                case 3 -> b.matches();
                default -> selected;
            };
            boolean alarm = RouteFlagBlock.cause(a).alarm() || RouteFlagBlock.cause(b).alarm();
            return new Reading(Feed.ROUTE, page, value, 15 * selected / count, alarm);
        }
        if (host instanceof RatioBalanceEntity balance) {
            if (!balance.connected()) return Reading.OFF;
            var pair = balance.ledger();
            long value = switch (page) {
                case 1 -> pair.a();
                case 2 -> pair.b();
                case 3 -> pair.owed();
                default -> pair.sets();
            };
            return new Reading(Feed.PAIR, page, value, balance.progress(), balance.parked() || pair.full());
        }
        if (host instanceof DispatchTableEntity job) {
            if (job.dialGoal() <= 0 || job.phase() == DispatchTableEntity.Phase.OFFLINE) return Reading.OFF;
            int value = switch (page) {
                case 1 -> job.dialGoal();
                case 2 -> Math.max(0, job.dialGoal() - job.dialFilled());
                case 3 -> job.units();
                default -> job.dialFilled();
            };
            return new Reading(Feed.JOB, page, value, job.output(), switch (job.phase()) {
                case SHORT, FULL, POWER, PAUSED -> true;
                default -> false;
            });
        }
        return Reading.OFF;
    }

    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        if (!in.getBooleanOr("visible", false)) return;
        var display = Face.decode(in.getIntOr("wheels", 0));
        if (display.equals(current) && primed) return;
        previous = primed ? current : display;
        current = display;
        changeTick = level != null ? level.getGameTime() : Long.MIN_VALUE;
        primed = true;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        tag.putBoolean("visible", true);
        tag.putInt("wheels", current.encode());
        return tag;
    }
}
