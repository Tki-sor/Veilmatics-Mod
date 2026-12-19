package io.github.tki_sor.veilmatics.simulation;

import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.*;

/// On the left of the rear dovetail the quill's counter-slide rises as the
/// hob descends. Only its real guide travels higher than its casting.
public final class HobTravel {
    private HobTravel() {}
    public static final float X0=5.15f,X1=6.71f,Z0=1.52f,Z1=2.91f;
    public static final float REST=14.83f, TOP=17.12f;
    public static final Map<Direction,VoxelShape> OVERHEAD=Shapes.rotateHorizontal(
            Block.box(X0,0,Z0,X1,TOP-16,Z1));
    public static final float FACE_STROKE=1.30f;
}
