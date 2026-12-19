package swordpilot;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import static swordpilot.Domain.since;

public final class PilotHud {
    private static int lastColor;
    private static boolean lastFight,lastSweep;
    private static double lastOpacity;
    private static final int ICE=0x73ebff,GOLD=0xffc773,ROSE=0xff659e;
    private static final String[] MODES={"剑斗","鞘翅锤"}, GROUPS={"仅玩家","其他生物","全部"};
    private static final ItemStack[] ICONS={new ItemStack(Items.DIAMOND_SWORD),new ItemStack(Items.MACE),
            new ItemStack(Items.PLAYER_HEAD),new ItemStack(Items.ZOMBIE_HEAD),new ItemStack(Items.ENDER_EYE)};
    private static int ink(int rgb,double a){return (int)(Math.clamp(a,0,1)*255)<<24|rgb&0xffffff;}
    private static double smooth(double f){f=Math.clamp(f,0,1);return f*f*(3-2*f);}
    public static void sky(LevelRenderState state){
        SwordPilot p=SwordPilot.INSTANCE;
        if(p.enabled||p.domain.fading)p.domain.sky(state);
    }
    public static void render(Minecraft mc,GuiGraphicsExtractor g,float partial){
        SwordPilot p=SwordPilot.INSTANCE;
        if(mc.player==null||mc.gui.screen()!=null)return;
        if(!p.enabled){
            if(p.domain.fading){
                var d=p.domain;
                double k=lastOpacity*d.tide.tail();
                if(k>.004)rim(g,g.guiWidth(),g.guiHeight(),lastColor,since(d.birth),lastFight,lastSweep,since(d.impact),k);
            }
            return;
        }
        Domain d=p.domain;
        int w=g.guiWidth(),h=g.guiHeight(),x=w/2,y=h/2;
        boolean battle=p.target!=null;
        int rgb=p.sweeping?ROSE:battle&&p.mode==SwordPilot.Mode.ELYTRA_MACE?GOLD:ICE;
        double t=since(d.birth);
        g.nextStratum();

        lastColor=rgb;lastFight=battle;lastSweep=p.sweeping;
        lastOpacity=smooth(t/.76);
        rim(g,w,h,rgb,t,battle,p.sweeping,since(d.impact),lastOpacity);
        boolean search=d.held&&!p.legacy&&!battle;
        Entity lock=battle?p.target:d.focus;
        if(search&&lock==null)corners(g,x-h/13,y-h/13,x+h/13,y+h/13,7,ink(rgb,.7));
        if(lock!=null&&lock.isAlive()&&(!battle||mc.player.hasLineOfSight(lock)))
            frame(g,mc,p,lock,w,h,rgb,partial);
        boolean observer=p.freeCameraLocked(mc);
        String title=d.popup()?(d.size==3?"知更在等待指令":"知更已锁定目标"):observer?"知更在守望  /  灵魂出窍":p.sweeping?"知更在扫荡  /  "+GROUPS[p.filter]:
            battle?"知更在操控玩家  /  "+MODES[p.mode.ordinal()]:p.legacy?"知更在待命  /  "+MODES[p.mode.ordinal()]:
            search?"知更在索敌":"知更在守望  /  星潮";
        boolean showHint=!d.popup()&&(t<3.7||search||battle||p.legacy||observer);
        String hint=!showHint?"":observer?"灵魂出窍键返回   ·   Esc 退出":p.sweeping?"Z 或右键停止   ·   Esc 退出":
            battle?p.isAiming()?"松开左键切换目标":"右键停战   ·   Esc 退出":
            p.legacy?(p.mode==SwordPilot.Mode.ELYTRA_MACE?"左键锁定   ·   Z 扫荡   ·   Esc 退出":"左键锁定   ·   Esc 退出"):
            search?"左键选招   ·   松开 Z 取消":"按住 Z 索敌   ·   "+p.bindingLabel()+" 菜单   ·   Esc 退出";
        if(t<1.5&&!battle&&!search&&!d.popup()&&!p.legacy)title="领 域 展 开    /    星 潮";
        int half=mc.font.width(title)/2+17;
        int top=7+(int)(6*(1-smooth(t*4)));
        g.fillGradient(x-half,top,x+half,top+16,0xf0090c1b,0xca15152a);
        g.fill(x-half,top+15,x+half,top+16,ink(rgb,.6));
        for(int i=0;i<3;i++){
            int chip=ink(i==0?rgb:i==1?0xfffbef:rgb,.9);
            g.fill(x-half+i*5,top+15,x-half+i*5+4,top+16,chip);
            g.fill(x+half-i*5-4,top+15,x+half-i*5,top+16,chip);
        }
        star(g,x-half+7,top+7,3,rgb,.96);
        star(g,x+half-8,top+7,3,rgb,.96);
        g.centeredText(mc.font,title,x,top+4,0xfff5f4ff);
        if(showHint){
            int a=mc.font.width(hint)/2+5;
            g.fill(x-a,top+17,x+a,top+30,0x99080915);
            g.centeredText(mc.font,hint,x,top+19,0xffd7deee);
        }
        if(d.popup()||d.closing>0&&since(d.closed)<.13)menu(mc,g,d,x,y,h);
        if(System.nanoTime()<p.noticeUntil&&!d.popup()){
            int a=mc.font.width(p.notice)/2+8;
            g.fill(x-a,h-65,x+a,h-50,0xe8111023);
            g.centeredText(mc.font,p.notice,x,h-62,p.noticeError?0xffffae99:0xfff5ebff);
        }
    }
    private static void star(GuiGraphicsExtractor g,int x,int y,int size,int c,double f){
        g.fill(x-size,y,x+size+1,y+1,ink(c,f*.75));
        g.fill(x,y-size,x+1,y+size+1,ink(c,f));
        g.fill(x-1,y-1,x+2,y+2,ink(c,f*.58));
        g.fill(x,y,x+1,y+1,ink(0xffffff,f));
    }
    private static final net.minecraft.resources.Identifier RIM=net.minecraft.resources.Identifier.parse("swordpilot:textures/gui/rim.png");
    private static void rim(GuiGraphicsExtractor g,int w,int h,int color,double t,boolean fight,boolean sweep,double hit,double opacity){
        double flash=1-smooth(hit/.42);
        double light=opacity*(.76+.07*Math.sin(t*2.2)+(fight?.10:0)+(sweep?.07:0)+.18*flash);
        int offset=(int)((1-opacity)*9);
        int tint=fight?Tide.mix(color,0xffffff,58):0xffffff;
        for(int i=0;i<4;i++){
            boolean right=(i&1)!=0,lower=i>=2;
            int x=right?w-48+offset:-offset,y=lower?h-40+offset:-offset;
            g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,RIM,x,y,right?48:0,lower?40:0,
                   48,40,48,40,96,80,ink(tint,light*(lower?.68:1)));
        }
        int side=(int)((h/2-44)*opacity),top=(int)((w/2-49)*opacity);
        int dim=ink(color,light*.34),soft=ink(color,light*.09),bright=ink(color,light*.84);
        for(int i=0;i<2;i++){
            int x=i==0?4-offset:w-5+offset;
            if(side>10){
                int mid=h/2,span=Math.max(4,side/4);
                g.fill(x-1,mid-side,x+2,mid+side,soft);
                g.fill(x,mid-side,x+1,mid+side,dim);
                g.fill(x,mid-span,x+1,mid+span,bright);
                g.fill(x-1,mid-1,x+2,mid+2,ink(Tide.mix(color,0xffffff,154),light));
            }
            if(top>0){
                int l=i==0?45:w-45-top,r=l+top,y=4-offset;
                g.fill(l,y-1,r,y+2,soft);
                g.fill(l,y,r,y+1,dim);
                int a=i==0?r-top/4:l;
                g.fill(a,y,a+top/4,y+1,bright);
            }
        }
    }
    private static void corners(GuiGraphicsExtractor g,int l,int u,int r,int b,int len,int color){
        for(int i=0;i<4;i++){
            int x=i%2==0?l:r,y=i<2?u:b;
            int dx=i%2==0?len:-len,dy=i<2?len:-len;
            g.fill(Math.min(x,x+dx),y,Math.max(x,x+dx)+1,y+1,color);
            g.fill(x,Math.min(y,y+dy),x+1,Math.max(y,y+dy)+1,color);
            g.fill(x-1,y-1,x+2,y+2,(color&0xff000000)|0xf9fdff);
        }
    }
    private static void frame(GuiGraphicsExtractor g,Minecraft mc,SwordPilot pilot,Entity e,int w,int h,int color,float pt){
        var cam=mc.gameRenderer.mainCamera();
        var pos=e.getPosition(pt);
        if(!cam.isInitialized()||pos.add(0,e.getBbHeight()*.5,0).subtract(cam.position()).dot(new Vec3(cam.forwardVector()))<=0)return;
        double l=2,r=-2,u=-2,b=2;
        var box=e.getBoundingBox().move(pos.subtract(e.position()));
        for(int i=0;i<8;i++){
            Vec3 v=mc.gameRenderer.projectPointToScreen(new Vec3((i&1)==0?box.minX:box.maxX,(i&2)==0?box.minY:box.maxY,(i&4)==0?box.minZ:box.maxZ));
            l=Math.min(l,v.x);r=Math.max(r,v.x);u=Math.max(u,v.y);b=Math.min(b,v.y);
        }
        if(l>1||r< -1||u< -1||b>1)return;
        int pad=4+(int)(7*(1-smooth(since(pilot.domain.acquired)*7)));
        int left=Math.max(5,(int)((1+l)*w*.5)-pad),right=Math.min(w-5,(int)((1+r)*w*.5)+pad);
        int top=Math.max(5,(int)((1-u)*h*.5)-pad),bottom=Math.min(h-5,(int)((1-b)*h*.5)+pad);
        int x=(left+right)/2;
        if(pilot.target==null||right-left<w*.52){
            corners(g,left,top,right,bottom,Math.min(11,(right-left)/3),ink(color,1));
            if(pilot.target==null){
                int y=top+(int)((bottom-top)*(.5+.48*Math.sin(since(pilot.domain.acquired)*4)));
                g.fill(left,y,right,y+1,ink(color,.45));
            }
        }
        String label=mc.font.plainSubstrByWidth(e.getName().getString(),85)+"  /  "+
                (pilot.target==null?Math.round(mc.player.distanceTo(e))+" m":pilot.actionLabel());
        int half=mc.font.width(label)/2+5;
        int y=top-18;
        if(y<40)y=bottom+4;
        if(y>h-42)return;
        if(half*2>=w)return;
        x=Math.clamp(x,half,w-half);
        g.fill(x-half,y,x+half,y+13,0xdc0c101f);
        g.fill(x-half,y+12,x+half,y+13,ink(color,.96));
        g.centeredText(mc.font,label,x,y+2,0xfff4f6ff);
    }
    private static void menu(Minecraft mc,GuiGraphicsExtractor g,Domain d,int x,int y,int h){
        int n=d.popup()?d.size:d.closing;
        boolean group=n==3;
        double f=d.popup()?smooth(since(d.opened)/.16):1-smooth(since(d.closed)/.13);
        if(f<.01)return;
        int width=n*68+10;
        int top=Math.min(h-103,y+28)+(int)(12*(1-f));
        int l=x-width/2;
        g.nextStratum();
        g.enableScissor(l-2,top-2,l+width+2,top+1+(int)(66*f));
        g.fillGradient(l,top,l+width,top+65,0xf00e1120,0xf5191428);
        g.outline(l,top,width,65,0xff635680);
        corners(g,l,top,l+width-1,top+64,6,0xff9b8cfd);
        for(int i=0;i<3;i++){
            int col=ink(Domain.SPECTRUM[i],.86);
            g.fill(l+8+i*5,top+8,l+11+i*5,top+10,col);
            g.fill(l+width-11-i*5,top+8,l+width-8-i*5,top+10,col);
        }
        g.centeredText(mc.font,group?"重锤扫荡  /  目标范围":"知更  /  选择招式",x,top+5,0xffe2deff);
        for(int i=0;i<n;i++){
            int u=l+6+68*i;
            boolean selected=i==d.index;
            int v=top+18-(selected?(int)(2*smooth(since(d.switched)*9)):0);
            int c=group?Domain.SPECTRUM[i]:i==0?ICE:GOLD;
            g.fillGradient(u,v,u+65,v+29,ink(c,selected?.31:.06),ink(c,selected?.11:.04));
            g.outline(u,v,65,29,ink(c,selected?.9:.22));
            if(selected){
                int a=(int)(31*smooth(since(d.switched)*8));
                g.fill(u+32-a,v+28,u+33+a,v+30,ink(c,1));
            }
            g.item(ICONS[group?i+2:i],u+4,v+6);
            g.centeredText(mc.font,(group?GROUPS:MODES)[i],u+42,v+10,selected?-1:0xffb3b5cd);
        }
        g.centeredText(mc.font,"滚轮切换 · 左键确认 · 右键取消",x,top+51,0xffc1bfd9);
        g.disableScissor();
    }
}
