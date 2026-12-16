package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/// 旧存档的铜缆没有接头属性。相邻区块先后载入时，两端都要补齐。
@EventBusSubscriber(modid = Veilmatics.MOD_ID)
public final class CableConnections {
    private static final Map<ServerLevel, Batch> PENDING = new WeakHashMap<>();

    private record Batch(Set<ChunkPos> loaded, Set<BlockPos> parts) {
        Batch() { this(new HashSet<>(), new HashSet<>()); }
    }

    private CableConnections() {}

    @SubscribeEvent
    public static void loaded(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var chunk = event.getChunk();
        var batch = PENDING.computeIfAbsent(level, key -> new Batch());
        batch.loaded.add(chunk.getPos());
        if (!event.isNewChunk()) collect(chunk, 0, 0, batch.parts);
    }

    private static boolean readsSignal(net.minecraft.world.level.block.state.BlockState state) {
        return PowerDisconnectBlock.automatic(state) || state.getBlock() instanceof FeederGovernorBlock
                || state.getBlock() instanceof SupplyYokeBlock;
    }

    /// dx、dz 从被检查区块指向新载入区块。接头只看一格，自动闸刀还需覆盖红石的邻区。
    private static void collect(ChunkAccess chunk, int dx, int dz, Set<BlockPos> parts) {
        var cable = ContentRegistry.POWER_CABLE.get();
        var isolated = cable.defaultBlockState();
        int minX = chunk.getPos().x() * 16, minZ = chunk.getPos().z() * 16;
        var sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            var section = sections[i];
            if (section.hasOnlyAir()) continue;
            boolean switches = section.maybeHas(CableConnections::readsSignal);
            boolean cables = (dx == 0 || dz == 0) && section.maybeHas(state -> state.is(cable));
            if (!switches && !cables) continue;
            boolean interior = dx == 0 && dz == 0 && cables && section.maybeHas(state -> state == isolated);
            int width = switches ? PowerDisconnectBlock.SIGNAL_RADIUS : 1;
            int fromX = dx > 0 ? 16 - width : 0, toX = dx < 0 ? width : 16;
            int fromZ = dz > 0 ? 16 - width : 0, toZ = dz < 0 ? width : 16;
            int minY = chunk.getMinY() + i * 16;
            for (int x = fromX; x < toX; x++) for (int z = fromZ; z < toZ; z++) {
                boolean wireEdge = cables && onEdge(x, z, dx, dz);
                if (!switches && !wireEdge && !interior) continue;
                for (int y = 0; y < 16; y++) {
                    var state = section.getBlockState(x, y, z);
                    if (wireEdge && state.is(cable) || interior && state == isolated
                            || switches && readsSignal(state)) {
                        parts.add(new BlockPos(minX + x, minY + y, minZ + z));
                    }
                }
            }
        }
    }

    private static boolean onEdge(int x, int z, int dx, int dz) {
        if (dx != 0) return x == (dx > 0 ? 15 : 0);
        if (dz != 0) return z == (dz > 0 ? 15 : 0);
        return x == 0 || x == 15 || z == 0 || z == 15;
    }

    private static void neighbors(ServerLevel level, ChunkPos entered, Batch batch) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dz == 0) continue;
            var neighbor = new ChunkPos(entered.x() - dx, entered.z() - dz);
            if (batch.loaded.contains(neighbor)) continue;
            if (dx != 0 && dz != 0 && (batch.loaded.contains(new ChunkPos(entered.x(), neighbor.z()))
                    || batch.loaded.contains(new ChunkPos(neighbor.x(), entered.z())))) continue;
            var chunk = level.getChunkSource().getChunkNow(neighbor.x(), neighbor.z());
            if (chunk != null) collect(chunk, dx, dz, batch.parts);
        }
    }

    /// 区块载入事件发生在 FULL 之前，等服务器完成本刻后再处理本批位置。
    @SubscribeEvent
    public static void reconnect(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var batch = PENDING.remove(level);
        if (batch == null) return;
        for (var entered : batch.loaded) neighbors(level, entered, batch);
        for (var pos : batch.parts) {
            var state = PowerCableBlock.loaded(level, pos);
            if (state == null) continue;
            if (state.getBlock() instanceof SupplyYokeBlock) {
                SupplyYokeBlock.refresh(level, pos, state);
                continue;
            }
            if (state.getBlock() instanceof FeederGovernorBlock) {
                FeederGovernorBlock.refresh(level, pos, state);
                continue;
            }
            if (state.getBlock() instanceof PowerDisconnectBlock) {
                PowerDisconnectBlock.refresh(level, pos, state);
                continue;
            }
            if (!(state.getBlock() instanceof PowerCableBlock)) continue;
            var next = PowerCableBlock.connections(level, pos, state, Set.of());
            if (next != state) level.setBlock(pos, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }
}
