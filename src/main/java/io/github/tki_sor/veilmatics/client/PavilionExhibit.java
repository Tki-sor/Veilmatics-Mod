package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.PavilionLayouts;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

final class PavilionExhibit {
    private final Map<BlockPos,BlockState> model;
    private final boolean wide;
    PavilionExhibit(String focus){
        wide=!focus.equals("specimen_bay");
        model=focus.equals("specimen_feed")?PavilionLayouts.dressedSections():PavilionLayouts.formed(wide);
    }
    ResearchScene.Layout layout(){return wide?new ResearchScene.Layout(-45,29,5,5,5,.06f):new ResearchScene.Layout(-50,30,3,3,3,.06f);}
    BenchStand stand(){return wide?new BenchStand(5,5,-2.5):new BenchStand(3,3,-1.5);}
    void draw(BenchRenderer.Canvas canvas){
        for(var part:model.entrySet()){
            var p=part.getKey();
            canvas.block(part.getValue(),(wide?2:1)-p.getX(),p.getY()-(wide?2:1),(wide?2:1)-p.getZ(),1);
        }
    }
}
