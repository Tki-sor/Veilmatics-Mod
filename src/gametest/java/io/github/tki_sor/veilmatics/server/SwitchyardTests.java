package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Two genuinely isolated boilers, no writing into energy state or process buffers.
/// The real branches are paid against one rolling winding budget, not twice.
@EventBusSubscriber(modid="veilmatics")
public final class SwitchyardTests {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","walkthrough_substation");
    @SubscribeEvent static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,SwitchyardTests::run));}
    @SubscribeEvent static void cases(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
            new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),580,0,true)));}

    static Container barrel(ServerLevel l,BlockPos at){l.setBlockAndUpdate(at,Blocks.BARREL.defaultBlockState());return (Container)l.getBlockEntity(at);}
    static void boiler(ServerLevel l,BlockPos p){
        barrel(l,p.west()).setItem(0,new ItemStack(Items.WATER_BUCKET));
        barrel(l,p.above()).setItem(0,new ItemStack(Items.COAL));
        l.setBlockAndUpdate(p,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST));
    }
    static void frame(ServerLevel l,BlockPos q){l.setBlockAndUpdate(q,PLANT_FRAME.get().defaultBlockState());}
    static int stored(ServerLevel l,BlockPos p){return EnergyBuffer.storedJ(l,p,l.getBlockState(p));}
    static int draw(ServerLevel l,BlockPos p,int ask,boolean commit){
        return PowerCableBlock.transfer(l,p.east(),WEST,ask,PowerWindow.LINE_J,commit);
    }
    static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(4,2,4)).above(12);var first=p.offset(2,1,1);
        var cupboard=p.south();var split=p.offset(0,2,3);var intake=p.offset(0,2,4);
        var second=p.offset(4,4,4);var other=p.offset(3,2,3);
        l.setBlockAndUpdate(p,SWITCHBOARD.get().defaultBlockState().setValue(SwitchyardBlock.FRONT,WEST));
        l.setBlockAndUpdate(cupboard,STORAGE_BAY.get().defaultBlockState());frame(l,cupboard.above());
        l.setBlockAndUpdate(p.offset(1,1,1),BUS_WINDING.get().defaultBlockState());
        l.setBlockAndUpdate(first,OUTGOING_FEEDER.get().defaultBlockState().setValue(SwitchyardBlock.FRONT,EAST));
        frame(l,p.offset(0,1,2));frame(l,p.offset(0,2,2));boiler(l,p.west());
        int[] opened={0};int[] beforeMilling={0};
        h.startSequence().thenExecuteAfter(45,()->{
            var r=Switchyard.rack(l,p);
            h.assertTrue(r!=null&&r.shape().parts().size()==7&&r.shape().bounds().x()==3&&r.shape().bounds().y()==3&&r.shape().bounds().z()==3,"open 3x3x3 starter board");
            h.assertTrue(stored(l,cupboard)>0&&stored(l,cupboard)<16000,"first boiler charged physical cabinet: "+stored(l,cupboard));
            h.assertValueEqual(draw(l,first,4000,false),1000,"One winding is a 2 kW supplier");
            var s=l.getBlockState(first);l.setBlockAndUpdate(first,s.setValue(SwitchyardBlock.Feeder.RESERVE,2));
            h.assertValueEqual(draw(l,first,4000,false),0,"shed this line below half, without discharging");
            l.setBlockAndUpdate(first,l.getBlockState(first).setValue(SwitchyardBlock.Feeder.RESERVE,0));
            frame(l,split);l.setBlockAndUpdate(intake,INCOMING_FEEDER.get().defaultBlockState().setValue(SwitchyardBlock.FRONT,WEST));
            for(int x=1;x<=4;x++)l.setBlockAndUpdate(intake.east(x),BUS_WINDING.get().defaultBlockState());
            l.setBlockAndUpdate(second.below(),BUS_WINDING.get().defaultBlockState());
            l.setBlockAndUpdate(second,OUTGOING_FEEDER.get().defaultBlockState().setValue(SwitchyardBlock.FRONT,EAST));
            l.setBlockAndUpdate(other,STORAGE_BAY.get().defaultBlockState());boiler(l,intake.west());
        }).thenWaitUntil(()->{
            var r=Switchyard.rack(l,p);h.assertTrue(r!=null&&r.stored(l)==64000,"Two separately fired boilers charge two real cabinets: "+(r==null?-1:r.stored(l)));
        }).thenExecute(()->{
            var r=Switchyard.rack(l,p);
            h.assertTrue(r.shape().bounds().x()==5&&r.shape().bounds().y()==5&&r.shape().bounds().z()==5&&l.isEmptyBlock(p.offset(2,2,2)),"irregular 5x5x5 retains open aisle: bounds="+r.shape().bounds()+", center="+l.getBlockState(p.offset(2,2,2)));
            h.assertValueEqual(r.maxJ(),6000,"Six windings = 12 kW across separate feeders");
            h.assertValueEqual(stored(l,cupboard),32000,"first physical cabinet");h.assertValueEqual(stored(l,other),32000,"second physical cabinet");
            for(var q:new BlockPos[]{p.west(),intake.west()})h.assertTrue(((Container)l.getBlockEntity(q.west())).countItem(Items.BUCKET)==1&&((Container)l.getBlockEntity(q.above())).isEmpty(),"real coal and full water bucket used");
            h.assertValueEqual(draw(l,first,4000,true),4000,"first real circuit can take 8 kW");
            h.assertValueEqual(draw(l,second,4000,true),2000,"shared winding limits independent second circuit to remaining 4 kW");
            h.assertValueEqual(draw(l,second,4000,false),0,"no duplicate quote in one period");
            h.assertValueEqual(r.stored(l),58000,"meter bills exactly six kJ");
            l.removeBlock(split,false);opened[0]=stored(l,other);
            h.assertTrue(Switchyard.rack(l,second)==null&&Switchyard.rack(l,p).cells().size()==1,"only remote wing disconnects");
            h.assertValueEqual(draw(l,second,4000,false),0,"detached branch is isolated");
            frame(l,split);h.assertValueEqual(stored(l,other),opened[0],"rejoining preserves the same real inventory");
        }).thenExecuteAfter(16,()->{
            l.setBlockAndUpdate(second.above(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            h.assertValueEqual(draw(l,second,4000,false),0,"local signal opens only this breaker");
            h.assertValueEqual(draw(l,first,4000,false),4000,"other line remains on");
            beforeMilling[0]=Switchyard.rack(l,p).stored(l);
            var mill=first.east();l.setBlockAndUpdate(mill,WIRE_MILL.get().defaultBlockState());var ms=l.getBlockState(mill);
            MachinePorts.resolve(l,mill,ms).with(MachinePorts.Role.POWER,WEST).write(l,mill,ms);
            barrel(l,mill.south()).setItem(0,new ItemStack(COPPER_STRIP.get(),2));barrel(l,mill.north());
        }).thenWaitUntil(()->h.assertValueEqual(((Container)l.getBlockEntity(first.east().north())).countItem(COPPER_WIRE.get()),4,"2 strips -> 4 wires solely from stored power"))
        .thenExecute(()->{
            int left=Switchyard.rack(l,p).stored(l);h.assertValueEqual(beforeMilling[0]-left,WireMillBlock.WORK_J*2,"two paid strokes");
            System.out.println("SWITCHYARD_PASS open 3x3x3 to irregular 5x5x5; 2 physical boilers, 2 water + 2 coal -> 64000 J; independent branches shared 4000+2000 J; cut/rejoin retained cabinets, reserve and shutdown; 2 strips -> 4 wires, final="+left+" J");
        }).thenSucceed();
    }
}
