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
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid=Veilmatics.MOD_ID)
public final class TurnTableTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","work_the_indexing_table");
    @SubscribeEvent public static void register(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,TurnTableTest::run));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID), new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),950,0,true)));}
    static void put(ServerLevel l,BlockPos p,Block b){TraverseGameTests.put(l,p,b);}
    static void run(GameTestHelper t){
        var l=t.getLevel();var b=t.absolutePos(new BlockPos(6,2,5));var c=b.below();var tool=c.north();var power=c.west(2);
        put(l,c,PRECISION_WORKS.get());put(l,b,ROTARY_FIXTURE.get());put(l,tool,PROFILE_SPINDLE.get());
        put(l,b.west(),INDEX_BEARING.get());put(l,b.east(),INDEX_BEARING.get());put(l,b.east(2),INDEX_BEARING.get());
        var supplies=TraverseGameTests.box(l,b.south());var delivery=TraverseGameTests.box(l,tool.north());
        SpindleTurnoutTest.fill(supplies,new ItemStack(STEEL_PLATE.get(),2),new ItemStack(SHAFT_ITEM.get(),2),new ItemStack(PRECISION_BEARING.get()));
        l.setBlockAndUpdate(power,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST).setValue(SteamGeneratorBlock.CHARGE,7));
        TraverseGameTests.wire(l,c.west());
        var shell=VoxelPlant.refresh(l,c);var ring=TurnWork.Ring.fit(shell,b);
        t.assertTrue(shell.formed()&&ring!=null&&ring.rx()==1&&ring.rz()==0&&!ring.fits(FormedBoring.EMITTER),"A longer unsupported overhang does not grant extra reach or four-jaw tooling");
        MachiningOrder.mount(ProcessBuffer.get(l,c,false),new KitDocketItem.Bill(List.of(new KitOrder(ENGINE_CRANK_THROW_ITEM.get(),1))),false);
        var obstacle=b.east().above().south();int[] stage={0},energyAt={0},angles={0};long[] tick={0};
        t.succeedWhen(()->{
            var body=ProcessBuffer.get(l,b,false);var moving=body.turn;int cost=28000-EnergyBuffer.storedJ(l,power,l.getBlockState(power));
            if(moving!=null)angles[0]|=1<<moving.step;
            if(stage[0]==0&&body.joules()==6000&&moving!=null){
                put(l,obstacle,Blocks.STONE);energyAt[0]=cost;tick[0]=l.getGameTime();stage[0]=1;
            }else if(stage[0]==1&&l.getGameTime()-tick[0]>30){
                t.assertTrue(cost==energyAt[0]&&body.joules()==6000&&moving.step==0&&delivery.isEmpty()&&supplies.countItem(STEEL_PLATE.get())==2,"Swept corners cannot pass through a solid block or consume stock while blocked");
                var saved=body.saveWithFullMetadata(l.registryAccess());var copy=(ProcessBuffer)BlockEntity.loadStatic(b,l.getBlockState(b),saved,l.registryAccess());
                t.assertTrue(copy!=null&&copy.turn!=null&&copy.joules()==6000&&copy.turn.fits(ring),"The real arm reach and charged cut survive disk serialization");
                put(l,obstacle,Blocks.AIR);stage[0]=2;
            }else if(stage[0]==2&&delivery.countItem(ENGINE_CRANK_THROW_ITEM.get())==1){
                int expect=TurnWork.THROW_WORK+8*ring.tariff();
                t.assertTrue(cost==expect&&angles[0]==255&&moving.step==0&&supplies.isEmpty()&&ProcessBuffer.get(l,c,false).machiningOrder.complete(),"Discharge must wait until the eighth real index returns home, with the correct bill and no duplicate");
                put(l,b.west(2),INDEX_BEARING.get());put(l,b.south(),INDEX_BEARING.get());put(l,b.north(),INDEX_BEARING.get());
                var wider=TurnWork.Ring.fit(VoxelPlant.refresh(l,c),b);t.assertTrue(wider!=null&&wider.rx()==2&&wider.rz()==1&&wider.tariff()==360,"The same seat grows to an asymmetric five-by-three four-jaw carrier with a real inertia tariff");
                System.out.println("TURN_TABLE_PASS asymmetric_foundations=3 radius=1 crank_throws=1 true_indices=8 clearance_stop_extra_J=0 resume=true work_J=12000 servo_J="+(cost-12000)+" total_J="+cost+" expanded_x=2 expanded_z=1");return;
            }
            t.assertTrue(false,"Waiting for index table stage="+stage[0]+" paid="+body.joules()+" draw="+cost+" pose="+(moving==null?"-":moving.step)+" obstruction="+(moving==null?"-":moving.blocked()));
        });
    }
}
