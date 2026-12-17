package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

public final class ChillRollBlock extends ToolRackBlock {
    public ChillRollBlock(Properties properties) {
        super(properties);
    }

    public static int rack(Level level, BlockPos center) {
        return rack(level, center, null);
    }

    static int rack(Level level, BlockPos center, @Nullable Predicate<BlockPos> inside) {
        return layout(level, center, inside, ChillRollBlock.class);
    }

    @Override boolean hub(BlockState state) {
        return state.getBlock() instanceof ContinuousCasterBlock;
    }

    @Override Component station(ServerLevel world, @Nullable BlockPos owner) {
        return owner == null ? Component.translatable(ContinuousCasterBlock.KEY + "detached")
                : ContinuousCasterBlock.status(world, owner);
    }
}
