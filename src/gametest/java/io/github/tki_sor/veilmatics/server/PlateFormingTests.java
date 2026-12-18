package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid="veilmatics")
public final class PlateFormingTests {
    static final Identifier ID=Identifier.fromNamespaceAndPath("veilmatics","plate_bending_span");
    @SubscribeEvent static void fn(RegisterEvent e){e.register(Registries.TEST_FUNCTION,r->r.register(ID,PlateFormingTests::run));}
    @SubscribeEvent static void test(RegisterGameTestsEvent e){e.registerTest(ID,new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION,ID),new TestData<>(e.registerEnvironment(ID),Identifier.fromNamespaceAndPath("veilmatics","press_test"),750,0,true)));}
    record Yard(BlockPos base,int width,int span,Container in,Container out,Container coal,Container water){
        BlockPos c(){return base.west();}BlockPos end(){return base.offset(width,1,span);}
        PlateBender mill(ServerLevel l){return (PlateBender)l.getBlockEntity(c());}
        void setStock(int n){in.setItem(0,new ItemStack(STEEL_PLATE.get(),n));in.setChanged();}
    }
    static Yard install(ServerLevel l,BlockPos p,int width,int span){
        BendingMillPlan.sample(width,span).forEach((d,s)->l.setBlockAndUpdate(p.offset(d),s));var c=p.west();
        var feed=EnginePumpTest.bin(l,c.above(2));var out=EnginePumpTest.bin(l,c.above(2).south(2*span));
        var boiler=c.west();l.setBlockAndUpdate(boiler,STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,EAST));
        var coal=EnginePumpTest.bin(l,boiler.above());var water=EnginePumpTest.bin(l,boiler.west());
        coal.setItem(0,new ItemStack(Items.COAL));coal.setChanged();water.setItem(0,new ItemStack(Items.WATER_BUCKET));water.setChanged();
        VoxelPlant.refresh(l,c);return new Yard(p,width,span,feed,out,coal,water);
    }
    static void run(GameTestHelper t){
        var l=t.getLevel();var s=t.absolutePos(new BlockPos(2,4,3)).above(8);var b=s.south(10);var pins=new ArrayList<ChunkPos>();
        for(int x=(s.getX()-4)>>4;x<=(s.getX()+6)>>4;x++)for(int z=(s.getZ()-1)>>4;z<=(b.getZ()+6)>>4;z++){if(l.setChunkForced(x,z,true))pins.add(new ChunkPos(x,z));l.getChunk(x,z);}
        var yards=new Yard[2];
        t.startSequence().thenWaitUntil(()->t.assertTrue(MechanicalPressBlock.active(l,s)&&MechanicalPressBlock.active(l,b),"loaded rolls and physical inventories"))
        .thenExecute(()->{
            var a=yards[0]=install(l,s,1,1);var z=yards[1]=install(l,b,3,2);
            var sa=VoxelPlant.read(l,a.c());var sz=VoxelPlant.read(l,z.c());
            var da=PlateRollGeometry.read(sa).die();var dz=PlateRollGeometry.read(sz).die();
            t.assertTrue(sa.formed()&&da!=null&&da.width()==1&&da.sleeve(),"narrow contact patch and short spans close a sleeve");
            t.assertTrue(sz.formed()&&dz!=null&&dz.width()==3&&!dz.sleeve()&&sz.bounds().x()==5&&sz.bounds().z()==5&&sz.parts().size()<35,"open five-wide frame makes a broad panel across three physical lanes");
            // One unequal screw and one blocked runout: neither mill may debit a source.
            l.setBlockAndUpdate(z.end(),l.getBlockState(z.end()).setValue(PlateRollBlock.Screw.BITE,2));VoxelPlant.refresh(l,z.c());
            for(int i=0;i<a.out.getContainerSize();i++)a.out.setItem(i,new ItemStack(Items.COBBLESTONE,64));
            a.out.setChanged();a.setStock(1);z.setStock(3);
        }).thenIdle(35).thenExecute(()->{
            var a=yards[0];var z=yards[1];
            t.assertTrue(a.mill(l).work()==0&&z.mill(l).work()==0&&a.coal.countItem(Items.COAL)==1&&z.coal.countItem(Items.COAL)==1,"blocked output or mismatched pressure consumes no electricity or metal");
            l.setBlockAndUpdate(z.end(),l.getBlockState(z.end()).setValue(PlateRollBlock.Screw.BITE,1));VoxelPlant.refresh(l,z.c());
            a.out.clearContent();a.out.setChanged();
        }).thenWaitUntil(()->{
            t.assertValueEqual(yards[0].out.countItem(ROLLED_STEEL_SLEEVE.get()),1,"close the real sheet");
            t.assertValueEqual(yards[1].out.countItem(CURVED_STEEL_PANEL.get()),3,"form all three steel sheets in the widened mill");
        }).thenExecute(()->{
            var a=yards[0];var z=yards[1];
            t.assertTrue(a.mill(l).work()==1600&&z.mill(l).work()==3600&&a.in.isEmpty()&&z.in.isEmpty()&&a.coal.isEmpty()&&z.coal.isEmpty()&&a.water.countItem(Items.BUCKET)==1&&z.water.countItem(Items.BUCKET)==1,"real power bills and no minted plate");
            for(var end:List.of(z.end(),b.west().south(2).above()))l.setBlockAndUpdate(end,l.getBlockState(end).setValue(PlateRollBlock.Screw.BITE,3));
            t.assertTrue(PlateRollGeometry.read(VoxelPlant.refresh(l,z.c())).die().sleeve(),"both screwdowns change the usable radius on the same unchanged support span");
            z.setStock(1);
        }).thenWaitUntil(()->t.assertValueEqual(yards[1].out.countItem(ROLLED_STEEL_SLEEVE.get()),1,"same actual wide frame changes output without a GUI recipe mode"))
        .thenExecute(()->{
            var z=yards[1];t.assertTrue(z.mill(l).work()==5200&&z.mill(l).count()==4,"all four real plates in the big mill paid individually");
            System.out.println("BENDING_SPAN_PASS one-wide compact mill: steel -> 1 sleeve / 1600 J; five-wide footprint: three overlapping lanes -> 3 curved panels / 3600 J; deeper screw settings on same frame -> 1 sleeve / 1600 J; full crate or unequal screws = zero debit.");
            for(var p:pins)l.setChunkForced(p.x(),p.z(),false);
        }).thenSucceed();
    }
}
