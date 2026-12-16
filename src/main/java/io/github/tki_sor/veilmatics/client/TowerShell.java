package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.SheetMetal.*;

import com.mojang.blaze3d.platform.Transparency;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.RiserGlassBlock;
import io.github.tki_sor.veilmatics.server.SurgeTankBlock;
import java.util.List;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;

/// One cap, one foundation and continuous panes. A detached upper course
/// acquires its own sealed foot as soon as the course beneath is removed.
@SuppressWarnings("deprecation")
final class TowerShell implements BlockStateModel {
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
        boolean above = level.getBlockState(pos.above()).getBlock() instanceof RiserGlassBlock;
        if (!extension) {
            // Do not alter the shape of a player's standalone accumulator.
            if (!above) source.collectParts(level,pos,state,random,out);
            else for (var panel : dies.plinth) out.add(panel);
            return;
        }
        var below = level.getBlockState(pos.below()).getBlock();
        boolean bottom = !(below instanceof RiserGlassBlock || below instanceof SurgeTankBlock);
        int cut = (above ? 1 : 0) | (bottom ? 2 : 0);
        for (int i = 0; i < 4; i++) {
            out.add(dies.sections[cut][i]);
            out.add(above ? dies.collar[i] : dies.cap[i]);
            if (bottom) out.add(dies.heel[i]);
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
        final int flags;

        Dies(SheetMetal press, Ink glass) {
            for (int i = 0; i < 4; i++) {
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
