package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.ReedTerraceTest.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.*;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class MaricultureTest {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","kelp_longline");
    @SubscribeEvent public static void funcs(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,MaricultureTest::works));}
    @SubscribeEvent public static void tests(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Level.OVERWORLD,Identifier.fromNamespaceAndPath("veilmatics","workshop_test"),2200,0,true,Rotation.NONE,false,1,1,true,2)));}
    record Site(BlockPos winch,BlockPos a,BlockPos deep,BlockPos corner,BlockPos feed,BlockPos box){}
    static int age(ServerLevel l,BlockPos p){return l.getBlockState(p).getValue(KelpFarm.GROWTH);}
    static int stock(ServerLevel l,BlockPos p,Item item){return ((Container)l.getBlockEntity(p)).countItem(item);}
    static Site build(ServerLevel l,BlockPos p,boolean sea){
        var reg=l.registryAccess().lookupOrThrow(Registries.BIOME);
        FillBiomeCommand.fill(l,p.offset(-4,-5,-3),p.offset(6,3,4),reg.getOrThrow(sea?Biomes.OCEAN:Biomes.PLAINS));
        // A finite, open pool. Its source blocks are habitat, not an unlimited
        // industrial water outlet. Inland growth still has to pay the aqueduct.
        for(int x=0;x<=5;x++)for(int z=-1;z<=3;z++){
            bl(l,p.offset(x,-4,z),Blocks.STONE);for(int y=-3;y<0;y++)bl(l,p.offset(x,y,z),Blocks.WATER);
            int sky=Math.max(3,l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,p.getX()+x,p.getZ()+z)-p.getY()+1);
            for(int y=0;y<=sky;y++)bl(l,p.offset(x,y,z),Blocks.AIR);}
        face(l,p,KELP_CAPSTAN.get(),EAST);
        for(BlockPos q:new BlockPos[]{p.east(),p.east(2),p.east(2).south(),p.east(2).south(2),p.east(3).south(2)})bl(l,q,CULTURE_FLOAT.get());
        var a=p.east().below();var deep=a.below().getY()>=l.getMinY()?a.below():a;var turn=p.east(3).south(2).below();var cells=new LinkedHashSet<>(List.of(a,deep,turn));var seed=new ItemStack(Items.KELP,cells.size());
        for(var q:cells){put(l,q,KELP_DROPPER.get().defaultBlockState().setValue(KelpFarm.WET,true));
            if(!KelpFarm.Line.seed(l,q,seed,false))throw new IllegalStateException("failed to plant "+q+" world="+l.getBlockState(q)+" loaded="+PowerCableBlock.loaded(l,q)+" seed="+seed+" sea="+l.getSeaLevel()+" bottom="+l.getMinY()+" actualFluid="+l.getFluidState(q));}
        if(!seed.isEmpty())throw new IllegalStateException("roots not spent");
        var mouth=p.east(2).north();var feed=mouth.north();if(!sea){face(l,mouth,MARICULTURE_INLET.get(),NORTH);src(l,feed,SOUTH);}
        var belt=p.west();var box=belt.west();put(l,belt,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,WEST));bl(l,box,Blocks.BARREL);
        VoxelPlant.refresh(l,p);return new Site(p,a,deep,turn,feed,box);
    }
    static void attachWheel(ServerLevel l,BlockPos p){
        for(int k=1;k<=3;k++)put(l,p.south(k),SHAFT.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS,Direction.Axis.Z));
        shaft(l,p.south(3),SOUTH);
    }
    static void works(GameTestHelper t){
        var l=t.getLevel();var origin=t.absolutePos(new BlockPos(7,5,7));var p=new BlockPos(origin.getX(),l.getSeaLevel(),origin.getZ());var inland=new BlockPos(p.getX()+18,Math.max(l.getMinY()+7,p.getY()),p.getZ());
        var chunks=new ArrayList<ChunkPos>();for(int x=(p.getX()-6)>>4;x<=(inland.getX()+8)>>4;x++)for(int z=(p.getZ()-6)>>4;z<=(p.getZ()+8)>>4;z++){if(l.setChunkForced(x,z,true))chunks.add(new ChunkPos(x,z));l.getChunk(x,z);}
        t.setTime(6000);var shore=build(l,p,true);var tank=build(l,inland,false);
        bl(l,inland.east().above(),Blocks.STONE);var motor=(KelpYard)l.getBlockEntity(inland);
        t.assertTrue(VoxelPlant.read(l,p).formed()&&VoxelPlant.read(l,inland).formed()&&l.getBlockState(p.east().south()).isAir(),"formed, turned raft preserves the open inlet and hanging shape");
        t.assertTrue(DistillationBody.marine(l,shore.deep.west())&&!DistillationBody.marine(l,tank.deep.west()),"ocean/pool use the production site's actual world biome");
        t.assertValueEqual(fund(l,tank.feed,NORTH,750),750,"real inland flushing water");
        t.startSequence().thenExecuteAfter(35,()->{
            var snap=VoxelPlant.read(l,p);var yard=(KelpYard)l.getBlockEntity(p);
            System.out.println("LONG_LINE_START phase="+snap.phase()+" cells="+snap.parts().size()+" sky="+SkyExposure.above(l,p.east())+" light="+!l.isDarkOutside()+" natural="+DistillationBody.marine(l,shore.a.west())+" ripe="+age(l,shore.a)+","+age(l,shore.corner)+" "+yard.status(l,snap,p).getString());
        }).thenWaitUntil(()->{
            t.assertTrue(age(l,shore.deep)==3&&age(l,shore.corner)==3&&age(l,shore.a)==3,"rooted strings mature in real ocean water: ages="+age(l,shore.a)+"/"+age(l,shore.corner)+" readout="+((KelpYard)l.getBlockEntity(p)).status(l,VoxelPlant.read(l,p),p).getString());
        }).thenExecute(()->{
            t.assertTrue(age(l,tank.corner)==1&&motor.water()==0&&AqueductCell.at(l,tank.feed).stored()==750,"no inland water debt or growth without a live drive");
            t.assertTrue(age(l,shore.a)==3,"an unpowered winch leaves mature fronds in the water");
            attachWheel(l,p);attachWheel(l,inland);
        }).thenWaitUntil(()->{
            t.assertTrue(age(l,tank.corner)>1||stock(l,tank.box,Items.KELP)>=2,"only the exposed tan pool bay starts");
        }).thenExecute(()->{
            t.assertTrue(age(l,tank.a)==1&&age(l,tank.deep)==1,"a covered float blocks both hanging ropes; it does not shade its neighbor");
            bl(l,inland.east().above(),Blocks.AIR);
        }).thenWaitUntil(()->{
            t.assertTrue(stock(l,tank.box,Items.KELP)==6,"six harvested fronds reach the inland receiving barrel: count="+stock(l,tank.box,Items.KELP)+" ages="+age(l,tank.a)+"/"+age(l,tank.deep)+"/"+age(l,tank.corner)+" used="+motor.water()+" still="+AqueductCell.at(l,tank.feed).stored()+" spool="+motor.spool());
        }).thenExecute(()->{
            t.assertValueEqual(motor.water(),750L,"six inland growth changes spend exactly 125mB each; no parallel water farm");
            t.assertValueEqual(AqueductCell.at(l,tank.feed).stored(),0,"inlet empty after the run");
            t.assertTrue(age(l,tank.a)==1&&age(l,tank.deep)==1&&age(l,tank.corner)==1,"three real planted ropes remain after cutting");
            t.assertValueEqual(KELP_DROPPER.get().planState(l.getBlockState(tank.a)).getValue(KelpFarm.GROWTH),0,"drawing will not clone roots");
        }).thenWaitUntil(()->{
            t.assertTrue(stock(l,shore.box,Items.KELP)>=4,"marine harvest delivered through a real flat belt");
        }).thenExecute(()->{
            bl(l,p.above(),Blocks.REDSTONE_BLOCK);t.assertValueEqual(motor.water(),750L,"dry farm does not keep ticking up its intake");
            for(var chunk:chunks)l.setChunkForced(chunk.x(),chunk.z(),false);
            System.out.println("KELP_LONG_LINE_PASS seaRoots="+(shore.deep.equals(shore.a)?2:3)+" inlandRoots=3 bentRafts=2 dropDepths=1,2 seaIrrigation=0 inlandWater=750mB inlandKelp=6 marineKelp="+stock(l,shore.box,Items.KELP));t.succeed();
        });
    }
}
