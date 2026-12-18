package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// One actual press in one world. Only upper dock metal is added/reoriented,
/// while the same lower station, cabinet, steam crank and ram programme stay.
@EventBusSubscriber(modid="veilmatics")
public final class PressTowerProof {
    public static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","press_tower_paid_in_place");
    private static final int NEAR=5,FAR=8;
    @SubscribeEvent static void function(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,PressTowerProof::run));
    }
    @SubscribeEvent static void cases(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),3000,0,true)));
    }

    public record Live(ServerLevel world,BlockPos root,BlockPos control,BlockPos head,BlockPos shaft,
                       BlockPos movingBoiler,BlockPos pressBoiler,Container fuel,Container water,
                       Container feed,Container lowPressFeed,Container lowPressOutput,Container upperPressOutput){
        public PressHallCabinet cabinet(){return (PressHallCabinet)world.getBlockEntity(control);}
        public PressTowerLiftPlan plan(){return PressTowerLiftPlan.read(VoxelPlant.read(world,control));}
        public BlockPos crossover(){return root.offset(1,0,2);}
        public BlockPos farBox(){return root.offset(0,FAR,3);}
        public Container farOutput(){return (Container)world.getBlockEntity(farBox());}
    }
    private static void set(ServerLevel l,BlockPos at,BlockState value){l.setBlockAndUpdate(at,value);}
    private static void belt(ServerLevel l,BlockPos at,Direction out){set(l,at,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,out));}
    private static Container box(ServerLevel l,BlockPos at){
        set(l,at,Blocks.BARREL.defaultBlockState());return (Container)l.getBlockEntity(at);
    }
    private static void add(Container to,ItemStack one){
        for(int n=0;n<to.getContainerSize();n++)if(to.getItem(n).isEmpty()){to.setItem(n,one);to.setChanged();return;}
        throw new IllegalStateException("Official test supply has no available slot");
    }
    private static BlockState dock(Direction f,boolean in){
        return HALL_PRESS_LIFT_DOCK.get().defaultBlockState().setValue(PressLiftFitting.FACING,f).setValue(PressLiftFitting.INBOUND,in);
    }

    public static Live install(ServerLevel l,BlockPos p){
        var rig=PressHallShapeTest.install(l,PressHallShapeTest.draft(p,1),0);
        var head=p.offset(0,9,5);
        for(int y=0;y<=FAR;y++)set(l,p.offset(0,y,5),HALL_PRESS_LIFT_RAIL.get().defaultBlockState());
        for(int z=1;z<=5;z++)set(l,p.offset(-1,9,z),HALL_PRESS_BEAM.get().defaultBlockState());
        set(l,head,HALL_PRESS_LIFT_HEAD.get().defaultBlockState());
        set(l,p.offset(0,0,4),dock(EAST,true));
        var feed=box(l,p.offset(1,0,4));
        set(l,p.offset(0,NEAR,4),dock(NORTH,false));
        for(int z=1;z<=3;z++)belt(l,p.offset(0,NEAR,z),NORTH);
        // A real belt laid at grade crosses below the projected upper outline.
        // Neither the railway nor the press gets to claim its empty aisle.
        belt(l,p.offset(1,0,2),WEST);

        var shaft=head.east();var crank=head.east(2);var boiler=head.east(3);
        var power=STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,WEST);
        set(l,shaft,SHAFT.get().defaultBlockState().setValue(BlockStateProperties.AXIS,Axis.X));
        set(l,crank,STEAM_ENGINE.get().defaultBlockState().setValue(SteamEngineBlock.FACING,WEST));
        set(l,boiler,power);
        MachinePorts.resolve(l,boiler,power).with(MachinePorts.Role.WATER,EAST)
            .with(MachinePorts.Role.FUEL,SOUTH).with(MachinePorts.Role.POWER_OUT,WEST).write(l,boiler,power);
        var fuel=box(l,boiler.south());var water=box(l,boiler.east());
        add(fuel,new ItemStack(Items.COAL));add(water,new ItemStack(Items.WATER_BUCKET));
        VoxelPlant.refresh(l,rig.control());
        return new Live(l,p,rig.control(),head,shaft,boiler,rig.boiler(),fuel,water,feed,rig.inputs().getFirst(),
            rig.outputs().getFirst(),rig.outputs().getLast());
    }

    public static void send(Live line){add(line.feed(),new ItemStack(Items.IRON_INGOT));}
    public static void lowerPress(Live line){add(line.lowPressFeed(),new ItemStack(Items.IRON_INGOT));}
    public static void convertB(Live a){
        var p=a.root;var l=a.world;
        set(l,p.offset(0,NEAR,4),dock(EAST,false));
        set(l,p.offset(1,NEAR,4),dock(EAST,false));
        set(l,p.offset(2,NEAR,4),dock(NORTH,false));
        set(l,p.offset(0,NEAR,3),Blocks.AIR.defaultBlockState());
        belt(l,p.offset(2,NEAR,3),NORTH);
        belt(l,p.offset(2,NEAR,2),WEST);
        belt(l,p.offset(1,NEAR,2),WEST);
        VoxelPlant.refresh(l,a.control);
    }
    public static void addC(Live b){
        set(b.world,b.root.offset(0,FAR,4),dock(NORTH,false));box(b.world,b.farBox());
        VoxelPlant.refresh(b.world,b.control);
    }

    private static @org.jspecify.annotations.Nullable PressLiftCarriage carrier(Live r){
        var cs=r.cabinet().lifts();return cs.isEmpty()?null:cs.getFirst();
    }
    private static void verifyHall(GameTestHelper h,Live r,int stations,int spread){
        var body=VoxelPlant.read(r.world,r.control);
        var fs=r.plan().flights();
        h.assertTrue(body.formed()&&PressHallPlan.read(body).bays().size()==2,"One cabinet still forms the two real punch beds");
        h.assertTrue(fs.size()==1&&fs.getFirst().landings().size()==stations,"The single physical shaft must have the real landings for this layout");
        var flight=fs.getFirst();var near=flight.landing(r.root.getY()+NEAR,false);
        h.assertTrue(flight.head().equals(r.head)&&flight.drives().contains(EAST)&&near!=null&&near.transfer().getX()==r.root.getX()+spread,
                     "True steam shaft stays put and the upper transfer physically shifts east");
        h.assertValueEqual(near.rollers().size(),spread+1,"The new end needs two actual connected roller modules");
        h.assertTrue(r.world.getBlockState(r.shaft).is(SHAFT.get())&&r.world.getBlockState(r.crossover()).is(BELT.get()),"Do not delete lower mechanical or conveyor connections");
        var p=r.root;
        double boots=p.getY()+r.world.getBlockState(r.crossover()).getCollisionShape(r.world,r.crossover()).max(Axis.Y)+.002;
        var aisle=new AABB(p.getX()+1.08,boots,p.getZ()+2.02,p.getX()+1.82,boots+1.82,p.getZ()+3.94);
        var intrusions=r.world.getBlockCollisions(null,aisle).iterator();
        h.assertTrue(!intrusions.hasNext(),"Real player-sized crossing below the open structure"+
            (intrusions.hasNext()?": collision="+intrusions.next().bounds():""));
    }

    private static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(6,6,5));
        var state=install(l,p);var core=state.cabinet();
        var master=l.getBlockState(state.shaft);
        PressLiftCarriage[] same={null};
        long[] lift={0,0,0,0},roll={0,0,0,0},rideTicks={0,0,0,0},rideJ={0,0,0,0};
        final int[] stopAt={Integer.MIN_VALUE};final long[] stopJ={0};
        final int[] outY={Integer.MIN_VALUE};final long[] outWait={0,0,0,0};
        ArmorStand[] block={null};
        h.startSequence().thenWaitUntil(()->{
            h.assertTrue(MechanicalPressBlock.active(l,p)&&MechanicalPressBlock.active(l,state.movingBoiler),"Native chunks for both live machines are active");
            verifyHall(h,state,2,0);h.assertTrue(carrier(state)!=null,"The supported tower has its own physical drum");
        }).thenExecute(()->{
            same[0]=carrier(state);
            send(state);lowerPress(state);
            // A real non-spectating entity in the travel prism, not a mock
            // path flag or an invisible whole-bounding-box reservation.
            var aim=p.offset(0,2,5);
            block[0]=new ArmorStand(l,aim.getX()+.5,aim.getY()+.15,aim.getZ()+.48);
            block[0].setNoGravity(true);l.addFreshEntity(block[0]);
        }).thenWaitUntil(()->{
            var c=same[0];
            h.assertTrue(c.phase()==PressLiftCarriage.Phase.OBSTRUCTED&&c.cargo().is(Items.IRON_INGOT)&&c.liftJ()>0,
                         "Loaded carrier truly stops before the occupied upper section: "+c.phase()+" "+c.liftJ());
        }).thenExecute(()->{stopAt[0]=same[0].yQ();stopJ[0]=same[0].liftJ();})
          .thenExecuteAfter(22,()->{
            var c=same[0];
            h.assertTrue(c.yQ()==stopAt[0]&&c.liftJ()==stopJ[0]&&state.upperPressOutput.isEmpty()&&state.feed.isEmpty(),
                "Actual collision holds real iron and paid lift without delivery or extra spend");
            block[0].discard();
        }).thenWaitUntil(()->{
            h.assertTrue(same[0].dropCount()==1&&state.upperPressOutput.countItem(IRON_PLATE.get())==1
                &&state.lowPressOutput.countItem(IRON_PLATE.get())==1,"A uses real belts and both real working ram beds");
        }).thenExecute(()->{
            receipt(h,same[0],0,NEAR,lift,roll,rideTicks,rideJ);
            convertB(state);verifyHall(h,state,2,2);
            h.assertTrue(state.cabinet()==core&&l.getBlockState(state.shaft)==master&&carrier(state)==same[0],"Change only the upper line in place, no new machine");
            send(state);lowerPress(state);
        }).thenWaitUntil(()->{
            h.assertTrue(same[0].dropCount()==2&&state.upperPressOutput.countItem(IRON_PLATE.get())==2
                &&state.lowPressOutput.countItem(IRON_PLATE.get())==2,"B actually reaches the same upper bed through two moved rollers and a bent belt");
        }).thenExecute(()->{
            receipt(h,same[0],1,NEAR,lift,roll,rideTicks,rideJ);
            addC(state);verifyHall(h,state,3,2);
            h.assertTrue(state.cabinet()==core&&carrier(state)==same[0],"The uneven third landing belongs to the original press");
            send(state);
        }).thenWaitUntil(()->h.assertTrue(same[0].dropCount()==3&&state.upperPressOutput.countItem(IRON_PLATE.get())==3
                &&state.farOutput().isEmpty(),"C's near 5-level load still powers actual forming"))
          .thenExecute(()->{
              receipt(h,same[0],2,NEAR,lift,roll,rideTicks,rideJ);
              var full=state.farOutput();
              for(int n=0;n<full.getContainerSize();n++)full.setItem(n,new ItemStack(Items.COBBLESTONE,64));
              full.setChanged();send(state);
          }).thenWaitUntil(()->h.assertTrue(same[0].phase()==PressLiftCarriage.Phase.WAIT_OUT
                  &&same[0].cargo().is(Items.IRON_INGOT)&&same[0].dropCount()==3,
                  "The real full high-level container holds the loaded car after its actual ascent"))
          .thenExecute(()->{
              outY[0]=same[0].yQ();outWait[0]=l.getGameTime();outWait[1]=same[0].liftJ();outWait[2]=same[0].transferJ();
          }).thenExecuteAfter(22,()->{
              var c=same[0];
              h.assertTrue(c.yQ()==outY[0]&&c.liftJ()==outWait[1]&&c.transferJ()==outWait[2]
                    &&c.dropCount()==3&&c.cargo().is(Items.IRON_INGOT),
                  "A full receiver holds the last paid piece without repaying the shaft or rolling again");
              state.farOutput().setItem(0,ItemStack.EMPTY);state.farOutput().setChanged();
              outWait[3]=l.getGameTime()-outWait[0];
          }).thenWaitUntil(()->h.assertTrue(same[0].dropCount()==4&&state.farOutput().countItem(Items.IRON_INGOT)==1,
                "C's far 8-level load reaches the correct real receiver"))
          .thenExecute(()->{
              receipt(h,same[0],3,FAR,lift,roll,rideTicks,rideJ);
              h.assertTrue(rideTicks[3]>rideTicks[2]&&rideJ[3]>rideJ[2],
                  "With equal load and same actual motor, a longer uninterrupted trip takes more ticks and joules");
              h.assertTrue(!same[0].occupied()&&state.feed.isEmpty()&&state.lowPressFeed.isEmpty()&&state.fuel.isEmpty()
                         &&state.water.countItem(Items.BUCKET)==1,"Real coal/water/metal inputs are accounted and the car is empty");
              h.assertValueEqual(same[0].liftJ(),22600L,"Four actual climbs and three actual empty returns, no extra obstruction debit");
              h.assertValueEqual(same[0].transferJ(),2400L,"Only actual dock moves are charged");
              h.assertValueEqual(EnergyBuffer.storedJ(l,state.pressBoiler,l.getBlockState(state.pressBoiler)),32000-5*PressDieWork.FLAT.workJ(3),
                "The unchanged real press paid exactly five ram strokes");
              verifyHall(h,state,3,2);
              System.out.println("PRESS_TOWER_AB_C_REAL dropped=4 plates_upper=3 plates_lower=2 iron_far=1 near_ticks="+rideTicks[2]+
                  " near_J="+rideJ[2]+" far_ticks="+rideTicks[3]+" far_J="+rideJ[3]+" lift_J="+lift[3]+" dock_J="+roll[3]+
                  " blocked_pose_Q="+stopAt[0]+" outlet_hold_ticks="+outWait[3]+" in_place=true aisle=true one_cabinet=true");
          }).thenSucceed();
    }

    private static void receipt(GameTestHelper h,PressLiftCarriage c,int nth,int distance,long[] lift,long[] roll,long[] tick,long[] work){
        lift[nth]=c.liftJ();roll[nth]=c.transferJ();tick[nth]=c.lastRideTicks();work[nth]=c.lastRideJ();
        h.assertValueEqual(c.lastDistance(),distance,"Last stopped at this physically open landing");
        h.assertValueEqual(work[nth],(long)PressLiftDrum.quoteJ(distance,true),"Same actual weight buys exactly the actual vertical distance");
    }
}
