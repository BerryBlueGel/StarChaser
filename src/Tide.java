package swordpilot;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle.Layer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

// All light samples are in world space. The camera supplies only view culling and billboard rotation.
final class Tide {
    private static final int R=24, CAP=460;
    private static final Identifier PIXEL=Identifier.parse("swordpilot:spark");
    private static final Vector3f TINT=new Vector3f(.062f,.021f,.236f);
    private static final int[] COLORS={0x23eaff,0x28ffcf,0x4586ff,0xa058ff,0xff359d,0xff597d,0xffaa24,0xffea53};
    private static final Identifier GRID=Identifier.parse("swordpilot:arcade");
    private net.minecraft.client.renderer.texture.TextureAtlasSprite grid,spark;
    private static final Quaternionf[] PLANE={new Quaternionf().rotationX(-1.5707963f),new Quaternionf().rotationX(1.5707963f),
        new Quaternionf().rotationY(1.5707963f),new Quaternionf().rotationY(-1.5707963f),new Quaternionf(),new Quaternionf().rotationY(3.14159265f)};


    private static final class Band {
        final float[] x=new float[CAP],y=new float[CAP],z=new float[CAP],dist=new float[CAP];
        final byte[] plane=new byte[CAP],edge=new byte[CAP];
        int n;
    }
    private final Band[] bands=new Band[R+3];
    private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
    private final QuadParticleRenderState extra=new QuadParticleRenderState();
    private Vec3 center;
    private int scanned;
    private long birth,exit;
    private float peak,releaseSky;
    private static float ease(double t){
        float a=(float)Math.clamp(t,0,1);
        return a*a*(3-2*a);
    }
    private static float envelope(double t){
        return ease(t/1.5)*(.89f-.23f*ease((t-1.47)/1.08)+.025f*(float)Math.sin(t*1.42));
    }
    private QuadParticleRenderState quads;
    private Quaternionf rotation;
    private float u,v,ox,oy,oz,fx,fy,fz;
    private int emitted;
    private boolean closing;

    Tide(){for(int i=0;i<bands.length;i++)bands[i]=new Band();}
    void start(Vec3 point,long now){
        birth=now;exit=0;closing=false;center=point;scanned=-1;
        for(var b:bands)b.n=0;
    }
    void fade(){
        releaseSky=envelope(Domain.since(birth));
        peak=(float)Math.clamp((Domain.since(birth)-.15)*13,2,R);

        closeTick=-1;closing=true;exit=System.nanoTime();
    }
    boolean done(){return closing&&Domain.since(exit)>=.92;}
    double tail(){return closing?1-ease(Domain.since(exit)/.92):1;}
    // Scan each loaded column once, spread over the outward pass. No block lookups in the steady state.
    void scan(ClientLevel world){
        if(closing||scanned>=R)return;
        int goal=Math.min(R,Math.min(scanned+2,3+(int)(Domain.since(birth)*13)));
        scanTo(world,goal);
    }
    private void scanTo(ClientLevel world,int goal){
        int cx=(int)Math.floor(center.x),cy=(int)Math.floor(center.y),cz=(int)Math.floor(center.z);
        for(int x=cx-goal;x<=cx+goal;x++)for(int z=cz-goal;z<=cz+goal;z++){
            double dx=x+.5-center.x,dz=z+.5-center.z;
            double flat=dx*dx+dz*dz;
            if(flat>goal*goal||scanned>=0&&flat<=scanned*scanned||!world.getChunkSource().hasChunk(x>>4,z>>4))continue;
            for(int y=cy+(closing?8:15);y>=cy-6;y--){
                var block=world.getBlockState(pos.set(x,y,z));
                if(block.isAir()||block.getCollisionShape(world,pos).isEmpty())continue;
                int sy=y>=cy+1?-1:1;
                if(world.getBlockState(pos.set(x,y+sy,z)).isAir())
                    add(dx,y+.5-center.y+sy*.509,dz,0,sy,world,x,y,z);
                int sx=dx>0?-1:1,sz=dz>0?-1:1;
                if(world.getBlockState(pos.set(x+sx,y,z)).isAir())
                    add(dx+sx*.509,y+.5-center.y,dz,1,sx,world,x,y,z);
                if(world.getBlockState(pos.set(x,y,z+sz)).isAir())
                    add(dx,y+.5-center.y,dz+sz*.509,2,sz,world,x,y,z);
            }
        }
        scanned=goal;
    }
    private void add(double x,double y,double z,int face,int sign,ClientLevel world,int bx,int by,int bz){
        float dist=(float)Math.sqrt(x*x+y*y+z*z);
        if(dist>R+1)return;
        var b=bands[(int)dist];
        if(b.n==CAP)return;
        int i=b.n++;
        b.x[i]=(float)x;b.y[i]=(float)y;b.z[i]=(float)z;
        b.dist[i]=dist;
        b.plane[i]=(byte)(face*2+(sign<0?1:0));
        int mask=0;
        for(int side=0;side<4;side++){
            int d=side%2==0?-1:1;
            int da=side<2?d:0,db=side>=2?d:0;
            int xx=bx+(face==1?0:da),yy=by+(face==0?0:db),zz=bz+(face==2?0:face==1?da:db);
            if(world.getBlockState(pos.set(xx,yy,zz)).isAir())mask|=1<<side;
        }
        b.edge[i]=(byte)mask;
    }

