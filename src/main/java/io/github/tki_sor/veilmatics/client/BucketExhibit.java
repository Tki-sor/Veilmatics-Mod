package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.server.PalletFrameBlock;
import io.github.tki_sor.veilmatics.simulation.BucketCircuit;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/// Demonstrate the legal four-high circuit or its seven-high refit with the same
/// boot, crown, return run and buckets as the live machine, not a scaled item icon.
final class BucketExhibit {
    private final BucketCircuit path;
    private final BucketFlightRenderer.View view=new BucketFlightRenderer.View();
    BucketExhibit(int height){path=new BucketCircuit(height);view.h=height;view.cut=height+1;
        view.near=true;view.lightCoords=LightCoordsUtil.FULL_BRIGHT;view.marks=new int[path.buckets()];}
    void draw(BenchRenderer.Canvas c,float tick){
        int h=path.height();double y=-h*.5;boolean extended=h>4;
        c.block(BUCKET_BOOT.get().defaultBlockState().setValue(PalletFrameBlock.FACE,NORTH),0,y,0,1);
        for(int i=1;i<h;i++)c.block(BUCKET_CHAIN_SECTION.get().defaultBlockState(),0,y+i,0,1);
        c.block(BUCKET_ELEVATOR_HEAD.get().defaultBlockState().setValue(PalletFrameBlock.FACE,extended?SOUTH:EAST),0,y+h,0,1);
        c.block(Blocks.BARREL.defaultBlockState(),0,y,1,1);
        c.block(POWER_ACCUMULATOR.get().defaultBlockState().setValue(PalletFrameBlock.FACE,EAST),1,y+h,0,1);
        c.block(CHUTE.get().defaultBlockState(),extended?0:-1,y+h,extended?-1:0,1);
        c.block(Blocks.BARREL.defaultBlockState(),extended?0:-1,y+h-1,extended?-1:0,1);
        view.phase=tick%path.period();int iron=BuiltInRegistries.ITEM.getId(Items.RAW_IRON)<<3;
        for(int b=0;b<path.buckets();b++)view.marks[b]=path.at((int)view.phase,b)<path.top()?iron+(b==1?1:4):0;
        var m=c.pose();m.pushPose();m.translate(0,y,0);m.rotateDegrees(Axis.YP,180);m.translate(-.5,-.5,-.5);
        BucketFlightRenderer.draw(view,m,c.out());m.popPose();
    }
}
