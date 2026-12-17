package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ElectricMotorBlock;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock;
import io.github.tki_sor.veilmatics.server.ShaftElbowBlock;
import io.github.tki_sor.veilmatics.server.ShaftForkBlock;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/// A run of shafts reads as one length of steel. Each end can show a cap,
/// disappear into a collinear shaft or seat in a bolted housing. Resolve the
/// end seats and any engaged mine yoke only at chunk bake, never in a level tick or draw loop.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
@SuppressWarnings("deprecation")
public final class ShaftLineModel implements BlockStateModel {
    private static final int CAP = 0, JOIN = 1, SEAT = 2;
    private final BlockStateModel source;
    private final Direction positive;
    private final @Nullable MineCoupling mine;
    private final Part[] cuts = new Part[9];

    @SubscribeEvent
    public static void bake(ModelEvent.ModifyBakingResult event) {
        var models = event.getBakingResult().blockStateModels();
        var seats = event.getBlockAtlasPreparations().getSprite(
                Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "block/shaft_pillow"));
        for (var state : SHAFT.get().getStateDefinition().getPossibleStates()) {
            var base = models.get(state);
            if (base == null) continue;
            var parts = new ArrayList<BlockStateModelPart>();
            base.collectParts(RandomSource.create(0), parts);
            if (parts.size() != 1) continue;
            var faces = parts.getFirst().getQuads(null);
            // Let resource packs replace our assembly with a self-contained model.
            if (faces.stream().noneMatch(q -> q.materialInfo().sprite() == seats)) continue;
            models.put(state, new ShaftLineModel(state, base, faces, seats, event));
        }
    }

    private ShaftLineModel(BlockState state, BlockStateModel base, List<BakedQuad> faces, TextureAtlasSprite seats,
                           ModelEvent.ModifyBakingResult event) {
        source = base;
        positive = switch (state.getValue(BlockStateProperties.AXIS)) {
            case X -> Direction.EAST;
            case Y -> Direction.UP;
            case Z -> Direction.SOUTH;
        };
        mine = positive == Direction.UP ? MineCoupling.bake(event) : null;
        for (int key = 0; key < cuts.length; key++) {
            var slice = new ArrayList<BakedQuad>();
            for (var face : faces) {
                if (face.materialInfo().sprite() == seats) {
                    // Each seat stays entirely on one side of the centreline.
                    if ((positiveEnd(face.position0()) ? key % 3 : key / 3) != SEAT) continue;
                } else if (face.direction() == positive ? key % 3 == JOIN
                        : face.direction() == positive.getOpposite() && key / 3 == JOIN) continue;
                slice.add(face);
            }
            cuts[key] = new Part(List.copyOf(slice), particleMaterial(), materialFlags());
        }
    }

    private boolean positiveEnd(Vector3fc point) {
        return switch (positive.getAxis()) {
            case X -> point.x() > .5f;
            case Y -> point.y() > .5f;
            case Z -> point.z() > .5f;
        };
    }

    /// Check the physical seat, not energy or redstone state. Configurable
    /// equipment can carry a bearing on either side even while disengaged.
    private static int end(BlockState other, Direction face) {
        var axis = face.getAxis();
        if (other.is(SHAFT.get())) return other.getValue(BlockStateProperties.AXIS) == axis ? JOIN : CAP;
        if (other.is(SHAFT_CLUTCH.get()) || other.is(WATER_WHEEL.get()))
            return other.getValue(BlockStateProperties.AXIS) == axis ? SEAT : CAP;
        if (!axis.isHorizontal()) return CAP;
        if (other.is(ELECTRIC_MOTOR.get())) return other.getValue(ElectricMotorBlock.FACING) == face ? SEAT : CAP;
        if (other.is(MECHANICAL_PRESS.get()))
            return other.getValue(MechanicalPressBlock.FACING).getAxis() != axis ? SEAT : CAP;
        if (other.is(SHAFT_FORK.get()))
            return other.getValue(ShaftForkBlock.FACING) == face ? CAP : SEAT;
        if (other.is(SHAFT_ELBOW.get()))
            return ShaftElbowBlock.otherPort(other.getValue(ShaftElbowBlock.FACING), face) == null ? CAP : SEAT;
        return other.is(WIRE_MILL.get()) || other.is(RIVER_PUMP.get()) || other.is(STEAM_ENGINE.get()) || other.is(MECHANICAL_LIFT.get())
                || other.is(STACKER.get()) || other.is(BANDER.get()) || other.is(PICKING_BENCH.get())
                || other.is(DISPATCH_TABLE.get()) ? SEAT : CAP;
    }

    @Override
    public void collectParts(BlockAndTintGetter world, BlockPos pos, BlockState state, RandomSource random,
                             List<BlockStateModelPart> output) {
        if (world == null || pos == null) {
            collectParts(random, output);
            return;
        }
        var negative = positive.getOpposite();
        int front = end(world.getBlockState(pos.relative(positive)), negative);
        int back = end(world.getBlockState(pos.relative(negative)), positive);
        output.add(cuts[front + 3 * back]);
        if (mine != null && back == JOIN) mine.collect(world, pos, output);
    }

    @Override public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
        output.add(cuts[0]);
    }

    @Override public Material.Baked particleMaterial() { return source.particleMaterial(); }
    @Override public int materialFlags() { return source.materialFlags() | (mine == null ? 0 : mine.flags()); }

    private record Part(List<BakedQuad> faces, Material.Baked particleMaterial, int materialFlags)
            implements BlockStateModelPart {
        @Override public boolean useAmbientOcclusion() { return true; }
        @Override public List<BakedQuad> getQuads(Direction face) { return face == null ? faces : List.of(); }
    }
}
