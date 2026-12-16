import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/// Pixel dies for the field consoles. Run "java tools/TwinWellDie.java" at
/// the repository root. One texture per machine, no generated item assets.
class TwinWellDie {
    static final Path DIR = Path.of("src/main/resources/assets/veilmatics/textures/gui/process");
    static final int SEAM = 0x0B1720, INK = 0x12232B, BACK = 0x1B3440, RECESS = 0x0D1F28;
    static final int STEEL = 0x2D4854, RIM = 0x49616C, LIP = 0x71868B, BRIGHT = 0xAEC3BF;
    static final int COPPER = 0xB27448, EDGE = 0xE3AD72, BASE = 0x644239, BLUE = 0x538C98;
    static final int COLD = 0x88CFCC, SHADE = 0x275761;
    private final BufferedImage sheet = new BufferedImage(204,122,BufferedImage.TYPE_INT_ARGB);

    private void rect(int x, int y, int w, int h, int c) {
        for (int i=y;i<y+h;i++) for (int j=x;j<x+w;j++) sheet.setRGB(j,i,c|0xFF000000);
    }

    private void tray(int x, int y, int w, int h, int body) {
        rect(x,y,w,h,SEAM);
        rect(x+1,y+1,w-2,h-2,body);
        rect(x+2,y+1,w-4,1,RIM);
        rect(x+1,y+2,1,h-4,STEEL);
        rect(x+1,y+h-2,w-2,1,INK);
    }

    private void cast(int x, int y, int w, int h, int light, int face, int shadow) {
        rect(x,y,w,h,SEAM);
        rect(x+1,y+1,w-2,h-2,shadow);
        rect(x+1,y+1,w-3,h-4,face);
        rect(x+2,y+1,w-4,1,light);
        rect(x+1,y+2,1,h-5,light);
    }

    private void lug(int x, int y) {
        rect(x-1,y-1,3,3,SEAM);
        rect(x-1,y-1,2,2,LIP);
        rect(x-1,y-1,1,1,BRIGHT);
    }

    private void well(boolean hot) {
        int c=hot?176:28, face=hot?COPPER:BLUE, light=hot?EDGE:COLD, shade=hot?BASE:SHADE;
        tray(c-23,20,46,97,BACK);
        rect(c-21,34,42,54,INK);
        rect(c-20,35,40,52,RECESS);
        for(int i=0;i<=16;i++) {
            int w=i%4==0?6:3;
            int ink=i%4==0?LIP:STEEL;
            rect(c-14-w,85-i*3,w,1,ink);
            rect(c+14,85-i*3,w,1,ink);
        }
        rect(c-10,35,20,52,SEAM);
        rect(c-9,36,18,50,0x102430);
        rect(c-8,37,2,48,0x223D47);
        rect(c+5,37,3,48,0x192D38);
        for(int sign:new int[]{-1,1}) {
            int p=c+(sign<0?-13:10);
            rect(p,35,3,52,STEEL);
            rect(p,37,1,48,RIM);
            for(int yy:new int[]{39,80}) rect(p,yy,3,3,LIP);
            lug(c+sign*18,27);
        }
        cast(c-14,31,28,6,light,face,shade);
        cast(c-14,85,28,6,light,face,shade);
        rect(c-21,103,42,1,INK);
        rect(c-20,104,40,1,STEEL);
    }

    private void make(boolean generator) throws IOException {
        rect(0,0,204,122,SEAM);
        rect(1,1,202,120,STEEL);
        rect(2,2,200,118,INK);
        rect(3,3,198,116,BACK);
        tray(4,3,196,16,INK);
        for (int x:new int[]{9,192}) lug(x,11);
        well(false);
        well(true);
        tray(56,20,92,59,INK);
        for (boolean hot : new boolean[]{false,true}) {
            int x=hot?126:48;
            int light=hot?EDGE:COLD, face=hot?COPPER:BLUE, shade=hot?BASE:SHADE;
            cast(x,42,30,12,light,face,shade);
            rect(x+2,45,26,6,SEAM);
            rect(x+2,46,26,4,shade);
            for(int i:new int[]{0,22}) {
                int p=x+i;
                cast(p,40,8,16,LIP,RIM,STEEL);
                rect(p+3,43,2,10,face);
            }
            for (int i=0;i<3;i++) {
                int p=hot?132+4*i:62+4*i;
                rect(p,45,1,6,STEEL);
            }
            lug(hot?142:61,25);
            lug(hot?142:61,73);
        }
        cast(75,33,54,30,LIP,RIM,STEEL);
        tray(78,35,48,25,RECESS);
        for (int y:new int[]{39,46,53}) {
            rect(76,y,2,3,BLUE);
            rect(126,y,2,3,COPPER);
        }
        if (generator) {
            // The two banks of thermoelectric junctions face one another.
            for (int i=0;i<5;i++) {
                int x=83+8*i;
                rect(x,32,6,3,SEAM);
                rect(x+1,32,4,2,i<2?BLUE:COPPER);
                rect(x,60,6,3,SEAM);
                rect(x+1,60,4,2,i<2?BLUE:COPPER);
            }
        } else {
            for(int x:new int[]{83,116}) {
                cast(x,30,5,7,EDGE,COPPER,BASE);
                cast(x,58,5,7,EDGE,COPPER,BASE);
            }
        }
        tray(56,81,92,36,INK);
        rect(63,94,78,9,SEAM);
        rect(64,95,76,7,STEEL);
        rect(65,96,74,5,RECESS);
        for(int i=0;i<=8;i++) rect(65+(73*i)/8,101,1,i%2==0?3:1,i%2==0?LIP:RIM);
        lug(61,111);
        lug(142,111);
        ImageIO.write(sheet,"png",DIR.resolve(generator?"thermal_console.png":"quench_console.png").toFile());
    }

    public static void main(String[] args) throws IOException {
        new TwinWellDie().make(false);
        new TwinWellDie().make(true);
    }
}
