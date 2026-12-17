package io.github.tki_sor.veilmatics.simulation;

import java.util.Arrays;

/// Rigid sectors are supported by the actual parts in their own plane. A long
/// arm buys inertia, not power: the clutch limits shaft work independently.
public final class InertiaRotor {
    public static final int DECKS=12, SPOKE=1, RIM=3;
    public static final int AXLE=1, DETACHED=2, BALANCE=3, OVERSIZE=4, NO_RIM=5;
    public static final InertiaRotor EMPTY=new InertiaRotor(new int[0],0,NO_RIM);
    private static final int W=9, AREA=W*W;
    private final int[] cells;
    private final byte[] edge;
    private final double[] radius;
    private final int fault, capacity, decks, height;
    private final int[][] counter;
    private int badDeck;
    public static int cell(int x,int y,int z,int mass){return ((((y-1)*W+z+4)*W+x+4)<<2)|mass;}
    private static int loc(int w){return w>>>2;}
    public static int x(int w){return loc(w)%W-4;}
    public static int y(int w){return loc(w)/AREA+1;}
    public static int z(int w){return loc(w)/W%W-4;}
    public static int mass(int w){return w&3;}
    public static InertiaRotor build(int[] packed,int height,int reported){
        if(height<0||height>DECKS||packed.length>DECKS*AREA)return EMPTY;
        return new InertiaRotor(packed.clone(),height,reported);
    }
    private InertiaRotor(int[] values,int h,int reported){
        Arrays.sort(values);cells=values;edge=new byte[values.length];radius=new double[DECKS+1];counter=new int[DECKS+1][2];height=h;
        int invalid=reported,sum=0,used=0;boolean hasRim=false;
        int[] lookup=new int[DECKS*AREA]; Arrays.fill(lookup,-1);
        for(int i=0;i<cells.length;i++){
            int w=cells[i],id=loc(w),x=x(w),y=y(w),z=z(w),m=mass(w);
            if(id>=lookup.length||y>DECKS||x==0&&z==0||m!=RIM&&m!=SPOKE||lookup[id]>=0){invalid=OVERSIZE;continue;}
            if(y>h&&invalid==0)invalid=AXLE;
            lookup[id]=i;sum+=400*m*(x*x+z*z);hasRim|=m==RIM;
            counter[y][0]+=m*x;counter[y][1]+=m*z;
            if(radius[y]==0)used++;
            radius[y]=Math.max(radius[y],Math.hypot(x,z)+(m==RIM?.51:.30));
        }
        boolean[] visited=new boolean[cells.length];int[] queue=new int[cells.length];int n=0;
        for(int i=0;i<cells.length;i++){
            int w=cells[i],y=y(w),x=x(w),z=z(w);if(y>DECKS)continue;
            if(Math.abs(x)+Math.abs(z)==1){queue[n++]=i;visited[i]=true;}
            if(x>-4&&(index(lookup,x-1,y,z)>=0||x==1&&z==0))edge[i]|=1;
            if(x<4&&(index(lookup,x+1,y,z)>=0||x==-1&&z==0))edge[i]|=2;
            if(z>-4&&(index(lookup,x,y,z-1)>=0||z==1&&x==0))edge[i]|=4;
            if(z<4&&(index(lookup,x,y,z+1)>=0||z==-1&&x==0))edge[i]|=8;
        }
        for(int q=0;q<n;q++){
            int i=queue[q],w=cells[i],x=x(w),y=y(w),z=z(w);
            for(int side=0;side<4;side++)if((edge[i]&(1<<side))!=0){
                int k=index(lookup,x+(side==0?-1:side==1?1:0),y,z+(side==2?-1:side==3?1:0));
                if(k>=0&&!visited[k]){visited[k]=true;queue[n++]=k;}
            }
        }
        if(invalid==0&&n!=cells.length)invalid=DETACHED;
        for(int i=1;i<=h;i++)if(counter[i][0]!=0||counter[i][1]!=0){badDeck=i;if(invalid==0)invalid=BALANCE;break;}
        if(invalid==0&&!hasRim)invalid=NO_RIM;
        fault=invalid;capacity=sum;decks=used;
    }
    private static int index(int[] map,int x,int y,int z){return map[loc(cell(x,y,z,0))];}
    public boolean operating(){return fault==0;}
    public int fault(){return fault;}public int height(){return height;}public int decks(){return decks;}
    public int size(){return cells.length;}public int capacity(){return capacity;}
    public int tile(int index){return cells[index];}public int joins(int index){return edge[index];}
    public int[] pack(){return cells.clone();}public double radius(int y){return radius[y];}
    public int imbalanceDeck(){return badDeck;}public int torqueX(int y){return counter[y][0];}public int torqueZ(int y){return counter[y][1];}
    /// Impulse retained by the actual mass that stayed on the shaft. Replacing a
    /// removed weight cannot refill the wheel, even if the new rated size matches.
    public int sharedCapacity(InertiaRotor newer){
        int a=0,b=0,sum=0;while(a<size()&&b<newer.size()){
            int first=cells[a],second=newer.cells[b],i=loc(first),j=loc(second);
            if(i<j)a++;else if(j<i)b++;else{
                int x=x(first),z=z(first);sum+=400*Math.min(mass(first),mass(second))*(x*x+z*z);a++;b++;
            }
        }return sum;
    }
}
