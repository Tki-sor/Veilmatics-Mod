package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class StockyardTest{
 static final Identifier ID=Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"open_bulk_stockyard");
 @SubscribeEvent public static void reg(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,StockyardTest::run));}
 @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,"workshop_test"),2200,0,true)));}
 static void set(ServerLevel l,BlockPos p,Block b){l.setBlockAndUpdate(p,b.defaultBlockState());}
 static void face(ServerLevel l,BlockPos p,Block b,Direction d){l.setBlockAndUpdate(p,b.defaultBlockState().setValue(Stockyard.FACE,d));}
 static Container bin(ServerLevel l,BlockPos p){return (Container)l.getBlockEntity(p);}
 static int ground(ServerLevel l,Stockyard.Shape sh){int n=0;for(var b:sh.cap().keySet())n+=Stockyard.column(l,b).units();return n;}
 static int capacity(Stockyard.Shape sh){return sh.cap().values().stream().mapToInt(x->x).sum();}
 static void run(GameTestHelper t){
  var l=t.getLevel();var p=t.absolutePos(new BlockPos(5,5,5));var foot=p.west();var low=foot.above();var high=foot.above(2);
  var toe=p.east(3).above();var out=toe.east();var stop=toe.above();var b0=low.west();var b1=high.west();
  for(int x=0;x<3;x++)set(l,p.east(x),STOCKYARD_APRON.get());set(l,foot,PLANT_FRAME.get());set(l,toe.below(),PLANT_FRAME.get());
  face(l,low,AGGREGATE_STACKER.get(),WEST);face(l,toe,TOE_RECLAIMER.get(),EAST);
  set(l,out,Blocks.BARREL);set(l,stop,Blocks.REDSTONE_BLOCK);set(l,b0,Blocks.BARREL);bin(l,b0).setItem(0,new ItemStack(Items.GRAVEL,48));
  var generator=low.north(2);l.setBlockAndUpdate(generator,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,SOUTH).setValue(SteamGeneratorBlock.CHARGE,2));set(l,low.north(),POWER_CABLE.get());
  var g=VoxelPlant.refresh(l,low);var initial=Stockyard.layout(g);
  t.assertTrue(g.formed()&&initial.feed()!=null&&initial.toes().size()==1&&initial.cap().size()==3,"a low three-apron bed, with the reclaimer touching its own toe");
  t.assertValueEqual(capacity(initial),12,"without walls the material forms a low free toe");
  var target=new Stockyard.Shape[1];var pick=new BlockPos[1];var pulled=new int[1];var mat=Stockyard.Grain.GRAVEL;
  t.startSequence().thenWaitUntil(()->t.assertValueEqual(ground(l,initial),12,"twelve actual units settle on the narrow bed")).thenExecuteAfter(45,()->{
   t.assertTrue(bin(l,b0).countItem(Items.GRAVEL)==36&&bin(l,out).isEmpty(),"a filled yard leaves the rest in the true feed chest");
   t.assertValueEqual(8000-EnergyBuffer.storedJ(l,generator,l.getBlockState(generator)),12*Stockyard.FEED_J,"a stalled hopper and held toe neither pay nor consume another grain");
   // Erect two wings, a retaining course and a raised chute without moving the stock by inventory.
   var unused=bin(l,b0).removeItem(0,64);set(l,low,STOCKYARD_REVETMENT.get());set(l,high,AGGREGATE_STACKER.get());face(l,high,AGGREGATE_STACKER.get(),WEST);
   for(int z=-1;z<=1;z++)for(int x=0;x<3;x++)set(l,p.offset(x,0,z),STOCKYARD_APRON.get());set(l,p.offset(1,0,2),STOCKYARD_APRON.get());
   for(int x=0;x<3;x++){set(l,p.offset(x,0,-2),PLANT_FRAME.get());set(l,p.offset(x,1,-2),STOCKYARD_REVETMENT.get());set(l,p.offset(x,2,-2),STOCKYARD_REVETMENT.get());}
   set(l,high.north(),POWER_CABLE.get());set(l,b1,Blocks.BARREL);bin(l,b1).setItem(0,unused);
   var grown=VoxelPlant.refresh(l,high);target[0]=Stockyard.layout(grown);
   t.assertTrue(grown.formed()&&target[0].cap().size()==10&&capacity(target[0])>3*capacity(initial)&&ground(l,target[0])==12,"irregular actual floors and stacked walls expand capacity; twelve real grains stay in place");
   // An unrelated block hanging directly over the loading point does not get replaced.
   set(l,p.above(2),Blocks.AMETHYST_BLOCK);
  }).thenExecuteAfter(55,()->{
   t.assertTrue(bin(l,b1).countItem(Items.GRAVEL)==36&&l.getBlockState(p.above(2)).is(Blocks.AMETHYST_BLOCK),"roof over the chute stops intake without spending or overwriting it");set(l,p.above(2),Blocks.AIR);
  }).thenWaitUntil(()->t.assertTrue(ground(l,target[0])==48&&bin(l,b1).isEmpty(),"the raised retained yard takes the full remaining load")).thenExecute(()->{
   t.assertValueEqual(8000-EnergyBuffer.storedJ(l,generator,l.getBlockState(generator)),48*Stockyard.FEED_J,"the physical conserved load was charged once");
   bin(l,b1).setItem(0,new ItemStack(Items.SAND));set(l,stop,Blocks.AIR);
  }).thenWaitUntil(()->t.assertTrue(bin(l,out).countItem(Items.GRAVEL)>=4,"toe returns actual gravel from its own reachable side")).thenExecute(()->{
   set(l,stop,Blocks.REDSTONE_BLOCK);pulled[0]=bin(l,out).countItem(Items.GRAVEL);
   t.assertValueEqual(ground(l,target[0])+pulled[0],48,"ground plus actual discharge is conserved");
   t.assertTrue(bin(l,b1).countItem(Items.SAND)==1,"a different material cannot pass through a loaded gravel chute");
   for(var b:target[0].cap().keySet())if(Stockyard.column(l,b).units()>0){pick[0]=b;break;}
   var pos=pick[0];t.assertTrue(pos!=null,"there is material left on the bed");
   int n=Stockyard.column(l,pos).units();var at=pos.above(1+(n-1)/16);int top=(n-1)%16+1;var state=l.getBlockState(at);
   var drops=Block.getDrops(state,l,at,null,null,ItemStack.EMPTY);t.assertValueEqual(drops.stream().filter(i->i.is(Items.GRAVEL)).mapToInt(ItemStack::getCount).sum(),top,"physical shovel harvest yields the exact held amount, not a machine shell");
   l.destroyBlock(at,true);t.assertValueEqual(ground(l,target[0])+top+pulled[0],48,"dug pile disappears from the machine on the same tick");
   t.assertValueEqual(8000-EnergyBuffer.storedJ(l,generator,l.getBlockState(generator)),48*Stockyard.FEED_J+pulled[0]*Stockyard.TAKE_J,"actual stacked and reclaimed flows have independent receipts");
   System.out.println("VEIL_STOCKYARD: three bare apron cells held 12 then stopped; raised irregular ten-cell bed rated "+capacity(target[0])+" with retaining walls retained old stock and handled 48 live gravel. "+pulled[0]+" reclaimed at a real toe, "+top+" harvested directly, rest physically on the apron. No overwritten roof, free grains or mixed goods.");
  }).thenSucceed();
 }
}
