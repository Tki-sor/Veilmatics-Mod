package io.github.tki_sor.veilmatics.server;

import java.util.Random;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelData;
import static net.minecraft.world.level.block.Blocks.*;

public final class FrontierCamp {
    private FrontierCamp() {}

    private static int ground(ServerLevel level, int x, int z) {
        int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
        if (y==level.getMinY()) {
            level.getChunk(x>>4,z>>4);
            y=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
        }
        while (y>level.getMinY() && level.getBlockState(new BlockPos(x,y-1,z)).is(BlockTags.LOGS)) y--;
        return y;
    }

    private static boolean inSpawnArea(ServerLevel level, int x, int z) {
        BlockPos origin=level.getRespawnData().pos();
        return Math.abs((origin.getX()>>4)-(x>>4))<=2 && Math.abs((origin.getZ()>>4)-(z>>4))<=2;
    }

    // Score a small set of sites around the natural spawn. Favor open, dry shelves.
    private static BlockPos site(ServerLevel level, BlockPos origin, int radius, int stride, int range) {
        int best = Integer.MAX_VALUE;
        BlockPos choice = origin;
        for (int i=-range;i<=range;i++) for (int j=-range;j<=range;j++) {
            int x=origin.getX()+i*stride, z=origin.getZ()+j*stride;
            // Restrict the survey to the fixed spawn ticket, independent of view distance.
            if (!inSpawnArea(level,x-radius,z-radius) || !inSpawnArea(level,x+radius,z+radius)) continue;
            int y=ground(level,x,z);
            int score=Math.abs(i)+Math.abs(j);
            for (int dx=-radius;dx<=radius;dx+=radius) for (int dz=-radius;dz<=radius;dz+=radius) {
                int h=ground(level,x+dx,z+dz);
                score+=5*Math.abs(h-y);
                if (!level.getFluidState(new BlockPos(x+dx,h-1,z+dz)).isEmpty()) score+=14;
                if (level.getHeight(Heightmap.Types.WORLD_SURFACE,x+dx,z+dz)>h+1) score+=10;
            }
            if (score<best) {
                choice=new BlockPos(x,Math.clamp(y,level.getMinY()+6,level.getMaxY()-6),z);
                best=score;
            }
        }
        if (best!=Integer.MAX_VALUE) return choice;
        // Level.getHeight returns minY for absent chunks. Load only the fallback column.
        level.getChunkAt(origin);
        int h=ground(level,origin.getX(),origin.getZ());
        return new BlockPos(origin.getX(),Math.clamp(h,level.getMinY()+6,level.getMaxY()-6),origin.getZ());
    }

    private static void set(ServerLevel level, BlockPos pos, Block block) {
        level.setBlock(pos,block.defaultBlockState(),Block.UPDATE_CLIENTS);
    }

    private static void footing(ServerLevel level, BlockPos bottom) {
        for (BlockPos p=bottom; p.getY()>level.getMinY() && !level.getBlockState(p).isSolidRender(); p=p.below())
            set(level,p,COBBLESTONE);
    }

