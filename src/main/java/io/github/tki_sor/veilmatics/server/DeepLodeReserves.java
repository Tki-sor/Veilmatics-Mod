package io.github.tki_sor.veilmatics.server;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

/// 每个存档分区覆盖 32×32 个矿格。未动过的矿格按种子计算，耗尽的矿格保留零。
public final class DeepLodeReserves extends SavedData {
    private static final int SIDE = 32;
    private static final ScopedValue<Boolean> DELIVERING = ScopedValue.newInstance();

    private record Balance(int slot, int units) {
        static final Codec<Balance> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, SIDE * SIDE - 1).fieldOf("slot").forGetter(Balance::slot),
                Codec.intRange(0, Integer.MAX_VALUE).fieldOf("units").forGetter(Balance::units)
        ).apply(i, Balance::new));
    }

    private static final Codec<DeepLodeReserves> CODEC = Balance.CODEC.listOf(0, SIDE * SIDE)
            .fieldOf("cells").codec().xmap(DeepLodeReserves::new, data -> List.copyOf(data.cells.values()));

    private final Map<Integer, Balance> cells = new HashMap<>();

    private DeepLodeReserves() {}

    private DeepLodeReserves(List<Balance> saved) {
        for (var cell : saved) cells.merge(cell.slot(), cell, (a, b) -> a.units() <= b.units() ? a : b);
    }

    private static SavedDataType<DeepLodeReserves> region(DeepLodes lode) {
        int x = Math.floorDiv(lode.cellX(), SIDE);
        int z = Math.floorDiv(lode.cellZ(), SIDE);
        var id = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "deep_lodes/" + x + "_" + z);
        return new SavedDataType<>(id, DeepLodeReserves::new, CODEC);
    }

    private static int slot(DeepLodes lode) {
        return Math.floorMod(lode.cellX(), SIDE) + SIDE * Math.floorMod(lode.cellZ(), SIDE);
    }

    private static int left(@Nullable DeepLodeReserves data, DeepLodes lode) {
        var saved = data == null ? null : data.cells.get(slot(lode));
        return saved == null ? lode.initialUnits() : Math.min(saved.units(), lode.initialUnits());
    }

    private static boolean readable(ServerLevel level) {
        return level.dimension() == Level.OVERWORLD && level.getServer().isSameThread();
    }

    /// 同一矿格内的井共用余量，不按井口、深度或玩家分账。
    public static int remaining(ServerLevel level, BlockPos pos) {
        if (!readable(level)) return 0;
        var lode = DeepLodes.at(level.getSeed(), pos.getX(), pos.getZ());
        return lode.present() ? left(level.getDataStorage().get(region(lode)), lode) : 0;
    }

    /// 同次巡检可复用井柱的矿层和分区键，预览余量不作为交割凭证。
    static final class Observation {
        private final ServerLevel world;
        private final BlockPos bore;
        private final DeepLodes lode;
        private final @Nullable SavedDataType<DeepLodeReserves> type;
        private final int remaining;

        private Observation(ServerLevel level, BlockPos pos) {
            world = level;
            bore = pos.immutable();
            lode = DeepLodes.at(level.getSeed(), bore.getX(), bore.getZ());
            type = lode.present() ? region(lode) : null;
            remaining = type == null ? 0 : left(level.getDataStorage().get(type), lode);
        }

        public DeepLodes lode() { return lode; }
        public int remaining() { return remaining; }
    }

    private static boolean observable(ServerLevel level, BlockPos pos) {
        return readable(level) && level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos)
                && MechanicalPressBlock.active(level, pos);
    }

    static @Nullable Observation observe(ServerLevel level, BlockPos pos) {
        return observable(level, pos) ? new Observation(level, pos) : null;
    }

    static boolean extractObserved(ServerLevel level, BlockPos pos, @Nullable Observation site,
                                   DeepLodes.Material expected, int amount, BooleanSupplier transfer) {
        if (site == null || site.world != level || !site.bore.equals(pos)
                || site.type == null || site.lode.material() != expected || amount <= 0
                || DELIVERING.isBound() || !observable(level, pos)) return false;
        return deliver(level, site.lode, site.type, amount, transfer);
    }

    /// 交割回调在本次服务端操作内完成整批出料；返回 false 时不得留下部分交付。
    public static boolean extract(ServerLevel level, BlockPos pos, DeepLodes.Material expected,
                                  int amount, BooleanSupplier transfer) {
        if (amount <= 0 || !readable(level) || DELIVERING.isBound() || !MechanicalPressBlock.active(level, pos))
            return false;
        var lode = DeepLodes.at(level.getSeed(), pos.getX(), pos.getZ());
        if (!lode.present() || lode.material() != expected) return false;
        return deliver(level, lode, region(lode), amount, transfer);
    }

    private static boolean deliver(ServerLevel level, DeepLodes lode, SavedDataType<DeepLodeReserves> type,
                                   int amount, BooleanSupplier transfer) {
        var storage = level.getDataStorage();
        int available = left(storage.get(type), lode);
        if (amount > available) return false;

        /// 出料会触发相邻设备，禁止在本批扣账前重入开采。
        boolean delivered = ScopedValue.where(DELIVERING, true).call(transfer::getAsBoolean);
        if (!delivered) return false;

        var data = storage.computeIfAbsent(type);
        int index = slot(lode);
        data.cells.put(index, new Balance(index, available - amount));
        data.setDirty();
        return true;
    }
}
