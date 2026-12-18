package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import static net.minecraft.world.InteractionHand.MAIN_HAND;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.*;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class IndexEngravingTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","machine_the_resonant_emitter");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,IndexEngravingTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID), new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1400,0,true)));}
    static void put(ServerLevel l,BlockPos p,Block b){TraverseGameTests.put(l,p,b);}
    static void run(GameTestHelper t){
        var l=t.getLevel();var b=t.absolutePos(new BlockPos(4,2,4));var c=b.below();var power=c.west(2);var tool=c.north();
        put(l,c,PRECISION_WORKS.get());put(l,b,ROTARY_FIXTURE.get());put(l,tool,PROFILE_SPINDLE.get());
        put(l,b.west(),INDEX_BEARING.get());put(l,b.east(),INDEX_BEARING.get());put(l,c.south(),MACHINING_PORT.get());
        var raw=TraverseGameTests.box(l,c.south().east());var sent=TraverseGameTests.box(l,tool.north());
        SpindleTurnoutTest.fill(raw,new ItemStack(MOON_STEEL.get(),2),new ItemStack(PLANT_FRAME_ITEM.get()),new ItemStack(MOTOR_COIL.get()),new ItemStack(MOON_LENS_ITEM.get()));
        l.setBlockAndUpdate(power,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        TraverseGameTests.wire(l,c.west());VoxelPlant.refresh(l,c);
        MachiningOrder.mount(ProcessBuffer.get(l,c,false),new KitDocketItem.Bill(List.of(new KitOrder(RESONANT_EMITTER_ITEM.get(),1))),false);
        var hall=c.east(5);var bench=hall.offset(LunariumLayouts.ENGRAVE_LOWER);var missing=bench.east();
        for(var e:LunariumLayouts.engraving(false).entrySet()){
            var at=hall.offset(e.getKey());if(!at.equals(missing))l.setBlockAndUpdate(at,e.getValue());
            if(e.getValue().is(LUNAR_APERTURE.get()))for(int y=1;y<=7;y++)put(l,at.above(y),Blocks.AIR);
        }
        var feed=TraverseGameTests.box(l,bench.north());var chips=TraverseGameTests.box(l,bench.south());
        SpindleTurnoutTest.fill(feed,new ItemStack(MOON_STEEL.get()),new ItemStack(ETCHED_CRYSTAL.get()));
        t.assertTrue(!VoxelPlant.refresh(l,hall).formed(),"Optical bench genuinely lacks its opposing emitter");
        var player=t.makeMockPlayer(GameType.SURVIVAL);var oldTime=l.getOverworldClockTime();t.setTime(15000);
        int[] stage={0},angles={0},faces={0};long start=l.getGameTime();
        t.succeedWhen(()->{
            var bed=ProcessBuffer.get(l,b,false);var turn=bed.turn;int spent=28000-EnergyBuffer.storedJ(l,power,l.getBlockState(power));
            if(turn!=null){angles[0]|=1<<turn.step;if(bed.joules()>0&&bed.joules()%5000!=0)faces[0]|=1<<turn.step;}
            if(stage[0]==0&&l.getGameTime()-start>=35){
                t.assertTrue(spent==0&&sent.isEmpty()&&raw.countItem(MOON_STEEL.get())==2,"Two-jaw table cannot charge the four-sided optical job");
                for(var d:List.of(EAST,WEST))put(l,b.relative(d,2),INDEX_BEARING.get());
                put(l,b.north(),INDEX_BEARING.get());put(l,b.south(),INDEX_BEARING.get());var ring=TurnWork.Ring.fit(VoxelPlant.refresh(l,c),b);
                t.assertTrue(ring!=null&&ring.rx()==2&&ring.rz()==1&&ring.fits(FormedBoring.EMITTER),"Same centre, unequal supported axes");stage[0]=1;
            }else if(stage[0]==1&&sent.countItem(RESONANT_EMITTER_ITEM.get())==1){
                t.assertTrue(raw.isEmpty()&&spent==22880&&turn.step==0&&angles[0]==255&&faces[0]==0x55,"Four faces, eight detents and exactly one emitter; draw="+spent+" indices="+angles[0]+" faces="+faces[0]);
                int slot=0;while(slot<sent.getContainerSize()&&!sent.getItem(slot).is(RESONANT_EMITTER_ITEM.get()))slot++;
                var piece=sent.removeItem(slot,1);sent.setChanged();player.setItemInHand(MAIN_HAND,piece);player.setPos(Vec3.atBottomCenterOf(missing.east(2)));
                var click=new BlockHitResult(Vec3.atCenterOf(bench).add(.5,0,0),EAST,bench,false);
                var answer=((BlockItem)piece.getItem()).place(new BlockPlaceContext(player,MAIN_HAND,piece,click));
                t.assertTrue(answer.consumesAction()&&piece.isEmpty()&&l.getBlockState(missing).is(RESONANT_EMITTER.get())&&l.getBlockState(missing).getValue(ResonantEtchBlock.FACING)==WEST&&VoxelPlant.refresh(l,hall).formed(),"The actual output item was used to close the optical rig");stage[0]=2;
            }else if(stage[0]==2&&chips.countItem(ARCANE_CHIP.get())==1){
                t.assertTrue(sent.isEmpty()&&feed.isEmpty()&&spent==22880,"The installed unit etched one real crystal under naturally collected moonlight");
                t.setTime(oldTime);System.out.println("INDEX_OPTIC_PASS same_rotary_bed=true two_jaw_extra_J=0 X_radius=2 Z_radius=1 sweep_detents=8 cutting_faces=4 mill_J=20000 rotation_J=2880 installed_produced_emitter=1 real_arcane_chips=1");return;
            }
            t.assertTrue(false,"Optics stage "+stage[0]+" cut="+bed.joules()+" use="+spent+" step="+(turn==null?"-":turn.step)+" blocked="+(turn==null?"-":turn.blocked())+" tap="+faces[0]+" output="+sent.countItem(RESONANT_EMITTER_ITEM.get()));
        });
    }
}
