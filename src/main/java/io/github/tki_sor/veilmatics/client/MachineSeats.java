package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.platform.Transparency;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.SeatCasting.Mill;
import io.github.tki_sor.veilmatics.client.SeatCasting.Piece;
import io.github.tki_sor.veilmatics.server.CellEnvelope;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/// One set of stationary, block-lit fittings per orientation, independent of
/// recipe, speed and fuel. A full machine hall adds no moving collar geometry.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class MachineSeats {
    // Exterior winding in Direction ordinal order (down, up, north, south, west, east).
    private static final int[][] VERTICES = {
            {0,1,5,4}, {2,6,7,3}, {0,2,3,1}, {4,5,7,6}, {0,4,6,2}, {1,3,7,5}
    };
    private static final Direction[] SIDES = Direction.values();
    private final Material.Baked atlas;
    private final BakedQuad.MaterialInfo solid;

    private MachineSeats(Material.Baked atlas) {
        this.atlas = atlas;
        solid = BakedQuad.MaterialInfo.of(atlas, Transparency.NONE, -1, null, 0, false);
    }

    @SubscribeEvent public static void bake(ModelEvent.ModifyBakingResult event) {
        var sprite = event.getBlockAtlasPreparations().getSprite(
                Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "block/fluid_pipe"));
        if (sprite == null) return;
        var seats = new MachineSeats(new Material.Baked(sprite, false));
        var models = event.getBakingResult().blockStateModels();
        var casing = ContentRegistry.RETURN_CASING.get();
        var blank = models.get(casing.defaultBlockState());
        if (blank != null) {
            var housing = FittedHousing.jacket(blank,seats);
            for (var state : casing.getStateDefinition().getPossibleStates())
                models.replace(state,housing);
        }
        models.computeIfPresent(ContentRegistry.CELL_RACK.get().defaultBlockState(),
                (state, model) -> FittedHousing.shelf(model, seats));
        seats.attach(event, ContentRegistry.INDUSTRIAL_ANALYZER.get(), Mill.ANALYZER);
        seats.attach(event, ContentRegistry.RIFFLE_TABLE.get(), Mill.RIFFLE);
        seats.attach(event, ContentRegistry.CRYSTAL_RETORT.get(), Mill.RETORT);
        seats.attach(event, ContentRegistry.PLATING_BATH.get(), Mill.PLATING);
        seats.attach(event, ContentRegistry.OPTICAL_POLISHER.get(), Mill.PLATING);
        seats.attach(event, ContentRegistry.BUCKET_DOCK.get(), Mill.PLATING);
        seats.attach(event, ContentRegistry.GLASS_KILN.get(), Mill.PLATING);
        seats.attach(event, ContentRegistry.REFLUX_STILL.get(), Mill.REFLUX);
        seats.attach(event, ContentRegistry.SUNWELL.get(), Mill.SOLAR);
        seats.attach(event, ContentRegistry.RIVER_PUMP.get(), Mill.PUMP);
        seats.attach(event, ContentRegistry.RELAY_PUMP.get(), Mill.RELAY);
        seats.attach(event, ContentRegistry.ROCK_CONDENSER.get(), Mill.QUENCH);
        seats.attach(event, ContentRegistry.THERMOPILE.get(), Mill.QUENCH);
        seats.attach(event, ContentRegistry.LAVA_LADLE.get(), Mill.LADLE);
        seats.attach(event, ContentRegistry.ELECTROLYSIS_CELL.get(), Mill.CELL);
        seats.attach(event, ContentRegistry.STEAM_GENERATOR.get(), Mill.BOILER);
        seats.attach(event, ContentRegistry.STEAM_DRUM.get(), Mill.DRUM);
        seats.attach(event, ContentRegistry.IMPULSE_TURBINE.get(), Mill.THROTTLE);
        seats.attach(event, ContentRegistry.ALLOY_FURNACE.get(), Mill.FURNACE);
        seats.attach(event, ContentRegistry.BLAST_FOUNDRY.get(), Mill.FURNACE);
    }

    private void attach(ModelEvent.ModifyBakingResult event, Block machine, Mill mill) {
        var models = event.getBakingResult().blockStateModels();
        var fitted = new EnumMap<Direction, BlockStateModelPart[]>(Direction.class);
        var leads = new EnumMap<Direction, BlockStateModelPart[]>(Direction.class);
        for (var state : machine.getStateDefinition().getPossibleStates()) {
            var source = models.get(state);
            if (source == null) continue;
            var front = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            var parts = fitted.computeIfAbsent(front, dir -> profiles(mill, dir, false));
            var terminals = switch (mill) {
                case RIFFLE, SOLAR, THROTTLE, DRUM -> parts;
                default -> leads.computeIfAbsent(front, dir -> profiles(mill, dir, true));
            };
            models.put(state, IntakeShell.wrap(source, parts, terminals));
        }
    }

    private BlockStateModelPart[] profiles(Mill mill, Direction front, boolean cable) {
        int turns = switch (front) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> throw new IllegalArgumentException("Non-horizontal machine");
        };
        var parts = new BlockStateModelPart[6];
        for (var side : SIDES) {
            var port = CellEnvelope.port(front, side);
            var pieces = cable ? SeatCasting.terminal(mill, port) : SeatCasting.pieces(mill, port);
            if (pieces.isEmpty()) continue;
            var aimed = new ArrayList<Piece>(pieces.size());
            for (var p : pieces) {
                for (int i = 0; i < turns; ++i) p = p.turn();
                aimed.add(p);
            }
            parts[side.ordinal()] = cast(aimed);
        }
        return parts;
    }

    BlockStateModelPart cast(List<Piece> pieces) {
        var quads = new ArrayList<BakedQuad>();
        for (var p : pieces) {
            for (int plane = 0; plane < 6; plane++) {
                if (!p.covered(plane, pieces)) quads.add(face(p, SIDES[plane]));
            }
        }
        return new Fitting(List.copyOf(quads), atlas, solid.flags());
    }

    private static Vector3f corner(Piece p, int i) {
        return new Vector3f(p.x()+((i&1)==0 ? 0 : p.w()), p.y()+((i&2)==0 ? 0 : p.h()),
                p.z()+((i&4)==0 ? 0 : p.d())).mul(.0625f);
    }

    /// Sample the same opaque swatches as the pipe's gland, never the blue glass.
    private BakedQuad face(Piece p, Direction face) {
        boolean top = face == Direction.UP;
        int colour = switch (p.finish()) {
            case IRON -> top ? 0x0A : 0x0B;
            case BLACK -> top ? 0x09 : 0x08;
            case BRASS -> top ? 0x1B : 0x18;
            case TEAL -> top ? 0xD3 : 0xD4;
        };
        var sprite = atlas.sprite();
        float u0 = sprite.getU(((colour & 15) + .3f) / 16);
        float u1 = sprite.getU(((colour & 15) + .7f) / 16);
        float v0 = sprite.getV(((colour >> 4) + .3f) / 16);
        float v1 = sprite.getV(((colour >> 4) + .7f) / 16);
        var v = VERTICES[face.ordinal()];
        return new BakedQuad(corner(p,v[0]), corner(p,v[1]), corner(p,v[2]), corner(p,v[3]),
                UVPair.pack(u0,v0), UVPair.pack(u1,v0), UVPair.pack(u1,v1), UVPair.pack(u0,v1), face, solid);
    }

    private record Fitting(List<BakedQuad> faces, Material.Baked particleMaterial, int materialFlags)
            implements BlockStateModelPart {
        @Override public boolean useAmbientOcclusion() { return false; }
        @Override public List<BakedQuad> getQuads(@Nullable Direction side) {
            return side == null ? faces : List.of();
        }
    }
}
