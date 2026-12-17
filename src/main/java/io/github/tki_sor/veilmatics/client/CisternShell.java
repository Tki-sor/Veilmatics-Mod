package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.SheetMetal.*;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.tki_sor.veilmatics.server.CisternBlock;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.SurgeTankBlock;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/// Neighbouring chambers share the roof and skirt. Only outside walls get
/// inspection glass. Part selection runs at section bake, not in the fluid pass.
@SuppressWarnings("deprecation")
final class CisternShell implements BlockStateModel {
    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private final BlockStateModel source;
    private final Part[] wall = new Part[4], end = new Part[4], joint = new Part[4], tap = new Part[4];
    private final Part[] rim = new Part[4], corner = new Part[4], foot = new Part[4];
    private final Part[] hem = new Part[4], ledge = new Part[4];
    private final Part floor, hatch, neck, pad;
    private final int flags;

    CisternShell(BlockStateModel source, SheetMetal press, Ink glass) {
        this.source = source;
        floor = press.press(0, p -> {
            p.face(NAVY,2, 0,0,16,16);
            p.face(INK,.125f, 0,16,16,0);
        });
        hatch = press.press(0, p -> {
            p.quad(glass, p.at(3,14,3),p.at(3,14,13),p.at(13,14,13),p.at(13,14,3),
                    glass.uv(3,3),glass.uv(3,13),glass.uv(13,13),glass.uv(13,3));
            p.frame(INK,13.82f,15,3,3,13,13);
        });
        neck = press.press(0, p -> p.raised(NAVY,BRONZE,14,16,5,5,11,11));
        pad = press.press(0, p -> p.frame(INK,0,.15f,5,5,11,11));
        for (int i = 0; i < 4; ++i) {
            wall[i] = press.press(i, p -> {
                TowerPress.pane(p,glass,2,14, .75f,1,15.25f,1);
                p.side(SLATE,2,14, 0,.75f,.76f,.75f);
                p.side(SLATE,2,14, 15.24f,.75f,16,.75f);
                for (int y = 4; y <= 12; y += 2)
                    p.side(y == 8 ? GREY : ZINC,y-.125f,y+.125f, .42f,.72f,y == 8 ? 2 : 1.25f,.72f);
            });
            end[i] = press.press(i, p -> {
                p.frame(NAVY,2,14, .05f,.05f,1.875f,1.875f);
                p.side(STEEL,2,14, .12f,.025f,1,.025f);
                p.side(BRONZE,2,3, .16f,.01f,1.75f,.01f);
            });
            joint[i] = press.press(i, p -> {
                p.side(NAVY,2,14, 16,.625f,0,.625f);
                p.enamel(INK,p.at(0,14,0),p.at(16,14,0),p.at(13,14,3),p.at(3,14,3));
            });
            tap[i] = press.press(i, p -> {
                p.raised(INK,STEEL,5,11, 5,.32f,11,1.16f);
                p.raised(BRONZE,COPPER,6,10, 6,0,10,.36f);
            });
            rim[i] = press.press(i, p -> {
                p.fold(p.at(0,15,0), p.at(3,15,3), p.at(13,15,3), p.at(16,15,0));
                p.side(SLATE,13.84f,15, 0,.06f,16,.06f);
                p.side(NAVY,13.84f,15, 13,3,3,3);
            });
            corner[i] = press.press(i, p -> p.raised(BRONZE,COPPER,15,15.82f, .26f,.26f,2,2));
            foot[i] = press.press(i, p -> {
                p.side(INK,.12f,.8f, 0,.35f,16,.35f);
                p.side(SLATE,.8f,2.02f, 0,.25f,16,.25f);
                p.face(STEEL,2.02f,0,.25f,16,1);
            });
            hem[i] = press.press(i, p -> p.side(SLATE,0,2, 0,.45f,16,.45f));
            ledge[i] = press.press(i, p -> {
                p.side(NAVY,14,16, 0,.45f,16,.45f);
                p.side(STEEL,15.7f,16, 0,.43f,16,.43f);
            });
        }
        flags = source.materialFlags() | hatch.materialFlags() | rim[0].materialFlags() | wall[0].materialFlags();
    }

