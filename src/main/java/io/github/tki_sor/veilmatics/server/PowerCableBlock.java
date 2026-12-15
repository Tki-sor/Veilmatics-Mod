package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import java.util.ArrayDeque;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.jspecify.annotations.Nullable;

/// 负载按需找最近的可用电源。只有实际送电的线路进入冷却，空闲电缆不计刻。
public final class PowerCableBlock extends Block {
    private static final int MAX_LENGTH = 16;
    private static final int MAX_CABLES = 64;
    private static final int INTERVAL = 10;
    private static final Direction[] SIDES = Direction.values();

    public PowerCableBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    public static boolean canDraw(ServerLevel level, BlockPos consumer) {
        return route(level, consumer, false);
    }

    public static boolean draw(ServerLevel level, BlockPos consumer) {
        return route(level, consumer, true);
    }

    private record Link(BlockPos pos, @Nullable Link previous, int length) {}

    private static boolean route(ServerLevel level, BlockPos consumer, boolean commit) {
        if (!MechanicalPressBlock.active(level, consumer)) return false;
        var cable = ContentRegistry.POWER_CABLE.get();
        var seen = new HashSet<BlockPos>();
        var queue = new ArrayDeque<Link>();
        queue.add(new Link(consumer, null, 0));
        while (!queue.isEmpty()) {
            Link tail = queue.removeFirst();
            for (Direction side : SIDES) {
                var pos = tail.pos.relative(side);
                if (pos.equals(consumer) || seen.contains(pos) || !MechanicalPressBlock.active(level, pos)) continue;
                var state = level.getBlockState(pos);
                if (state.getBlock() instanceof SteamGeneratorBlock) {
                    Direction output = side.getOpposite();
                    if (!commit) {
                        if (SteamGeneratorBlock.canDraw(level, pos, output)) return true;
                    } else if (SteamGeneratorBlock.draw(level, pos, output)) {
                        for (Link link = tail; link.previous != null; link = link.previous)
                            level.scheduleTick(link.pos, cable, INTERVAL);
                        return true;
                    }
                } else if (state.is(cable) && tail.length < MAX_LENGTH && seen.size() < MAX_CABLES
                        && !level.getBlockTicks().hasScheduledTick(pos, cable)) {
                    seen.add(pos);
                    queue.addLast(new Link(pos, tail, tail.length + 1));
                }
            }
        }
        return false;
    }
}
