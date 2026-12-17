package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class PrecisionBodyGameTests {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","precision_body");
    static final Identifier PROFILE=Identifier.fromNamespaceAndPath("veilmatics","profile_die");
    static final Identifier BELTS=Identifier.fromNamespaceAndPath("veilmatics","machining_dock_belts");
    static final Identifier DRIVES=Identifier.fromNamespaceAndPath("veilmatics","precision_drives");
    static final Identifier HATCH=Identifier.fromNamespaceAndPath("veilmatics","precision_hatch");
    @SubscribeEvent public static void functions(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->{r.register(ID,PrecisionBodyGameTests::cycle);r.register(PROFILE,PrecisionBodyGameTests::profile);r.register(BELTS,PrecisionBodyGameTests::beltPort);r.register(HATCH,PrecisionBodyGameTests::stockroom);r.register(DRIVES,PrecisionBodyGameTests::districts);});
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),650,0,true)));
        e.registerTest(HATCH,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,HATCH),
            new TestData<>(e.registerEnvironment(HATCH),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),540,0,true)));
        e.registerTest(PROFILE,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,PROFILE),
            new TestData<>(e.registerEnvironment(PROFILE),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),650,0,true)));
        e.registerTest(BELTS,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,BELTS),
            new TestData<>(e.registerEnvironment(BELTS),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),970,0,true)));
        e.registerTest(DRIVES,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,DRIVES),
            new TestData<>(e.registerEnvironment(DRIVES),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),680,0,true)));
    }
    private static void part(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
    private static Container stock(ServerLevel l,BlockPos p){
        part(l,p,Blocks.BARREL);return (Container)l.getBlockEntity(p);
    }
    private static void charge(ServerLevel l,BlockPos p){
        l.setBlockAndUpdate(p,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
    }
    private static int energy(ServerLevel l,BlockPos p){return EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    private static void conductor(ServerLevel l,BlockPos p){
        l.setBlockAndUpdate(p,PowerCableBlock.connections(l,p,POWER_CABLE.get().defaultBlockState(),Set.of()));
    }
    private static void spare(ServerLevel l,BlockPos p,net.minecraft.core.Direction face){
        l.setBlockAndUpdate(p,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,face).setValue(SteamGeneratorBlock.CHARGE,7));
    }
    /// The same small irregular machine can be changed from a boring bay
    /// into a profile mill; a partly paid die must not be completed as a bearing.
    private static void profile(GameTestHelper t){
        var l=t.getLevel();var core=t.absolutePos(new BlockPos(4,3,4));
        var bed=core.east();var head=bed.east();var source=core.west(2);
        part(l,core,PRECISION_WORKS.get());part(l,core.above(),PLANT_FRAME.get());part(l,core.south(),PLANT_FRAME.get());
        part(l,bed,WORKHOLDING_BED.get());part(l,head,PROFILE_SPINDLE.get());
        var in=stock(l,bed.north());var out=stock(l,head.north());
        in.setItem(0,new ItemStack(STEEL_PLATE.get(),1));in.setItem(1,new ItemStack(IRON_PLATE.get(),2));
        // These bearing supplies deliberately remain available during the tool change.
        in.setItem(2,new ItemStack(IRON_BLANK.get(),1));in.setItem(3,new ItemStack(COPPER_STRIP.get(),1));in.setChanged();
        t.assertTrue(VoxelPlant.refresh(l,core).formed(),"Same physical workholding body accepts the face mill instead of its old head");
        spare(l,source,EAST);conductor(l,core.west());int[] phase={0};long[] since={0};
        t.succeedWhen(()->{
            var b=ProcessBuffer.get(l,bed,false);int paid=energy(l,bed),left=energy(l,source);
            if(phase[0]==0&&paid==8000){
                phase[0]=1;since[0]=l.getGameTime();
            }
            if(phase[0]==1&&l.getGameTime()-since[0]>25){
                t.assertTrue(paid==8000&&left==20000&&b.machiningJob==FormedBoring.DIE&&out.isEmpty(),"Without a drive shaft the job halts at 8 kJ, not a fictional completed die");
                part(l,head,BORING_SLIDE.get());VoxelPlant.refresh(l,core);phase[0]=2;since[0]=l.getGameTime();
            }
            if(phase[0]==2&&l.getGameTime()-since[0]>25){
                t.assertTrue(paid==8000&&left==20000&&out.isEmpty()&&b.recipe()==8,
                    "Different tool cannot steal the previously paid stock, energy or job identity");
                in.setItem(4,new ItemStack(SHAFT_ITEM.get()));in.setChanged();part(l,head,PROFILE_SPINDLE.get());VoxelPlant.refresh(l,core);phase[0]=3;
            }
            if(phase[0]==3&&out.countItem(FORMING_DIE_ITEM.get())==1){
                t.assertTrue(left==12000&&paid==0&&in.countItem(STEEL_PLATE.get())==0&&in.countItem(IRON_PLATE.get())==0&&in.countItem(SHAFT_ITEM.get())==0,
                    "Exactly one steel plate, two iron plates, a shaft and 16 kJ produced the existing installable Ingot Press die");
                part(l,head,BORING_SLIDE.get());VoxelPlant.refresh(l,core);phase[0]=4;
            }
            if(phase[0]==4&&out.countItem(PRECISION_BEARING.get())==1)
                t.assertTrue(left==0&&in.isEmpty()&&paid==0&&out.countItem(FORMING_DIE_ITEM.get())==1,"After the job, the same body can bore a bearing normally, with no phantom inputs or electricity");
            else t.assertTrue(false,"Waiting for tool identity and actual output: stage="+phase[0]+" paid="+paid+" balance="+left);
        });
    }
    private static void belt(ServerLevel l,BlockPos p,net.minecraft.core.Direction dir){
        l.setBlockAndUpdate(p,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,dir));
    }
    private static void beltPort(GameTestHelper t){
        var l=t.getLevel();var core=t.absolutePos(new BlockPos(3,3,3));
        var bed=core.east();var cutter=bed.east();var port=bed.south();
        part(l,core,PRECISION_WORKS.get());part(l,core.above(),PLANT_FRAME.get());part(l,bed,WORKHOLDING_BED.get());
        part(l,cutter,BORING_SLIDE.get());part(l,port,MACHINING_PORT.get());
        t.assertTrue(VoxelPlant.refresh(l,core).formed(),"L-shaped duty enclosure is assembled");
        var input=stock(l,port.west(2));input.setItem(0,new ItemStack(IRON_BLANK.get(),4));input.setChanged();
        var lining=stock(l,port.east(2));lining.setItem(0,new ItemStack(COPPER_STRIP.get(),4));lining.setChanged();
        var output=stock(l,port.south(2));
        for(int i=0;i<output.getContainerSize();i++)output.setItem(i,new ItemStack(net.minecraft.world.item.Items.COBBLESTONE,64));
        output.setChanged();belt(l,port.west(),EAST);belt(l,port.east(),WEST);belt(l,port.south(),SOUTH);
        spare(l,core.north(2),SOUTH);spare(l,core.west(2),EAST);conductor(l,core.north());conductor(l,core.west());
        var pocket=ProcessBuffer.get(l,port,false);
        t.assertTrue(!WorkshopHatch.accepts(l,pocket,NORTH,new ItemStack(IRON_BLANK.get()),false)
            && !WorkshopHatch.accepts(l,pocket,SOUTH,new ItemStack(net.minecraft.world.item.Items.DIAMOND),false),
            "Joined walls and unrelated items are not invisible feeds");
        var outgoing=(TransportBlockEntity)l.getBlockEntity(port.south());int[] phase={0};long[] stopped={0};
        t.succeedWhen(()->{
            int k=energy(l,core.north(2))+energy(l,core.west(2));int onBelt=outgoing.cargo().is(PRECISION_BEARING.get())?1:0;
            int inDoor=pocket.workshop().machiningTray(MachinePorts.Role.PRODUCT).countItem(PRECISION_BEARING.get());
            if(phase[0]==0&&onBelt==1&&inDoor==1){stock(l,port.above());phase[0]=1;stopped[0]=l.getGameTime();}
            if(phase[0]==1&&l.getGameTime()-stopped[0]>40){
                t.assertTrue(k==32000&&energy(l,bed)==0&&onBelt==1&&inDoor==1&&((Container)l.getBlockEntity(port.above())).isEmpty(),
                        "Full downstream retains one finished bearing in the opening and one on its real belt; work does not draw power");
                output.clearContent();output.setChanged();phase[0]=2;
            }
            if(phase[0]==2&&output.countItem(PRECISION_BEARING.get())==4){
                t.assertTrue(k==8000&&input.isEmpty()&&lining.isEmpty()&&inDoor==0&&onBelt==0&&energy(l,bed)==0,
                        "Four blanks and four strips crossed the port, four bearings reached the outbelt, no contamination of adjacent stock and exactly 48 kJ paid");
            }else t.assertTrue(false,"Waiting for real belts, mode="+phase[0]+" delivered="+output.countItem(PRECISION_BEARING.get())+
                    " input="+input.countItem(IRON_BLANK.get())+"/"+lining.countItem(COPPER_STRIP.get())+" load="+inDoor+"/"+onBelt+" energy="+k);
        });
    }
    /// Six real work bays have enough real stock to draw 12 kW. Two
    /// independent feeders can supply it; two taps on one trunk cannot.
    private static void districts(GameTestHelper t){
        var l=t.getLevel();var core=t.absolutePos(new BlockPos(3,3,5));
        var aux=core.east(7);var port=core.east(3).south();
        var left=core.west(2);var right=aux.east(2);var grid=core.east(3).north(2);
        var room=stock(l,port.south());
        room.setItem(0,new ItemStack(IRON_BLANK.get(),6));room.setItem(1,new ItemStack(COPPER_STRIP.get(),6));room.setChanged();
        part(l,core,PRECISION_WORKS.get());
        for(int i=1;i<=6;i++){part(l,core.east(i),WORKHOLDING_BED.get());part(l,core.east(i).above(),BORING_SLIDE.get());}
        part(l,aux,MACHINING_DRIVE.get());part(l,port,MACHINING_PORT.get());
        var body=VoxelPlant.refresh(l,core);
        t.assertTrue(body.formed() && FormedBoring.baysOn(l,core,body)==3 && FormedBoring.baysOn(l,aux,body)==3,
                "Each drive owns three bays by the length of the actual connected frame");
        spare(l,left,EAST);spare(l,right,WEST);spare(l,grid,SOUTH);conductor(l,core.west());
        int[] phase={0},peak={0};boolean[] over={false};
        t.succeedWhen(()->{
            int leftJ=energy(l,left),rightJ=energy(l,right),gridJ=energy(l,grid);
            int a=0,b=0;for(int i=1;i<=6;i++){if(i<=3)a+=energy(l,core.east(i));else b+=energy(l,core.east(i));}
            if(phase[0]==0&&a>=3000){
                t.assertTrue(b==0&&rightJ==28000&&leftJ+a==28000,"Detached motor never borrows the core's power");
                conductor(l,aux.east());phase[0]=1;
            }
            if(phase[0]==1&&b>=3000){
                int run=PowerCircuit.actualW(l,core)+PowerCircuit.actualW(l,aux);
                t.assertTrue(run==12000&&a+b==56000-leftJ-rightJ,"Independent 6 kW circuits together deliver 12 kW, from real finite stores");
                l.removeBlock(core.west(),false);l.removeBlock(aux.east(),false);
                for(int x=0;x<=7;x++)conductor(l,core.east(x).north());
                for(int x=7;x>=0;x--)conductor(l,core.east(x).north());
                phase[0]=2;
            }
            if(phase[0]==2){
                int w=PowerCircuit.actualW(l,grid);peak[0]=Math.max(peak[0],w);over[0]|=w>8000;
                if(gridJ<=8000){
                    t.assertTrue(peak[0]==8000&&!over[0],"Both districts respected the same physical trunk's 8 kW ceiling (peak "+peak[0]+")");
                    conductor(l,core.west());conductor(l,aux.east());phase[0]=3;
                }
            }
            if(phase[0]==3&&room.countItem(PRECISION_BEARING.get())==6){
                t.assertTrue(room.countItem(IRON_BLANK.get())==0 && room.countItem(COPPER_STRIP.get())==0 &&
                        a+b==0 && leftJ+rightJ+gridJ==12000,
                        "Exactly 72 kJ used for six delivered bearings across both circuit changes: "+leftJ+"/"+rightJ+"/"+gridJ);
            }else t.assertTrue(false,"Waiting for six productive bays, phase="+phase[0]+", stores="+leftJ+"/"+rightJ+"/"+gridJ+", work="+a+"/"+b);
        });
    }
    /// No workpiece is supplied at either buried fixture or spindle. One
    /// player-placed shell port is the only material route into and out of both bays.
    private static void stockroom(GameTestHelper t){
        var level=t.getLevel();var p=t.absolutePos(new BlockPos(3,2,3));
        var core=p.offset(0,1,1);var wire=core.west();var source=wire.west();
        var a=p.offset(1,1,1);var b=p.offset(1,1,3);var hatch=p.offset(2,1,4);
        for(var bed:new BlockPos[]{a,b}){
            part(level,bed,WORKHOLDING_BED.get());part(level,bed.east(),BORING_SLIDE.get());
            for(var q:new BlockPos[]{bed,bed.east()}){
                for(var d:net.minecraft.core.Direction.values()){
                    var pos=q.relative(d);
                    if(!pos.equals(bed)&&!pos.equals(bed.east()))part(level,pos,PLANT_FRAME.get());
                }
            }
        }
        part(level,core,PRECISION_WORKS.get());
        part(level,hatch,MACHINING_PORT.get());var bin=stock(level,hatch.south());
        var shape=VoxelPlant.refresh(level,core);
        t.assertTrue(shape.formed() && shape.parts().get(a).exposedMask()==0 && shape.parts().get(b).exposedMask()==0,
            "Both work beds enclosed by the actual machine, not simply inside its bounding box");
        t.assertTrue(FormedBoring.installed(level,core,shape)==2,"One actual shell port serves two fully buried beds");
        bin.setItem(0,new ItemStack(IRON_BLANK.get()));bin.setItem(1,new ItemStack(COPPER_STRIP.get()));bin.setChanged();
        charge(level,source);level.setBlockAndUpdate(wire,PowerCableBlock.connections(level,wire,POWER_CABLE.get().defaultBlockState(),Set.of()));
        int[] stage={0};long[] at={0};int[] paid={0};
        t.succeedWhen(()->{
            long now=level.getGameTime();
            int balance=energy(level,source),work=energy(level,a)+energy(level,b);
            if(stage[0]==0 && work>=4000){
                t.assertTrue(balance+work==28000 && (energy(level,a)==0 || energy(level,b)==0),
                        "A single shared blank funds just one spindle, not two");
                part(level,hatch,PLANT_FRAME.get());var closed=VoxelPlant.refresh(level,core);
                t.assertTrue(closed.formed() && FormedBoring.installed(level,core,closed)==0,"Blank panel is not a stock port");
                stage[0]=1;at[0]=now;paid[0]=work;
            }
            if(stage[0]==1 && now-at[0]>=25){
                t.assertTrue(work==paid[0] && balance==28000-work && bin.countItem(IRON_BLANK.get())==1,
                    "Closing the only material route stops energy and preserves the waiting work");
                part(level,hatch,MACHINING_PORT.get());VoxelPlant.refresh(level,core);stage[0]=2;
            }
            if(stage[0]==2 && bin.countItem(PRECISION_BEARING.get())==1){
                t.assertTrue(work==0 && balance==16000 && bin.countItem(IRON_BLANK.get())==0 && bin.countItem(COPPER_STRIP.get())==0,
                    "One hatch returns one finished bearing, pays once, other spindle owes nothing");
                bin.setItem(2,new ItemStack(IRON_BLANK.get(),2));bin.setItem(3,new ItemStack(COPPER_STRIP.get(),2));bin.setChanged();
                level.removeBlock(source,false);charge(level,source);stage[0]=3;at[0]=now;
            }
            if(stage[0]==3 && bin.countItem(PRECISION_BEARING.get())==3){
                t.assertTrue(work==0 && balance==4000 && bin.countItem(IRON_BLANK.get())==0 && bin.countItem(COPPER_STRIP.get())==0,
                    "Second shared shipment paid for both jobs with exactly 24 kJ and four real parts");
                t.assertTrue(now-at[0]<155,"Two fully internal bays deliver through one port in one production cycle");
            }else t.assertTrue(false,"Waiting for port-served real work (state="+stage[0]+", paid="+work+", source="+balance+")");
        });
    }
    private static void cycle(GameTestHelper t){
        var l=t.getLevel();var origin=t.absolutePos(new BlockPos(4,2,4));
        var fixture=origin.east();var head=origin.east(2);var wire=origin.west();var source=wire.west();
        // Clear the actual proof volume. The 7-block test structure need
        // not otherwise own the outer edge of the expanded five-bay example.
        for(int x=0;x<5;x++)for(int y=0;y<5;y++)for(int z=0;z<5;z++)
            l.removeBlock(origin.offset(x,y,z),false);
        var in=stock(l,fixture.north());var out=stock(l,head.north());
        in.setItem(0,new ItemStack(IRON_BLANK.get()));in.setChanged();
        part(l,origin,PRECISION_WORKS.get());part(l,fixture,WORKHOLDING_BED.get());part(l,head,BORING_SLIDE.get());
        for(var q:new int[][]{{0,0,1},{0,0,2},{0,1,2},{0,2,2},{1,2,2},{2,2,2},{2,1,2},{2,0,2},{2,0,1}}){
            part(l,origin.offset(q[0],q[1],q[2]),PLANT_FRAME.get());}
        var small=VoxelPlant.refresh(l,origin);
        t.assertTrue(small.formed() && small.parts().size()==12
            && small.bounds().x()==3 && small.bounds().y()==3 && small.bounds().z()==3,"12 occupied cells form the 3×3×3 arch");
        t.assertTrue(l.isEmptyBlock(origin.offset(1,1,2)),"Walk-through arch is not filled");
        charge(l,source);l.setBlockAndUpdate(wire,PowerCableBlock.connections(l,wire,POWER_CABLE.get().defaultBlockState(),Set.of()));
        int[] stage={0};long[] since={0};Container[] inf={null},outf={null};
        var second=origin.offset(3,1,3);var secondHead=second.east();
        t.succeedWhen(()->{
            long now=l.getGameTime();int paid=energy(l,fixture);
            if(stage[0]==0 && paid==8000){
                l.removeBlock(head,false);var interrupted=VoxelPlant.refresh(l,origin);
                t.assertTrue(!interrupted.formed(),"Removing the only spindle really opens the body");
                in.setItem(1,new ItemStack(COPPER_STRIP.get()));in.setChanged();stage[0]=1;since[0]=now;
            }
            if(stage[0]==1 && now-since[0]>=30){
                t.assertTrue(paid==8000 && energy(l,source)==20000 && out.isEmpty() && in.countItem(IRON_BLANK.get())==1,
                    "Detached machine preserves paid bore and material; no phantom output or charge");
                part(l,head,BORING_SLIDE.get());VoxelPlant.refresh(l,origin);stage[0]=2;
            }
            if(stage[0]==2 && out.countItem(PRECISION_BEARING.get())==1){
                t.assertTrue(in.isEmpty() && energy(l,source)==16000,"First bearing cost 1 blank, 1 copper strip and 12 kJ");
                // Grow a new offset production gallery plus a fifth-layer
                // service crown, leaving a notch, an arch and a real passage.
                for(var q:new int[][]{{2,1,3},{2,2,3},{2,2,4},{2,3,4},{2,4,4},{3,4,4},{4,4,4},{4,3,4},{4,2,4},{4,1,4}}){
                    part(l,origin.offset(q[0],q[1],q[2]),PLANT_FRAME.get());}
                part(l,second,WORKHOLDING_BED.get());part(l,secondHead,BORING_SLIDE.get());
                var large=VoxelPlant.refresh(l,origin);
                t.assertTrue(large.formed()&&large.bounds().x()==5&&large.bounds().y()==5&&large.bounds().z()==5
                    &&large.parts().size()==24&&large.count("fixture")==2&&large.count("spindle")==2,"24 actual parts fill an irregular 5×5×5 envelope");
                t.assertTrue(l.isEmptyBlock(origin.offset(1,1,2))&&l.isEmptyBlock(origin.offset(3,3,1))
                    &&l.getBlockState(second).getValue(VoxelPlantBlock.FORMED)
                    &&VoxelPlantBlock.joined(l.getBlockState(second),EAST)
                    &&!VoxelPlantBlock.joined(l.getBlockState(second),UP),"Actual external survey: " + l.getBlockState(origin.offset(1,1,2))+" / "+l.getBlockState(origin.offset(3,3,1))+" / "+l.getBlockState(second)+" joined east "+VoxelPlantBlock.joined(l.getBlockState(second),EAST)+" ceil "+VoxelPlantBlock.joined(l.getBlockState(second),UP));
                inf[0]=stock(l,second.above());outf[0]=stock(l,secondHead.above());
                for(var box:new Container[]{in,inf[0]}){box.setItem(0,new ItemStack(IRON_BLANK.get()));
                    box.setItem(1,new ItemStack(COPPER_STRIP.get()));box.setChanged();}
                // Separate metered supply for the expansion phase. Replacing
                // the source does not create finished work inside either bed.
                l.removeBlock(source,false);charge(l,source);stage[0]=3;since[0]=now;
            }
            if(stage[0]==3){
                t.assertTrue(out.countItem(PRECISION_BEARING.get())==2 && outf[0].countItem(PRECISION_BEARING.get())==1,
                    "Two modelled bays make one bearing each; stored "+energy(l,source)+" J, owed "+paid+"/"+energy(l,second));
                t.assertTrue(in.isEmpty()&&inf[0].isEmpty()&&energy(l,source)==4000,"Two real jobs use 24 kJ without sharing paid stock");
                t.assertTrue(now-since[0]<155,"Parallel work should finish close to one 120-tick cycle, not two cycles");
            }else t.assertTrue(false,"Working through an externally supplied real assembly; phase="+stage[0]+" paid="+paid+" source="+energy(l,source));
        });
    }
}
