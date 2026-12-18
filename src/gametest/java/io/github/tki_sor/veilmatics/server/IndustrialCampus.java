package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static net.minecraft.core.Direction.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelData;

/// One physical factory rather than three test dimensions. Ingots leaving the blast furnace
/// fork between a flywheel and the rolling room. Real steel splits again to the hob or to
/// the rotary assembly room; copper from that same rolling stand reaches the one wet hall.
public final class IndustrialCampus {
    private IndustrialCampus(){}
    public record Districts(ServerLevel level,BlockPos root,OreYardFlightLine.Line ore,
                            SteamMetalworksYardTest.Yard metal,PrecisionFactoryYard fine,BlockPos ironFork,BlockPos steelFork) {
        public void start(){
            var l=level;var w=metal.generator(); SteamTrainProductionTest.feed(w.coal(),Items.COAL,24);
            for(int i=0;i<16;i++)w.water().setItem(i,new ItemStack(Items.WATER_BUCKET));w.water().setChanged();
            var stock=CopperStripLineTest.bin(l,metal.metals().source());stock.setItem(1,new ItemStack(Items.COPPER_INGOT,8));stock.setChanged();
            fine.stockAutonomousRoute(l,false);
            ore.sendIron(16);
        }
    }
    private static void require(boolean x,String m){if(!x)throw new IllegalStateException(m);}
    private static void set(ServerLevel l,BlockPos p,BlockState s){
        var q=l.getBlockState(p);require(q.isAir()||q.equals(s),"occupied conveyor right of way at "+p+" : "+q+" versus "+s);
        if(!q.equals(s))l.setBlockAndUpdate(p,s);
    }
    private static void belt(ServerLevel l,BlockPos p,Direction d,boolean rising){
        if(l.isEmptyBlock(p.below()))l.setBlockAndUpdate(p.below(),SERVICE_DECK.get().defaultBlockState());
        set(l,p,BELT.get().defaultBlockState().setValue(TransportBlock.FACING,d).setValue(TransportBlock.SLOPE,rising?TransportBlock.Slope.UP:TransportBlock.Slope.FLAT));
    }
    private static void belt(ServerLevel l,BlockPos p,Direction d){belt(l,p,d,false);}
    private static void barrel(ServerLevel l,BlockPos p){set(l,p,Blocks.BARREL.defaultBlockState());}
    private static void hopper(ServerLevel l,BlockPos p,Direction d){set(l,p,Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING,d));}
    private static void split(ServerLevel l,BlockPos p,Direction d,int exits){
        if(l.isEmptyBlock(p.below()))l.setBlockAndUpdate(p.below(),SERVICE_DECK.get().defaultBlockState());
        set(l,p,SPLITTER.get().defaultBlockState().setValue(TransportBlock.FACING,d));
        require(((TransportBlockEntity)l.getBlockEntity(p)).indexOutlets(l,exits),"cannot set real splitter at "+p);
    }
    private static void catwalk(ServerLevel l,BlockPos q){
        if(!l.isEmptyBlock(q)||!l.isEmptyBlock(q.above()))return;
        set(l,q,SERVICE_DECK.get().defaultBlockState());
        if((q.getX()+q.getZ())%6==0)for(int d=1;d<=3&&l.isEmptyBlock(q.below(d));d++)
            l.setBlockAndUpdate(q.below(d),Blocks.POLISHED_DEEPSLATE_WALL.defaultBlockState());
    }
    private static void directory(ServerLevel l,BlockPos q,String...lines){
        if(!l.isEmptyBlock(q))return;
        set(l,q,Blocks.BIRCH_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION,8));
        if(l.getBlockEntity(q) instanceof net.minecraft.world.level.block.entity.SignBlockEntity sign){
            var text=java.util.Arrays.stream(lines).map(s->(net.minecraft.network.chat.Component)net.minecraft.network.chat.Component.literal(s)).toList();
            var face=new net.minecraft.world.level.block.entity.SignText(text,text,net.minecraft.world.item.DyeColor.BLACK,false);
            for(var side:net.minecraft.world.level.block.entity.SignTextSlot.values())sign.setText(face,side);
        }
    }
    public static Districts build(ServerLevel l,BlockPos p){
        var roll=p.offset(-4,0,-7);var c=PrecisionFactoryYard.build(l,roll.offset(20,0,1));
        c.installAutonomousRoute(l);
        var b=SteamMetalworksYardTest.build(l,p,IndustrialCampus::require,c);
        var a=OreYardFlightLine.attach(l,p.offset(-25,3,-5),true,false,8);
        var take=a.productTakeoff();
        // The bottom extraction face of the blast furnace has vanilla output-slot semantics.
        l.setBlockAndUpdate(take,Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING,EAST));
        barrel(l,take.east());var ironFork=p.offset(-16,0,-7);
        for(int x=take.getX()+2;x<ironFork.getX();x++)belt(l,new BlockPos(x,take.getY(),take.getZ()),EAST);
        split(l,ironFork,EAST,SplitIndex.FRONT|SplitIndex.RIGHT);
        for(int x=ironFork.getX()+1;x<b.metals().source().getX();x++)belt(l,new BlockPos(x,take.getY(),take.getZ()),EAST);
        // Flywheel feed crosses the ground-level power cable on a raised runway.
        belt(l,ironFork.south(),SOUTH,true);
        var pressStock=b.flywheel().press().in(0);
        for(int z=ironFork.getZ()+2;z<pressStock.getZ();z++)belt(l,new BlockPos(ironFork.getX(),take.getY()+1,z),SOUTH);
        // Flat belts can receive a turn from the side. A vanilla hopper is not a
        // general flat-belt input; reserve it for the actual downward container drops.
        var elbow=new BlockPos(ironFork.getX(),take.getY()+1,pressStock.getZ());
        belt(l,elbow,EAST);barrel(l,elbow.east());
        for(int x=elbow.getX()+2;x<pressStock.getX();x++)belt(l,new BlockPos(x,elbow.getY(),elbow.getZ()),EAST);
        belt(l,pressStock.above(),EAST);barrel(l,pressStock.east().above());hopper(l,pressStock.east(),WEST);

        // Both ends of this splitter receive steel from the furnace. The return lane rises
        // to the hob's NEW south stock port; the long side lane drops into the 07 stock bin.
        var furnace=b.metals().sheets().above();var steel=furnace.above();var hob=steel.above();
        var hs=l.getBlockState(hob);
        require(MachinePorts.resolve(l,hob,hs).with(FEED,SOUTH).write(l,hob,hs),"new independent arbor stock receiver");
        var receiving=hob.south();barrel(l,receiving);belt(l,steel.south(),SOUTH);
        var steelFork=steel.south(2);split(l,steelFork,SOUTH,SplitIndex.FRONT|SplitIndex.LEFT);
        var ret=steelFork.south();belt(l,ret,WEST);barrel(l,ret.west());
        belt(l,ret.west().north(),NORTH,true);belt(l,receiving.west(),EAST);
        var drop=steelFork.east(6);
        for(var n=steelFork.east();n.getX()<drop.getX();n=n.east())belt(l,n,EAST);
        belt(l,drop,SOUTH);barrel(l,drop.south());var stamp=(net.minecraft.world.level.block.entity.BlockEntity)c.steel();
        var dest=stamp.getBlockPos();var descent=new BlockPos(drop.getX(),drop.getY(),dest.getZ());
        for(var n=drop.south(2);n.getZ()<descent.getZ();n=n.south())belt(l,n,SOUTH);
        barrel(l,descent);hopper(l,descent.below(),DOWN);barrel(l,descent.below(2));
        require(descent.getY()-2==dest.getY()&&dest.getX()>descent.getX(),"steel service elevation");
        for(var n=descent.below(2).east();n.getX()<dest.getX();n=n.east())belt(l,n,EAST);

        // Roll every copper strip on site. Half goes to winding; quarter shares the
        // board circuit, quarter rides this belt bridge to the final cell-powered mill.
        var stripFork=p.offset(8,0,-6);
        var prior=l.getBlockState(stripFork);
        require(prior.is(BELT.get())&&prior.getValue(TransportBlock.FACING)==EAST,
                "missing empty straight rolled-strip trunk");
        l.removeBlock(stripFork,false);
        split(l,stripFork,EAST,SplitIndex.FRONT|SplitIndex.RIGHT);
        belt(l,stripFork.south(),SOUTH,true);
        belt(l,stripFork.south(2).above(),SOUTH,true);
        var wireIn=c.wireStock();var turn=new BlockPos(stripFork.getX(),wireIn.getY(),wireIn.getZ());
        require(turn.getY()==stripFork.getY()+2&&wireIn.getX()>turn.getX()+1,"wire payoff mezzanine");
        for(var n=stripFork.south(3).above(2);n.getZ()<turn.getZ();n=n.south())belt(l,n,SOUTH);
        belt(l,turn,EAST);barrel(l,turn.east());
        for(var n=turn.east(2);n.getX()<wireIn.getX();n=n.east())belt(l,n,EAST);

        // The site has one continuous low industrial slab. Do not fill the two floors above
        // it: the receiving pit, boiler basement, and supplies under the high steel lane are real.
        for(int x=-30;x<=24;x++)for(int z=-16;z<=18;z++){
            var q=p.offset(x,-4,z);
            if(l.isEmptyBlock(q))l.setBlockAndUpdate(q,MILL_FLOOR.get().defaultBlockState());
            for(int d=1;d<=8&&l.isEmptyBlock(q.below(d));d++)l.setBlockAndUpdate(q.below(d),Blocks.STONE.defaultBlockState());
        }
        // A separate, walkable north promenade leaves the loading pit and the passages open.
        for(int x=-29;x<=23;x++)for(int z=-15;z<=-13;z++){var q=p.offset(x,-1,z);if(l.isEmptyBlock(q))l.setBlockAndUpdate(q,MILL_FLOOR.get().defaultBlockState());}
        for(int x=-26;x<23;x+=8){var q=p.offset(x,0,-15);if(l.isEmptyBlock(q))l.setBlockAndUpdate(q,WORK_LAMP.get().defaultBlockState());}
        // A continuous service walk lets a player follow the actual line on foot, without
        // capping the receiving pit, closing a machine's underside or filling transport gaps.
        for(int z=-12;z<=14;z++)for(int w=0;w<2;w++){
            catwalk(l,p.offset(-29+w,-1,z));catwalk(l,p.offset(23+w,-1,z));
        }
        for(int x=-29;x<=24;x++)for(int z=14;z<=15;z++)catwalk(l,p.offset(x,-1,z));
        directory(l,p.offset(-24,0,-13),"A · 收矿","原矿车进站","斗提 → 破碎","铁锭送往 B");
        directory(l,p.offset(-5,0,-13),"B · 金工","汽轮机供电","冲床、轧机、滚齿","铜带分三路");
        directory(l,p.offset(16,0,-13),"C · 精制","晶片出槽分流","压板或装配","满电池带动拉丝");
        l.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.RESPAWN_RADIUS,0,l.getServer());
        require(TipplerClearance.open(l,a.dock().east(),a.dock(),EAST),"the real rotary receiving rings clear the entire as-built ore and steel yard");
        var spawn=p.offset(-6,0,-14);l.getServer().setRespawnData(LevelData.RespawnData.of(l.dimension(),spawn,0,7));
        return new Districts(l,p,a,b,c,ironFork,steelFork);
    }
}
