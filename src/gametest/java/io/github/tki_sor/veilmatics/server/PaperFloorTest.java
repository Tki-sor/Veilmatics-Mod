package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.ReedTerraceTest.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;import net.minecraft.resources.*;import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.gametest.framework.*;import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;import net.minecraft.world.item.*;import net.minecraft.world.level.*;import net.minecraft.world.level.block.*;import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class PaperFloorTest{
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","paper_wire_blueprint");
    @SubscribeEvent public static void funcs(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,PaperFloorTest::works));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),1800,0,true,Rotation.NONE,false,1,1,true,2)));}
    static int count(ServerLevel l,BlockPos p,Item i){return ((Container)l.getBlockEntity(p)).countItem(i);}
    static void works(GameTestHelper t){
        var l=t.getLevel();var p=t.absolutePos(new BlockPos(7,7,7));var paper=p.east();var clay=paper.east();var wire=paper.below();var form=clay.below();var press=paper.above();
        var raw=p.west();var water=p.north();var belt=wire.north();var bin=belt.north();var earth=form.east();var bench=p.west(3);var chunks=new ArrayList<ChunkPos>();
        for(int x=(p.getX()-6)>>4;x<=(p.getX()+6)>>4;x++)for(int z=(p.getZ()-5)>>4;z<=(p.getZ()+8)>>4;z++){if(l.setChunkForced(x,z,true))chunks.add(new ChunkPos(x,z));l.getChunk(x,z);}
        t.setTime(16000);face(l,p,CLAY_WASHER.get(),EAST);bl(l,paper,FORMING_WIRE.get());bl(l,clay,SETTLING_BED.get());
        face(l,wire,FILTER_PLATEN.get(),NORTH);face(l,form,FILTER_PLATEN.get(),EAST);face(l,press,COUCH_ROLL.get(),EAST);
        bl(l,press.above(),Blocks.STONE_BRICKS);bl(l,raw,Blocks.BARREL);src(l,water,SOUTH);
        put(l,belt,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,NORTH));bl(l,bin,Blocks.BARREL);bl(l,earth,Blocks.BARREL);bl(l,bench,BLUEPRINT_BENCH.get());
        var chest=(Container)l.getBlockEntity(raw);chest.setItem(0,new ItemStack(Items.SUGAR_CANE));chest.setItem(1,new ItemStack(Items.BAMBOO,2));chest.setItem(2,new ItemStack(Items.MUD));
        for(int k=1;k<=3;k++)put(l,p.south(k),SHAFT.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS,Direction.Axis.Z));shaft(l,p.south(3),SOUTH);
        t.assertValueEqual(fund(l,water,NORTH,250),250,"a finite 250 mB goes into two sheets of different fibre");VoxelPlant.refresh(l,p);
        t.startSequence().thenWaitUntil(()->{
            t.assertTrue(ClayWorksTest.stage(l,paper)==2&&count(l,earth,Items.CLAY)==1,"the two unlike branches form real products from one wet mill");
        }).thenExecuteAfter(100,()->{
            t.assertTrue(count(l,bin,Items.PAPER)==0&&AqueductCell.at(l,water).stored()==125&&count(l,raw,Items.BAMBOO)==2,"indoor wet sheet with a perpendicular feed won't be pressed");
            t.assertTrue(FORMING_WIRE.get().planState(l.getBlockState(paper)).getValue(ClayWorks.STAGE)==0,"a copied wire can't clone pulp");
            face(l,press,COUCH_ROLL.get(),NORTH);VoxelPlant.refresh(l,p);
            t.assertTrue(ClayWashFloor.survey(ProcessBuffer.get(l,p,false),VoxelPlant.read(l,p)).lines().stream().anyMatch(q->q.paper()&&q.rolled()),"realigned press couples across the paper outlet");
        }).thenWaitUntil(()->{
            t.assertTrue(count(l,bin,Items.PAPER)==2,"real paper warehouse: sheets="+count(l,bin,Items.PAPER)+" stage="+ClayWorksTest.stage(l,paper)+" unspentWater="+AqueductCell.at(l,water).stored()+" rawBamboo="+count(l,raw,Items.BAMBOO));
        }).thenExecute(()->{
            t.assertTrue(chest.isEmpty()&&AqueductCell.at(l,water).stored()==0,"one cane and two bamboo formed two sheets; wet mud did not join their bill");
            var owner=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"paperwright"));owner.setPos(Vec3.atBottomCenterOf(p.north().above()));WorkshopReach.update(owner.getAttribute(Attributes.BLOCK_INTERACTION_RANGE),true);
            t.assertFalse(owner.hasInfiniteMaterials(),"no free paper or blueprint");
            // Capture the actual mill's finished two-block shipping end. The
            // delivered stack, not an inserted test sheet, pays for its master.
            var drawing=ModuleDrawing.capture(owner,belt,bin);var page=new ModuleArchive.Page("Paper outlet",ModuleShelf.Binding.DEFAULT,drawing);
            var archive=ModuleArchive.shelf(owner);t.assertTrue(archive.replace(1,page),"save the physical shipment end to a real plan slot");
            owner.setPos(Vec3.atBottomCenterOf(bench.south()));var desk=(BlueprintEntity)l.getBlockEntity(bench);desk.install(owner);var from=(Container)l.getBlockEntity(bin);int idx=-1;
            for(int i=0;i<from.getContainerSize();i++)if(from.getItem(i).is(Items.PAPER)){idx=i;break;}
            t.assertTrue(idx>=0,"paid stock");owner.getInventory().setItem(9,from.removeItem(idx,1));var menu=BlueprintMenu.snapshot(3,owner,desk);owner.containerMenu=menu;
            t.assertTrue(menu.editor()&&menu.stillValid(owner)&&menu.clickMenuButton(owner,1)&&desk.page()!=null&&desk.page().drawing().parts.size()==2,"one real sheet posted a two-piece build plan");
            t.assertTrue(owner.getInventory().countItem(Items.PAPER)==0&&count(l,bin,Items.PAPER)==1&&count(l,earth,Items.CLAY)==1,"one unused stock sheet and one actual clay block remain");
            for(var c:chunks)l.setChunkForced(c.x(),c.z(),false);System.out.println("PAPER_FLOOR_PASS cane=1 bamboo=2 mud=1 water=250mB washedClay=1 sheets=2 paidMaster=1 sparePaper=1 drawingCells=2 misalignedIndoorOutput=0");t.succeed();
        });
    }
}
