package io.github.tki_sor.veilmatics.client;
import io.github.tki_sor.veilmatics.client.processscene.*;
import io.github.tki_sor.veilmatics.server.PressureRoomPlan;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;

/// Opening the roof is a handbook cutaway. The formed body underneath retains
/// the actual component map, outside corner joints, hatch orientations and air cells.
public final class PressureRoomPreview {
    private final PressureRoomPlan.Exhibit room;
    private final boolean section;
    private final ResearchScene.Layout layout;
    private final BenchStand stand;
    private final float x,y,z;
    private BenchRenderer.Models baked=new BenchRenderer.Models();
    public PressureRoomPreview(boolean big,boolean cut){room=PressureRoomPlan.make(big);section=cut;var b=room.bounds();
        layout=new ResearchScene.Layout(146,cut?49:29,b.x()+.2f,b.y()+.1f,b.z()+.2f);
        x=(b.min().getX()+b.max().getX())*.5f;y=(b.min().getY()+b.max().getY())*.5f;z=(b.min().getZ()+b.max().getZ())*.5f;
        stand=new BenchStand(b.x(),b.z(),b.min().getY()-y-.5);}
    ResearchScene.Layout layout(){return layout;}
    BenchStand stand(){return stand;}
    public PressureRoomPlan.Exhibit room(){return room;}
    void draw(BenchRenderer.Canvas canvas){if(!baked.current())baked=new BenchRenderer.Models();
        var c=baked.on(canvas);(section?room.section():room.shell()).forEach((p,s)->c.block(s,x-p.getX(),p.getY()-y,z-p.getZ(),1));}
    public void panel(GuiGraphicsExtractor g,int x,int y,int w,int h){var box=new ScreenRectangle(x,y,w,h).transformAxisAligned(g.pose());
        float size=layout.fit(box.width(),box.height(),layout.yaw(),layout.pitch());g.submitPictureInPictureRenderState(new BenchRenderer.View(
            box,layout.yaw(),layout.pitch(),size,c->{stand.submit(c);draw(c);}));}
}
