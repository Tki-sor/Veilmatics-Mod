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
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class TraverseGameTests {
    static final Identifier KEY=Identifier.fromNamespaceAndPath("veilmatics","shared_spindle");
    @SubscribeEvent public static void forms(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(KEY,TraverseGameTests::cut));}
    @SubscribeEvent public static void plan(RegisterGameTestsEvent e){
        e.registerTest(KEY,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,KEY),
            new TestData<>(e.registerEnvironment(KEY),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),850,0,true)));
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
}
