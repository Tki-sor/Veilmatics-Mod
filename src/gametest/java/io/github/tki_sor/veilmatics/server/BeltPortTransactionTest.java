package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.BELT;
import static net.minecraft.core.Direction.*;

import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@EventBusSubscriber(modid="veilmatics")
public final class BeltPortTransactionTest {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","belt_port_actual_rollback");
    @SubscribeEvent public static void register(RegisterEvent e){
        e.register(Registries.TEST_FUNCTION,r->r.register(ID,BeltPortTransactionTest::exercise));
    }
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){
        e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),
                new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),700,0,true)));
    }

    private static void exercise(GameTestHelper h){
        var l=h.getLevel();var p=h.absolutePos(new BlockPos(9,0,9)).atY(214);
        var a=p.west();var chip=p.east();var tail=p.north();var bin1=chip.east();var bin2=tail.north();
        var own=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-5)>>4;x<=(p.getX()+5)>>4;x++)
            for(int z=(p.getZ()-5)>>4;z<=(p.getZ()+5)>>4;z++)
                if(l.setChunkForced(x,z,true))own.add(new ChunkPos(x,z));
        var iron=ItemResource.of(Items.IRON_INGOT);
        var gem=ItemResource.of(Items.AMETHYST_SHARD);
        var copper=ItemResource.of(Items.COPPER_NUGGET);
        var coal=ItemResource.of(Items.CHARCOAL);
        h.startSequence().thenWaitUntil(()->{
            for(var c:own)h.assertTrue(MechanicalPressBlock.active(l,new BlockPos(c.x()*16+8,214,c.z()*16+8)),
                    "Native chunks must tick");
        }).thenExecute(()->{
            var b=BELT.get().defaultBlockState();
            l.setBlockAndUpdate(p,Blocks.IRON_BLOCK.defaultBlockState());
            l.setBlockAndUpdate(a,b.setValue(TransportBlock.FACING,EAST));
            l.setBlockAndUpdate(chip,b.setValue(TransportBlock.FACING,EAST));
            l.setBlockAndUpdate(tail,b.setValue(TransportBlock.FACING,NORTH));
            try (var tx=Transaction.openRoot()) {
                h.assertValueEqual(need(h,l,a,WEST,true).insert(0,iron,1,tx),1,"Raw input reaches a real belt from its rear");
                h.assertValueEqual(need(h,l,tail,SOUTH,true).insert(0,coal,1,tx),1,"A real coal parcel blocks the tails belt");
                tx.commit();
            }
            h.assertTrue(need(h,l,a,EAST,false).getResource(0).isEmpty(),"New item cannot be extracted before it arrives");
        }).thenIdle(28).thenExecute(()->{
            var input=need(h,l,a,EAST,false);var result=need(h,l,chip,WEST,true);var byproduct=need(h,l,tail,SOUTH,true);
            h.assertValueEqual(need(h,l,a,NORTH,false).getAmountAsInt(0),0,"Impossible sideways pick remains unavailable");
            h.assertTrue(input.getResource(0).equals(iron),"Real travel ended at the permitted socket");
            try(var tx=Transaction.openRoot()){
                h.assertValueEqual(input.extract(0,iron,1,tx),1,"Provisional raw extraction");
                h.assertValueEqual(result.insert(0,gem,1,tx),1,"Provisional chip delivery");
                h.assertValueEqual(byproduct.insert(0,copper,1,tx),0,"The occupied byproduct belt refuses the reservation");
            }
            h.assertValueEqual(input.getAmountAsInt(0),1,"Uncommitted transaction restores the actual raw ingot");
            h.assertTrue(l.getBlockState(a).getValue(TransportBlock.OCCUPIED),"Input remains visibly occupied, without restart");
            h.assertTrue(!l.getBlockState(chip).getValue(TransportBlock.OCCUPIED),"Results were never published on rollback");
            h.assertTrue(need(h,l,tail,NORTH,false).getResource(0).equals(coal),"Existing unrelated tail cargo stays untouched");
            l.setBlockAndUpdate(bin2,Blocks.BARREL.defaultBlockState());
        }).thenWaitUntil(()->h.assertValueEqual(((Container)l.getBlockEntity(bin2)).countItem(Items.CHARCOAL),1,"The blockage genuinely leaves on the belt"))
          .thenExecute(()->{
              var input=need(h,l,a,EAST,false);
              var result=need(h,l,chip,WEST,true);
              var byproduct=need(h,l,tail,SOUTH,true);
              try(var root=Transaction.openRoot()){
                  try(var child=Transaction.open(root)){
                      h.assertValueEqual(input.extract(0,iron,1,child),1,"Nested tentative ingot");
                      h.assertValueEqual(result.insert(0,gem,1,child),1,"Nested tentative chip");
                  }
                  h.assertTrue(input.getResource(0).equals(iron),"Child abort restored root offer");
                  try(var child=Transaction.open(root)){
                      h.assertValueEqual(input.extract(0,iron,1,child),1,"Re-reserve the only ingot");
                      h.assertValueEqual(input.extract(0,iron,1,child),0,"A second endpoint cannot buy the same ingot");
                      h.assertValueEqual(result.insert(0,gem,1,child),1,"Independent product outlet");
                      h.assertValueEqual(byproduct.insert(0,copper,1,child),1,"Independent clear byproduct outlet");
                      child.commit();
                  }
                  h.assertTrue(!l.getBlockState(chip).getValue(TransportBlock.OCCUPIED),"Child commit cannot publish before root");
                  root.commit();
              }
              h.assertTrue(!l.getBlockState(a).getValue(TransportBlock.OCCUPIED),"Commit removed exactly the one input");
              h.assertTrue(l.getBlockState(chip).getValue(TransportBlock.OCCUPIED)
                      && l.getBlockState(tail).getValue(TransportBlock.OCCUPIED),"Commit publishes both true output belts");
              l.setBlockAndUpdate(bin1,Blocks.BARREL.defaultBlockState());
          }).thenWaitUntil(()->{
              h.assertValueEqual(((Container)l.getBlockEntity(bin1)).countItem(Items.AMETHYST_SHARD),1,"One actual chip to real bin");
              h.assertValueEqual(((Container)l.getBlockEntity(bin2)).countItem(Items.COPPER_NUGGET),1,"One actual byproduct to real bin");
          }).thenExecute(()->{
              System.out.println("BELT_TX_PASS: actual belt ingress waited for true travel; blocked second outlet and nested abort left all parcels/visible flags unchanged; one root payment sent exactly one item to each output.");
              for(var pos:new BlockPos[]{a,chip,tail,p,bin1,bin2})l.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
              for(var c:own)l.setChunkForced(c.x(),c.z(),false);
          }).thenSucceed();
    }

    private static ResourceHandler<ItemResource> need(GameTestHelper h, ServerLevel l,BlockPos p,
                                                       net.minecraft.core.Direction contact,boolean inserting){
        var got=BeltPortTransfer.at(l,p,contact,inserting);
        h.assertTrue(got!=null,"Only actual flat belt cells have a transactional machine contact");
        return got;
    }
}