    // Give each deposit a separate sector. Prefer dry, level sites wholly inside one
    // of the chunks already loaded for the player. Never query absent heightmaps.
    private static BlockPos deposit(ServerLevel level, BlockPos camp, boolean industrial, Random random, double bearing) {
        BlockPos best=null;
        int score=Integer.MAX_VALUE;
        for (int i=0;i<120;i++) {
            double angle=bearing+(random.nextDouble()-.5)*1.3;
            int radius=i<40 ? 24+random.nextInt(10) : i<80 ? 15+random.nextInt(9) : 11+random.nextInt(4);
            int x=camp.getX()+(int)Math.round(radius*Math.cos(angle));
            int z=camp.getZ()+(int)Math.round(radius*Math.sin(angle));
            if ((x&15)<2 || (x&15)>13 || (z&15)<2 || (z&15)>13) continue;
            if (!industrial && !inSpawnArea(level,x,z)) continue;
            int y=industrial ? IndustrialGenerator.surface(level.getSeed(),x,z)+1 : ground(level,x,z);
            if (y<level.getMinY()+6 || y>level.getMaxY()-6 || industrial && y<66) continue;
            int cost=i<40 ? 0 : i<80 ? 12 : 60;
            for (int dx=-2;dx<=2;dx+=2) for (int dz=-2;dz<=2;dz+=2) {
                int h=industrial ? IndustrialGenerator.surface(level.getSeed(),x+dx,z+dz)+1 : ground(level,x+dx,z+dz);
                cost+=Math.abs(h-y)*5;
                if (industrial && h<66) cost+=200;
                if (!industrial && !level.getFluidState(new BlockPos(x+dx,h-1,z+dz)).isEmpty()) cost+=100;
            }
            if (cost<score) {
                best=new BlockPos(x,y,z);
                score=cost;
                if (score==0) break;
            }
        }
        if (best!=null) return best;
        if (industrial) {
            int x=camp.getX()+(int)Math.round(13*Math.cos(bearing));
            int z=camp.getZ()+(int)Math.round(13*Math.sin(bearing));
            return new BlockPos(x,Math.max(63,IndustrialGenerator.surface(level.getSeed(),x,z)+1),z);
        }
        return site(level,camp.offset((int)Math.round(18*Math.cos(bearing)),0,(int)Math.round(18*Math.sin(bearing))),2,2,1);
    }