    void draw(LevelRenderState state){
        if(done())return;
        double t=Domain.since(birth);
        float fade=(float)tail();
        float amount=closing?releaseSky*fade:envelope(t);
        var sky=state.skyRenderState;
        if(sky.skyColor!=null){
            sky.skyColor=new Vector3f(sky.skyColor).lerp(TINT,amount);
            sky.starBrightness+=amount*(1-sky.starBrightness)*.86f;
            var camera=state.cameraRenderState;
            var fog=camera.fogData;
            if(fog!=null&&fog.color!=null&&camera.fogType==net.minecraft.world.level.material.FogType.ATMOSPHERIC){
                // Tint only the existing horizon. Do not alter view distance or fluid effects.
                var col=new org.joml.Vector4f(fog.color);
                float k=amount*.76f;
                col.x+=(.28f-col.x)*k;col.y+=(.105f-col.y)*k;col.z+=(.50f-col.z)*k;
                fog.color=col;
            }
        }
        var mc=Minecraft.getInstance();
        Camera c=mc.gameRenderer.mainCamera();
        if(!c.isInitialized())return;
        var atlas=mc.getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES);
        grid=atlas.getSprite(GRID);
        spark=atlas.getSprite(PIXEL);
        var sprite=spark;
        u=sprite.getU(.5625f);v=sprite.getV(.5625f);
        rotation=c.rotation();

