package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.SteamTrainProductionTest.*;
import static net.minecraft.core.Direction.*;

/// A finite boiler on the same real 200 V bus supplies both stations.  No test
/// battery, direct energy injection, or separately powered dry press exists.
@EventBusSubscriber(modid="veilmatics")
public final class SteamFedEtchingWorksTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","steam_fed_wet_to_dry_boards");
    @SubscribeEvent static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,SteamFedEtchingWorksTest::run));}
    @SubscribeEvent static void register(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(
            ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),
                Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1350,0,true)));}
    private static void cable(ServerLevel l,BlockPos p,int x,int z){put(l,p.offset(x,0,z),POWER_CABLE.get());}
    private static void run(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(6,6,6)).above(12);var pins=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-6)>>4;x<=(p.getX()+18)>>4;x++)for(int z=(p.getZ()-9)>>4;z<=(p.getZ()+10)>>4;z++){
            if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);
        }
        Works[] turbine={null};Container[] store=new Container[3];long[] saved={0};
        h.startSequence().thenWaitUntil(()->h.assertTrue(PowerCableBlock.activePosition(l,p.east(14))
            &&PowerCableBlock.activePosition(l,p.west(3)),"both industrial halls active")).thenExecute(()->{
            var head=p.offset(10,0,4);var w=turbine[0]=build(l,head,SteamTrainDrawings.Arrangement.FLOOR,h::assertTrue);
            put(l,w.cell(),Blocks.AIR);
            EtchingLayouts.interstage().forEach((d,s)->set(l,p.offset(d),s));
            store[0]=cargo(l,p.west(2));store[1]=cargo(l,p.offset(2,0,1));store[2]=cargo(l,p.offset(2,0,-3));
            for(int x=0;x<10;x++)cable(l,p,x,4);cable(l,p,0,3);
            for(int z=-4;z<4;z++)cable(l,p,5,z);
            cable(l,p,4,-4);cable(l,p,3,-4);cable(l,p,3,-3);
            h.assertTrue(VoxelPlant.refresh(l,p).formed(),"the wet line has its elevated, bent transfer and dry station");
            var inlet=p.offset(-2,0,1);
            set(l,inlet,FLUID_PIPE.get().defaultBlockState().setValue(FluidPipeBlock.JOINT,FluidPipeBlock.Joint.ALONG_X));
            var feed=l.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Fluid.BLOCK,inlet,WEST);
            h.assertTrue(feed!=null,"the wetworks has an externally accessible water pipe");
            try(var tx=net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()){
                var water=net.neoforged.neoforge.transfer.fluid.FluidResource.of(net.minecraft.world.level.material.Fluids.WATER);
                h.assertValueEqual(feed.insert(0,water,250,tx),250,"one measured wet batch enters through the pipe");
                tx.commit();
            }
        }).thenIdle(30).thenExecute(()->{
            h.assertTrue(turbine[0].wheel().admittedJ()==0,"an empty circuit line does not burn coal");
            var input=store[0];input.setItem(0,new ItemStack(Items.COPPER_NUGGET,9));
            input.setItem(1,new ItemStack(Items.AMETHYST_SHARD));input.setItem(2,new ItemStack(SILICA_PLATE.get()));
            input.setItem(3,new ItemStack(COPPER_STRIP.get(),2));input.setChanged();
        }).thenWaitUntil(()->h.assertTrue(l.getBlockState(p.offset(EtchingLayouts.INTERNAL_WAY.getFirst())).getValue(EtchLinkBlock.LOADED),
            "live steam power paid for the real crystal at the elevated chute")).thenExecute(()->{
            saved[0]=turbine[0].wheel().deliveredJ();
            var bend=p.offset(EtchingLayouts.INTERNAL_WAY.get(2));var s=l.getBlockState(bend);
            set(l,bend,s.setValue(EtchLinkBlock.INPUT,UP));VoxelPlant.refresh(l,p);
          })
          .thenExecuteAfter(30,()->{
            h.assertTrue(saved[0]==4000&&turbine[0].wheel().deliveredJ()==4000&&store[2].isEmpty(),"stalled crystal does not pay for a dry stroke");
            var bend=p.offset(EtchingLayouts.INTERNAL_WAY.get(2));var s=l.getBlockState(bend);
            set(l,bend,s.setValue(EtchLinkBlock.INPUT,WEST));VoxelPlant.refresh(l,p);
        }).thenWaitUntil(()->h.assertValueEqual(store[2].countItem(CONTROL_CIRCUIT.get()),2,"two dry finished boards in the actual output"))
          .thenExecuteAfter(30,()->{
            var w=turbine[0];var r=w.wheel();
            h.assertTrue(r.deliveredJ()==8000&&r.admittedJ()>=r.deliveredJ()+r.joules()&&store[0].isEmpty()
                &&store[1].countItem(Items.COPPER_NUGGET)==1&&((EtchingGallery)l.getBlockEntity(p)).water()==0,
                "two working stages, a single common live eight-kilojoule bill and a real copper byproduct");
            System.out.println("STEAM_TO_BOARDS real steam "+r.admittedJ()+" J, two branches 4000 + 4000 J, water=250 mB; 2 control circuits, 1 copper grain; a blocked transfer consumed zero.");
            for(var q:pins)l.setChunkForced(q.x(),q.z(),false);
        }).thenSucceed();
    }
}
