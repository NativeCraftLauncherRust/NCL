// SPDX-License-Identifier: GPL-2.0-or-later
package ncl;

import java.nio.*;
import java.util.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER_BINDING;
import static org.lwjgl.opengl.GL30.*;

// Single render-thread state for the vanilla fixed-function command encoder.
// GL constants are compile-time integers; this class never calls a GL binding.
public final class NativeState {
    private static final Map<Integer,Integer> ints = new HashMap<>();
    private static final Map<Integer,Long> pointers = new HashMap<>();
    private static final Set<Integer> enabled = new HashSet<>();
    private static final Set<Integer> textured = new HashSet<>(), coords = new HashSet<>();
    private static final Map<Integer,Integer> bindings = new HashMap<>(), attachments = new HashMap<>();
    private static final Set<String> warnings = Collections.synchronizedSet(new HashSet<String>());
    private static final Map<Integer,Deque<float[]>> stacks = new HashMap<>();
    private static final float[] color = {1,1,1,1};
    private static int active=GL_TEXTURE0, client=GL_TEXTURE0, mode=GL_MODELVIEW;
    private static int next=1, draw, read, proxyWidth, proxyHeight;
    private static boolean depthWrite=true;
    private static long lastSwap;
    private static final Map<Integer,Integer> samplers=new HashMap<>();
    private static int alpha=GL_ALWAYS, threshold, clearColor;
    private static int channel(float v) { return Math.round(Math.min(1,Math.max(0,v))*255); }
    public static void glClearColor(float r,float g,float b,float a) {
        clearColor=channel(r)|(channel(g)<<8)|(channel(b)<<16)|(channel(a)<<24);
    }
    public static void glClear(int mask) {
        if ((mask & GL_COLOR_BUFFER_BIT)!=0) Direct.clear(draw,clearColor);
    }
    public static void glAlphaFunc(int compare,float reference) {
        alpha=compare;
        threshold=channel(reference);
    }
    public static void glTexParameterf(int target,int key,float value) { glTexParameteri(target,key,(int)value); }
    public static void glTexParameteri(int target,int key,int value) {
        if(target!=GL_TEXTURE_2D) return;
        int id=glGetInteger(GL_TEXTURE_BINDING_2D);
        int flags=samplers.getOrDefault(id,3072);
        if(key==GL_TEXTURE_MAG_FILTER) flags=(flags&~512)|(value==GL_LINEAR?512:0);
        if(key==GL_TEXTURE_WRAP_S) flags=(flags&~1024)|(value==GL_REPEAT?1024:0);
        if(key==GL_TEXTURE_WRAP_T) flags=(flags&~2048)|(value==GL_REPEAT?2048:0);
        samplers.put(id,flags);
    }
    static int fragmentFlags(int tex) {
        int settings=tex==0 ? 0 : samplers.getOrDefault(tex,3072);
        if(enabled.contains(GL_ALPHA_TEST))
            settings|=4096|(threshold<<13)|(((alpha-GL_NEVER)&7)<<21);
        return settings;
    }
    static {
        ints.put(GL_UNPACK_ALIGNMENT,4);
        ints.put(GL_PACK_ALIGNMENT,4);
        ints.put(GL_DEPTH_FUNC,GL_LESS);
        ints.put(GL_MAX_TEXTURE_SIZE,2048);
        ints.put(GL_MAX_TEXTURE_UNITS,8);
        ints.put(GL_MAX_TEXTURE_IMAGE_UNITS,8);
    }
    public static void unsupported(String op) {
        if (warnings.add(op)) System.err.println("NCL Metal only: unsupported "+op);
    }
    public static void swap(long window) {
        // GLFW_NO_API has no swap interval. Bound producer rate even in menus.
        long wait=lastSwap+16666667L-System.nanoTime();
        if (wait>0 && wait<=16666667L) java.util.concurrent.locks.LockSupport.parkNanos(wait);
        lastSwap=System.nanoTime();
    }
    public static void glActiveTexture(int unit) { active=unit; }
    public static void glClientActiveTexture(int unit) { client=unit; }
    public static void glEnable(int key) {
        if(key==GL_TEXTURE_2D) textured.add(active); else enabled.add(key);
    }
    public static void glDisable(int key) {
        if(key==GL_TEXTURE_2D) textured.remove(active); else enabled.remove(key);
    }
    public static void glEnableClientState(int key) {
        if(key==GL_TEXTURE_COORD_ARRAY) coords.add(client); else enabled.add(key);
    }
    public static void glDisableClientState(int key) {
        if(key==GL_TEXTURE_COORD_ARRAY) coords.remove(client); else enabled.remove(key);
    }
    public static boolean glIsEnabled(int key) {
        return key==GL_TEXTURE_2D ? textured.contains(active) :
            key==GL_TEXTURE_COORD_ARRAY ? coords.contains(client) : enabled.contains(key);
    }
    public static void glDepthFunc(int value) { ints.put(GL_DEPTH_FUNC,value); }
    public static void glDepthMask(boolean value) { depthWrite=value; }
    public static boolean glGetBoolean(int key) { return key==GL_DEPTH_WRITEMASK ? depthWrite : glIsEnabled(key); }
    public static int glGetInteger(int key) {
        switch(key) {
            case GL_ACTIVE_TEXTURE: return active;
            case GL_CLIENT_ACTIVE_TEXTURE: return client;
            case GL_TEXTURE_BINDING_2D: return bindings.getOrDefault(active,0);
            case GL_DRAW_FRAMEBUFFER_BINDING: return draw;
            case GL_READ_FRAMEBUFFER_BINDING: return read;
            default: return ints.getOrDefault(key,0);
        }
    }
    public static int glGetError() { return 0; }
    public static String glGetString(int key) {
        if (key==GL_RENDERER) return "NCL Metal only";
        if (key==GL_VENDOR) return "NCL";
        return key==GL_VERSION ? "NCL fixed-function bridge" : "";
    }
    public static void glColor4f(float r,float g,float b,float a) {
        color[0]=r; color[1]=g; color[2]=b; color[3]=a;
    }
    public static int glGenTextures() { return next++; }
    public static void glGenTextures(int[] ids) { for(int i=0;i<ids.length;i++) ids[i]=next++; }
    public static int glGenBuffers() { return next++; }
    public static int glGenFramebuffers() { return next++; }
    public static void glBindTexture(int target,int id) {
        if(target==GL_TEXTURE_2D) bindings.put(active,id);
    }
    public static void glDeleteTextures(int id) {
        samplers.remove(id);
        bindings.values().removeIf(v -> v==id);
        attachments.values().removeIf(v -> v==id);
    }
    public static void glDeleteTextures(int[] ids) { for(int id:ids) glDeleteTextures(id); }
    public static void glBindBuffer(int target,int id) {
        if(target==GL_ARRAY_BUFFER) ints.put(GL_ARRAY_BUFFER_BINDING,id);
        if(target==0x88ec) ints.put(GL_PIXEL_UNPACK_BUFFER_BINDING,id);
    }
    public static void glDeleteBuffers(int id) {
        if(glGetInteger(GL_ARRAY_BUFFER_BINDING)==id) glBindBuffer(GL_ARRAY_BUFFER,0);
    }
    public static void glPixelStorei(int key,int value) {
        if (value<0 || (key==GL_UNPACK_ALIGNMENT && value!=1 && value!=2 && value!=4 && value!=8)) return;
        ints.put(key,value);
    }
    public static void proxy(int w,int h) {
        boolean ok=w>0 && h>0 && w<=2048 && h<=2048;
        proxyWidth=ok?w:0; proxyHeight=ok?h:0;
    }
    public static int glGetTexLevelParameteri(int target,int level,int key) {
        if(target==GL_PROXY_TEXTURE_2D) return key==GL_TEXTURE_WIDTH?proxyWidth:proxyHeight;
        Uploads.Image image=Uploads.image(glGetInteger(GL_TEXTURE_BINDING_2D));
        return image==null?0:Math.max(1,(key==GL_TEXTURE_WIDTH?image.width:image.height)>>level);
    }
    public static void glBindFramebuffer(int target,int id) {
        if(target!=GL_READ_FRAMEBUFFER) draw=id;
        if(target!=GL_DRAW_FRAMEBUFFER) read=id;
    }
    public static void glDeleteFramebuffers(int id) {
        attachments.remove(id);
        if(draw==id) draw=0;
        if(read==id) read=0;
    }
    public static void glFramebufferTexture2D(int target,int attachment,int kind,int id,int level) {
        if(attachment==GL_COLOR_ATTACHMENT0) attachments.put(target==GL_READ_FRAMEBUFFER?read:draw,id);
    }
    public static int glGetFramebufferAttachmentParameteri(int target,int attachment,int key) {
        int id=attachments.getOrDefault(target==GL_READ_FRAMEBUFFER?read:draw,0);
        return key==GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME?id:id==0?GL_NONE:GL_TEXTURE;
    }
    public static int glCheckFramebufferStatus(int target) {
        int id=target==GL_READ_FRAMEBUFFER?read:draw;
        return id==0 || attachments.getOrDefault(id,0)!=0 ? GL_FRAMEBUFFER_COMPLETE :
            GL_FRAMEBUFFER_INCOMPLETE_MISSING_ATTACHMENT;
    }
    private static void pointer(int pointer,int size,int type,int stride,int binding,
                                int n,int format,int step,long address) {
        pointers.put(pointer,address);
        ints.put(size,n); ints.put(type,format); ints.put(stride,step);
        ints.put(binding,glGetInteger(GL_ARRAY_BUFFER_BINDING));
    }
    public static void glVertexPointer(int n,int type,int step,long address) {
        pointer(GL_VERTEX_ARRAY_POINTER,GL_VERTEX_ARRAY_SIZE,GL_VERTEX_ARRAY_TYPE,GL_VERTEX_ARRAY_STRIDE,
                GL_VERTEX_ARRAY_BUFFER_BINDING,n,type,step,address);
    }
    public static void glColorPointer(int n,int type,int step,long address) {
        pointer(GL_COLOR_ARRAY_POINTER,GL_COLOR_ARRAY_SIZE,GL_COLOR_ARRAY_TYPE,GL_COLOR_ARRAY_STRIDE,
                GL_COLOR_ARRAY_BUFFER_BINDING,n,type,step,address);
    }
    public static void glTexCoordPointer(int n,int type,int step,long address) {
        if(client==GL_TEXTURE0)
            pointer(GL_TEXTURE_COORD_ARRAY_POINTER,GL_TEXTURE_COORD_ARRAY_SIZE,GL_TEXTURE_COORD_ARRAY_TYPE,
                    GL_TEXTURE_COORD_ARRAY_STRIDE,GL_TEXTURE_COORD_ARRAY_BUFFER_BINDING,n,type,step,address);
    }
    public static long glGetPointer(int key) { return pointers.getOrDefault(key,0L); }