    @Override public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
                                       List<BlockStateModelPart> out) {
        if (level == null || pos == null) {
            collectParts(random, out);
            return;
        }
        assemble(pos, level::getBlockState, out);
    }

    /// The same wall, skirt and service connections on the workbench and in a chunk.
    void assemble(BlockPos pos, Function<BlockPos, BlockState> blocks, List<BlockStateModelPart> out) {
        var above = blocks.apply(pos.above());
        var below = blocks.apply(pos.below());
        boolean top = !(above.getBlock() instanceof CisternBlock);
        boolean base = !(below.getBlock() instanceof CisternBlock);
        out.add(floor);
        if (top) out.add(hatch);
        if (above.getBlock() instanceof SurgeTankBlock || IntakeShell.meter(above,Direction.DOWN)) out.add(neck);
        if (below.getBlock() instanceof SurgeTankBlock || IntakeShell.meter(below,Direction.UP)) out.add(pad);
        int open = 0;
        var cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 4; i++) {
            var side = SIDES[i];
            var other = blocks.apply(cursor.setWithOffset(pos,side));
            if (top) out.add(rim[i]);
            if (other.getBlock() instanceof CisternBlock) out.add(joint[i]);
            else {
                open |= 1 << i;
                out.add(wall[i]);
                if (!top) out.add(ledge[i]);
                out.add(base ? foot[i] : hem[i]);
                if (other.getBlock() instanceof SurgeTankBlock || IntakeShell.meter(other,side.getOpposite()))
                    out.add(tap[i]);
            }
        }
        for (int i = 0; i < 4; i++) {
            if ((open & 1 << i) == 0 || (open & 1 << ((i + 3) & 3)) == 0) continue;
            out.add(end[i]);
            if (top) out.add(corner[i]);
        }
    }

    @Override public void collectParts(RandomSource random, List<BlockStateModelPart> out) {
        source.collectParts(random,out);
    }
    @Override public Material.Baked particleMaterial() { return source.particleMaterial(); }
    @Override public int materialFlags() { return flags; }

    /// Neither a hidden storey nor the interior of a large full bank needs
    /// dynamic geometry. A cutaway can still reveal any compartment from above.
    static boolean exposed(ProcessBuffer entity, Vec3 camera) {
        var here = entity.getBlockPos();
        var level = entity.getLevel();
        if (level == null) return false;
        if (here.getY() == WorkshopCutaway.ceiling()) return true;
        if (camera.y > here.getY() && !closed(PowerCableBlock.loaded(level,here.above()))) return true;
        var at = new BlockPos.MutableBlockPos();
        var x = camera.x < here.getX() + .5 ? Direction.WEST : Direction.EAST;
        var z = camera.z < here.getZ() + .5 ? Direction.NORTH : Direction.SOUTH;
        return !closed(PowerCableBlock.loaded(level,at.setWithOffset(here,x)))
                || !closed(PowerCableBlock.loaded(level,at.setWithOffset(here,z)));
    }

    private static boolean closed(BlockState state) {
        return state != null && state.getBlock() instanceof CisternBlock;
    }

    static void draw(SolidView eye, PoseStack.Pose pose, VertexConsumer out, int light, float fill, boolean close) {
        float y = .127f + .707f * fill;
        LiquidMesh.solid(eye,pose,out,light,.069f,.126f,.069f,.931f,y,.931f,0xFF409BB1,0xFF246D89,0xFF194158);
        if (!close || eye.y() < y) return;
        LiquidMesh.solid(eye,pose,out,light,.224f,y,.33f,.307f,y+.024f,.67f,0xFFD9995A,0xFF825442,0xFF513229);
        LiquidMesh.cap(pose,out,light,.25f,y+.025f,.405f,.28f,.595f,0xFFFFD393);
    }
}
