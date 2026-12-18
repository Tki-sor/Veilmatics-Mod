package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.*;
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
public final class PalletCircuitTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","bearing_pallet_circuit");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,PalletCircuitTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1150,0,true)));}
    static void put(ServerLevel l,BlockPos p,Block b){TraverseGameTests.put(l,p,b);}
    static Container box(ServerLevel l,BlockPos p){return TraverseGameTests.box(l,p);}
    static Container hopper(ServerLevel l,BlockPos p,Direction d){l.setBlockAndUpdate(p,Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING,d));return (Container)l.getBlockEntity(p);}
    static void magazine(ServerLevel l,BlockPos p,Direction d){l.setBlockAndUpdate(p,PALLET_CHANGER.get().defaultBlockState().setValue(PalletChanger.FACING,d));}
    static BlockPos power(ServerLevel l,BlockPos core,Direction outside){
        var p=core.relative(outside,2);l.setBlockAndUpdate(p,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,outside.getOpposite()).setValue(SteamGeneratorBlock.CHARGE,7));
        TraverseGameTests.wire(l,core.relative(outside));return p;
    }
    static int count(List<Container> bins,Item i){return bins.stream().mapToInt(b->b.countItem(i)).sum();}
    static void run(GameTestHelper t){
        var l=t.getLevel();var o=t.absolutePos(new BlockPos(4,4,4));var b=o.east(6);
        // An out-and-back pallet circuit. A parcel departing at z=2 has to cross
        // five actual hoppers; empty pallets travel on a different four-hopper row.
        put(l,o,WORKHOLDING_BED.get());put(l,o.south(),PRECISION_WORKS.get());put(l,o.south(2),BORING_SLIDE.get());
        put(l,o.south().above(),PLANT_FRAME.get());magazine(l,o.east(),EAST);
        put(l,b,WORKHOLDING_BED.get());put(l,b.north(),PRECISION_WORKS.get());put(l,b.north(2),PROFILE_SPINDLE.get());
        put(l,b.north().above(),PLANT_FRAME.get());put(l,b.north().above().east(),PLANT_FRAME.get());put(l,b.north().above(2).east(),PLANT_FRAME.get());magazine(l,b.south(),SOUTH);
        var iron=box(l,o.north());iron.setItem(0,new ItemStack(IRON_BLANK.get(),3));
        var strip=box(l,b.east());strip.setItem(0,new ItemStack(COPPER_STRIP.get(),3));
        var empty=box(l,o.east(2));var loaded=box(l,b.south(2));var out=box(l,b.north(2).east());
        List<Container> forward=new ArrayList<>(),returns=new ArrayList<>();
        for(int x=1;x<=5;x++)forward.add(hopper(l,o.offset(x,0,2),EAST));
        for(int x=5;x>=2;x--)returns.add(hopper(l,o.offset(x,0,1),x==2?NORTH:WEST));
        var stop=o.offset(4,0,0);put(l,stop,Blocks.REDSTONE_BLOCK);
        var aPower=power(l,o.south(),WEST);var bPower=power(l,b.north(),EAST);
        var a=VoxelPlant.refresh(l,o.south());var z=VoxelPlant.refresh(l,b.north());
        t.assertTrue(a.formed()&&z.formed()&&a.parts().size()!=z.parts().size()&&FormedBoring.installed(l,o.south(),a)==1&&FormedBoring.installed(l,b.north(),z)==1,"Two independent formed machining works of different size");
        int[] step={0};boolean[] sawOutgoing={false},overlap={false};long[] since={l.getGameTime()};
        t.succeedWhen(()->{
            var rough=ProcessBuffer.get(l,o,false);var finish=ProcessBuffer.get(l,b,false);
            int used=56000-TraverseGameTests.remaining(l,aPower,bPower);int bearings=out.countItem(PRECISION_BEARING.get());
            int outbound=count(forward,LOADED_BEARING_PALLET.get());int returning=count(returns,MACHINING_PALLET.get());
            if(outbound>0)sawOutgoing[0]=true;
            if(rough.joules()>0&&finish.joules()>0)overlap[0]=true;
            if(step[0]==0 && l.getGameTime()-since[0]>=32){
                t.assertTrue(used==0&&bearings==0&&iron.countItem(IRON_BLANK.get())==3,"An empty magazine cannot conjure a pallet or start consuming power");
                empty.setItem(0,new ItemStack(MACHINING_PALLET.get()));step[0]=1;
            }else if(step[0]==1&&bearings==1&&returning==1){since[0]=l.getGameTime();step[0]=2;}
            else if(step[0]==2&&l.getGameTime()-since[0]>=31){
                t.assertTrue(used==12000&&rough.joules()==0&&finish.joules()==0,"One held return pallet stops both stages without carrying on metering");
                empty.setItem(0,new ItemStack(MACHINING_PALLET.get()));step[0]=3;
            }else if(step[0]==3&&outbound>0){
                put(l,stop,Blocks.AIR);step[0]=4;
            }else if(step[0]==4&&bearings==3&&empty.countItem(MACHINING_PALLET.get())==2){
                t.assertTrue(used==36000&&sawOutgoing[0]&&overlap[0]&&loaded.isEmpty()&&iron.isEmpty()&&strip.isEmpty()&&returning==0&&outbound==0,"Two real carriers enable concurrent cuts; both returned, no iron ring/copper/energy lost");
                System.out.println("PALLET_CIRCUIT_PASS independent_works=2 forward_hoppers=5 return_hoppers=4 fitted_carriers=2 supplied_iron=3 supplied_copper=3 real_bearings=3 empty_returned=2 charged_j="+used+" blank_without_carrier_j=0 held_return_extra_j=0 simultaneous_cut=true");return;
            }
            t.assertTrue(false,"Waiting for pallet circulation: step="+step[0]+" rough="+rough.joules()+" finish="+finish.joules()+" sent="+outbound+" forwardBin="+loaded.countItem(LOADED_BEARING_PALLET.get())+" return="+returning+" empty="+empty.countItem(MACHINING_PALLET.get())+" output="+bearings+" energy="+used);
        });
    }
}
