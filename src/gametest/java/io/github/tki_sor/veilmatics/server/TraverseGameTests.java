package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class TraverseGameTests {
    static final Identifier KEY=Identifier.fromNamespaceAndPath("veilmatics","shared_spindle");
    static final Identifier FOLD=Identifier.fromNamespaceAndPath("veilmatics","folded_spindle");
    static final Identifier TWIN=Identifier.fromNamespaceAndPath("veilmatics","paired_spindles");
    @SubscribeEvent public static void forms(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->{r.register(KEY,TraverseGameTests::cut);r.register(FOLD,TraverseGameTests::fold);r.register(TWIN,TraverseGameTests::pair);});}
    @SubscribeEvent public static void plan(RegisterGameTestsEvent e){
        e.registerTest(KEY,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,KEY),
            new TestData<>(e.registerEnvironment(KEY),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),850,0,true)));
    }
    @SubscribeEvent public static void foldPlan(RegisterGameTestsEvent e){
        e.registerTest(FOLD,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,FOLD),
            new TestData<>(e.registerEnvironment(FOLD),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),950,0,true)));
    }
    @SubscribeEvent public static void pairPlan(RegisterGameTestsEvent e){
        e.registerTest(TWIN,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,TWIN),
            new TestData<>(e.registerEnvironment(TWIN),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),500,0,true)));
    }
    static void put(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
    static Container box(ServerLevel l,BlockPos p){put(l,p,Blocks.BARREL);return (Container)l.getBlockEntity(p);}
    static int remaining(ServerLevel l,BlockPos a,BlockPos b){return EnergyBuffer.storedJ(l,a,l.getBlockState(a))+EnergyBuffer.storedJ(l,b,l.getBlockState(b));}
    static void wire(ServerLevel l,BlockPos p){l.setBlockAndUpdate(p,PowerCableBlock.connections(l,p,POWER_CABLE.get().defaultBlockState(),Set.of()));}
    private static void cut(GameTestHelper t){
        var l=t.getLevel();var core=t.absolutePos(new BlockPos(4,3,4));var first=core.south();var mid=first.east();var end=mid.east();
        var head=first.west();var bed=first.south();var rotor=end.south();
        put(l,core,PRECISION_WORKS.get());put(l,core.above(),PLANT_FRAME.get());put(l,core.east(),PLANT_FRAME.get());put(l,core.east(2),PLANT_FRAME.get());
        put(l,head,PROFILE_SPINDLE.get());put(l,bed,WORKHOLDING_BED.get());put(l,rotor,ROTARY_FIXTURE.get());
        for(var p:new BlockPos[]{first,mid,end})put(l,p,TRAVERSE_WAY.get());
        var die=box(l,bed.south());var extra=box(l,bed.east());var pump=box(l,rotor.south());var split=box(l,rotor.east());var out=box(l,head.west());
        die.setItem(0,new ItemStack(STEEL_PLATE.get()));die.setItem(1,new ItemStack(IRON_PLATE.get()));die.setItem(2,new ItemStack(SHAFT_ITEM.get()));die.setChanged();
        extra.setItem(0,new ItemStack(IRON_PLATE.get()));extra.setChanged();
        var a=core.west(2);var b=core.west().north(2);
        l.setBlockAndUpdate(a,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        l.setBlockAndUpdate(b,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,7));
        wire(l,core.west());wire(l,core.west().north());wire(l,core.west());
        var shaped=VoxelPlant.refresh(l,core);
        t.assertTrue(shaped.formed()&&FormedBoring.installed(l,core,shaped)==2&&FormedBoring.baysOn(l,core,shaped)==1,
                "Two reachable fixtures but only one real, common 2 kW cutting drive");
        int[] phase={0};long[] age={0};boolean[] crossing={false};
        t.succeedWhen(()->{
            int left=remaining(l,a,b);
            if(phase[0]==0&&out.countItem(FORMING_DIE_ITEM.get())==1){
                t.assertTrue(left==40000&&die.isEmpty()&&extra.isEmpty()&&head.equals(ProcessBuffer.get(l,first,false).toolCar),
                    "One 16 kJ die, funded from steel/shaft and two different one-plate bins");
                put(l,mid,Blocks.AIR);VoxelPlant.refresh(l,core);
                pump.setItem(0,new ItemStack(Items.COPPER_INGOT));pump.setItem(1,new ItemStack(SHAFT_ITEM.get()));pump.setItem(2,new ItemStack(FLUID_PIPE_ITEM.get()));
                pump.setItem(3,new ItemStack(CONTROL_CIRCUIT.get()));pump.setChanged();split.setItem(0,new ItemStack(Items.COPPER_INGOT));split.setChanged();
                age[0]=l.getGameTime();phase[0]=1;
            }
            if(phase[0]==1&&l.getGameTime()-age[0]>35){
                t.assertTrue(remaining(l,a,b)==40000 && FormedBoring.installed(l,core,VoxelPlant.read(l,core))==1
                    && ProcessBuffer.get(l,rotor,false).joules()==0,"The rest of the case still joins; a cut mechanical way cannot reach across its air gap");
                put(l,mid,TRAVERSE_WAY.get());VoxelPlant.refresh(l,core);age[0]=l.getGameTime();phase[0]=2;
            }
            if(phase[0]==2 && head.equals(ProcessBuffer.get(l,mid,false).toolCar)){
                crossing[0]=true;t.assertTrue(ProcessBuffer.get(l,rotor,false).joules()==0 && remaining(l,a,b)==39800,
                    "Motor paid 200 J for exactly one cell, without cutting in transit");
            }
            if(phase[0]==2 && out.countItem(VESSEL_IMPELLER_ITEM.get())==1){
                t.assertTrue(crossing[0]&&remaining(l,a,b)==19600&&pump.isEmpty()&&split.isEmpty()
                    &&out.countItem(FORMING_DIE_ITEM.get())==1&&head.equals(ProcessBuffer.get(l,end,false).toolCar),
                    "Single head finished two distinct products; 16 kJ + 20 kJ and 400 J of real travel, not two parallel cutters");
                t.assertTrue(ProcessBuffer.get(l,first,false).toolCar==null,"The home rail did not keep a duplicate parked head");
                put(l,mid,Blocks.AIR);VoxelPlant.refresh(l,core);
                die.setItem(0,new ItemStack(STEEL_PLATE.get()));die.setItem(1,new ItemStack(IRON_PLATE.get()));die.setItem(2,new ItemStack(SHAFT_ITEM.get()));die.setChanged();
                extra.setItem(0,new ItemStack(IRON_PLATE.get()));extra.setChanged();age[0]=l.getGameTime();phase[0]=3;
            }
            if(phase[0]==3&&l.getGameTime()-age[0]>30){
                t.assertTrue(left==19600&&head.equals(ProcessBuffer.get(l,end,false).toolCar)
                        &&ProcessBuffer.get(l,first,false).toolCar==null,"Car stranded beyond gap cannot teleport home despite full bill and live power");
                put(l,mid,TRAVERSE_WAY.get());VoxelPlant.refresh(l,core);phase[0]=4;
            }
            if(phase[0]==4 && out.countItem(FORMING_DIE_ITEM.get())==2){
                t.assertTrue(left==3200&&out.countItem(VESSEL_IMPELLER_ITEM.get())==1&&head.equals(ProcessBuffer.get(l,first,false).toolCar),
                     "Paid return traverse and one more real die; no charge on disconnected rails");
                System.out.println("TRAVERSE_PASS ways=3 fixtures=2 spindles=1 dies=2 pumps=1 paid_j=52800 travel_j=800 broken_way_j=0");
            }else t.assertTrue(false,"Waiting for shared cutter: "+phase[0]+" balance="+left+" crossed="+crossing[0]);
        });
    }
    private static void rail(ServerLevel l,BlockPos p,net.minecraft.core.Direction.Axis axis){
        l.setBlockAndUpdate(p,TRAVERSE_WAY.get().defaultBlockState().setValue(TraverseWayBlock.AXIS,axis));
    }
    private static void dieKit(Container bin){
        bin.setItem(0,new ItemStack(STEEL_PLATE.get()));bin.setItem(1,new ItemStack(IRON_PLATE.get(),2));bin.setItem(2,new ItemStack(SHAFT_ITEM.get()));bin.setChanged();
    }
    private static void fold(GameTestHelper t){
        var l=t.getLevel();var core=t.absolutePos(new BlockPos(4,3,4));var first=core.south();var low=first.east();var mast=low.above();var high=low.above(2);var end=high.south();
        var head=first.west();var bed=first.south();var rotor=end.east();
        put(l,core,PRECISION_WORKS.get());put(l,core.above(),PLANT_FRAME.get());put(l,core.above(2),PLANT_FRAME.get());put(l,core.above(2).east(),PLANT_FRAME.get());
        put(l,head,PROFILE_SPINDLE.get());put(l,bed,WORKHOLDING_BED.get());put(l,rotor,ROTARY_FIXTURE.get());
        rail(l,first,Axis.X);put(l,low,TRAVERSE_INDEX.get());rail(l,mast,Axis.X);put(l,high,TRAVERSE_INDEX.get());rail(l,end,Axis.Z);
        var die=box(l,bed.south());var pump=box(l,rotor.east());var out=box(l,head.west());
        dieKit(die);
        pump.setItem(0,new ItemStack(Items.COPPER_INGOT,2));pump.setItem(1,new ItemStack(SHAFT_ITEM.get()));pump.setItem(2,new ItemStack(FLUID_PIPE_ITEM.get()));
        pump.setItem(3,new ItemStack(CONTROL_CIRCUIT.get()));pump.setChanged();
        var a=core.west(2);var b=core.west().north(2);
        l.setBlockAndUpdate(a,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        l.setBlockAndUpdate(b,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,7));
        wire(l,core.west());wire(l,core.west().north());wire(l,core.west());
        var survey=VoxelPlant.refresh(l,core);
        int[] stage={0},outward={0},returning={0};long[] since={0};
        t.assertTrue(survey.formed()&&survey.count("traverse")==5&&FormedBoring.installed(l,core,survey)==1,"The same enclosure includes both floors but transverse ways cannot carry the spindle upward");
        var path=java.util.List.of(first,low,mast,high,end);
        t.succeedWhen(()->{
            int left=remaining(l,a,b);
            if(stage[0]==0&&out.countItem(FORMING_DIE_ITEM.get())==1){stage[0]=1;since[0]=l.getGameTime();}
            if(stage[0]==1&&l.getGameTime()-since[0]>=30){
                t.assertTrue(left==40000&&out.countItem(VESSEL_IMPELLER_ITEM.get())==0&&head.equals(ProcessBuffer.get(l,first,false).toolCar),"No energy or travel through the wrong-axis mast");
                rail(l,mast,Axis.Y);var formed=VoxelPlant.refresh(l,core);
                t.assertTrue(FormedBoring.installed(l,core,formed)==2&&FormedBoring.baysOn(l,core,formed)==1,"Two levels reachable by the same physical drive");stage[0]=2;
            }
            int where=-1;for(int i=0;i<path.size();i++)if(head.equals(ProcessBuffer.get(l,path.get(i),false).toolCar)){
                t.assertTrue(where==-1,"A junction duplicated this carriage");where=i;
            }
            if(stage[0]==2 && where>=0){
                if(where<4)t.assertTrue(ProcessBuffer.get(l,rotor,false).joules()==0,"Unreached upper cradle already cutting");
                outward[0]|=1<<where;
                if(out.countItem(VESSEL_IMPELLER_ITEM.get())==1){
                    t.assertTrue(where==4&&outward[0]==31&&left==19200&&pump.isEmpty(),"Horizontal, both turntables, vertical and final Z rail all paid; upper impeller finished");
                    rail(l,mast,Axis.Z);VoxelPlant.refresh(l,core);dieKit(die);since[0]=l.getGameTime();stage[0]=3;
                }
            }
            if(stage[0]==3&&l.getGameTime()-since[0]>=25){
                t.assertTrue(where==4&&left==19200,"A disconnected cutter must remain upstairs instead of respawning at its motor");
                rail(l,mast,Axis.Y);VoxelPlant.refresh(l,core);stage[0]=4;
            }
            if(stage[0]==4&&where>=0){
                returning[0]|=1<<where;
                if(out.countItem(FORMING_DIE_ITEM.get())==2){
                    t.assertTrue(where==0&&returning[0]==31&&left==2400&&die.isEmpty(),"Returned down all four physical edges, cut second die; 52 kJ work + 1.6 kJ travel");
                    System.out.println("FOLDED_SPINDLE_PASS ways=3 turntables=2 axes=XYZ roundtrip_steps=8 dies=2 pump=1 actual_j=53600 wrong_axis_j=0");stage[0]=5;
                }
            }
            t.assertTrue(stage[0]==5,"Waiting folded cutter: phase="+stage[0]+" at="+where+" J="+left+" seen="+outward[0]+"/"+returning[0]);
        });
    }
    private static void pair(GameTestHelper t){
        var l=t.getLevel();var core=t.absolutePos(new BlockPos(6,3,4));var first=core.south().west(3);
        var far=first.east(6);var bore=first.north();var mill=far.north();
        var b1=first.east().south();var b2=far.west().south();
        put(l,core,PRECISION_WORKS.get());put(l,core.above(),PLANT_FRAME.get());
        for(int i=0;i<7;i++)rail(l,first.east(i),Axis.X);
        put(l,bore,BORING_SLIDE.get());put(l,b1,WORKHOLDING_BED.get());put(l,b2,WORKHOLDING_BED.get());
        var one=VoxelPlant.refresh(l,core);t.assertTrue(one.formed()&&FormedBoring.baysOn(l,core,one)==1&&FormedBoring.installed(l,core,one)==2,"Both fixtures share one head on the connected track");
        var stock=box(l,b1.south());stock.setItem(0,new ItemStack(IRON_BLANK.get()));stock.setItem(1,new ItemStack(COPPER_STRIP.get()));stock.setChanged();
        var sheet=box(l,b2.south());dieKit(sheet);var bearings=box(l,bore.north());var dies=box(l,mill.north());
        put(l,mill,PROFILE_SPINDLE.get());
        var a=core.north(2);var b=core.north().east(2);
        l.setBlockAndUpdate(a,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,7));
        l.setBlockAndUpdate(b,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,WEST).setValue(SteamGeneratorBlock.CHARGE,7));
        wire(l,core.north());wire(l,core.north().east());wire(l,core.north());
        var two=VoxelPlant.refresh(l,core);
        t.assertTrue(FormedBoring.baysOn(l,core,two)==2&&FormedBoring.installed(l,core,two)==2,"Bolting a second spindle onto the other end adds a real independent drive on the very same ways");
        boolean[] simultaneous={false};long start=l.getGameTime();
        t.succeedWhen(()->{
            int left=remaining(l,a,b);int boreJ=ProcessBuffer.get(l,b1,false).joules(),millJ=ProcessBuffer.get(l,b2,false).joules();
            if(boreJ>0 && millJ>0){
                t.assertTrue(bore.equals(ProcessBuffer.get(l,first.east(),false).toolCar)&&mill.equals(ProcessBuffer.get(l,far.west(),false).toolCar),"Each travelling tool is at the actual local fixture");
                t.assertTrue(56000-left==400+boreJ+millJ,"The parallel meters charged only their actual cuts and two 200 J moves");
                simultaneous[0]=true;
            }
            if(bearings.countItem(PRECISION_BEARING.get())==1&&dies.countItem(FORMING_DIE_ITEM.get())==1){
                t.assertTrue(simultaneous[0]&&left==27600&&sheet.isEmpty()&&stock.isEmpty()&&l.getGameTime()-start<215,
                        "One bearing plus one die in parallel, not two sequential jobs: 12+16 kJ and 400 J traverse");
                System.out.println("PAIRED_SPINDLES_PASS connected_ways=7 fitted_heads=2 concurrent=true bearing=1 die=1 actual_j=28400");
            }else t.assertTrue(false,"Waiting paired toolheads balance="+left+" bore="+boreJ+" mill="+millJ);
        });
    }
}