        var f=c.forwardVector();fx=f.x();fy=f.y();fz=f.z();
        // The returning shell always uses the interpolated live avatar, including in third person.
        if(closing&&mc.player==null)return;
        Vec3 pivot=closing?mc.player.getPosition(mc.getDeltaTracker().getGameTimeDeltaPartialTick(false)):center;
        ox=(float)(pivot.x-c.position().x);oy=(float)(pivot.y-c.position().y);oz=(float)(pivot.z-c.position().z);
        quads=null;
        for(var group:state.particlesRenderState.particles)if(group instanceof QuadParticleRenderState q){quads=q;break;}
        if(quads==null){extra.clear();quads=extra;}
        emitted=0;
        float radius=closing?Math.min(16,peak)*fade:(float)((t-.15)*13);
        if(radius>0&&radius<R+5){
            float alpha=closing?ease(fade*4)*ease((1-fade)*9):ease(radius/1.5)*ease((R+4-radius)/5);
            spin(t);
            if(!closing){
                for(int j=Math.max(0,(int)radius-5);j<=Math.min(bands.length-1,(int)radius+1);j++){
                    var b=bands[j];
                    for(int k=0;k<b.n&&emitted<1850;k++){
                        float x=ox+b.x[k],y=oy+b.y[k],z=oz+b.z[k];
                        float depth=x*fx+y*fy+z*fz;
                        if(depth<-.3f||depth*depth*7+2<x*x+y*y+z*z)continue;
                        surface(x,y,z,b.plane[k],radius-b.dist[k],k*31+j*17,alpha,t,b.edge[k]);
                    }
                }
            }else retract(mc,pivot,c.position(),radius,alpha,t);
            // Broken arcs of small cubes travel with the crest, including over open air.
            for(int i=0;i<132&&emitted<1930;i++){
                float r=radius*(.78f+.03f*(i%8));
                float x=ox+r*(float)Domain.cos(i),z=oz+r*(float)Domain.sin(i);
                float y=oy+.22f+.017f*(i%19)*r;
                float size=.024f+.004f*r;
                int tone=COLORS[(i/3)&7];
                if(i%3==0){
                    cube(x,y,z,size,mix(tone,0xfff4db,68),.92f*alpha,i&7);
                    float trail=r*.035f;
                    dot(x-trail*(float)Domain.cos(i),y+size,z-trail*(float)Domain.sin(i),size,tone,alpha*.72f,true);
                }else dot(x,y,z,size,tone,alpha*.83f,true);
            }
        }
        // Lingering glints at cached surface locations. No new terrain queries.
        if(!closing&&radius>4){
            for(int j=3;j<bands.length&&j<radius-2;j++){
                var b=bands[j];
                if(b.n==0)continue;
                for(int k=0;k<4;k++){
                    double phase=t*.56+j*.38197+k*.234;
                    int cycle=(int)phase;
                    float glow=(float)(1-Math.abs(2*(phase-cycle)-1));
                    if(glow<.22f)continue;
                    int i=Math.floorMod(cycle*79+k*53+j*31,b.n);
                    dot(ox+b.x[i],oy+b.y[i],oz+b.z[i],.045f,COLORS[(k+j+cycle)&7],glow*.75f,true);
                }
            }
        }
        // Fixed constellations: only a handful are in view. They do not follow the player's gaze.
        if(!closing)for(int i=0;i<96;i++){
            float r=3+(i*13%21);
            if(r>radius)continue;
            float y=(i*17%30)*.45f+.23f*(float)Math.sin(i+t*1.45);
            float alpha=(.51f+.37f*(float)Math.sin(t*2+i*7))*fade;
            float sx=ox+(float)Domain.cos(i)*r,sy=oy+y,sz=oz+(float)Domain.sin(i)*r;
            dot(sx,sy,sz,.032f+(i%4)*.012f,COLORS[i&7],alpha,true);
        }
        // Travelling beyond the launch area should not leave the sky empty.
        var eye=c.position();
        if(!closing&&radius>R&&eye.distanceToSqr(center)>225){
            int gx=(int)Math.floor(eye.x/8),gy=(int)Math.floor(eye.y/8),gz=(int)Math.floor(eye.z/8);
            for(int x=gx-2;x<=gx+2;x++)for(int z=gz-2;z<=gz+2;z++)for(int y=gy-1;y<=gy+2;y++){
                int seed=(x*73291^z*19363^y*83491);
                float dx=(float)(x*8+(seed&31)*.25-eye.x);
                float dz=(float)(z*8+((seed>>5)&31)*.25-eye.z);
                float dy=(float)(y*8+((seed>>10)&31)*.25-eye.y);
                float light=1-(dx*dx+dy*dy+dz*dz)/220;
                if(light>.05f)dot(dx,dy,dz,.043f,COLORS[seed&7],light*(.58f+.31f*(float)Math.sin(seed+t*2)),true);
            }
        }
        if(closing){
            float a=ease(fade*4)*ease((1-fade)*7);
            for(int i=0;i<144;i++){
                float r=radius*(.42f+i%8*.07f);
                float h=(i-71.5f)/72;
                float flat=r*(float)Math.sqrt(1-h*h);
                float x=ox+flat*(float)Domain.cos(i),y=oy+1.2f+r*h,z=oz+flat*(float)Domain.sin(i);
                dot(x,y,z,.012f*r,COLORS[i&7],a,true);
            }
        }
        if(quads==extra&&!extra.isEmpty())state.particlesRenderState.add(extra);
        quads=null;
    }
    // Six world-space square faces per orientation. Submit only faces turned to the camera.
    private final Quaternionf[] faces=new Quaternionf[48];
    private final Vector3f[] normals=new Vector3f[48];
    private final Quaternionf spin=new Quaternionf();
    {
        for(int f=0;f<48;f++){faces[f]=new Quaternionf();normals[f]=new Vector3f();}
    }
    private void spin(double t){
        for(int j=0;j<8;j++){
            int i=j*6;
            spin.rotationYXZ((float)(t*(j%2==0?1.4:-1.25)+j*.8),.4f*(float)Math.sin(t*2+j),.16f*(j-3));
            for(int n=0;n<4;n++)faces[i+n].set(spin).rotateY(n*1.57079633f);
            faces[i+4].set(spin).rotateX(-1.57079633f);
            faces[i+5].set(spin).rotateX(1.57079633f);
            for(int f=i;f<i+6;f++)normals[f].set(0,0,1).rotate(faces[f]);
        }
    }
    static int mix(int a,int b,int k){
        int m=256-k;
        return ((((a&0xff00ff)*m+(b&0xff00ff)*k)>>>8)&0xff00ff)|
               ((((a&0xff00)*m+(b&0xff00)*k)>>>8)&0xff00);
    }
    private void cube(float x,float y,float z,float size,int rgb,float a,int variant){
        float d=x*fx+y*fy+z*fz;
        if(a<.045f||d<.42f||d*d*6<x*x+y*y+z*z||emitted>=1930)return;
        size=Math.min(size,d*.021f);
        quad(x*1.015f,y*1.015f,z*1.015f,size*1.69f,rgb,a*.095f);
        for(int j=variant*6;j<variant*6+6;j++){
            var n=normals[j];
            if(n.dot(x,y,z)>=-size)continue;
            var q=faces[j];
            float light=.78f*n.y-.48f*n.x+.12f*n.z;
            int c=light>.28f?mix(rgb,0xffffff,(int)(175*light)):mix(rgb,0x18093a,(int)(115*(.28-light)));
            quads.add(Layer.TRANSLUCENT,x+n.x*size,y+n.y*size,z+n.z*size,q.x,q.y,q.z,q.w,size,
                      u,u,v,v,((int)(a*255)<<24)|c,0xf000f0);
            emitted++;
        }
    }
    private void surface(float x,float y,float z,int normal,float delta,int seed,float alpha,double t,int edges){
        if(delta<-.96f||delta>4.65f||emitted>1880)return;
        float heat=alpha*ease((delta+.96f)/.94f)*ease((4.65f-delta)/4.12f);
        if(heat<.02f)return;
        var q=PLANE[normal];
        float crest=ease(1.28f-Math.abs(delta-.22f));
        float flicker=.92f+.08f*(float)Math.sin(seed+t*13);
        float level=heat*flicker*(edges==0?.72f+.28f*crest:1);
        float u0=((seed>>1)&3)*.25f,v0=((seed>>3)&3)*.25f;
        boolean flip=(seed&1)==0;
        quads.add(Layer.TRANSLUCENT,x,y,z,q.x,q.y,q.z,q.w,.4998f,
            grid.getU(u0+(flip?0:.25f)),grid.getU(u0+(flip?.25f:0)),grid.getV(v0),grid.getV(v0+.25f),
            ((int)(level*247)<<24)|0xffffff,0xf000f0);
        emitted++;
        int axis=normal>>1;
        float sign=normal%2==0?1:-1;
        for(int s=0;s<4;s++)if((edges&(1<<s))!=0){
            float edge=s%2==0?-.4375f:.4375f;
            for(int j=0;j<8;j++){
                float a=(j-3.5f)*.125f;
                float du=s<2?edge:a,dv=s<2?a:edge;
                float px=x+(axis==1?sign*.028f:du);
                float py=y+(axis==0?sign*.028f:dv);
                float pz=z+(axis==2?sign*.028f:axis==1?du:dv);
                dot(px,py,pz,.126f,COLORS[(seed+j/2)&7],heat*(.74f+.25f*(float)Math.sin(t*15+j)),true);
            }
        }
        for(int j=0;j<(crest>.28f?6:2);j++){
            int bits=(seed+j*7919)*1103515245;
            float u=((bits>>>14&7)-3.5f)/8,v=((bits>>>6&7)-3.5f)/8;
            float lift=.034f;
            boolean chip=j==0&&(bits>>>21&1)==0;
            if(chip)lift+=.39f*ease((delta+.4f)*.61f);
            float px=x+(axis==1?lift*sign:u);
            float py=y+(axis==0?lift*sign:v);
            float pz=z+(axis==2?lift*sign:axis==1?u:v);
            int rgb=COLORS[(bits>>>17)&7];
            if(j>=2)rgb=(bits&2)==0?0xffb333:0x55eeff;
            float a=heat*(.73f+.27f*(float)Math.sin(bits%59+t*12))*(j>=2?crest:1);
            dot(px,py,pz,.116f+.046f*crest,rgb,a,true);
            if(chip&&a>.24f)cube(px,py,pz,.036f,mix(rgb,0xffefc7,135),a,bits&7);
        }
    }
    // Cache world-aligned terrain around the live avatar while closing.
    private int rx,ry,rz;
    private int closeTick=-1;
    private void retract(Minecraft mc,Vec3 pivot,Vec3 eye,float r,float alpha,double time){
        if(r<.2f||alpha<.02f)return;
        int cx=(int)Math.floor(pivot.x),cy=(int)Math.floor(pivot.y),cz=(int)Math.floor(pivot.z);
        if(closeTick<0||mc.player.tickCount!=closeTick&&(Math.abs(rx-cx)+Math.abs(ry-cy)+Math.abs(rz-cz)>3)){
            rx=cx;ry=cy;rz=cz;
            closeTick=mc.player.tickCount;
            center=new Vec3(cx+.5,cy,cz+.5);
            for(var b:bands)b.n=0;
            scanned=-1;
            scanTo(mc.level,Math.min(20,(int)r+5));
        }
        float dx=(float)(center.x-eye.x),dy=(float)(center.y-eye.y),dz=(float)(center.z-eye.z);
        float shift=(float)center.distanceTo(pivot);
        for(int j=Math.max(0,(int)(r-shift-2));j<=Math.min(scanned+1,r+shift+5)&&emitted<1630;j++){
            var b=bands[j];
            for(int k=0;k<b.n;k++){
                float x=dx+b.x[k],y=dy+b.y[k],z=dz+b.z[k];
                float depth=x*fx+y*fy+z*fz;
                if(depth<-.3f||depth*depth*7+2<x*x+y*y+z*z)continue;
                float dist=(float)Math.sqrt((x-ox)*(x-ox)+(y-oy)*(y-oy)+(z-oz)*(z-oz));
                surface(x,y,z,b.plane[k],dist-r,k*31+j*17,alpha,time,b.edge[k]);
            }
        }
    }
    private void dot(float x,float y,float z,float size,int color,float alpha,boolean glow){
        if(emitted>=1950||alpha<.035f)return;
        float depth=x*fx+y*fy+z*fz;
        if(depth<.34f||depth*depth*10<x*x+y*y+z*z)return;

        quads.add(Layer.TRANSLUCENT,x,y,z,rotation.x,rotation.y,rotation.z,rotation.w,size*1.68f,
                spark.getU0(),spark.getU1(),spark.getV0(),spark.getV1(),((int)(alpha*255)<<24)|color,0xf000f0);
        emitted++;
        if(glow&&alpha>.6f)quad(x*.99955f,y*.99955f,z*.99955f,size*.23f,0xfffcf3,alpha);
    }
    private void quad(float x,float y,float z,float size,int color,float alpha){
        quads.add(Layer.TRANSLUCENT,x,y,z,rotation.x,rotation.y,rotation.z,rotation.w,size,
                  u,u,v,v,((int)(alpha*255)<<24)|color,0xf000f0);
        emitted++;
    }
}
