package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.Map;

import java.util.function.Predicate;

public final class IndexingHeadBlock extends ToolRackBlock {
    private static final Map<Direction,VoxelShape> BODY=Shapes.rotateHorizontal(Shapes.or(
            box(1,0,0,15,7.8,15.75),GearLatheBlock.COLUMN,GearLatheBlock.SPINDLE));
    @Override protected VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context){
        return BODY.get(state.getValue(FACING));
    }
    public IndexingHeadBlock(Properties properties) {
        super(properties);
    }

    public static int rack(Level level, BlockPos center) {
        return rack(level, center, null);
    }

    static int rack(Level level, BlockPos center, @Nullable Predicate<BlockPos> inside) {
        return layout(level, center, inside, IndexingHeadBlock.class);
    }

    @Override boolean hub(BlockState state) {
        return state.getBlock() instanceof GearLatheBlock;
    }

    @Override Component station(ServerLevel world, @Nullable BlockPos owner) {
        return owner == null ? Component.translatable(GearLatheBlock.KEY + "detached")
                : GearLatheBlock.status(world, owner);
    }
}