    private static float[] unit() {
        float[] m=new float[16];
        m[0]=m[5]=m[10]=m[15]=1;
        return m;
    }
    private static Deque<float[]> stack(int kind) {
        int key=kind==GL_TEXTURE?-active:kind;
        Deque<float[]> s=stacks.computeIfAbsent(key,k->new ArrayDeque<float[]>());
        if(s.isEmpty()) s.push(unit());
        return s;
    }
    private static void multiply(float[] b) {
        Deque<float[]> s=stack(mode);
        float[] a=s.pop(), m=new float[16];
        for(int c=0;c<4;c++) for(int r=0;r<4;r++)
            for(int j=0;j<4;j++) m[4*c+r]+=a[4*j+r]*b[4*c+j];
        s.push(m);
    }
    public static void glMatrixMode(int kind) { mode=kind; }
    public static void glPushMatrix() { Deque<float[]> s=stack(mode); s.push(s.peek().clone()); }
    public static void glPopMatrix() { Deque<float[]> s=stack(mode); if(s.size()>1) s.pop(); }
    public static void glLoadIdentity() { Deque<float[]> s=stack(mode);s.pop();s.push(unit()); }
    public static void glMultMatrixf(FloatBuffer data) {
        float[] m=new float[16]; data.duplicate().get(m); multiply(m);
    }
    public static void glTranslatef(float x,float y,float z) {
        float[] m=unit();m[12]=x;m[13]=y;m[14]=z;multiply(m);
    }
    public static void glTranslated(double x,double y,double z) { glTranslatef((float)x,(float)y,(float)z); }
    public static void glScalef(float x,float y,float z) {
        float[] m=unit();m[0]=x;m[5]=y;m[10]=z;multiply(m);
    }
    public static void glScaled(double x,double y,double z) { glScalef((float)x,(float)y,(float)z); }
    public static void glRotatef(float degrees,float x,float y,float z) {
        float len=(float)Math.sqrt(x*x+y*y+z*z);
        if(len==0) return;
        x/=len; y/=len; z/=len;
        float c=(float)Math.cos(Math.toRadians(degrees)), s=(float)Math.sin(Math.toRadians(degrees)), t=1-c;
        multiply(new float[]{t*x*x+c,t*x*y+s*z,t*x*z-s*y,0,t*x*y-s*z,t*y*y+c,t*y*z+s*x,0,
                             t*x*z+s*y,t*y*z-s*x,t*z*z+c,0,0,0,0,1});
    }
    public static void glOrtho(double l,double r,double b,double t,double n,double f) {
        float[] m=unit();
        m[0]=(float)(2/(r-l));m[5]=(float)(2/(t-b));m[10]=(float)(-2/(f-n));
        m[12]=(float)(-(r+l)/(r-l));m[13]=(float)(-(t+b)/(t-b));m[14]=(float)(-(f+n)/(f-n));
        multiply(m);
    }
    private static float[] values(int key) {
        if(key==GL_CURRENT_COLOR) return color;
        return stack(key==GL_PROJECTION_MATRIX?GL_PROJECTION:key==GL_TEXTURE_MATRIX?GL_TEXTURE:GL_MODELVIEW).peek();
    }
    public static void glGetFloatv(int key,float[] dst) {
        float[] src=values(key); System.arraycopy(src,0,dst,0,Math.min(src.length,dst.length));
    }
    public static void glGetFloatv(int key,FloatBuffer dst) { dst.duplicate().put(values(key)); }
}
