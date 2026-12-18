package io.github.tki_sor.veilmatics.client;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.*;
import io.github.tki_sor.veilmatics.server.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.util.LightCoordsUtil;
public final class DynamoGallery {
    private RotaryHall.Gallery room;private boolean switched;private final BenchStand stand;private final int offset;
    private final int[] rotors;private BenchRenderer.Models baked=new BenchRenderer.Models();
    private final boolean coupled;
    public DynamoGallery(boolean large){this(large,false);}
    public DynamoGallery(boolean large,boolean coupled){this.coupled=coupled;room=RotaryHall.show(large,coupled);offset=large?2:1;stand=new BenchStand(2*offset+1,2*offset+1,-offset-.5);
        var p=room.plant();rotors=new int[3*p.rotor().size()];int i=0;for(var u:p.rotor()){rotors[i++]=u.hub().getX();rotors[i++]=u.radial().get3DDataValue();rotors[i++]=u.radius();}}
    public static DynamoGallery contactor(){var d=new DynamoGallery(true);d.room=RotaryHall.switched();d.switched=true;return d;}
    public RotaryHall.Gallery plant(){return room;}
    ResearchScene.Layout layout(){float w=offset*2+1.2f;return new ResearchScene.Layout(142,24,w,w,w);}
    BenchStand stand(){return stand;}
    public void panel(GuiGraphicsExtractor g,int x,int y,int w,int h,float phase){var a=new ScreenRectangle(x,y,w,h).transformAxisAligned(g.pose());var l=layout();
        g.submitPictureInPictureRenderState(new BenchRenderer.View(a,l.yaw(),l.pitch(),l.fit(a.width(),a.height(),l.yaw(),l.pitch()),c->{stand.submit(c);draw(c,phase*110);}));}
    void draw(BenchRenderer.Canvas incoming,float tick){if(!baked.current())baked=new BenchRenderer.Models();var c=baked.on(incoming);int x=offset;
        room.skin().forEach((p,v)->c.block(offset==2&&!switched&&v.getBlock() instanceof RotaryParts.Bearing?v.setValue(RotaryParts.Bearing.GENERATING,true):v,-p.getX()+x,p.getY(),-p.getZ(),1));
        var st=new HydroKinetics.State();st.tailClaws=coupled;st.show=st.rotary=true;st.gear=20;st.dynamoOut=room.plant().out();st.engineAxis=st.dynamoOut.getAxis();st.dynamoLength=room.plant().hubs().size();
        st.gearWheels=rotors;st.gearTurns=WorkshopMotion.reduced()?0:tick*(offset==2&&!switched?-3.6:3.6);var e=ResearchScene.observer(c).pos;
        st.lightCoords=LightCoordsUtil.FULL_BRIGHT;st.eye=DynamoMotion.inverse(new SolidView(16*(e.x-.5+x),16*(e.y-.5),16*(e.z-.5)),st.engineAxis,st.gearTurns);
        var m=c.pose();m.pushPose();m.rotateDegrees(Axis.YP,180);m.translate(-.5f-x,-.5f,-.5f);HydroKinetics.draw(st,m,c.out());m.popPose();
    }
}
