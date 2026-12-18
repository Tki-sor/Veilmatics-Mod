package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.List;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
@EventBusSubscriber(modid="veilmatics")
public final class RimExchangeLineTest {
 static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","convey_paid_teeth_between_two_open_shops");
 @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,RimExchangeLineTest::run));}
 @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1800,0,true)));}
 record Shop(RimHandlingTest.Cell cell,BlockPos p,BlockPos changer,Container fuel,Container water){}
 static Shop shop(ServerLevel l,BlockPos p,Direction side){
    var c=RimHandlingTest.build(l,p,false);
    for(var d:Direction.Plane.HORIZONTAL)for(int i=1;i<=2;i++)GearboxWorksTests.put(l,p.relative(d,i),PLANT_FRAME.get());
    // Support the off-axis jaws independently of the loading aisle.
    for(var q:new int[][]{{1,-1},{2,-1},{2,-2},{3,-1},{3,0},{3,1},{2,2},{-1,1}})GearboxWorksTests.put(l,p.offset(q[0],0,q[1]),PLANT_FRAME.get());
    for(var q:new int[][]{{1,0},{2,0},{2,1},{2,2}})GearboxWorksTests.put(l,p.offset(q[0],-1,q[1]),PLANT_FRAME.get());
    SkewFaceplateTest.roots(l,p,1,true);
    var body=p.relative(side);l.setBlockAndUpdate(body,PALLET_CHANGER.get().defaultBlockState().setValue(PalletChanger.FACING,side));
    l.setBlockAndUpdate(p.relative(side,2),Blocks.AIR.defaultBlockState());
    GearboxWorksTests.put(l,c.power(),Blocks.AIR);l.setBlockAndUpdate(c.power(),STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST));
    var boiler=l.getBlockState(c.power());MachinePorts.resolve(l,c.power(),boiler).with(MachinePorts.Role.WATER,WEST).with(MachinePorts.Role.FUEL,SOUTH).with(MachinePorts.Role.POWER_OUT,EAST).write(l,c.power(),boiler);
    var fuel=GearboxWorksTests.barrel(l,c.power().south());var water=GearboxWorksTests.barrel(l,c.power().west());
    SpindleTurnoutTest.fill(fuel,new ItemStack(Items.COAL));SpindleTurnoutTest.fill(water,new ItemStack(Items.WATER_BUCKET));
    VoxelPlant.refresh(l,p.below());return new Shop(c,p,body,fuel,water);
 }
 static void run(GameTestHelper h){
    var l=h.getLevel();var a=shop(l,h.absolutePos(new BlockPos(7,2,6)),EAST);var b=shop(l,a.p.offset(1,0,9),NORTH);
    SpindleTurnoutTest.fill(a.cell.stock(),new ItemStack(TurnWork.forgedRing()));
    SpindleTurnoutTest.fill(b.cell.stock(),new ItemStack(PRECISION_BEARING.get()));
    // No second forging is ever inserted into the finishing shop.
    var pulse=a.changer.east();int[] bill={0};var midway=a.changer.south(4);
    h.startSequence().thenWaitUntil(()->h.assertTrue(ProcessBuffer.get(l,a.p,false).joules()>=6000,"First shop roughs six teeth, not simulated power"))
     .thenExecute(()->{
        var bed=ProcessBuffer.get(l,a.p,false);h.assertTrue(bed.joules()==6000&&RimExchange.indication(bed)==4&&bed.turn.step==1&&a.cell.stock().isEmpty(),"Real progress on the comparator before requesting a tool transfer");
        GearboxWorksTests.put(l,pulse,Blocks.REDSTONE_BLOCK);
     }).thenExecuteAfter(16,()->{
        var bed=ProcessBuffer.get(l,a.p,false);h.assertTrue(bed.turn.unloadRequested&&bed.joules()==6000,"Short control pulse interrupted cutting, not the paid work");
        GearboxWorksTests.put(l,pulse,Blocks.AIR);
     }).thenWaitUntil(()->{
        var bed=ProcessBuffer.get(l,a.p,false);h.assertTrue(bed.turn.step==0&&bed.turn.unloadRequested,"Ring has not physically returned to its home index");
     }).thenExecute(()->{
        bill[0]=SkewFaceplateTest.cost(l,a.cell.power());
        var bed=ProcessBuffer.get(l,a.p,false);var saved=(ProcessBuffer)BlockEntity.loadStatic(a.p,l.getBlockState(a.p),bed.saveWithFullMetadata(l.registryAccess()),l.registryAccess());h.assertTrue(bill[0]==10320&&saved.turn.hasRing&&saved.turn.unloadRequested&&saved.joules()==6000,"Paid 6000 J cutting and eight 540 J moves; blocked transfer survived serialization: "+bill[0]);
     }).thenExecuteAfter(44,()->{
        h.assertTrue(SkewFaceplateTest.cost(l,a.cell.power())==bill[0]&&ProcessBuffer.get(l,a.p,false).turn.hasRing&&b.cell.finished().isEmpty(),"An unavailable outlet cannot eat the forging or continue drawing power");
        for(int z=1;z<=7;z++){
           var pos=a.changer.south(z);if(l.getBlockState(pos.below()).isAir())GearboxWorksTests.put(l,pos.below(),Blocks.STONE);
           l.setBlockAndUpdate(pos,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,SOUTH));
        }
     }).thenWaitUntil(()->{
        var belt=(TransportBlockEntity)l.getBlockEntity(midway);h.assertTrue(belt!=null&&RimHandling.paid(belt.cargo())==6000,"Only the original six-tooth tagged ring may be on the middle belt");
     }).thenWaitUntil(()->h.assertTrue(b.cell.finished().countItem(BULL_WHEEL_ITEM.get())==1,"Finishing shop has not yet issued its actual wheel; J="+SkewFaceplateTest.cost(l,b.cell.power())))
       .thenExecute(()->{
        int finish=SkewFaceplateTest.cost(l,b.cell.power());var ba=ProcessBuffer.get(l,a.p,false);var bb=ProcessBuffer.get(l,b.p,false);var first=ProcessBuffer.get(l,a.p.below(),false).machiningOrder;var second=ProcessBuffer.get(l,b.p.below(),false).machiningOrder;
        h.assertTrue(bill[0]==10320&&finish==22320&&a.cell.finished().isEmpty()&&a.cell.stock().isEmpty()&&b.cell.stock().isEmpty()&&!ba.turn.hasRing&&!bb.turn.hasRing&&a.fuel.isEmpty()&&b.fuel.isEmpty()&&a.water.countItem(Items.BUCKET)==1&&b.water.countItem(Items.BUCKET)==1&&first.left(BULL_WHEEL_ITEM.get())==1&&second.complete(),"No WIP delivery was billed as a finished wheel; no duplicate forging or bearing; finishing draw="+finish);
        System.out.println("RIM_BELT_LINE_PASS forged_ring=1 bearing=1 rough_cut_J=6000 return_to_home_J=4320 control_pulse_ticks=16 blocked_recovery=1 charged_piece_on_belt=6000 belts=7 second_cut_J=18000 second_index_J=4320 final_gears=1 rough_orders_paid=0 finished_orders_paid=1 coal=2");
       }).thenSucceed();
 }
}
