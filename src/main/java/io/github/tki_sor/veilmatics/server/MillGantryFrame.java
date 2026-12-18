package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A shared frame becomes an open I-section inside formed machining or research halls.
/// Its profile joins the occupied faces of this cell, not the machine's bounding box.
public final class MillGantryFrame extends VoxelPlantBlock {
    public static final BooleanProperty GIRDER = BooleanProperty.create("girder");
    public static final BooleanProperty LOCK_PIER=BooleanProperty.create("lock_pier");
    public static final BooleanProperty ETCH_TRUSS=BooleanProperty.create("etch_truss");
    public static final BooleanProperty OPTIC = BooleanProperty.create("optic");
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty LATHE_BED=net.minecraft.world.level.block.state.properties.IntegerProperty.create("lathe_bed",0,2);
    private static final Direction[] FACES=Direction.values();
    private static final VoxelShape[] SECTIONS=profiles();
    private static final VoxelShape[] OPTICAL=opticProfiles();
    private static final VoxelShape[] ETCHANT=etchProfiles();
    private static final VoxelShape[][] BED_COLLISION=bedCollision();
    private static VoxelShape[][] bedCollision(){
        var output=new VoxelShape[2][64];var rails=Shapes.rotateHorizontal(Shapes.or(box(2.15,12,0,4.85,15.75,16),box(11.05,12,0,14.1,15.8,16),box(5.1,12.25,0,11,12.8,16)));
        for(int axis=0;axis<2;axis++)for(int mask=0;mask<64;mask++)output[axis][mask]=Shapes.or(SECTIONS[mask],rails.get(axis==0?Direction.EAST:Direction.NORTH)).optimize();
        return output;
    }

    public MillGantryFrame(Properties p) { super(p,null,"frame",false); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        super.createBlockStateDefinition(builder); builder.add(GIRDER,OPTIC,LOCK_PIER,ETCH_TRUSS,LATHE_BED);
    }
    public static BlockState dressed(BlockState state, @Nullable String family) {
        return state.getBlock() instanceof MillGantryFrame
                ? state.setValue(LATHE_BED,0).setValue(GIRDER,state.getValue(FORMED) && ("precision".equals(family) || PavilionBlock.FAMILY.equals(family)))
                       .setValue(OPTIC,state.getValue(FORMED) && "lunarium".equals(family))
                       .setValue(LOCK_PIER,state.getValue(FORMED) && "canal_lift".equals(family))
                       .setValue(ETCH_TRUSS,state.getValue(FORMED) && EtchingPart.FAMILY.equals(family)) : state;
    }

    private static final VoxelShape[] LOCK_IRON=lockIron();
    private static VoxelShape[] lockIron(){
        var out=new VoxelShape[64];for(int i=0;i<64;i++){
            var v=box(5.5,0,5.5,10.5,16,10.5);
            for(var f:Direction.Plane.HORIZONTAL)if((i & (1<<f.get3DDataValue()))!=0){
                double a=f.getAxisDirection()==Direction.AxisDirection.POSITIVE?8:0, b=a+8;
                v=Shapes.or(v,f.getAxis()==Direction.Axis.X?box(a,10.5,6.2,b,14.4,9.8):box(6.2,10.5,a,9.8,14.4,b));}
            if((i&1)==0)v=Shapes.or(v,box(2.5,0,2.5,13.5,3.5,13.5));
            out[i]=v.optimize();
        }return out;
    }
    /// Profiles are factored from the formed machine, never remembered as installed controls.
    private static BlockState bare(BlockState s){return s.setValue(GIRDER,false).setValue(OPTIC,false).setValue(LOCK_PIER,false).setValue(ETCH_TRUSS,false).setValue(LATHE_BED,0);}
    @Override protected boolean shapeChanged(BlockState old,BlockState next){return super.shapeChanged(bare(old),bare(next));}
    @Override protected BlockState planState(BlockState s){return bare(super.planState(s));}

