package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.SheetMetal.*;
import static io.github.tki_sor.veilmatics.simulation.RainSeam.*;

import com.mojang.blaze3d.platform.Transparency;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.RainCrownBlock;
import io.github.tki_sor.veilmatics.server.RainCrownBlock.Phase;
import io.github.tki_sor.veilmatics.server.RainTroughBlock;
import java.util.List;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import org.jspecify.annotations.Nullable;

/// Only the exposed perimeter receives an upstand. No neighbour data is
/// added to the save or wire; all cuts are pressed once at atlas reload.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
@SuppressWarnings("deprecation")
public final class ApronModel implements BlockStateModel {
    private static final Direction[] SIDE = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final Tile[] GUTTER = new Tile[4 * 24];
    static {
        for (int i = 0; i < GUTTER.length; i++)
            GUTTER[i] = new Tile(i / 24, i / 8 % 3, i & 7);
    }

    private final Dies dies;
    private final Tile tile;
    private final Part base;
    private final @Nullable Part mouth;

    @SubscribeEvent
    public static void bake(ModelEvent.ModifyBakingResult event) {
        var sheet = Ink.find(event, "apron_fold", Transparency.NONE);
        var palette = Ink.find(event, "works_enamel", Transparency.NONE);
        var water = Ink.find(event, "rain_current", Transparency.NONE);
        if (sheet == null || palette == null || water == null) return;
        var dies = new Dies(new SheetMetal(palette, sheet), water);
        var models = event.getBakingResult().blockStateModels();
        for (Block block : List.of(ContentRegistry.RAIN_TROUGH.get(), ContentRegistry.RAIN_CROWN.get()))
            for (var state : block.getStateDefinition().getPossibleStates())
                models.put(state, new ApronModel(dies, state));
    }

    private ApronModel(Dies dies, BlockState state) {
        this.dies = dies;
        this.tile = profile(state);
        base = tile.down() == MOUTH ? dies.throat : dies.sheet;
        mouth = tile.down() == MOUTH ? dies.grate(state) : null;
    }

    private static Tile profile(BlockState state) {
        if (state.getBlock() instanceof RainCrownBlock)
            return state.getValue(RainCrownBlock.PHASE) == Phase.RAIN
                    && state.getValue(RainCrownBlock.FLOW) > 0 ? WET : DRY;
        if (!(state.getBlock() instanceof RainTroughBlock)) return VOID;
        int slot = state.getValue(RainTroughBlock.FACING).get2DDataValue() ^ 2;
        return GUTTER[slot * 24 + state.getValue(RainTroughBlock.ROUTE) * 8 + state.getValue(RainTroughBlock.JOINS)];
    }

