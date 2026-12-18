package io.github.tki_sor.veilmatics.server;

import java.util.EnumMap;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// The rack is fixed in the world. Only the mouth turns; the open side windows remain
/// open to a raycast and the near chute lip stays selectable after a quarter turn.
final class BucketShapes {
    private BucketShapes() {}
    private static VoxelShape shape(Direction d,int[]... elements){
        var out=Shapes.empty();
        for(int[] e:elements){int x=e[0],y=e[1],z=e[2],X=e[3],Y=e[4],Z=e[5];
            VoxelShape part=switch(d){
                case EAST -> Block.box(16-Z,y,x,16-z,Y,X);
                case SOUTH -> Block.box(16-X,y,16-Z,16-x,Y,16-z);
                case WEST -> Block.box(z,y,16-X,Z,Y,16-x);
                default -> Block.box(x,y,z,X,Y,Z);
            };
            out=Shapes.or(out,part);
        }
        return out.optimize();
    }
    private static EnumMap<Direction,VoxelShape> turns(VoxelShape rack,int[]... mouth){
        var result=new EnumMap<Direction,VoxelShape>(Direction.class);
        for(Direction d:Direction.Plane.HORIZONTAL)result.put(d,Shapes.or(rack,shape(d,mouth)).optimize());
        return result;
    }
    static final VoxelShape GUIDE=shape(Direction.NORTH,
            new int[]{0,0,3,1,16,4},
            new int[]{0,0,12,1,16,13},
            new int[]{15,0,3,16,16,4},
            new int[]{15,0,12,16,16,13},
            new int[]{0,2,12,16,3,13},
            new int[]{0,1,3,1,3,13},
            new int[]{15,1,3,16,3,13});
    static final VoxelShape FOOT=shape(Direction.NORTH,
            new int[]{0,0,3,1,16,4},
            new int[]{0,0,12,1,16,13},
            new int[]{15,0,3,16,16,4},
            new int[]{15,0,12,16,16,13},
            new int[]{0,2,12,16,3,13},
            new int[]{0,1,3,1,3,13},
            new int[]{15,1,3,16,3,13},
            new int[]{0,0,2,16,2,14},
            new int[]{1,2,3,15,3,13},
            new int[]{4,4,11,12,11,14},
            new int[]{6,6,13,10,10,15},
            new int[]{3,3,7,13,13,9});
    static final VoxelShape CROWN=shape(Direction.NORTH,
            new int[]{0,0,12,2,13,14},
            new int[]{14,0,12,16,13,14},
            new int[]{1,10,12,15,13,14},
            new int[]{3,4,12,12,11,16},
            new int[]{5,6,15,10,9,16},
            new int[]{0,0,3,1,8,5},
            new int[]{15,0,3,16,8,5},
            new int[]{3,3,7,13,13,9});
    static final EnumMap<Direction,VoxelShape> BOOTS=turns(FOOT,
            new int[]{4,5,0,12,6,7},
            new int[]{3,5,0,4,10,7},
            new int[]{12,5,0,13,10,7},
            new int[]{3,9,0,13,10,1});
    static final EnumMap<Direction,VoxelShape> HEADS=turns(CROWN,
            new int[]{4,9,0,12,10,5},
            new int[]{3,9,0,4,14,7},
            new int[]{12,9,0,13,14,7},
            new int[]{4,14,4,12,15,7},
            new int[]{4,9,0,12,10,1});
}