    /// Form two continuous ground ways under an actual pair of facing centers.
    /// The head must reach its tail over real structural members. Nothing is
    /// extruded across a hole or drawn on the separate stocks aisle.
    static BlockState machineBed(BlockState st,BlockPos frame,VoxelPlant.Snapshot shape){
        if(!(st.getBlock() instanceof MillGantryFrame)||!shape.formed()||!"precision".equals(shape.family()))return st;
        for(var d:Direction.Plane.HORIZONTAL){
            var cursor=frame.above();
            for(int i=0;i<=CenterLathe.MAX;i++,cursor=cursor.relative(d.getOpposite())){
                var part=shape.parts().get(cursor);
                if(part!=null&&part.state().getBlock() instanceof TurningHeadstock&&part.state().getValue(TurningHeadstock.FACING)==d){
                    var fit=CenterLathe.fit(shape,cursor);if(fit!=null&&i<=fit.length())return st.setValue(LATHE_BED,d.getAxis()==Direction.Axis.X?1:2);
                    break;
                }
                if(!shape.parts().containsKey(cursor.below()))break;
            }
        }return st;
    }
    private static VoxelShape[] profiles() {
        var sections=new VoxelShape[64];
        for(int mask=0;mask<64;mask++) {
            var shape=box(5.5,5.5,5.5,10.5,10.5,10.5);
            for(var face:FACES) if((mask & 1<<face.get3DDataValue())!=0) {
                double start=face.getAxisDirection()==Direction.AxisDirection.POSITIVE?8:0;
                double end=start+8;
                switch(face.getAxis()) {
                    case X -> shape=Shapes.or(shape,box(start,3.8,4.25,end,5,11.75),box(start,11,4.25,end,12.2,11.75),
                            box(start,5,7.25,end,11,8.75));
                    case Z -> shape=Shapes.or(shape,box(4.25,3.8,start,11.75,5,end),box(4.25,11,start,11.75,12.2,end),
                            box(7.25,5,start,8.75,11,end));
                    case Y -> shape=Shapes.or(shape,box(3.8,start,4.25,5,end,11.75),box(11,start,4.25,12.2,end,11.75),
                            box(5,start,7.25,11,end,8.75));
                }
            }
            sections[mask]=shape.optimize();
        }
        return sections;
    }

    /// Open silver-and-copper links connect actual neighbours only. A branch
    /// added later gains a solder collar; nothing is filled through empty air.
    private static VoxelShape[] opticProfiles(){
        var shapes=new VoxelShape[64];
        var hub=Shapes.or(box(4,4,4,12,12,12),box(3.6,6.6,3.6,12.4,9.4,12.4));
        var links=Shapes.rotateAll(Shapes.or(box(5,5,0,6.5,11,4.5),box(9.5,5,0,11,11,4.5),
                box(6.5,5,0,9.5,6.5,4.5),box(6.5,9.5,0,9.5,11,4.5),box(7.25,7.25,0,8.75,8.75,5),
                box(4.5,4.5,0,11.5,11.5,1)));
        for(int mask=0;mask<64;mask++){
            var shape=hub;
            for(var f:FACES)if((mask & 1<<f.get3DDataValue())!=0)shape=Shapes.or(shape,links.get(f));
            shapes[mask]=shape.optimize();
        }
        return shapes;
    }

    /// The wet hall uses narrow corrosion-resistant U braces and ceramic
    /// hangers. Each arm ends at an actual attached tile, not a filled wall.
    private static VoxelShape[] etchProfiles(){
        var shapes=new VoxelShape[64];
        var collar=Shapes.or(box(4.5,5.0,4.5,11.5,6.35,11.5),
                box(4.5,9.65,4.5,11.5,11.0,11.5),
                box(4.6,6.3,4.6,6.1,9.65,11.4),
                box(9.9,6.3,4.6,11.4,9.65,11.4));
        var sides=Shapes.rotateAll(Shapes.or(box(4.8,5.45,0,6.2,9.1,5.3),
                box(9.8,5.45,0,11.2,9.1,5.3),
                box(6.0,5.45,0,10.0,6.75,5.3),
                box(4.35,5.5,0,5.35,9.75,1.15),
                box(10.65,5.5,0,11.65,9.75,1.15)));
        for(int mask=0;mask<64;mask++){
            var shape=collar;
            for(var side:FACES)if((mask&1<<side.get3DDataValue())!=0)shape=Shapes.or(shape,sides.get(side));
            shapes[mask]=shape.optimize();
        }
        return shapes;
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        if(!state.getValue(LOCK_PIER)&&!state.getValue(GIRDER) && !state.getValue(OPTIC)&&!state.getValue(ETCH_TRUSS)) return super.getShape(state,level,pos,ctx);
        int mask=0;
        for(var f:FACES) if(joined(state,f)) mask|=1<<f.get3DDataValue();
        int bed=state.getValue(LATHE_BED);
        return state.getValue(LOCK_PIER)?LOCK_IRON[mask]:state.getValue(OPTIC)?OPTICAL[mask]:state.getValue(GIRDER)?(bed==0?SECTIONS[mask]:BED_COLLISION[bed-1][mask]):ETCHANT[mask];
    }
}
