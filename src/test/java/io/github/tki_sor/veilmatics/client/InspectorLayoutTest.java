package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.FactorySpace.Rect;
import io.github.tki_sor.veilmatics.client.InspectorLayout.Pin;

/// Exercise the exact same half-open rectangles used by rendering and by mouse
/// dispatch. Panel, collapsed caption and every grouped socket are disjoint.
public final class InspectorLayoutTest {
    private InspectorLayoutTest() {}

    static Pin[] projection(int x, int y, int count, int radius, int grouping) {
        int r = Math.max(3, radius / 2);
        int[] dx = {0,0,r,-r,-r,r}, dy = {-r,r,-r,r,-r,r};
        Pin[] pins = new Pin[count];
        for (int i = 0; i < count; ++i) {
            int side = grouping > 0 ? i % grouping : i;
            pins[i] = new Pin(x + dx[side], y + dy[side], side, side==0 || side==3 || side==5);
        }
        return pins;
    }

    public static void main(String[] args) {
        int layouts = 0, hits = 0, collapsed = 0;
        for (int[] frame : new int[][]{{320,180},{320,240},{384,216},{427,240},{480,270},
                {512,288},{640,360},{854,480},{1280,720}}) {
            int w=frame[0], h=frame[1];
            for (int variant=0; variant<4; ++variant) {
                boolean plan = (variant & 1)!=0, jade = (variant & 2)!=0;
                for (int x : new int[]{-3, w/9, w/2, w-18, w+2})
                    for (int y : new int[]{-3, h/8, h/2, h-17, h+2})
                        for (int n : new int[]{1,2,4,6}) for (int grouping : new int[]{0,1,2}) {
                            int radius = grouping == 0 ? 42 : 18;
                            var area = FactorySpaceTest.obstacles(w,h,plan,jade);
                            var look = InspectorLayout.arrange(area,x,y,radius,174,2,false,
                                    InspectorLayout.CLOSED,null,-1,-1);
                            if (look == null) throw fail(w,h,x,y,n,variant,grouping,"no glance");
                            var box = look.label();
                            check(look.keys().length==0 && look.toggle()==null);
                            check(look.at(box.x()+1,box.y()+1)==InspectorLayout.NONE);

                            area = FactorySpaceTest.obstacles(w,h,plan,jade);
                            var pinned = InspectorLayout.arrange(area,x,y,radius,174,3,true,
                                    InspectorLayout.CLOSED,look,-1,-1);
                            check(pinned!=null && pinned.keys().length==0);
                            var toggle=pinned.toggle();
                            check(pinned.at(toggle.x(),toggle.y())==InspectorLayout.SWITCH);
                            check(pinned.at(toggle.right(),toggle.y())==InspectorLayout.NONE);

                            area=FactorySpaceTest.obstacles(w,h,plan,jade);
                            var pins=projection(x,y,n,radius,grouping);
                            var open=InspectorLayout.arrange(area,x,y,radius,112,1,true,pins,pinned,-1,-1);
                            if (open==null || open.keys().length!=n)
                                throw fail(w,h,x,y,n,variant,grouping,"missing pin");
                            if (open.label().w()==17) ++collapsed;
                            var checkArea=FactorySpaceTest.obstacles(w,h,plan,jade);
                            check(checkArea.free(open.label()));
                            checkArea.reserve(open.label());
                            for (int i=0;i<n;++i) {
                                Rect k=open.keys()[i];
                                check(checkArea.free(k));
                                checkArea.reserve(k);
                                check(open.at(k.x(),k.y())==i);
                                check(open.at(k.right()-.01,k.bottom()-.01)==i);
                                check(open.at(k.right(),k.y())==InspectorLayout.NONE);
                                check(open.at(k.x(),k.bottom())==InspectorLayout.NONE);
                                // A tiny rotation can put a caption where an
                                // actionable socket had been on the last frame.
                                int nx=x+4,ny=y-3;
                                var nudged=InspectorLayout.arrange(FactorySpaceTest.obstacles(w,h,plan,jade),
                                        nx,ny,radius,112,1,true,projection(nx,ny,n,radius,grouping),
                                        open,k.x()+4,k.y()+4);
                                if(nudged==null || nudged.at(k.x()+4,k.y()+4)!=i)
                                    throw fail(w,h,x,y,n,variant,grouping,"lost socket "+i);
                                hits++;
                            }
                            check(!area.visible(open.toggle().x(),open.toggle().y()));
                            ++layouts;
                        }
            }
        }
        var blocked=new FactorySpace(320,180);
        blocked.reserve(0,0,320,180);
        check(InspectorLayout.arrange(blocked,160,92,21,99,1,true,projection(160,92,6,20,0),null,0,0)==null);
        var narrow=new FactorySpace(28,28);
        var small=InspectorLayout.arrange(narrow,0,0,13,114,2,true,projection(0,0,6,13,0),null,0,0);
        check(small!=null && small.keys().length==0 && narrow.mark()==1);
        var first=InspectorLayout.arrange(new FactorySpace(384,240),199,120,29,100,1,true,
                projection(199,120,6,29,1),null,0,0);
        // A delivery meter can appear after the status lamp. Its extra line
        // should not dislodge a terminal while the user is aiming at it.
        var t=first.toggle();
        var grew=InspectorLayout.arrange(new FactorySpace(384,240),200,121,29,126,3,true,
                InspectorLayout.CLOSED,first,t.x()+4,t.y()+4);
        check(grew.at(t.x()+4,t.y()+4)==InspectorLayout.SWITCH);
        check(grew.label().h()==39 && grew.toggle().equals(t));
        var b=grew.label();
        var shrank=InspectorLayout.arrange(new FactorySpace(384,240),201,120,29,74,1,true,
                InspectorLayout.CLOSED,grew,b.x()+4,b.bottom()-3);
        check(shrank.at(b.x()+4,b.bottom()-3)==InspectorLayout.PANEL && shrank.label().h()==17);
        for(int i=0;i<6;i++) {
            var hit=first.keys()[i];
            int x=hit.x()+5,y=hit.y()+5;
            var second=InspectorLayout.arrange(new FactorySpace(384,240),201,120,29,100,1,true,
                    projection(201,120,6,29,1),first,x,y);
            check(second.at(x,y)==i && second.keys()[i].equals(hit));
            var overlay=new FactorySpace(384,240);
            overlay.reserve(hit);
            var after=InspectorLayout.arrange(overlay,201,120,29,100,1,true,
                    projection(201,120,6,29,1),first,x,y);
            check(after.at(x,y)==InspectorLayout.NONE);
        }
        System.out.println("Inspector: "+layouts+" layouts, "+hits+" sockets, "+collapsed+" minimal toggles");
    }

    private static AssertionError fail(int w,int h,int x,int y,int n,int profile,int grouping,String why) {
        return new AssertionError(why+" "+w+"x"+h+" ("+x+","+y+") roles="+n+" profile="+profile+" group="+grouping);
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError("Inspection geometry");
    }
}
