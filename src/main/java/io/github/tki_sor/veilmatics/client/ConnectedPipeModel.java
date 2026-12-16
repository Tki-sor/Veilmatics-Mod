package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.PipeProfile.*;

import com.mojang.blaze3d.platform.Transparency;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.SaddlePipeBlock;
import io.github.tki_sor.veilmatics.server.PipeFitting;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.RiverPumpBlock;
import io.github.tki_sor.veilmatics.server.RelayPumpBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/// All shells and fittings are baked once. The same 64 bodies cover every stopcock state.
/// The recessed faces of a reservoir also get a pre-baked wall penetration.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
@SuppressWarnings("deprecation")
public final class ConnectedPipeModel implements BlockStateModel {
    private final int mask;
    private final Part body;
    private final Fittings fittings;
    private final @Nullable Direction axis;

    @SubscribeEvent
    public static void bake(ModelEvent.ModifyBakingResult event) {
        var models = event.getBakingResult().blockStateModels();
        var sprite = event.getBlockAtlasPreparations().getSprite(
                Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "block/fluid_pipe"));
        if (sprite == null) return;
        var fittings = new Fittings(new Material.Baked(sprite, false));
        var bodies = new ConnectedPipeModel[64];
        for (var state : ContentRegistry.FLUID_PIPE.get().getStateDefinition().getPossibleStates()) {
            int mask = ports(state);
            if (bodies[mask] == null) bodies[mask] = new ConnectedPipeModel(mask, fittings);
            models.put(state, bodies[mask]);
        }
        // Two arch shells and four closing plates, not 32 copies of each sweep.
        Part x = fittings.bake(shell -> shell.cross(SaddlePipeBlock.X));
        Part z = fittings.bake(shell -> shell.cross(SaddlePipeBlock.Z));
        Part[] plugs = new Part[6];
        for (var side : FACES) if (side.getAxis().isHorizontal())
            plugs[side.ordinal()] = fittings.bake(shell -> shell.bonnet(side));
        for (var state : ContentRegistry.SADDLE_PIPE.get().getStateDefinition().getPossibleStates())
            models.put(state, new Saddle(SaddlePipeBlock.upper(state) == SaddlePipeBlock.X ? x : z,
                    plugs, SaddlePipeBlock.sockets(state)));
        TowerShell.fit(event);
        var seats = new BlockStateModelPart[6];
        for (var face : FACES) {
            if (face != Direction.DOWN) seats[face.ordinal()] = fittings.bake(pipe -> pipe.reservoir(face));
        }
        for (var state : ContentRegistry.SURGE_TANK.get().getStateDefinition().getPossibleStates()) {
            var original = models.get(state);
            if (original != null) models.put(state, IntakeShell.wrap(original, seats));
        }
    }

    private ConnectedPipeModel(int mask, Fittings fittings) {
        this.mask = mask;
        this.fittings = fittings;
        body = fittings.bake(s -> s.body(mask));
        axis = Integer.bitCount(mask) == 2 && bend(mask) == null ?
                positive(FACES[Integer.numberOfTrailingZeros(mask)]) : null;
    }

    static int ports(BlockState state) {
        int result = 0;
        for (var side : FACES) if (state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))) result |= bit(side);
        return result;
    }

    @Override public void collectParts(BlockAndTintGetter world, BlockPos pos, BlockState state, RandomSource random,
                                       List<BlockStateModelPart> output) {
        output.add(body);
        if (world == null || pos == null) return;
        if ((mask & bit(Direction.UP)) != 0 && Integer.bitCount(mask) == 2 && throughDeck(world,pos)) {
            output.add(fittings.grate);
            if (state.getValue(FluidPipeBlock.SPAN)) return;
        }
        if (axis != null && state.getValue(FluidPipeBlock.SPAN)) {
            int phase = axis.getAxis().choose(pos.getX(), pos.getY(), pos.getZ()) & 3;
            if (phase == 0) {
                int line = pos.getX() + pos.getY() + pos.getZ();
                int variant = ((line >> 1) ^ (line >> 2)) & 1;
                output.add(fittings.glints[axis.getAxis().ordinal() * 2 + variant]);
            }
            if (phase == 2 && PipeFitting.metal(world, pos, state) == PipeFitting.BAND)
                output.add(fittings.clamps[axis.getAxis().ordinal()]);
            return;
        }
        for (int connected = mask; connected != 0; connected &= connected - 1) {
            int i = Integer.numberOfTrailingZeros(connected);
            var block = world.getBlockState(pos.relative(FACES[i])).getBlock();
            if (block instanceof ProcessBuffer.Host || block instanceof RiverPumpBlock || block instanceof RelayPumpBlock)
                output.add(fittings.glands[i]);
        }
    }

    /// A riser has floor on all four sides. An elbow can feed one more
    /// sleeve below a tank. Leave an open trench, a wall or a bare cliff alone.
    private boolean throughDeck(BlockAndTintGetter world, BlockPos pos) {
        var cursor = new BlockPos.MutableBlockPos();
        for (var face : FACES) {
            if (!face.getAxis().isHorizontal()) continue;
            var neighbour = world.getBlockState(cursor.setWithOffset(pos, face));
            if ((mask & bit(face)) != 0) {
                if (!FluidPipeBlock.coupled(neighbour, face.getOpposite())) return false;
            } else if (!neighbour.is(ContentRegistry.MILL_FLOOR.get())
                    && !neighbour.is(ContentRegistry.BAY_PANEL.get())
                    && !neighbour.is(ContentRegistry.SERVICE_DECK.get())) return false;
        }
        return FluidPipeBlock.coupled(world.getBlockState(cursor.setWithOffset(pos, Direction.UP)), Direction.DOWN);
    }

    @Override public void collectParts(RandomSource random, List<BlockStateModelPart> output) { output.add(body); }
    @Override public Material.Baked particleMaterial() { return fittings.atlas; }
    @Override public int materialFlags() { return body.materialFlags() | BakedQuad.FLAG_TRANSLUCENT; }

    private record Saddle(Part shell, Part[] plugs, int joined) implements BlockStateModel {
        @Override public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
            output.add(shell);
            int closed = (SaddlePipeBlock.X | SaddlePipeBlock.Z) & ~joined;
            for (; closed != 0; closed &= closed - 1) output.add(plugs[Integer.numberOfTrailingZeros(closed)]);
        }
        @Override public Material.Baked particleMaterial() { return shell.particleMaterial(); }
        @Override public int materialFlags() { return shell.materialFlags(); }
    }

    private static final class Fittings {
        private final Material.Baked atlas;
        private final BakedQuad.MaterialInfo solid, glass;
        private final Part grate;
        private final Part[] glands = new Part[6], clamps = new Part[3], glints = new Part[6];

        Fittings(Material.Baked atlas) {
            this.atlas = atlas;
            solid = BakedQuad.MaterialInfo.of(atlas, Transparency.NONE, -1, null, 0, false);
            glass = BakedQuad.MaterialInfo.of(atlas, Transparency.TRANSLUCENT, -1, null, 0, false);
            grate = bake(PipeShell::grate);
            for (var face : FACES) {
                glands[face.ordinal()] = bake(s -> s.gland(face));
                if (positive(face) != face) continue;
                int slot = face.getAxis().ordinal();
                clamps[slot] = bake(s -> s.clamp(face));
                glints[slot * 2] = bake(s -> s.glint(face, false));
                glints[slot * 2 + 1] = bake(s -> s.glint(face, true));
            }
        }

        /// Keep UVs inside the selected palette cell, even if the resource pack
        /// scales up its sheet. Never sample the neighbouring transparent swatch.
        private long uv(PipeShell.Finish finish, float x, float y) {
            var sprite = atlas.sprite();
            return UVPair.pack(sprite.getU((finish.u + x) / 16), sprite.getV((finish.v + y) / 16));
        }

        private static Vector3f vertex(Vec3 p) {
            return new Vector3f((float)p.x, (float)p.y, (float)p.z).mul(.0625f).add(.5f, .5f, .5f);
        }

        private Part bake(Consumer<PipeShell> recipe) {
            var faces = new ArrayList<BakedQuad>();
            recipe.accept(new PipeShell((finish, a, b, c, d) -> {
                var normal = b.subtract(a).cross(c.subtract(a));
                var side = Direction.getApproximateNearest(normal.x, normal.y, normal.z);
                faces.add(new BakedQuad(vertex(a), vertex(b), vertex(c), vertex(d),
                        uv(finish,.32f,.32f), uv(finish,.68f,.32f), uv(finish,.68f,.68f), uv(finish,.32f,.68f),
                        side, finish.translucent ? glass : solid));
            }));
            int flags = 0;
            for (var face : faces) flags |= face.materialInfo().flags();
            return new Part(List.copyOf(faces), atlas, flags);
        }
    }

    private record Part(List<BakedQuad> faces, Material.Baked particleMaterial, int materialFlags)
            implements BlockStateModelPart {
        @Override public boolean useAmbientOcclusion() { return false; }
        @Override public List<BakedQuad> getQuads(@Nullable Direction side) { return side == null ? faces : List.of(); }
    }
}
