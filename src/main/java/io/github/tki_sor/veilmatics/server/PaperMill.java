package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.ClayWorks.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

import org.jspecify.annotations.Nullable;

/// Water, drive and discharge are shared with the washing floor. The actual
/// mould and couch roll choose what happens in this branch; only physically
/// touching wire tables carry pulp, and never back up a rise.
public final class PaperMill {
    public static final String WIRE_BED="forming_wire", COUCH="couch_roll";
    public static final int WATER_MB=125,BAMBOO_COUNT=2;
    public static final BooleanProperty BAMBOO=BooleanProperty.create("bamboo");
    public static final EnumProperty<Direction.Axis> ROLL_AXIS=EnumProperty.create("roller_axis",Direction.Axis.class,a->a!=Direction.Axis.Y);
    public static final BooleanProperty NIP=BooleanProperty.create("nip");
    static Component word(String id,Object... v){return Component.translatable("status.veilmatics.papermill."+id,v);}
    public static final class Wire extends ClayWorks{
        public Wire(Properties p){super(p,WIRE_BED,false);registerDefaultState(defaultBlockState().setValue(STAGE,0).setValue(BAMBOO,false).setValue(ROLL_AXIS,Direction.Axis.X));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(STAGE,BAMBOO,ROLL_AXIS);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(STAGE,0).setValue(BAMBOO,false).setValue(ROLL_AXIS,Direction.Axis.X),b.setValue(STAGE,0).setValue(BAMBOO,false).setValue(ROLL_AXIS,Direction.Axis.X));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(STAGE,0).setValue(BAMBOO,false).setValue(ROLL_AXIS,Direction.Axis.X);}
        @Override public BlockState formSurface(BlockState s,BlockPos p,java.util.function.Function<BlockPos,@Nullable BlockState> peek){
            s=s.setValue(ROLL_AXIS,Direction.Axis.X);if(!s.getValue(FORMED))return s;
            var overhead=peek.apply(p.above());if(overhead!=null&&overhead.getBlock() instanceof Roll)s=s.setValue(ROLL_AXIS,overhead.getValue(FACING).getClockWise().getAxis());
            for(var d:Direction.values()){var n=peek.apply(p.relative(d));if(!joined(s,d)||n==null)continue;
                boolean connected=n.getBlock() instanceof Wire||n.getBlock() instanceof Bed||d==Direction.UP&&n.getBlock() instanceof Roll||d==Direction.DOWN&&n.getBlock() instanceof Platen||d.getAxis().isHorizontal()&&n.getBlock() instanceof Washer&&n.getValue(FACING)==d.getOpposite();
                if(!connected)s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),false);
            }return s;
        }
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return box(0,1,0,16,s.getValue(FORMED)&&joined(s,Direction.UP)?16:7,16);}
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){return word("sheet."+s.getValue(STAGE));}
    }
    public static final class Roll extends ClayWorks.Oriented{
        public Roll(Properties p){super(p,COUCH,false);registerDefaultState(defaultBlockState().setValue(NIP,false));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(NIP);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(NIP,false),b.setValue(NIP,false));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(NIP,false);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return box(0,0,0,16,9,16);}
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){var w=PowerCableBlock.loaded(l,p.below());if(w==null||!(w.getBlock() instanceof Wire))return word("roll.loose");var below=PowerCableBlock.loaded(l,p.below(2));
            if(below==null||!(below.getBlock() instanceof Platen)||below.getValue(FACING).getAxis()!=s.getValue(FACING).getAxis())return word("roll.turn");
            return word(s.getValue(NIP)?"roll.pressing":"roll.set");}
    }
    static boolean raw(ItemStack st){return st.is(Items.SUGAR_CANE)||st.is(Items.BAMBOO);}
    private static int count(Container inv,Item item){int amount=0;for(int i=0;i<inv.getContainerSize();i++){var st=inv.getItem(i);if(st.is(item)&&st.isComponentsPatchEmpty())amount+=st.getCount();}return amount;}
    static boolean fill(ServerLevel l,ProcessBuffer core,ClayWashFloor.Survey floor,ClayWashFloor.Line line,Direction front){
        var p=core.getBlockPos();var wire=PowerCableBlock.loaded(l,line.bed());if(wire==null||!(wire.getBlock() instanceof Wire)||wire.getValue(STAGE)!=0)return false;
        var stocks=new ArrayList<Container>();if(core.hatch!=null)stocks.add(core.hatch.tray(MachinePorts.Role.FEED));
        for(var d:new Direction[]{front.getOpposite(),Direction.UP}){var q=p.relative(d);if(!PowerCableBlock.activePosition(l,q)||!ComparatorOutput.canNotify(l,q))continue;var c=MechanicalPressBlock.inventory(l,q);if(c!=null)stocks.add(c);}
        for(var material:new Item[]{Items.SUGAR_CANE,Items.BAMBOO}){
            int need=material==Items.BAMBOO?BAMBOO_COUNT:1;
            var bill=new ElectricWorkshopBlock.Batch(l);
            for(var inv:stocks){if(need<=0)break;var at=inv instanceof net.minecraft.world.level.block.entity.BlockEntity e?e.getBlockPos():p;
                int take=Math.min(need,count(inv,material));if(take>0&&bill.sharedReserve(inv,at,material,-take))need-=take;}
            if(need!=0)continue;
            var water=FluidResource.of(Fluids.WATER);try(var tx=Transaction.openRoot()){
                if(!ClayWashFloor.withdraw(l,p,floor,water,WATER_MB,tx))return false;
                var drive=ReedField.inputDrive(l,p,front);if(drive==null||!ReedField.drive(l,p,drive,true))return false;
                if(l.getBlockState(line.bed())!=wire||!l.setBlock(line.bed(),wire.setValue(STAGE,1).setValue(BAMBOO,material==Items.BAMBOO),Block.UPDATE_CLIENTS))return false;
                bill.release();tx.commit();return true;
            }
        }return false;
    }
    static boolean advance(ServerLevel l,ProcessBuffer core,ClayWashFloor.Line line,BlockState s,Direction front){
        int age=s.getValue(STAGE);var press=line.bed().above();var n=PowerCableBlock.loaded(l,press);
        // Actual extraction head and press axis must agree with the outlet.
        boolean hasRoll=n!=null&&n.getBlock() instanceof Roll&&n.getValue(FORMED)&&line.rolled();
        if(n!=null&&n.getBlock() instanceof Roll&&n.getValue(NIP))l.setBlock(press,n=n.setValue(NIP,false),Block.UPDATE_CLIENTS);
        if(age==0||age==3)return false;
        if(age==1){l.setBlock(line.bed(),s.setValue(STAGE,2),Block.UPDATE_CLIENTS);return false;}
        boolean pressed=false;
        if(hasRoll&&!SignalLanes.held(l,press)){
            var drive=ReedField.inputDrive(l,core.getBlockPos(),front);pressed=drive!=null&&ReedField.drive(l,core.getBlockPos(),drive,true);
        }
        // A covered, wet sheet won't air-dry. A properly aligned driven roll
        // makes the same paper inside the factory and in bad weather.
        boolean airDry=!hasRoll&&SkyExposure.above(l,line.bed())&&!l.isRainingAt(line.bed().above())&&!l.isDarkOutside();
        if(!pressed&&!airDry)return false;
        if(pressed)l.setBlock(press,n.setValue(NIP,true),Block.UPDATE_CLIENTS);
        l.setBlock(line.bed(),s.setValue(STAGE,3),Block.UPDATE_CLIENTS);return pressed;
    }
    private PaperMill(){}
}
