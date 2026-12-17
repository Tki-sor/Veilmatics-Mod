package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jspecify.annotations.Nullable;

public class GearCaseBlock extends VoxelPlantBlock {
    private static final String TEXT="status.veilmatics.gear_train.";
    protected GearCaseBlock(Properties p,String role,boolean core){super(p,GearTrain.FAMILY,role,core);}
    public static GearCaseBlock sheave(Properties p){return new GearCaseBlock(p,GearTrain.SHEAVE,false);}
    public static GearCaseBlock takeup(Properties p){return new GearCaseBlock(p,GearTrain.TENSION,false);}
    public static GearCaseBlock pinion(Properties p){return new GearCaseBlock(p,GearTrain.PIN,false);}
    public static GearCaseBlock wheel(Properties p){return new GearCaseBlock(p,GearTrain.LARGE,false);}
    public static GearCaseBlock post(Properties p){return new GearCaseBlock(p,GearTrain.COLUMN,false);}

    private static Component trouble(int reason){return Component.translatable(TEXT+switch(reason){
        case GearTrain.BELT_SHORT->"belt_short";case GearTrain.NO_WHEELS->"no_wheels";case GearTrain.NO_OUTPUT->"no_output";
        case GearTrain.INTERFERENCE->"interference";default->"locked";});}
    static @Nullable GearHead find(ServerLevel l,BlockPos pos){
        var shape=VoxelPlant.read(l,pos);var core=shape.core();
        if(!shape.formed()||core==null||!GearTrain.FAMILY.equals(shape.family())||!(TransportBlockEntity.present(l,core) instanceof GearHead head))return null;
        head.bind(l,shape);return head;
    }
    @Override public Component readStatus(ServerLevel l,BlockPos pos,BlockState state){
        var body=VoxelPlant.read(l,pos);
        if(!body.formed()){
            return body.phase()==VoxelPlant.Phase.INCOMPLETE&&GearTrain.FAMILY.equals(body.family()) ? trouble(GearTrain.inspect(body).fault()):body.message();
        }
        var head=find(l,pos);if(head==null)return body.message();
        var drive=head.layout.driven().get(pos);
        if(drive==null)return Component.translatable(TEXT+"undriven");
        if(!head.clear(l))return Component.translatable(TEXT+"blocked");
        String scaled=drive.exponent()==0?"1:1":drive.exponent()>0?ratio(drive.exponent())+":1":"1:"+ratio(-drive.exponent());
        return Component.translatable(TEXT+"read",scaled,drive.maxTeeth()*200,head.work());
    }
    private static String ratio(int exponent){return exponent<=8?Integer.toString((int)Math.pow(3,exponent)):"3^"+exponent;}

    public static class Port extends GearCaseBlock {
        public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;
        protected Port(Properties p,String role,boolean core){super(p,role,core);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
        public static Port output(Properties p){return new Port(p,GearTrain.OUT,false);}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getNearestLookingDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
        @Override protected boolean admitsJoint(BlockState s,Direction f){return f!=s.getValue(FACING);}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable(TEXT+(isPlantCore()?"feed":"output")));}
        static MechanicalPressBlock.Drive turn(ServerLevel l,BlockPos p,Direction face,int teeth,MechanicalPressBlock.DriveIntent mode){
            var state=PowerCableBlock.loaded(l,p);
            if(state==null||!PowerCableBlock.activePosition(l,p))return MechanicalPressBlock.Drive.UNLOADED;
            if(!(state.getBlock() instanceof Port outlet)||outlet.isPlantCore()||state.getValue(FACING)!=face)return MechanicalPressBlock.Drive.CRANK_AXIS;
            var head=find(l,p);
            if(head==null||!head.clear(l))return MechanicalPressBlock.Drive.CRANK_STANDBY;
            return head.workAt(l,p,teeth,mode);
        }
    }

    public static final class Inlet extends Port implements EnergyBuffer.Host {
        public Inlet(Properties p){super(p,GearTrain.IN,true);}
        @Override public GearHead newBlockEntity(BlockPos pos,BlockState s){return new GearHead(pos,s);}
        @Override protected boolean accepts(VoxelPlant.Snapshot s){return GearTrain.inspect(s).runs();}
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return s.formed()?null:trouble(GearTrain.inspect(s).fault());}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){
            if(TransportBlockEntity.present(l,p) instanceof GearHead h)h.bind(l,s);
        }
    }
}
