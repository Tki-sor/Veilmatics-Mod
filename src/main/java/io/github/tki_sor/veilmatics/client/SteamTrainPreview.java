package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Mode;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.SteamTrainDrawings;
import io.github.tki_sor.veilmatics.server.SteamTrainLayout;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.core.BlockPos;

public final class SteamTrainPreview {
    private final SteamTrainDrawings.Drawing drawing;
    private final CompoundTurbineModel.Scene scene;
    private final BenchStand stand;
    private final int width,height,depth;
    private final float xCentre,yCentre,zCentre;
    private BenchRenderer.Models baked=new BenchRenderer.Models();
    public SteamTrainPreview(SteamTrainDrawings.Arrangement arrangement){this(arrangement,false);}
    public SteamTrainPreview(SteamTrainDrawings.Arrangement arrangement,boolean pairedStators) {
        drawing=SteamTrainDrawings.build(arrangement,pairedStators,!pairedStators);
        scene=java.util.Objects.requireNonNull(CompoundTurbineModel.read(SteamTrainLayout.encode(drawing.plan(),BlockPos.ZERO)));
        var p=drawing.raw().keySet().stream().mapToInt(BlockPos::getX).summaryStatistics();
        var h=drawing.raw().keySet().stream().mapToInt(BlockPos::getY).summaryStatistics();
        var z=drawing.raw().keySet().stream().mapToInt(BlockPos::getZ).summaryStatistics();
        width=p.getMax()-p.getMin()+1;height=h.getMax()-h.getMin()+1;depth=z.getMax()-z.getMin()+1;
        xCentre=.5f*(p.getMin()+p.getMax());yCentre=.5f*(h.getMin()+h.getMax());zCentre=.5f*(z.getMin()+z.getMax());
        stand=new BenchStand(width,depth,h.getMin()-yCentre-.49);
    }
    public int watts(){return drawing.plan().watts();}
    public int stages(){return drawing.plan().stages().size();}
    BenchStand stand(){return stand;}
    ResearchScene.Layout layout(){return new ResearchScene.Layout(142,29,width+.3f,height+.3f,depth+.3f);}
    public void drawPanel(GuiGraphicsExtractor g,int x,int y,int w,int h,Mode mode,float yaw,float pitch,float turn){
        var area=new ScreenRectangle(x,y,w,h).transformAxisAligned(g.pose());
        float scale=layout().fit(area.width(),area.height(),yaw,pitch);
        g.submitPictureInPictureRenderState(new BenchRenderer.View(area,yaw,pitch,scale,canvas->{
            stand.submit(canvas);draw(canvas,mode,turn);
        }));
    }
    void draw(BenchRenderer.Canvas canvas,Mode mode,float turns){
        if(!baked.current())baked=new BenchRenderer.Models();
        var c=baked.on(canvas);
        var skin=mode==Mode.RAW?drawing.raw():drawing.fitted();
        skin.forEach((p,s)->c.block(s,-p.getX()+xCentre,p.getY()-yCentre,-p.getZ()+zCentre,1));
        if(mode==Mode.RAW)return;
        var pose=c.pose();
        pose.pushPose();
        pose.rotateDegrees(Axis.YP,180);
        pose.translate(-.5f-xCentre,-.5f-yCentre,-.5f-zCentre);
        // The handbook and research screen show the fitted machine, including
        // the same repeating metal swatches as its world model. Do not substitute
        // a flat-color diagram for the pressure vessel, outlet hood or drive.
        boolean reduced=WorkshopMotion.reduced();
        float phase=turns-(float)Math.floor(turns); // illustrative steam admission
        float lift=reduced?0:(float)(.5-.5*Math.cos(phase*2*Math.PI));
        CompoundTurbineModel.submit(scene,mode,true,Double.POSITIVE_INFINITY,
                net.minecraft.util.LightCoordsUtil.FULL_BRIGHT,reduced?0:turns,lift,reduced?0:.72f,pose,c.out());
        pose.popPose();
    }
}
