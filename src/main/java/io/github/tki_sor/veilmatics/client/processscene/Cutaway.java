package io.github.tki_sor.veilmatics.client.processscene;

import static io.github.tki_sor.veilmatics.client.processscene.BenchMesh.*;

/// A dry cut, a transparent cut and a service exploded view of the same mechanism.
/// The animation clock is shared with the energy and flow instruments on the right.
record Cutaway(boolean steam, boolean improved, int percent, int layer, double phase)
        implements BenchRenderer.Subject {
    private static final int PORCELAIN=0xDED6AD, FRAME=0x273D47, RUBBER=0x111F2B;

    @Override public void submit(BenchRenderer.Canvas canvas) {
        canvas.solid(m -> {
            footplate(m);
            if (steam) boiler(m); else bath(m);
        });
        canvas.glass(m -> {
            if (steam) boilerGlass(m); else bathGlass(m);
        });
    }

    private boolean running() { return percent>0; }
    private double spread() { return layer==2 ? 1 : 0; }
    private double clock() { return running()?phase:0; }
    private static double ramp(double t,double from,double to) {
        double x=Math.clamp((t-from)/(to-from),0,1);
        return x*x*(3-2*x);
    }

    private void footplate(BenchMesh m) {
        double y=-.77-.32*spread();
        m.block(GASKET,0,y-.07,0,2.76,.12,1.57);
        m.block(FRAME,0,y+.015,0,2.82,.10,1.63);
        for (int sign=-1;sign<=1;sign+=2) {
            m.block(EDGE,0,y+.05,.79*sign,2.8,.045,.047);
            m.block(IRON,0,y+.11,.5*sign,2.67,.085,.17);
            for (int i=-1;i<=1;i++) {
                double x=1.31*i;
                m.block(BRONZE,x,y-.07,.72*sign,.15,.22,.16);
                m.tank(GILT,x,y+.067,.72*sign,.04,.047);
            }
        }
        for (int i=-6;i<=6;i++) m.block(0x263B43,.191*i,y+.083,0,.014,.024,.8);
    }

    private void bath(BenchMesh m) {
        double p=clock(), spread=spread(), lift=.54*spread;
        double lower=.50*(ramp(p,.10,.28)-ramp(p,.66,.82));
        double discharge=ramp(p,.73,.97);
        double input=ramp(p,.01,.23);
        double current=running()?ramp(p,.18,.28)*(1-ramp(p,.66,.78)):0;
        int energized=mix(0x476C70,0xABFFF2,current);
        m.block(BASE,0,-.55,0,1.55,.19,1.26);
        m.block(DEEP,0,-.438,0,1.36,.05,1.1);
        for (int z=-1;z<=1;z+=2) {
            m.block(BRONZE,0,-.47,z*.64,1.51,.055,.07);
            m.block(COPPER,0,.16+lift,z*.64,1.59,.08,.074);
            m.block(PORCELAIN,0,.21+lift,z*.64,1.63,.042,.081);
            for(int x=-1;x<=1;x+=2) {
                m.block(FRAME,x*.74,-.135,z*.598,.106,.75,.117);
                m.block(EDGE,x*.74,-.27,z*.61,.115,.067,.135);
                m.block(BRONZE,x*.74,.069+lift,z*.61,.144,.132,.145);
                m.cube(GILT,x*.74,.215+lift,z*.61,.07);
            }
        }
        for (int s=-1;s<=1;s+=2) {
            m.block(IRON,s*.739,.154+lift,0,.105,.085,1.24);
            m.block(EDGE,s*.66,-.134,-.556,.107,.57,.08);
            if(layer==0) {
                m.block(0x3C6569,s*.732,-.135,0,.057,.57,1.06);
                m.block(0x31555B,s*.465,-.124,.604,.375,.583,.062);
                for(int i=0;i<3;i++) m.block(GASKET,s*.48,-.278+i*.133,.64,.24,.048,.035);
            }
        }
        // Feed chute, insulated crosshead and individual copper cathode fingers.
        m.block(FRAME,-1.021-.17*spread,-.04,.16,.494,.144,.563);
        for(int i=-1;i<=1;i++) m.wheel(EDGE,-1.026+i*.152-.17*spread,.04,.16,.062,.029,.515);
        for (int s=-1;s<=1;s+=2) {
            double x=s*(.302+.206*spread);
            double headY=.806+lift-lower;
            m.block(GASKET,x,headY-.035,0,.238,.147,1.03);
            m.block(PORCELAIN,x,headY+.013,0,.254,.088,1.10);
            m.block(s<0?COPPER:EDGE,x,headY+.087,0,.18,.067,1.03);
            for (int k=-2;k<=2;k++) {
                double z=.182*k;
                m.block(s<0?COPPER:0x6C97A3,x,headY-.339,z,.119,.503,.13);
                m.block(BRONZE,x,headY-.136,z,.15,.093,.151);
                m.block(energized,x,headY-.586,z,.121,.04,.134);
                m.cube(GILT,x,headY+.125,z,.056);
            }
            double routeX=s*(.57+.25*spread);
            m.block(BRONZE,routeX,.374+lift,-.52,.14,1.013,.145);
            m.block(COPPER,(x+routeX)*.5,headY+.069,-.52,Math.abs(x-routeX)+.16,.09,.143);
            m.cube(energized,routeX,.893+lift,-.52,.149);
            m.block(IRON,s*.54,.034,-.643,.23,.227,.12);
            if (improved) for(int i=0;i<3;i++) m.block(JADE,x+.069*s,headY+.03,-.21+i*.21,.096,.086,.091);
        }
        m.block(IRON,0,.506+lift,-.546,1.52,.17,.18);
        m.block(energized,0,.52+lift,-.443,.666,.056,.042);
        if (p<.63) {
            m.ingot(COPPER,-1.167*(1-input)-.052*input,.119-.448*input,.15,.92);
            gem(m,-.95*(1-input),.26-.452*input,-.193,1,false);
        }
        // The product leaves through the right gate. Copper returns on a separate rail.
        double trayX=1.053+.25*spread;
        m.block(FRAME,trayX,-.256,0,.536,.164,1.04);
        for(int i=-1;i<=1;i+=2) {
            m.block(EDGE,trayX,-.15,i*.269,.529,.042,.393);
            m.block(GASKET,trayX,-.098,i*.274,.5,.054,.324);
        }
        m.block(IRON,trayX,-.002,0,.557,.158,.061);
        if (!running() || p>=.63) {
            double at=running()?discharge:1;
            gem(m,trayX*at,-.164+.202*at,.256,1,true);
            for(int i=0;i<3;i++) m.cube(COPPER,(trayX-.108+.111*i)*at,-.127+.108*at,-.266,.106);
        }
        if (!running()) {
            for(int i=0;i<3;i++) for(int j=-1;j<=1;j++) m.cube(COPPER,trayX+i*.112-.12,.078,-.266+j*.11,.10);
            m.block(0xE26041,trayX,.203,-.286,.49,.067,.076);
        }
        double source=-.882-.18*spread;
        m.glassTube(BRONZE,-1.37,-.365,-.44,source,-.365,-.44,.119,AZURE,.93,running()?p*3:-1);
        m.glassTube(BRONZE,source,-.365,-.44,source,.15,-.44,.116,AZURE,.93,running()?p*3:-1);
        m.glassTube(BRONZE,source,.15,-.44,-.64,.15,-.44,.11,AZURE,.93,running()?p*3:-1);
        if (current>0) for(int i=0;i<23;i++) {
            double t=(p*3.8+i*.731)%1;
            double x=(i%2==0?1:-1)*(.193+.034*Math.sin(12*t+i));
            double z=-.43+.083*(i%11);
            m.cube(i%3==0?GILT:GLINT,x,-.369+.516*t,z,.019+.02*t);
        }
    }

    private void bathGlass(BenchMesh m) {
        double p=clock();
        double top=.045+.09*ramp(p,.0,.18)-.11*ramp(p,.69,.86);
        m.box(0x853CCAD3,-.655,-.405,-.53,.655,top,.53);
        m.block(0x9B8FEDEA,0,top+.003,0,1.331,.008,1.075);
        for(int s=-1;s<=1;s+=2) {
            m.block(0x41B1EFF4,0,-.141,s*.579,1.355,.596,.026);
            m.block(0x3C8FDFE6,.688*s,-.141,0,.022,.596,1.151);
            m.block(0xA2CEEEDC,s*.55,-.141,.60,.018,.565,.01);
        }
    }

    private void gem(BenchMesh m,double x,double y,double z,double size,boolean etched) {
        m.shaft(etched?0x5978AE:0x593C8C,x,y,z,.134*size,.147*size);
        m.shaft(etched?JADE:VIOLET,x,y,z+.038*size,.106*size,.101*size);
        for(int i=0;i<4;i++) m.spoke(etched?0xBCFFF1:0xE5C7FF,x,y,z+.092*size,
                i*TAU/4+.785,0,.09*size,.032*size,.022*size);
    }

    private void boiler(BenchMesh m) {
        double spread=spread(),p=clock(),pot=-.64-.215*spread;
        double turbine=.687+.243*spread, rotor=p*TAU*3;
        double draught=percent*.01;
        double flame=running()?(.74+.14*Math.sin(p*TAU*11))*Math.sqrt(draught):0;
        m.block(FRAME,pot,-.372,0,1.053,.517,1.136);
        m.block(BRONZE,pot,-.193,0,1.089,.086,1.15);
        m.block(GASKET,pot,-.368,.57,.772,.377,.031);
        m.block(COPPER,pot,-.56,.608,.903,.075,.132);
        for(int i=-3;i<=3;i++) {
            double x=pot+.093*i;
            m.cube(0x352C2E,x,-.454,.615,.087);
            if (running()) {
                double heat=.09+.205*flame*(.67+.33*Math.sin(i*25+p*TAU*7));
                m.block(0xEF6535,x,-.458+heat/2,.623,.083,heat,.085);
                m.block(0xFFE282,x,-.458+heat*.31,.667,.046,heat*.62,.051);
            }
            if (layer==0 && i%2==0) m.block(IRON,x,-.367,.701,.038,.314,.054);
        }
        m.tank(COPPER,pot,-.072,0,.505,.152);
        m.tank(IRON,pot,.672+spread*.33,0,.526,.146);
        m.rim(GILT,pot,.752+spread*.33,0,.537,.453,.08);
        m.tank(BRONZE,pot,.799+spread*.33,0,.377,.069);
        m.tank(COPPER,pot,.86+spread*.33,0,.175,.123);
        for (int i=0;i<10;i++) {
            double a=TAU*i/10;
            double dx=Math.cos(a), dz=Math.sin(a);
            m.tank(GILT,pot+dx*.451,.757+spread*.33,dz*.451,.041,.109);
            if (layer==0 || i>=5) {
                m.block(i%2==0?BRONZE:COPPER,pot+dx*.418,.282,dz*.418,.191,.637,.18);
            }
        }
        for (int i=0;i<4;i++) {
            m.rim(i==3 ? GILT : BRONZE,pot,-.024+.19*i,0,.512,.478,.027);
        }
        for(int i=-1;i<=1;i++) {
            m.tank(running()?HOT:BRONZE,pot+i*.17,.20,-.025,.058,.436);
        }
        if (running()) for(int i=0;i<18;i++) {
            double a=i*TAU/18,t=(p*3+.618*i)%1;
            m.cube(i%4==0?GILT:GLINT,pot+.243*Math.cos(a),.04+.49*t,.22*Math.sin(a),.035+.022*t);
        }
        m.block(BASE,turbine,-.476,0,.935,.274,1.15);
        m.block(EDGE,turbine,-.291,0,.854,.119,1.045);
        m.shaft(GASKET,turbine,.056,-.323,.398,.606);
        for(int i=0;i<7;i++) {
            m.wheel(i%2==0?COPPER:BRONZE,turbine,.056,-.574+i*.077,.418,.322,.05);
        }
        m.shaft(IRON,turbine,.056,.042,.282,.414);
        double rotZ=.348+.355*spread;
        m.shaft(EDGE,turbine,.056,rotZ*.5,.074,rotZ+.29);
        m.wheel(BRONZE,turbine,.056,rotZ,.491,.379,.164);
        m.wheel(COPPER,turbine,.056,rotZ+.086,.484,.424,.034);
        m.wheel(GILT,turbine,.056,rotZ+.106,.427,.405,.035);
        for (int i=0;i<12;i++) {
            double a=i*TAU/12-rotor;
            m.spoke(i%2==0?PORCELAIN:EDGE,turbine,.056,rotZ,a,.082,.407,.051,.091);
            if (i%2==0) m.shaft(i==0?HOT:GASKET,turbine+.452*Math.cos(a),.056+.452*Math.sin(a),rotZ+.11,.025,.046);
        }
        m.shaft(BRONZE,turbine,.056,rotZ,.138,.264);
        m.shaft(running()?GILT:EDGE,turbine,.056,rotZ+.135,.081,.071);
        double top=.92+spread*.33;
        int steam=running()?0xD2E0DC:0x5F787A;
        m.glassTube(COPPER,pot,top,0,turbine,top,0,.114,steam,1,running()?p*3:-1);
        m.glassTube(COPPER,turbine,top,0,turbine,.393,0,.114,steam,1,running()?p*3:-1);
        int amber=running()?GILT:IRON;
        m.block(IRON,turbine,-.423,.585,.667,.105,.081);
        m.block(amber,turbine-.279+.274*draught,-.414,.63,.548*Math.max(.015,draught),.038,.019);
        // One continuous return loop, never a second water ingredient.
        if (improved) {
            double z=-.643-.19*spread;
            m.glassTube(EDGE,turbine,.281,-.34,turbine,.281,z,.091,DEEP,.95,running()?2*p:-1);
            m.glassTube(EDGE,turbine,.281,z,pot,.281,z,.092,AZURE,.94,running()?2*p:-1);
            m.glassTube(EDGE,pot,.281,z,pot,.281,-.37,.091,AZURE,.93,running()?2*p:-1);
            for(int i=-4;i<=4;i++)
                m.block(i%2==0?0x648A92:0x426571,i*.094,.283,z,.05,.496,.339);
        } else if (running()) {
            for(int i=0;i<9;i++) {
                double t=(i*.173+p*3)%1;
                m.cube(0xBBCBD1,turbine+.047*Math.sin(i*2+t),.28+.63*t,-.617-.173*t,.088*(1-t)+.02);
            }
        }
        m.glassTube(BRONZE,pot-.633,.126,.186,pot-.633,.607,.186,.085,AZURE,.98,running()?p:-1);
        m.block(BRONZE,pot-.524,.117,.185,.276,.097,.097);
        m.block(BRONZE,pot-.524,.598,.185,.276,.097,.097);
    }

    private void boilerGlass(BenchMesh m) {
        double cx=-.64-.215*spread();
        double fill=.49-(improved?.051:.29)*ramp(clock(),.12,.8);
        m.tank(0x75367E9D,cx,fill*.5,0,.426,fill);
        m.tank(0xA249BFD0,cx,fill+.003,0,.426,.01);
        m.rim(0x3ACAEFEB,cx,.305,0,.479,.468,.624);
    }
}
