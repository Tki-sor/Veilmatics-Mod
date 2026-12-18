package io.github.tki_sor.veilmatics.server;

import static net.minecraft.core.Direction.*;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import java.util.List;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class RimHandlingTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","reclamp_a_partly_cut_ring");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,RimHandlingTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1300,0,true)));}
    record Cell(BlockPos bed,BlockPos power,Container stock,Container finished){}
    static Cell build(ServerLevel l,BlockPos b,boolean narrow){
        var c=b.below();var tool=c.north();var power=c.west(2);
        GearboxWorksTests.put(l,c,PRECISION_WORKS.get());GearboxWorksTests.put(l,b,ROTARY_FIXTURE.get());GearboxWorksTests.put(l,tool,PROFILE_SPINDLE.get());
        GearboxWorksTests.put(l,c.south(),MACHINING_PORT.get());var feed=GearboxWorksTests.barrel(l,c.south().east());var out=GearboxWorksTests.barrel(l,tool.north());
        for(var d:List.of(NORTH,EAST,SOUTH,WEST))for(int i=1;i<=(narrow&&d.getAxis()==Direction.Axis.Z?1:2);i++)GearboxWorksTests.put(l,b.relative(d,i),INDEX_BEARING.get());
        l.setBlockAndUpdate(power,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));TraverseGameTests.wire(l,c.west());
        VoxelPlant.refresh(l,c);MachiningOrder.mount(ProcessBuffer.get(l,c,false),new KitDocketItem.Bill(List.of(new KitOrder(BULL_WHEEL_ITEM.get(),1))),false);
        return new Cell(b,power,feed,out);
    }
    static int draw(ServerLevel l,Cell cell){return 28000-EnergyBuffer.storedJ(l,cell.power,l.getBlockState(cell.power));}
    static void run(GameTestHelper t){
        var l=t.getLevel();var a=build(l,t.absolutePos(new BlockPos(5,2,5)),false);var b=build(l,a.bed.above(8),true);
        SpindleTurnoutTest.fill(a.stock,new ItemStack(TurnWork.forgedRing()));SpindleTurnoutTest.fill(b.stock,new ItemStack(PRECISION_BEARING.get()));
        var player=new net.neoforged.neoforge.common.util.FakePlayer(l,new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"Machine Operator"));player.setGameMode(GameType.SURVIVAL);int[] firstDraw={0};
        t.startSequence().thenWaitUntil(()->t.assertTrue(ProcessBuffer.get(l,a.bed,false).joules()>=6000,"Wait for six genuine cut teeth"))
          .thenExecute(()->{
                    var source=ProcessBuffer.get(l,a.bed,false);
                    t.assertTrue(source.turn.hasRing&&source.joules()==6000&&a.stock.isEmpty()&&a.finished.isEmpty(),"Only one ring exists, clamped on the actual first bed");
                    var copy=(ProcessBuffer)BlockEntity.loadStatic(a.bed,l.getBlockState(a.bed),source.saveWithFullMetadata(l.registryAccess()),l.registryAccess());
                    t.assertTrue(copy!=null&&copy.turn.hasRing&&copy.joules()==6000,"Saving the stopped fixture keeps the physical workpiece and six cut teeth");
                    firstDraw[0]=draw(l,a);l.destroyBlock(a.bed,true,player);
                    var pieces=l.getEntitiesOfClass(ItemEntity.class,new AABB(a.bed).inflate(2),e->RimHandling.paid(e.getItem())==6000);
                    t.assertTrue(firstDraw[0]==6420&&pieces.size()==1&&pieces.getFirst().getItem().getCount()==1,"Dismantling produces exactly one six-tooth blank; energy="+firstDraw[0]+" matching_drops="+pieces.size()+" all="+l.getEntitiesOfClass(ItemEntity.class,new AABB(a.bed).inflate(2)).stream().map(v->v.getItem().toString()).toList());
                    var dropped=pieces.getFirst();var inHand=dropped.getItem().split(1);dropped.discard();player.setItemInHand(MAIN_HAND,inHand);
                    player.setPos(Vec3.atBottomCenterOf(b.bed.east()));var hit=new BlockHitResult(Vec3.atCenterOf(b.bed),UP,b.bed,false);
                    var state=l.getBlockState(b.bed);var actor=(PrecisionFixtureBlock)state.getBlock();
                    t.assertTrue(actor.useItemOn(inHand,state,l,b.bed,player,MAIN_HAND,hit)==InteractionResult.FAIL&&inHand.getCount()==1,"A narrower 5 by 3 table cannot take the ring");
                    for(var d:List.of(NORTH,SOUTH))GearboxWorksTests.put(l,b.bed.relative(d,2),INDEX_BEARING.get());
                    VoxelPlant.refresh(l,b.bed);state=l.getBlockState(b.bed);
                    t.assertTrue(actor.useItemOn(inHand,state,l,b.bed,player,MAIN_HAND,hit).consumesAction()&&inHand.isEmpty()&&RimHandling.clamped(l,b.bed),"A legal second table took ownership through survival interaction");
          }).thenWaitUntil(()->t.assertTrue(b.finished.countItem(BULL_WHEEL_ITEM.get())==1,"Second table has not finished; J="+draw(l,b)))
            .thenExecute(()->{
                int second=draw(l,b);
                t.assertTrue(firstDraw[0]+second==27780&&a.finished.isEmpty()&&b.stock.isEmpty()&&!RimHandling.clamped(l,b.bed),"Only the remaining 18000 J were cut on table B; the fresh carrier paid its own 8 indices: "+second);
                System.out.println("RIM_HANDOFF_PASS first_cut_J=6000 first_servo_J=420 detached_ring=1 tagged_teeth=6 wrong_fixture_kept=1 second_cut_J=18000 second_servo_J=3360 output_24t=1 spare_blank=0");
            }).thenSucceed();
    }
}