    private static BlockPos seam(ServerLevel level, BlockPos point, Block ore, Block stone) {
        for (int x=-2;x<=2;x++) for (int z=-2;z<=2;z++) {
            int d=x*x+z*z;
            if (d>5) continue;
            BlockPos p=point.offset(x,0,z);
            footing(level,p.below(4));
            for (int h=3;h<=10;h++) {
                var state=level.getBlockState(p.above(h));
                if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)) set(level,p.above(h),AIR);
            }
            for (int y=-3;y<=2;y++) {
                Block material = y>0 ? AIR : stone;
                if (ore==BUDDING_AMETHYST) {
                    if (d<=2 && y==0) material=ore;
                    if (d<=2 && y==1) material=AMETHYST_CLUSTER;
                } else if (y<=0 && (d<=2 || y<0 && d<=4)) material=ore;
                else if (d==5 && y<0) material=COAL_ORE;
                set(level,p.above(y),material);
            }
        }
        BlockPos mast=point.offset(-2,1,-1);
        set(level,mast,stone);
        set(level,mast.above(),stone);
        level.setBlockAndUpdate(mast.above(2),LANTERN.defaultBlockState());
        return point.above();
    }

    // Keep the starting sight line and moonlight path open without cutting a strip of terrain.
    private static void clearCanopy(ServerLevel level, BlockPos c) {
        for (int h=6;h<=19;h++) {
            int south=1+(int)Math.round((h-1)*0.7);
            int width=h>14 ? 2 : 4;
            for (int x=-width;x<=width;x++) for (int z=-width;z<=width;z++) {
                BlockPos at=c.offset(x-2,h,z+south);
                if (!level.getChunkSource().hasChunk(at.getX()>>4,at.getZ()>>4)) continue;
                if (level.getBlockState(at).is(BlockTags.LEAVES)) set(level,at,AIR);
            }
        }
        BlockPos moon=c.north(2);
        int top=level.getHeight(Heightmap.Types.WORLD_SURFACE,moon.getX(),moon.getZ());
        for (int y=moon.getY()+6;y<top;y++) {
            BlockPos at=moon.atY(y);
            if (level.getBlockState(at).is(BlockTags.LEAVES) || level.getBlockState(at).is(BlockTags.LOGS))
                set(level,at,AIR);
        }
    }

    public static void build(ServerPlayer player) {
        ServerLevel level=player.level();
        boolean industrial=level.getChunkSource().getGenerator() instanceof IndustrialGenerator;
        BlockPos c=industrial ? IndustrialGenerator.spawn(level.getSeed()) : site(level,level.getRespawnData().pos(),5,8,2);
        if (!industrial) clearCanopy(level,c);
        for (int x=-5;x<=5;x++) for (int z=-5;z<=5;z++) {
            BlockPos p=c.offset(x,0,z);
            int r=Math.max(Math.abs(x),Math.abs(z));
            for (int h=0;h<=5;h++) if (!level.isEmptyBlock(p.above(h))) set(level,p.above(h),AIR);
            footing(level,p.below(2));
            Block tile=r==5 ? STRIPPED_SPRUCE_LOG : r==4 ? SPRUCE_PLANKS : SMOOTH_STONE;
            if (x==0 && z>=-3 && z<=4) tile=switch(z) {
                case 0 -> DYED_TERRACOTTA.yellow();
                case 2,3 -> CONCRETE.cyan();
                case -2 -> DYED_TERRACOTTA.purple();
                default -> POLISHED_ANDESITE;
            };
            if (x==1 && z==0) tile=DYED_TERRACOTTA.orange();
            set(level,p.below(),tile);
            if (Math.abs(x)==5 && Math.abs(z)==5) {
                set(level,p,STONE_BRICKS);
                set(level,p.above(),SPRUCE_FENCE);
                set(level,p.above(2),LANTERN);
            }
        }
        for (int z=-3;z<=3;z++) {
            BlockPos p=c.offset(2,-1,z);
            set(level,p.below(),STONE_BRICKS);
            set(level,p,Math.abs(z)==3 ? STONE_BRICKS : AIR);
        }
        set(level,c.offset(2,-2,-2),SEA_LANTERN);
        level.setBlockAndUpdate(c.offset(2,-1,-2),WATER.defaultBlockState());
        for (int z=-3;z<=-1;z++) for (int x=-5;x<=-4;x++)
            for (int y=0;y<=1;y++) set(level,c.offset(x,y,z),OAK_LOG);
        set(level,c.offset(-4,0,0),CRAFTING_TABLE);
        set(level,c.offset(-4,0,1),FURNACE);
        set(level,c.offset(-4,0,2),FURNACE);
        set(level,c.offset(-4,0,3),BARREL);
        for (int z=-3;z<=3;z++) {
            set(level,c.offset(-5,3,z),z%2==0 ? WOOL.cyan() : WOOL.white());
            if (Math.abs(z)==3) for (int y=1;y<=2;y++) set(level,c.offset(-5,y,z),SPRUCE_FENCE);
        }
        set(level,c.offset(-5,0,3),STRIPPED_SPRUCE_LOG);
        set(level,c.offset(-5,0,-3),STRIPPED_SPRUCE_LOG);
        Random random=new Random(level.getSeed()^0x163ed7e6d8a1L);
        double bearing=random.nextDouble()*Math.TAU;
        BlockPos iron=seam(level,deposit(level,c,industrial,random,bearing),IRON_ORE,TUFF);
        BlockPos copper=seam(level,deposit(level,c,industrial,random,bearing+Math.TAU/3),COPPER_ORE,GRANITE);
        BlockPos crystal=seam(level,deposit(level,c,industrial,random,bearing-Math.TAU/3),BUDDING_AMETHYST,CALCITE);
        FrontierOrders.sites(player,c,iron,copper,crystal);
        var inv=player.getInventory();
        inv.add(new ItemStack(Items.STONE_PICKAXE));
        inv.add(new ItemStack(Items.STONE_AXE));
        inv.add(new ItemStack(Items.BREAD,16));
        inv.add(new ItemStack(Items.TORCH,16));
        inv.add(new ItemStack(Items.COAL,8));
        inv.add(new ItemStack(Items.DIRT,8));
        inv.add(new ItemStack(Items.OAK_PLANKS,12));
        inv.add(new ItemStack(Items.OAK_SAPLING,4));
        inv.add(new ItemStack(Items.COBBLESTONE,12));
        BlockPos spawn=c.offset(-2,0,1);
        player.setRespawnPosition(new ServerPlayer.RespawnConfig(
                LevelData.RespawnData.of(level.dimension(),spawn,180,20),true),false);
        player.teleportTo(level,spawn.getX()+.5,spawn.getY(),spawn.getZ()+.5,Set.of(),180,20,true);
    }
}
