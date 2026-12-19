package swordpilot;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.client.renderer.state.level.LevelRenderState;

final class Domain {
    static final int[] SPECTRUM = {0x73eeff,0xff699a,0xffc560,0xb499ff,0xfaf6ff};
    ClientLevel world;
    Entity focus;
    boolean held;
    int size,index,closing;
    long birth,opened,switched,closed,impact,acquired;
    final Tide tide=new Tide();
    boolean fading;
    private static final double[] SIN=new double[144], COS=new double[144];
    static {for(int i=0;i<144;i++){SIN[i]=Math.sin(i*2.3999632);COS[i]=Math.cos(i*2.3999632);}}
    static double sin(int i){return SIN[i];}
    static double cos(int i){return COS[i];}
    private int age;
    private double scroll;
    private final Entity[] shortlist=new Entity[6];
    private final double[] scores=new double[6];

    static double since(long start){return (System.nanoTime()-start)*1e-9;}
    boolean popup(){return size>0;}
    void dismiss(){held=false; focus=null; size=closing=0;}
    void open(int count,int initial){
        size=count;index=initial;held=false;scroll=0;
        opened=switched=System.nanoTime();
        play(SoundEvents.AMETHYST_BLOCK_CHIME,1.4f,.48f);
    }
    void scroll(double delta){
        if(scroll*delta<0)scroll=0;
        scroll+=delta;
        if(Math.abs(scroll)<.5)return;
        index=Math.floorMod(index-(int)Math.signum(scroll),size);
        scroll=0;switched=System.nanoTime();
        play(SoundEvents.NOTE_BLOCK_BIT.value(),1.05f+.25f*index,.22f);
    }
    void close(){
        closing=size;size=0;closed=System.nanoTime();held=false;focus=null;
    }
    void expand(Minecraft mc){
        world=mc.level;age=0;impact=acquired=0;fading=false;
        birth=System.nanoTime();
        tide.start(mc.player.position(),birth);
        play(SoundEvents.RESPAWN_ANCHOR_CHARGE,.66f,.53f);
    }
    void finish(){
        fading=world!=null && Minecraft.getInstance().level==world;
        if(fading){
            tide.fade();
            play(SoundEvents.TRIDENT_RETURN,.77f,.31f);
            play(SoundEvents.NOTE_BLOCK_BIT.value(),.63f,.22f);
            play(SoundEvents.AMETHYST_BLOCK_CHIME,.63f,.5f);
        }
        world=null; java.util.Arrays.fill(shortlist,null);
    }
    void strike(SwordPilot.Mode mode,boolean sweep){
        if(!sweep||since(impact)>.65)
            play(mode==SwordPilot.Mode.SWORD?SoundEvents.TRIDENT_RETURN:SoundEvents.RESPAWN_ANCHOR_CHARGE,1.5f,.32f);
        impact=System.nanoTime();
    }
    private static void play(SoundEvent sound,float pitch,float gain){
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound,pitch,gain));
    }
    void tick(Minecraft mc){
        if(world==null)return;
        age++;
        if(age==6)play(SoundEvents.WARDEN_SONIC_BOOM,.81f,.30f);
        if(age==4||age==7||age==10||age==13){
            float pitch=switch(age){case 4->.75f;case 7->1f;case 10->1.26f;default->1.5f;};
            play(SoundEvents.NOTE_BLOCK_BIT.value(),pitch,.17f);
        }
        if(age==11||age==17||age==23)play(SoundEvents.AMETHYST_BLOCK_CHIME,.85f+age*.04f,.49f);
        if(age==14)play(SoundEvents.BEACON_ACTIVATE,1.28f,.38f);
        tide.scan(world);
    }
    void sky(LevelRenderState state){
        if(fading&&tide.done())fading=false;
        if(world!=null||fading)tide.draw(state);
    }

    // Rank angular distance to the box first. Only ray-test the best six.
    void track(Minecraft mc){
        var cam=mc.gameRenderer.mainCamera();
        if(!cam.isInitialized()){focus=null;return;}
        Vec3 o=cam.position(),dir=new Vec3(cam.forwardVector());
        double aperture=Math.clamp(Math.tan(Math.toRadians(cam.getFov()*.5))*.155,.045,.18);
        int count=0;
        for(Entity e:mc.level.entitiesForRendering()){
            if(e==mc.player)continue;
            double x=e.getX()-o.x,y=e.getY()+e.getBbHeight()*.5-o.y,z=e.getZ()-o.z;
            double depth=x*dir.x+y*dir.y+z*dir.z;
            if(depth<=.01)continue;
            double limit=aperture*(focus==e?1.32:1);
            double rad=limit*depth+e.getBbWidth()+e.getBbHeight()*.55;
            if(x*x+y*y+z*z-depth*depth>rad*rad)continue;
            if(!TargetView.selectable(mc,mc.player,e,o))continue;
            var b=e.getBoundingBox();
            double dx=Math.max(0,Math.abs(x-depth*dir.x)-b.getXsize()*.5);
            double dy=Math.max(0,Math.abs(y-depth*dir.y)-b.getYsize()*.5);
            double dz=Math.max(0,Math.abs(z-depth*dir.z)-b.getZsize()*.5);
            double gap=Math.sqrt(dx*dx+dy*dy+dz*dz)/depth;
            if(gap>limit)continue;
            double score=gap+Math.min(.016,depth*.0003)-(focus==e?.014:0);
            if(gap<.0001)score=-.05+Math.min(.03,depth*.0004);
            int pos=count;
            while(pos>0&&score<scores[pos-1])pos--;
            if(pos>=shortlist.length)continue;
            int last=Math.min(count,shortlist.length-1);
            for(int j=last;j>pos;j--){shortlist[j]=shortlist[j-1];scores[j]=scores[j-1];}
            scores[pos]=score;shortlist[pos]=e;
            count=Math.min(shortlist.length,count+1);
        }
        Entity best=null;
        for(int j=0;j<count;j++){
            if(TargetView.visible(mc,mc.player,shortlist[j],true)){best=shortlist[j];break;}
        }
        if(best!=focus)acquired=System.nanoTime();
        focus=best;
    }
}
