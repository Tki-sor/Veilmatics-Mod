package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.SteamTrainProductionTest.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/// Same paid boiler, feed pipe, machine origin and first electrical load
/// while an inlet gallery is straightened and two wheels are installed.
/// This fixture observes the production machines. It never writes a result.
public final class TurbineCastingTour {
    private final ServerLevel world;
    private final BlockPos head;
    private final Works works;
    private final BlockState discharge;
    private Container secondProduct;
    private final BlockPos intake;
    private int phase;
    private long since,isolatedSteam,lastDelivery;
    private boolean done;
    private long beforeReturn; private int cutoffCount;
    private TurbineCastingTour(ServerLevel world,BlockPos core,Works first){
        this.world=world;head=core;works=first;intake=head.east(3).north();
        discharge=world.getBlockState(head.east().south());
        for(var cell:new BlockPos[]{head.east(2),head.east(3),head.east(4),head.east().south()})put(world,cell,Blocks.AIR);
        axial(head.east(),TRAIN_IMPULSE_WHEEL.get().defaultBlockState());
        axial(head.east(2),TRAIN_THRUST_BEARING.get().defaultBlockState());
        put(world,head.east().north(),TRAIN_STEAM_CHEST.get());put(world,head.east(2).north(),TRAIN_STEAM_CHEST.get());
        check(layout().stages().size()==1 && layout().inlet().pos().equals(intake)
            && layout().exhaust()==null,"single real impulse stage still admits from original boiler");
        add(works.copper(),Items.COPPER_INGOT,1);add(box(works.cell().south()),Items.AMETHYST_SHARD,5);
        since=world.getGameTime();meter("one_stage_start");
    }
    public static TurbineCastingTour build(ServerLevel l,BlockPos p){
        var w=SteamTrainProductionTest.build(l,p,SteamTrainDrawings.Arrangement.FLOOR,TurbineCastingTour::check);
        return new TurbineCastingTour(l,p,w);
    }
    private void axial(BlockPos cell,BlockState s){set(world,cell,s.setValue(SteamTrainBlock.Axial.AXIS,Axis.X));}
    private SteamTrainLayout.Plan layout(){
        var p=SteamTrainLayout.read(VoxelPlant.refresh(world,head));check(p!=null,"assembly lost");return p;
    }
    private static void check(boolean yes,String why){if(!yes)throw new IllegalStateException("TURBINE_TOUR: "+why);}
    private Container box(BlockPos p){return (Container)world.getBlockEntity(p);}
    private static void add(Container c,ItemLike item,int count){
        for(int i=0;i<c.getContainerSize() && count>0;i++){
            var stack=c.getItem(i);
            if(!stack.isEmpty()&&!stack.is(item.asItem()))continue;
            int n=Math.min(count,item.asItem().getDefaultMaxStackSize()-stack.getCount());
            if(n>0){c.setItem(i,new ItemStack(item.asItem(),stack.getCount()+n));count-=n;}
        }
        check(count==0,"real feed box full");c.setChanged();
    }
    private int count(){return works.product().countItem(ETCHED_CRYSTAL.get())+
        (secondProduct==null?0:secondProduct.countItem(ETCHED_CRYSTAL.get()));}
    public int phase(){return phase;}
    public boolean done(){return done;}
    public BlockPos core(){return head;}
    private void meter(String label){
        var r=works.wheel();
        check(r.deliveredJ()+r.joules()+r.exhaustWorkJ()<=r.admittedJ(),"energy balance");
        System.out.println("TURBINE_TOUR_METER "+label+" stages="+layout().stages().size()
            +" casting_seats="+layout().stages().stream().mapToInt(st->Integer.bitCount(st.housingSeats())).sum()
            +" rating_W="+layout().watts()+" inlet_J="+r.admittedJ()+" delivered_J="+r.deliveredJ()
            +" on_shaft_J="+r.joules()+" condensate_mB="+r.recoveredMb()+" crystals="+count());
    }
    private void foot(BlockPos cell, Axis axis){
        set(world,cell,TRAIN_THRUST_BEARING.get().defaultBlockState().setValue(SteamTrainBlock.Axial.AXIS,axis));
    }
    private void widen(){
        var b=layout();var stage=head.east();
        foot(stage.south(),Axis.Z);foot(stage.above(),Axis.Y);
        var a=layout();check(a.stages().size()==1 && Integer.bitCount(a.stages().getFirst().housingSeats())==2
            && a.watts()==b.watts() && a.blades().equals(b.blades()) && a.stators()==b.stators() && a.inlet().equals(b.inlet()),
            "same shaft, same inlet, wider bed provides no extra power");
        add(works.copper(),Items.COPPER_INGOT,1);supplyWater(world,works.cell(),250);
    }
    private void extend(){
        // Only the two former steam galleries are removed. The occupied
        // inlet, duct, boiler and generator stay in place and keep their stocks.
        put(world,head.east().north(),Blocks.AIR);put(world,head.east(2).north(),Blocks.AIR);
        axial(head.east(),TRAIN_EXPANSION_WHEEL.get().defaultBlockState());
        axial(head.east(2),TRAIN_EXPANSION_WHEEL.get().defaultBlockState());
        axial(head.east(3),TRAIN_IMPULSE_WHEEL.get().defaultBlockState());
        axial(head.east(4),TRAIN_THRUST_BEARING.get().defaultBlockState());
        foot(head.east(2).south(),Axis.Z);foot(head.east(2).north(),Axis.Z);
        check(layout().assembled().contains(head.east(2).south())&&layout().assembled().contains(head.east(2).north()),"matched middle feet");
        check(layout().stages().size()==3&&layout().inlet().pos().equals(intake)&&layout().watts()==8000,"same inlet and single field");
        add(works.copper(),Items.COPPER_INGOT,1);supplyWater(world,works.cell(),300);
    }
    private void connectSecondLoad(){
        var f=head.west();axial(f,TRAIN_FIELD_END.get().defaultBlockState());
        put(world,f.above(),POWER_CABLE.get());put(world,f.west().above(),POWER_CABLE.get());
        // A dedicated second real electrolysis load reaches the outer electrical jack.
        put(world,f.above(2),POWER_CABLE.get());var c=f.above(3);put(world,c,ELECTROLYSIS_CELL.get());
        var cs=world.getBlockState(c);
        check(MachinePorts.resolve(world,c,cs).with(POWER,DOWN).with(MEDIUM,UP).with(FEED,NORTH)
            .with(REAGENT,SOUTH).with(PRODUCT,EAST).with(BYPRODUCT,WEST).write(world,c,cs),"second consumer ports");
        var copper=cargo(world,c.north());var chips=cargo(world,c.south());secondProduct=cargo(world,c.east());cargo(world,c.west());
        add(copper,Items.COPPER_INGOT,4);add(chips,Items.AMETHYST_SHARD,4);supplyWater(world,c,1200);
        // Existing input slots are topped up, never overwritten. Both
        // consumers must actually receive even if a cable gets overdrawn.
        add(works.copper(),Items.COPPER_INGOT,4);add(works.coal(),Items.COAL,3);
        add(works.water(),Items.WATER_BUCKET,3);supplyWater(world,works.cell(),1000);
        var p=layout();check(p.fields().size()==1&&p.exhaust()==null&&p.watts()==16000,"winding independent of cooling");
    }
    public void tick(){
        if(done)return;
        long elapsed=world.getGameTime()-since;
        if(elapsed>650)throw new IllegalStateException("TURBINE_TOUR_TIMEOUT phase="+phase+" items="+count()+" admitted="+works.wheel().admittedJ()+" paid="+works.wheel().deliveredJ());
        if(phase==0&&count()>=1&&elapsed>=75){
            meter("one_stage_one_load");widen();phase++;since=world.getGameTime();
        }else if(phase==1&&count()>=2&&elapsed>=82){
            meter("same_shaft_wider_cast_bed");extend();phase++;since=world.getGameTime();
        }else if(phase==2&&count()>=3&&elapsed>=65){
            meter("extended_same_boiler_same_load");connectSecondLoad();phase++;since=world.getGameTime();
        }else if(phase==3&&secondProduct.countItem(ETCHED_CRYSTAL.get())>0&&works.product().countItem(ETCHED_CRYSTAL.get())>3&&elapsed>=65){
            beforeReturn=works.wheel().recoveredMb();meter("larger_field_two_live_loads_no_return");
            set(world,head.east().south(),discharge);
            check(layout().exhaust()!=null&&layout().watts()==16000,"real side return connected");
            add(works.copper(),Items.COPPER_INGOT,2);add(box(works.cell().south()),Items.AMETHYST_SHARD,2);
            supplyWater(world,works.cell(),450);
            phase++;since=world.getGameTime();
        }else if(phase==4&&works.wheel().recoveredMb()>beforeReturn&&elapsed>=50){
            meter("two_live_loads_with_recovery");
            var duct=intake.north();check(world.getBlockState(duct).is(STEAM_DUCT.get()),"real live steam line");
            put(world,duct,Blocks.AIR);isolatedSteam=works.wheel().admittedJ();phase++;since=world.getGameTime();
        }else if(phase==5&&elapsed>=85){
            check(works.wheel().admittedJ()==isolatedSteam&&works.wheel().lift(world.getGameTime(),0)==0,"closed admission");
            meter("inlet_disconnected_buffer_depleted");lastDelivery=works.wheel().deliveredJ();phase++;since=world.getGameTime();
        }else if(phase==6&&elapsed>=32){
            check(works.wheel().admittedJ()==isolatedSteam&&works.wheel().deliveredJ()==lastDelivery,"isolated shaft supplies no unbounded work");
            meter("coasted_to_stop");cutoffCount=count();
            put(world,intake.north(),STEAM_DUCT.get());SteamDuctBlock.renew(world,intake,world.getBlockState(intake));
            SteamDuctBlock.renew(world,works.boiler(),world.getBlockState(works.boiler()));
            add(works.copper(),Items.COPPER_INGOT,2);add(box(works.cell().south()),Items.AMETHYST_SHARD,2);
            supplyWater(world,works.cell(),350);phase++;since=world.getGameTime();
        }else if(phase==7&&count()>cutoffCount&&elapsed>=40){
            check(works.wheel().admittedJ()>isolatedSteam&&works.wheel().deliveredJ()>lastDelivery,"new steam bought for restored production");
            meter("steam_restored_new_output");done=true;
            System.out.println("TURBINE_TOUR_PASS original_boiler=true original_generator=true real_consumers=2");
        }
    }
}