    @Override public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
                                       List<BlockStateModelPart> out) {
        if (level == null || pos == null) {
            collectParts(random, out);
            return;
        }
        Tile n = profile(level.getBlockState(pos.north())), e = profile(level.getBlockState(pos.east()));
        Tile s = profile(level.getBlockState(pos.south())), w = profile(level.getBlockState(pos.west()));
        int open = assemble(n,e,s,w,out);
        for (int i = 0; i < 4; i++) {
            int left = (i + 3) & 3;
            if ((open & ((1 << i) | (1 << left))) != 0) continue;
            var diagonal = pos.relative(SIDE[i]).relative(SIDE[left]);
            if (profile(level.getBlockState(diagonal)) == VOID) out.add(dies.inside[i]);
        }
    }

    @Override public void collectParts(RandomSource random, List<BlockStateModelPart> out) {
        assemble(VOID, VOID, VOID, VOID, out);
    }

    private int assemble(Tile north, Tile east, Tile south, Tile west, List<BlockStateModelPart> out) {
        Edge n = between(tile,0,north), e = between(tile,1,east);
        Edge s = between(tile,2,south), w = between(tile,3,west);
        out.add(base);
        int size;
        if (mouth != null) {
            size = Size.SUMP.ordinal();
            out.add(mouth);
        } else {
            size = Math.max(Math.max(n.size().ordinal(), e.size().ordinal()),
                    Math.max(s.size().ordinal(), w.size().ordinal()));
            boolean pouring = n.cut() == Cut.POURING || e.cut() == Cut.POURING
                    || s.cut() == Cut.POURING || w.cut() == Cut.POURING;
            out.add(dies.center[size][pouring ? 1 + tile.down() : 0]);
        }
        int open = (north == VOID ? 1 : 0) | (east == VOID ? 2 : 0)
                | (south == VOID ? 4 : 0) | (west == VOID ? 8 : 0);
        for (int i = 0; i < 4; i++) {
            var edge = switch (i) { case 0 -> n; case 1 -> e; case 2 -> s; default -> w; };
            if (mouth != null) {
                out.add(dies.arch[i]);
                if (edge.cut() == Cut.RECEIVING) out.add(dies.funnel[i]);
            }
            out.add(dies.sectors[size][i][index(edge.size(), edge.cut())]);
            if ((open & (1 << i)) == 0) continue;
            boolean left = (open & 1 << ((i + 3) & 3)) != 0;
            boolean right = (open & 1 << ((i + 1) & 3)) != 0;
            out.add(dies.rims[i][(left ? 1 : 0) | (right ? 2 : 0)]);
            if (left) out.add(dies.outside[i]);
        }
        return open;
    }

    @Override public Material.Baked particleMaterial() { return base.particleMaterial(); }
    @Override public int materialFlags() { return dies.flags; }

    private static final int CUTS = Cut.values().length;
    private static int index(Size size, Cut cut) { return size.ordinal() * CUTS + cut.ordinal(); }

    private static final class Dies {
        final Part[][][] sectors = new Part[4][4][3 * CUTS];
        final Part[][] center = new Part[3][5], rims = new Part[4][4];
        final Part[] inside = new Part[4], outside = new Part[4], arch = new Part[4], funnel = new Part[4];
        final Part[] grates = new Part[Phase.values().length], shutters = new Part[16];
        final Part sheet, throat;
        final int flags;

        Part grate(BlockState state) {
            var phase = state.getValue(RainCrownBlock.PHASE);
            return phase == Phase.RAIN ? shutters[state.getValue(RainCrownBlock.FLOW)] : grates[phase.ordinal()];
        }

        Dies(SheetMetal press, Ink water) {
            sheet = press.press(0, m -> ApronPress.base(m,false));
            throat = press.press(0, m -> ApronPress.base(m,true));
            for (Phase p : Phase.values())
                if (p != Phase.RAIN) grates[p.ordinal()] = press.press(0, m -> ApronPress.crown(m,p,0));
            shutters[0] = grates[Phase.DRY.ordinal()];
            for (int i = 1; i < shutters.length; i++) {
                int flow = i;
                shutters[i] = press.press(0, m -> ApronPress.crown(m,Phase.RAIN,flow));
            }
            for (int i = 0; i < 4; i++) {
                for (int j = 0; j < 4; j++) {
                    boolean left = (j & 1) != 0, right = (j & 2) != 0;
                    rims[i][j] = press.press(i, m -> ApronPress.rim(m,left,right));
                }
                inside[i] = press.press(i, m -> ApronPress.shoe(m,false));
                outside[i] = press.press(i, m -> ApronPress.shoe(m,true));
                arch[i] = press.press(i, ApronPress::arch);
                funnel[i] = press.press(i, m -> ApronPress.stream(m,water,4.375f,11.625f,6.5f,9.5f,4.375f,6.5f,false));
            }
            for (var hub : Size.values()) {
                int h = hub.ordinal();
                float a = 8 - hub.radius, b = 8 + hub.radius;
                if (hub != Size.SUMP) {
                    center[h][0] = press.press(0, m -> m.face(INK,ApronPress.BED,a,a,b,b));
                    for (int i = 0; i < 4; i++)
                        center[h][1 + i] = press.press(i, m -> ApronPress.stream(m,water,a,b,a,b,a,b,true));
                }
                for (int i = 0; i < 4; i++) for (var edge : Size.values()) {
                    int orientation = i;
                    if (edge == Size.SUMP || edge.ordinal() > h) continue;
                    for (Cut cut : Cut.values()) {
                        if ((cut == Cut.STOP || cut == Cut.SHEET) && edge != Size.SPUR) continue;
                        sectors[h][i][index(edge,cut)] = press.press(i,
                                m -> ApronPress.sector(m,water,orientation,hub.radius,edge.radius,cut));
                    }
                }
            }
            flags = sheet.materialFlags() | grates[0].materialFlags() | funnel[0].materialFlags();
        }
    }
}
