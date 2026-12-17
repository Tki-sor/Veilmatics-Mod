package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.SheetMetal.*;

import com.mojang.blaze3d.platform.Transparency;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.CisternBlock;
import io.github.tki_sor.veilmatics.server.FinBankBlock;
import io.github.tki_sor.veilmatics.server.RiserGlassBlock;
import io.github.tki_sor.veilmatics.server.SurgeTankBlock;
import io.github.tki_sor.veilmatics.server.WetTowerBlock;
import java.util.List;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;

/// One cap, one foundation and continuous panes. A detached upper course
/// acquires its own sealed foot as soon as the course beneath is removed.
@SuppressWarnings("deprecation")
final class TowerShell implements BlockStateModel {
    private static final Direction[] WALLS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private final BlockStateModel source;
    private final Dies dies;
    private final boolean extension;

    static void fit(ModelEvent.ModifyBakingResult event) {
        var sheet = Ink.find(event,"apron_fold", Transparency.NONE);
        var palette = Ink.find(event,"works_enamel", Transparency.NONE);
        var glass = Ink.find(event,"tower_crystal", Transparency.TRANSLUCENT);
        if (sheet == null || palette == null || glass == null) return;
        var dies = new Dies(new SheetMetal(palette,sheet), glass);
        var models = event.getBakingResult().blockStateModels();
        models.computeIfPresent(ContentRegistry.CISTERN.get().defaultBlockState(),
                (s,m) -> new CisternShell(m,new SheetMetal(palette,sheet),glass));
        for (var state : ContentRegistry.SURGE_TANK.get().getStateDefinition().getPossibleStates())
            models.computeIfPresent(state, (s,m) -> new TowerShell(m,dies,false));
        for (var state : ContentRegistry.RISER_GLASS.get().getStateDefinition().getPossibleStates())
            models.computeIfPresent(state, (s,m) -> new TowerShell(m,dies,true));
    }

    private TowerShell(BlockStateModel source, Dies dies, boolean extension) {
        this.source = source;
        this.dies = dies;
        this.extension = extension;
    }

    @Override public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
                                       List<BlockStateModelPart> out) {
        if (level == null || pos == null) {
            collectParts(random,out);
            return;
        }
        var over = level.getBlockState(pos.above());
        boolean above = over.getBlock() instanceof RiserGlassBlock;
        if (!extension) {
            // Do not alter the shape of a player's standalone accumulator.
            if (!above) source.collectParts(level,pos,state,random,out);
            else for (var panel : dies.plinth) out.add(panel);
            return;
        }
        var below = level.getBlockState(pos.below());
        boolean bottom = !(below.getBlock() instanceof RiserGlassBlock || below.getBlock() instanceof SurgeTankBlock);
        if (IntakeShell.meter(over, Direction.DOWN)) out.add(dies.neck);
        if (IntakeShell.meter(below, Direction.UP)) out.add(dies.pad);
        var cursor = new BlockPos.MutableBlockPos();
        int cut = (above ? 1 : 0) | (bottom ? 2 : 0);
        for (int i = 0; i < 4; i++) {
            out.add(dies.sections[cut][i]);
            out.add(above ? dies.collar[i] : dies.cap[i]);
            if (bottom) out.add(dies.heel[i]);
            var side = WALLS[i];
            if (IntakeShell.meter(level.getBlockState(cursor.setWithOffset(pos, side)), side.getOpposite()))
                out.add(dies.gauge[i]);
        }
    }

    /// IntakeShell already has this neighbour. Only mate a real cooling plate or gauge
    /// facing into the tank, never the loose end of the next bank.
    void mount(Direction side, BlockState part, List<BlockStateModelPart> out) {
        var back = side.getOpposite();
        boolean wet = part.getBlock() instanceof WetTowerBlock && part.getValue(WetTowerBlock.FACING) == back;
        if (!wet && !(part.getBlock() instanceof CisternBlock) && !IntakeShell.meter(part, back)
                && !(part.getBlock() instanceof FinBankBlock && part.getValue(FinBankBlock.FACING) == back)) return;
        if (side == Direction.UP) out.add(dies.lid);
        else if (side.getAxis().isHorizontal()) {
            int i = switch (side) { case NORTH -> 0; case EAST -> 1; case SOUTH -> 2; default -> 3; };
            out.add(wet ? dies.wet[i] : dies.plate[i]);
        }
    }

    @Override public void collectParts(RandomSource random, List<BlockStateModelPart> out) {
        source.collectParts(random, out);
    }
    @Override public Material.Baked particleMaterial() { return source.particleMaterial(); }
    @Override public int materialFlags() { return source.materialFlags() | dies.flags; }

    private static final class Dies {
        final Part[] plinth = new Part[4], collar = new Part[4], cap = new Part[4], heel = new Part[4];
        final Part[][] sections = new Part[4][4];
        final Part[] wet = new Part[4], plate = new Part[4], gauge = new Part[4];
        final Part lid, neck, pad;
        final int flags;

        Dies(SheetMetal press, Ink glass) {
            lid = press.press(0, m -> m.frame(NAVY,15.31f,16, 5,5,11,11));
            neck = press.press(0, m -> m.frame(NAVY,15.61f,16, 6,6,10,10));
            pad = press.press(0, m -> m.frame(INK,0,.16f, 6,6,10,10));
            for (int i = 0; i < 4; i++) {
                wet[i] = press.press(i, m -> TowerPress.shoe(m, 2.25f,2.31f,6.6f,2.04f));
                plate[i] = press.press(i, m -> TowerPress.shoe(m, 3,5,11,2.04f));
                gauge[i] = press.press(i, m -> TowerPress.shoe(m, 1.42f,5,11,3));
                plinth[i] = press.press(i, m -> TowerPress.base(m,glass));
                collar[i] = press.press(i, TowerPress::collar);
                cap[i] = press.press(i, m -> TowerPress.crown(m,glass));
                heel[i] = press.press(i, TowerPress::heel);
                for (int cut = 0; cut < 4; cut++) {
                    boolean end = (cut & 1) == 0, start = (cut & 2) != 0;
                    sections[cut][i] = press.press(i, m -> TowerPress.section(m,glass,start,end));
                }
            }
            flags = plinth[0].materialFlags() | sections[0][0].materialFlags() | cap[0].materialFlags();
        }
    }
}
