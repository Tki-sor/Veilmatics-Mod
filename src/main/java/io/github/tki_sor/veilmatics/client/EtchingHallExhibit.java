package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.EtchingLayouts;
import io.github.tki_sor.veilmatics.server.EtchingPart;
import io.github.tki_sor.veilmatics.server.EtchLinkBlock;
import io.github.tki_sor.veilmatics.server.EtchDiverter;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/// One custom model per actual function, in three- and five-meter usable shells.
final class EtchingHallExhibit {
    private final Map<BlockPos,BlockState> visible;
    private final boolean wide, forked, export;
    EtchingHallExhibit(String focus){
        wide=!focus.equals("etching_bath")&&!focus.equals("etching_electrode");
        boolean pressing=focus.equals("etching_platen")||focus.equals("etching_laminator")||focus.equals("etching_board_gate");
        forked=focus.equals("etching_diverter");
        export=focus.equals("etching_crystal");
        visible=EtchingLayouts.formed(export?EtchingLayouts.exportOrPress():forked?EtchingLayouts.network():focus.equals("etching_transfer")?EtchingLayouts.interstage()
                :focus.equals("etching_board_gate")?EtchingLayouts.isolatedBoardGates()
                :focus.equals("etching_settler")?EtchingLayouts.reclaim():pressing?EtchingLayouts.lamination():EtchingLayouts.cells(wide));
    }
    ResearchScene.Layout layout(){return wide?new ResearchScene.Layout(-45,28,export?6:5,5,5,.06f):new ResearchScene.Layout(-61,33,3,3,3,.065f);}
    BenchStand stand(){return new BenchStand(export?6:wide?5:3,wide?5:3,wide?-2.5:-1.5);}
    void draw(BenchRenderer.Canvas c,float ticks){
        float p=WorkshopMotion.reduced()?.47f:(ticks%110)/110;
        int charge=Math.clamp((int)(p*4.7),0,4);
        int trail=forked&&!WorkshopMotion.reduced()?(int)(ticks%330)/110:0;
        boolean takeBranch=export||trail!=0;
        int step=Math.min(5,(int)(p*6));
        for(var tile:visible.entrySet()){
            var at=tile.getKey();var s=tile.getValue();
            if(s.getBlock() instanceof EtchingPart.Bath)s=s.setValue(EtchingPart.Bath.FILLED,p<.85f?3:2);
            if(s.getBlock() instanceof EtchingPart.Settler)s=s.setValue(EtchingPart.Settler.WATER_LEVEL,Math.max(1,charge));
            if(s.getBlock() instanceof EtchingPart.Electrode)s=s.setValue(EtchingPart.Electrode.STROKE,charge);
            if(s.getBlock() instanceof EtchDiverter){
                boolean first=at.equals(EtchingLayouts.FORK);
                s=s.setValue(EtchDiverter.DIVERTED,first?takeBranch:trail==1)
                    .setValue(EtchLinkBlock.LOADED,first?step==2:takeBranch&&step==3);
            }
            else if(s.getBlock() instanceof EtchLinkBlock){
                int index=EtchingLayouts.INTERNAL_WAY.indexOf(at);
                if(takeBranch){
                    if(index>=3)index=-1;
                    if(export&&at.equals(EtchingLayouts.UPPER_WAY.getFirst()))index=3;
                    if((export||trail==1)&&at.equals(EtchingLayouts.UPPER_WAY.getLast())
                        ||trail==2&&at.equals(EtchingLayouts.TOP_CHUTE))index=4;
                }
                s=s.setValue(EtchLinkBlock.LOADED,index==step);
            }
            c.block(s,(wide?1:0)-at.getX(),at.getY()-(wide?2:1),(wide?0:1)-at.getZ(),1);
        }
        if(export){
            var outlet=EtchingLayouts.ROUTED_CRYSTAL_GATE;
            var belt=ContentRegistry.BELT.get().defaultBlockState().setValue(TransportBlock.FACING,Direction.WEST);
            for(int i=1;i<=2;i++){
                var at=outlet.west(i);
                c.belt(belt,Direction.WEST,Direction.EAST,1-at.getX(),at.getY()-2,-at.getZ());
            }
        }
    }
}
