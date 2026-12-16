package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.SpurArmBlock;
import io.github.tki_sor.veilmatics.server.WorksCrateBlock;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.geom.builders.UVPair;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Bake once per resource reload. Only the chunk mesh builder reads neighbours. */
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
@SuppressWarnings("deprecation")
public final class ConnectedBeltModel implements BlockStateModel {
    private final BlockStateModel source;
    private final Part inspection;
    private final List<Part> variants = new ArrayList<>(8);

    @SubscribeEvent
    public static void bake(ModelEvent.ModifyBakingResult event) {
        var models = event.getBakingResult().blockStateModels();
        var states = ContentRegistry.BELT.get().getStateDefinition().getPossibleStates();
        // Read all original flat models before installing any replacements.
        var replacements = new java.util.IdentityHashMap<BlockState, BlockStateModel>();
        for (var state : states) {
            var flat = models.get(state.setValue(TransportBlock.SLOPE, Slope.FLAT));
            if (flat != null) replacements.put(state, new ConnectedBeltModel(event, state, flat));
        }
        models.putAll(replacements);
    }

    private ConnectedBeltModel(ModelEvent.ModifyBakingResult event, BlockState state, BlockStateModel flat) {
        source = flat;
        var parts = new ArrayList<BlockStateModelPart>();
        flat.collectParts(RandomSource.create(0), parts);
        var quads = parts.stream().flatMap(part -> part.getQuads(null).stream()).toList();
        var facing = state.getValue(TransportBlock.FACING);
        Direction high = switch (state.getValue(TransportBlock.SLOPE)) {
            case UP -> facing;
            case DOWN -> facing.getOpposite();
            case FLAT -> null;
        };
        var atlas = event.getBlockAtlasPreparations();
        var top = atlas.getSprite(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "block/belt_top"));
        var side = atlas.getSprite(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "block/belt_side"));
        String track = state.getValue(TransportBlock.UPGRADED) ? "block/belt_run_" : "block/belt_move_";
        var drum = atlas.getSprite(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, track + "drum"));
        var rail = atlas.getSprite(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, track + "idler"));
        var shell = new Shell(flat, quads, high, facing.getClockWise(), top, side, drum);
        /// Keep the warm paired edge studs directly above the oiler. Between
        /// service points only the slats move; the recessed rails stay put.
        var keyed = atlas.getSprite(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, track + 0));
        var straight = atlas.getSprite(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, track + "slat"));
        inspection = shell.skin(keyed, rail, -.5F);
        for (int mask = 0; mask < (high == null ? 8 : 1); mask++) {
            if (mask == 4) {
                variants.add(variants.getFirst());
                continue;
            }
            var deck = mask == 0 ? straight : atlas.getSprite(Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, track + mask));
            /// A two-sided feed receives a pair of rollers. At a bend, one bearing marks the turn.
            if ((mask & 3) == 3) variants.add(shell.skin(deck, drum, 0));
            else variants.add(shell.skin(deck, rail, mask == 0 ? 0 : -.5F));
        }
    }

    /// The side UVs occupy rows 8..14. Pack the oiler in 0..6 of the same animation
    /// so all straight rails, inclines and corners share a single ticking sprite.
    private record Shell(BlockStateModel flat, List<BakedQuad> quads, Direction high, Direction right,
                         TextureAtlasSprite top, TextureAtlasSprite side, TextureAtlasSprite end) {
        Part skin(TextureAtlasSprite deck, TextureAtlasSprite rail, float rowOffset) {
            var faces = quads.stream().map(q -> {
                var face = q.materialInfo().sprite();
                if (face == top) return transform(q, high, deck, false, 0);
                if (face == side && q.direction().getAxis() == right.getAxis())
                    return transform(q, high, rail, q.direction() == right, rowOffset);
                // Feed ends and the underside share the matte return panel. The
                // oiler belongs on a side bearing, not on the terminal apron.
                if (face == side) return transform(q, high, end, false, -.5F);
                return high == null ? q : shear(q, high);
            }).toList();
            return new Part(faces, flat.particleMaterial(), flat.materialFlags());
        }
    }

    /// A shear leaves BOTH ends vertical. A rotated thick cuboid projects through its neighbour.
    private static Vector3fc lift(Vector3fc p, Direction high) {
        return new Vector3f(p).add(0, .5F + high.getStepX() * (p.x() - .5F)
                + high.getStepZ() * (p.z() - .5F), 0);
    }

    private static BakedQuad shear(BakedQuad q, Direction high) {
        return new BakedQuad(lift(q.position0(), high), lift(q.position1(), high),
                lift(q.position2(), high), lift(q.position3(), high),
                q.packedUV0(), q.packedUV1(), q.packedUV2(), q.packedUV3(), q.direction(), q.materialInfo());
    }

    private static BakedQuad transform(BakedQuad q, Direction high, TextureAtlasSprite sprite, boolean reverse, float rowOffset) {
        var m = q.materialInfo();
        if (sprite == null || sprite == m.sprite()) return high == null ? q : shear(q, high);
        var replacement = new BakedQuad.MaterialInfo(sprite, m.layer(), m.itemRenderType(), m.itemGlintRenderType(),
                m.itemGlintSpecialRenderType(), m.tintIndex(), m.shadeDirectionOverride(), m.lightEmission(), m.ambientOcclusion());
        var mapped = new BakedQuad(q.position0(), q.position1(), q.position2(), q.position3(),
                uv(q.packedUV0(), m.sprite(), sprite, reverse, rowOffset), uv(q.packedUV1(), m.sprite(), sprite, reverse, rowOffset),
                uv(q.packedUV2(), m.sprite(), sprite, reverse, rowOffset), uv(q.packedUV3(), m.sprite(), sprite, reverse, rowOffset),
                q.direction(), replacement);
        return high == null ? mapped : shear(mapped, high);
    }

    private static long uv(long packed, TextureAtlasSprite old, TextureAtlasSprite sprite, boolean reverse, float rowOffset) {
        float u = (UVPair.unpackU(packed) - old.getU0()) / (old.getU1() - old.getU0());
        float v = (UVPair.unpackV(packed) - old.getV0()) / (old.getV1() - old.getV0());
        return UVPair.pack(sprite.getU(reverse ? 1 - u : u), sprite.getV(v + rowOffset));
    }

    private static boolean feeds(BlockAndTintGetter world, BlockPos pos, Direction side, boolean rear) {
        var adjacent = pos.relative(side);
        var same = world.getBlockState(adjacent);
        if (same.is(ContentRegistry.PAIRING_DRUM.get()) || same.is(ContentRegistry.LOT_GATE.get()))
            return same.getValue(TransportBlock.FACING) == side.getOpposite();
        if (same.getBlock() instanceof TransportBlock.Splitter) {
            return same.getValue(TransportBlock.FACING) != side;
        }
        if (same.getBlock() instanceof TransportBlock.Belt) {
            if (rear && same.getValue(TransportBlock.SLOPE) == Slope.FLAT
                    && same.getValue(TransportBlock.FACING).getAxis() != side.getAxis()
                    && SpurArmBlock.sideTo(world.getBlockState(adjacent.above()), side.getOpposite())) return true;
            return same.getValue(TransportBlock.FACING) == side.getOpposite()
                    && same.getValue(TransportBlock.SLOPE) != Slope.UP;
        }
        /// 平带只从正后方的箱桶取料，接纹不表示仓中有货。
        if (!same.isAir()) return rear && (WorksCrateBlock.dock(same) || same.is(Blocks.CHEST)
                || same.is(ContentRegistry.STOCK_GATE.get()) || same.is(ContentRegistry.STACKER.get())
                || same.is(ContentRegistry.BANDER.get()));
        var below = world.getBlockState(adjacent.below());
        return below.getBlock() instanceof TransportBlock.Belt
                && below.getValue(TransportBlock.SLOPE) == Slope.UP
                && below.getValue(TransportBlock.FACING) == side.getOpposite();
    }

    @Override
    public void collectParts(BlockAndTintGetter world, BlockPos pos, BlockState state, RandomSource random,
                             List<BlockStateModelPart> output) {
        int mask = 0;
        if (variants.size() > 1 && world != null && pos != null) {
            Direction exit = state.getValue(TransportBlock.FACING);
            if (feeds(world, pos, exit.getCounterClockWise(), false)) mask |= 1;
            if (feeds(world, pos, exit.getClockWise(), false)) mask |= 2;
            if (mask != 0 && feeds(world, pos, exit.getOpposite(), true)) mask |= 4;
        }
        if (mask == 0 && world != null && pos != null) {
            boolean x = state.getValue(TransportBlock.FACING).getAxis() == Direction.Axis.X;
            int along = x ? pos.getX() : pos.getZ();
            int lane = x ? pos.getZ() : pos.getX();
            if (ConveyorMotion.serviceBearing(along, lane)) {
                output.add(inspection);
                return;
            }
        }
        output.add(variants.get(mask));
    }

    public BlockStateModelPart singleInlet(Direction exit, Direction inlet) {
        if (variants.size() > 1) {
            if (inlet == exit.getCounterClockWise()) return variants.get(1);
            if (inlet == exit.getClockWise()) return variants.get(2);
        }
        return variants.getFirst();
    }

    @Override public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
        output.add(variants.getFirst());
    }

    @Override public Material.Baked particleMaterial() { return source.particleMaterial(); }
    @Override public int materialFlags() { return source.materialFlags(); }

    private record Part(List<BakedQuad> faces, Material.Baked particleMaterial, int materialFlags)
            implements BlockStateModelPart {
        @Override public boolean useAmbientOcclusion() { return false; }
        @Override public List<BakedQuad> getQuads(Direction side) { return side == null ? faces : List.of(); }
    }
}
