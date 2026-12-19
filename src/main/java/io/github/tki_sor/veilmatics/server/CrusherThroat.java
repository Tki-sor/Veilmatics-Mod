package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.neoforge.capabilities.Capabilities;
import org.jspecify.annotations.Nullable;

/// Drawing dimensions are in sixteenths. Two parallel shafts carry five staggered
/// rows. The rows overlap radially at their tips, never axially: .91 stagger exceeds
/// the full .76 axial tooth width. The cartridge and both end bearing seats are one part.
public final class CrusherThroat {
    public static final float LEFT_AXIS=5.05f,RIGHT_AXIS=10.95f,AXIS_Y=7.65f,
            TOOTH_HALF_WIDTH=.38f,FIRST_ROW=2.7f,PITCH=2.24f,STAGGER=.91f,TOOTH_RADIUS=3.10f;
    public static final int ROWS=5;
    public static final float FACE_OVERLAP=(ROWS-1)*PITCH+2*TOOTH_HALF_WIDTH-STAGGER;
    private static final float FRONT_BEARING=2.05f,REAR_BEARING=13.95f;
    private static final float BITE_START=FIRST_ROW+STAGGER-TOOTH_HALF_WIDTH,
            BITE_END=FIRST_ROW+(ROWS-1)*PITCH+TOOTH_HALF_WIDTH;
    private static final double DEEP=.045;
    private CrusherThroat(){}
    public static boolean meshFits(){
        return FACE_OVERLAP>0 && FRONT_BEARING<BITE_START && BITE_END+STAGGER<REAR_BEARING && RIGHT_AXIS-LEFT_AXIS<2*TOOTH_RADIUS &&
            Math.min(STAGGER,PITCH-STAGGER)>2*TOOTH_HALF_WIDTH;
    }
    public record Stop(BlockPos pos, MachinePorts.Role port){
        Component message(){return Component.translatable("status.veilmatics.crusher_roll."+(
                port==MachinePorts.Role.FEED?"feed_obstructed":"drop_obstructed"),pos.getX(),pos.getY(),pos.getZ());}
    }
    static @Nullable Stop obstruction(ServerLevel l,BlockPos machine,MachinePorts ports,MachinePorts.Role role){
        Direction d=ports.side(role);BlockPos at=machine.relative(d);
        var state=PowerCableBlock.loaded(l,at);
        if(state==null)return new Stop(at,role);
        if(state.isAir())return null;
        // An inventory or working conveyor is the intended receiver, regardless of its
        // current contents. A full box must still use the ordinary blocked-batch path.
        if(BeltPortTransfer.at(l,at,d.getOpposite(),role!=MachinePorts.Role.FEED)!=null
                || l.getCapability(Capabilities.Item.BLOCK,at,d.getOpposite())!=null)return null;
        var shape=state.getCollisionShape(l,at);if(shape.isEmpty())return null;
        double cx=.5,cz=.5,cy=role==MachinePorts.Role.FEED?.78:.13;
        boolean feed=role==MachinePorts.Role.FEED, fines=role==MachinePorts.Role.BYPRODUCT;
        // The two working faces meet only between the staggered first row and the
        // last row of the opposite shaft. Orient that real aperture in world space.
        double half=feed?.12:(fines?1.17:2.03)/16.0,hx=half,hz=half;
        if(feed){
            var along=ports.front().getOpposite();
            double middle=(BITE_START+BITE_END)/32.0-.5,parallel=FACE_OVERLAP/32.0;
            cx+=along.getStepX()*middle;cz+=along.getStepZ()*middle;
            if(along.getAxis()==Direction.Axis.X)hx=parallel;else hz=parallel;
        }
        if(!feed&&d.getAxis().isHorizontal()){
            double lane=(fines?1.15:-.55)/16.0;
            cx-=d.getStepZ()*lane;cz+=d.getStepX()*lane;
        }else if(!feed){
            var right=ports.front().getClockWise();double lane=(fines?3.15:-2.05)/16.0;
            cx+=right.getStepX()*lane;cz+=right.getStepZ()*lane;
        }
        var box=switch(d){
            case EAST ->new AABB(0,cy-.065,cz-hz,DEEP,cy+.065,cz+hz);
            case WEST ->new AABB(1-DEEP,cy-.065,cz-hz,1,cy+.065,cz+hz);
            case NORTH->new AABB(cx-hx,cy-.065,1-DEEP,cx+hx,cy+.065,1);
            case SOUTH->new AABB(cx-hx,cy-.065,0,cx+hx,cy+.065,DEEP);
            case UP   ->new AABB(cx-hx,0,cz-hz,cx+hx,DEEP,cz+hz);
            case DOWN ->new AABB(cx-hx,1-DEEP,cz-hz,cx+hx,1,cz+hz);
        };
        return Shapes.joinIsNotEmpty(shape,Shapes.create(box),BooleanOp.AND)?new Stop(at,role):null;
    }
}
