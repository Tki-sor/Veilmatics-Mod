package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.POWER_CABLE;
import static io.github.tki_sor.veilmatics.client.SheetMetal.*;

import com.mojang.blaze3d.platform.Transparency;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/// One unbroken insulated conductor between junctions. The original multipart
/// remains the die for elbows, tees, dead ends and crossings. Only a sleeve
/// which actually meets equipment gets a second, flared, compression fitting.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
@SuppressWarnings("deprecation")
public final class ConnectedCableModel implements BlockStateModel {
    private static final Direction[] SIDES = Direction.values();
    private final BlockStateModel source;
    private final int mask;
    private final @Nullable Part span;
    private final Part[] sockets;
    private final int flags;

    @SubscribeEvent
    public static void bake(ModelEvent.ModifyBakingResult event) {
        var models = event.getBakingResult().blockStateModels();
        var wire = Ink.find(event, "electric_socket", Transparency.NONE);
        var enamel = Ink.find(event, "works_enamel", Transparency.NONE);
        if (wire == null || enamel == null) return;
        var press = new SheetMetal(enamel, wire);
        var sockets = new Part[6];
        for (var side : SIDES)
            sockets[side.ordinal()] = press.press(0, m -> socket(m, side));

        var pieces = new ArrayList<BlockStateModelPart>();
        for (var state : POWER_CABLE.get().getStateDefinition().getPossibleStates()) {
            int mask = ConnectedPipeModel.ports(state);
            var base = models.get(state);
            if (base == null || mask == 0) continue;
            // Do not impose our three-pixel profile on a replacement cable.
            pieces.clear();
            base.collectParts(RandomSource.create(0), pieces);
            int arms = 0;
            for (var piece : pieces) for (var quad : piece.getQuads(null))
                if (quad.materialInfo().sprite() == wire.atlas().sprite()) arms++;
            if (arms != 4 * Integer.bitCount(mask)) continue;

            var axis = SIDES[Integer.numberOfTrailingZeros(mask)];
            var span = mask == ((1 << axis.ordinal()) | (1 << axis.getOpposite().ordinal()))
                    ? press.press(0, m -> conductor(m, wire, axis)) : null;
            models.put(state, new ConnectedCableModel(base, mask, span, sockets));
        }
    }

    private ConnectedCableModel(BlockStateModel source, int mask, @Nullable Part span, Part[] sockets) {
        this.source = source;
        this.mask = mask;
        this.span = span;
        this.sockets = sockets;
        flags = source.materialFlags() | sockets[0].materialFlags() | (span == null ? 0 : span.materialFlags());
    }

    @Override
    public void collectParts(BlockAndTintGetter world, BlockPos pos, BlockState state, RandomSource random,
                             List<BlockStateModelPart> output) {
        collectParts(random, output);
        if (world == null || pos == null) return;
        for (int bits = mask; bits != 0; bits &= bits - 1) {
            int i = Integer.numberOfTrailingZeros(bits);
            var peer = world.getBlockState(pos.relative(SIDES[i]));
            // The server's sleeve already accounts for player-configured
            // faces. Do not second-guess it from default facing or read BEs.
            if (!(peer.getBlock() instanceof PowerCableBlock)
                    && (PowerCableBlock.isProbeTarget(peer) || PowerCableBlock.isSource(peer)))
                output.add(sockets[i]);
        }
    }

    @Override public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
        if (span == null) source.collectParts(random, output);
        else output.add(span);
    }

    @Override public Material.Baked particleMaterial() { return source.particleMaterial(); }
    @Override public int materialFlags() { return flags; }

    /// Clockwise from the back of the socket; u cross v points out along s.
    private static Vector3f corner(Direction s, int edge, float radius, float t) {
        float u = ((edge + 1) & 2) == 0 ? -radius : radius;
        float v = (edge & 2) == 0 ? -radius : radius;
        return (switch (s) {
            case NORTH -> new Vector3f(8 - u, 8 + v, 16 - t);
            case SOUTH -> new Vector3f(8 + u, 8 + v, t);
            case EAST -> new Vector3f(t, 8 + v, 8 - u);
            case WEST -> new Vector3f(16 - t, 8 + v, 8 + u);
            case UP -> new Vector3f(8 + u, t, 8 - v);
            case DOWN -> new Vector3f(8 + u, 16 - t, 8 + v);
        }).mul(.0625f);
    }

    private static void conductor(SheetMetal m, Ink wire, Direction s) {
        // Same mirror-symmetric insulation–copper–insulation cut as the
        // ordinary six-pixel arm. No end faces between adjacent lengths.
        for (int i = 0; i < 4; i++) {
            m.quad(wire, corner(s,i,1.5f,0), corner(s,i+1,1.5f,0),
                    corner(s,i+1,1.5f,16), corner(s,i,1.5f,16),
                    wire.uv(10.1f,3.02f), wire.uv(10.1f,7.98f),
                    wire.uv(10.9f,7.98f), wire.uv(10.9f,3.02f));
        }
    }

    /// A short taper, a single copper crimp and a dark rubber seat. Only
    /// the exposed skin is baked: no nested cubes or coincident shoulders.
    private static void socket(SheetMetal m, Direction s) {
        for (int i = 0; i < 4; i++) {
            var a = corner(s,i,1.5f,13.25f);
            var b = corner(s,i+1,1.5f,13.25f);
            var c = corner(s,i+1,2.30f,14.35f);
            var d = corner(s,i,2.30f,14.35f);
            var e = corner(s,i+1,2.30f,15.05f);
            var f = corner(s,i,2.30f,15.05f);
            m.enamel(SLATE,a,b,c,d);
            m.enamel(COPPER,d,c,e,f);
            m.enamel(INK,f,e,corner(s,i+1,2.30f,15.98f),corner(s,i,2.30f,15.98f));
        }
        m.enamel(NAVY,corner(s,0,2.30f,15.98f),corner(s,1,2.30f,15.98f),
                corner(s,2,2.30f,15.98f),corner(s,3,2.30f,15.98f));
    }
}
