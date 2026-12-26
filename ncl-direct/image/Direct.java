// SPDX-License-Identifier: GPL-2.0-or-later
package ncl;

import java.nio.*;
import java.util.HashMap;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL21.*;
import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.system.MemoryUtil.memAddress;

// Only called from the render thread. Texture references expire at frame end.
public final class Direct {
    private static native ByteBuffer commands(int slot);
    private static final boolean enabled = Boolean.getBoolean("ncl.direct");
    private static final boolean only = Boolean.getBoolean("ncl.only");
    private static boolean disabled, logged;
    private static ByteBuffer frame;
    static void invalidate(int id) { textures.remove(id); textures.remove(~id); }
    private static int retry;
    private static boolean panorama;
    public static void panorama(boolean value) {
        panorama=value;
    }
    private static int target, chunks, clients, omitted;
    private static final HashMap<Integer,Integer> textures = new HashMap<>();
    private static final int[] indices = {0,1,2,0,2,3};
    private static final float[] model = new float[16], projection = new float[16], color = new float[4];

    public static void begin(int id, int width, int height) {
        if (!enabled || disabled || id <= 0 || width < 1 || height < 1 || width > 8192 || height > 8192) return;
        if (retry>0) { retry--; return; }
        try {
            Present.load();
            ByteBuffer memory = commands(Present.acquire());
            if (memory == null) throw new IllegalStateException("no mapping");
            start(memory,id,width,height);
        } catch (RuntimeException | LinkageError ex) { fail(ex); }
    }

    static void start(ByteBuffer memory, int id, int width, int height) {
        textures.clear();
        panorama=false;
        target = id;
        chunks = clients = omitted = 0;
        frame = memory.order(ByteOrder.nativeOrder());
        frame.putInt(0).putInt(0xffefba85).putInt(0).putInt(width | (height << 16));
    }

    static void clear(int id,int rgba) {
        if (only && frame!=null && id==target) {
            frame.position(16);
            frame.putInt(4,rgba).putInt(8,0);
            textures.clear();
        }
    }

    private static void fail(Throwable ex) {
        frame = null;
        disabled = true;
        if (only) throw new IllegalStateException("Metal transfer unavailable",ex);
        System.err.println("NCL: direct disabled, resume GL next frame: " + ex);
    }

    static boolean finish(int id) {
        if (frame == null || target != id) return false;
        try {
            if (frame.getInt(8) == 0) { frame=null; return false; }
            if (frame.position()==448) throw new IllegalStateException("reserved mesh size");
            frame.putInt(0,frame.position()/4);
            Present.publish();
            if (!logged || (chunks > 0 && clients > 0 && !both)) {
                System.err.println("NCL: direct Metal VBO=" + chunks + " client=" + clients +
                    " textures=" + textures.size() + " omitted=" + omitted);
                logged = true;
                both = chunks > 0 && clients > 0;
            }
        } catch (RuntimeException | LinkageError ex) { fail(ex); }
        frame = null;
        return true;
    }
    private static boolean both;

    public static void vbo(int mode, int first, int count) { draw(mode,first,count,null); }
    public static void draw(int mode, int first, int count, ByteBuffer source) {
        if (frame != null && glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) == target && count > 0) {
            if (mode != GL_QUADS && mode != GL_TRIANGLES) {
                omitted++;
            } else {
                int active = glGetInteger(GL_ACTIVE_TEXTURE);
                int client = glGetInteger(GL_CLIENT_ACTIVE_TEXTURE);
                try {
                    glActiveTexture(GL_TEXTURE0);
                    glClientActiveTexture(GL_TEXTURE0);
                    int checkpoint=frame.position(), draws=frame.getInt(8);
                    try { encode(mode,first,count,source); }
                    catch (RuntimeException failure) {
                        frame.position(checkpoint);
                        frame.putInt(8,draws);
                        textures.values().removeIf(ref -> ref>draws);
                        throw failure;
                    }
                    if (source == null) chunks++; else clients++;
                    return; // The intercepted draw must never run on Mesa.
                } catch (RuntimeException | LinkageError ex) {
                    if (only) {
                        omitted++;
                        NativeState.unsupported("draw " + ex.getMessage());
                        return;
                    }
                    frame=null;
                    retry=30;
                    System.err.println("NCL: GL fallback for 30 frames: " + ex);
                } finally {
                    glClientActiveTexture(client);
                    glActiveTexture(active);
                }
            }
        }
        if (!only) glDrawArrays(mode,first,count);
    }

    private static void require(boolean value) {
        if (!value) throw new IllegalArgumentException("unsupported vertex layout or frame budget");
    }

    private static void encode(int mode, int first, int count, ByteBuffer source) {
        int step = mode == GL_QUADS ? 4 : 3;
        int stride = glGetInteger(GL_VERTEX_ARRAY_STRIDE);
        int buffer = glGetInteger(GL_VERTEX_ARRAY_BUFFER_BINDING);
        require(first == 0 && count % step == 0 && count <= 400000 && stride >= 12 && stride <= 128 &&
                glIsEnabled(GL_VERTEX_ARRAY) && glGetInteger(GL_VERTEX_ARRAY_SIZE)==3 &&
                glGetInteger(GL_VERTEX_ARRAY_TYPE)==GL_FLOAT && glGetInteger(GL_CURRENT_PROGRAM)==0);
        int bytes = count * stride;
        long base = glGetPointer(GL_VERTEX_ARRAY_POINTER);
        ByteBuffer data;
        if (source == null) {
            require(buffer!=0);
            data=Uploads.vertices(buffer,base,bytes);
        } else {
            require(buffer==0 && source.isDirect() && base==memAddress(source) && bytes<=source.remaining());
            data = source.slice();
        }
        data.order(ByteOrder.nativeOrder());
        int rgba = -1, uv = -1;
        if (glIsEnabled(GL_COLOR_ARRAY)) {
            rgba = Math.toIntExact(glGetPointer(GL_COLOR_ARRAY_POINTER)-base);
            require(rgba>=0 && rgba<=stride-4 && glGetInteger(GL_COLOR_ARRAY_TYPE)==GL_UNSIGNED_BYTE &&
                glGetInteger(GL_COLOR_ARRAY_SIZE)==4 && glGetInteger(GL_COLOR_ARRAY_STRIDE)==stride &&
                glGetInteger(GL_COLOR_ARRAY_BUFFER_BINDING)==buffer);
        } else glGetFloatv(GL_CURRENT_COLOR,color);
        int tex = 0;
        if (glIsEnabled(GL_TEXTURE_2D) && glIsEnabled(GL_TEXTURE_COORD_ARRAY)) {
            uv = Math.toIntExact(glGetPointer(GL_TEXTURE_COORD_ARRAY_POINTER)-base);
            require(uv>=0 && uv<=stride-8 && glGetInteger(GL_TEXTURE_COORD_ARRAY_TYPE)==GL_FLOAT &&
                glGetInteger(GL_TEXTURE_COORD_ARRAY_SIZE)==2 && glGetInteger(GL_TEXTURE_COORD_ARRAY_STRIDE)==stride &&
                glGetInteger(GL_TEXTURE_COORD_ARRAY_BUFFER_BINDING)==buffer);
            tex = glGetInteger(GL_TEXTURE_BINDING_2D);
        }
        glGetFloatv(GL_MODELVIEW_MATRIX,model);
        glGetFloatv(GL_PROJECTION_MATRIX,projection);
        int flags = (glIsEnabled(GL_DEPTH_TEST)?1:0) | (glGetBoolean(GL_DEPTH_WRITEMASK)?2:0) |
            (glIsEnabled(GL_BLEND)?4:0) | (glIsEnabled(GL_ALPHA_TEST)?8:0) |
            (((glGetInteger(GL_DEPTH_FUNC)-GL_NEVER)^1)<<4) | (glIsEnabled(GL_CULL_FACE)?128:0);
        if (only) flags |= NativeState.fragmentFlags(tex);
        int n = step==4 ? 6 : 3;
        for (int i=0;i<count;) {
            int groups = Math.min(6144/n,(count-i)/step);
            int draws = frame.getInt(8);
            int key = panorama && tex!=0 ? ~tex : tex;
            Integer ref = textures.get(key);
            Uploads.Image image=tex==0 ? null : Uploads.image(tex);
            if (tex!=0 && image==null) throw new IllegalStateException("texture not mirrored " + tex);
            if (panorama && image!=null) image=image.panorama();
            int w = ref!=null ? 0 : image==null ? 1 : image.width;
            int h = ref!=null ? ref : image==null ? 1 : image.height;
            require(draws<1024 && (ref!=null || (w>0 && w<=2048 && h>0 && h<=2048)) &&
                    frame.remaining()>=144+groups*n*40+w*h*4);
            frame.putInt(groups*n).putInt(flags|256).putInt(w).putInt(h);
            for(float f:model) frame.putFloat(f);
            for(float f:projection) frame.putFloat(f);
            for (int g=0;g<groups;g++,i+=step)
                for (int j=0;j<n;j++) vertex(data,(i+indices[j])*stride,uv,rgba);
            if (ref==null) {
                if (image==null) frame.putInt(-1);
                else frame.put(image.pixels);
                textures.put(key,draws+1);
            }
            frame.putInt(8,draws+1);
        }
    }

    private static void vertex(ByteBuffer data,int p,int uv,int rgba) {
        float x=data.getFloat(p), y=data.getFloat(p+4), z=data.getFloat(p+8);
        frame.putFloat(x).putFloat(y).putFloat(z).putFloat(1);
        frame.putFloat(uv<0?0:data.getFloat(p+uv)).putFloat(uv<0?0:data.getFloat(p+uv+4));
        for(int i=0;i<4;i++) frame.putFloat(rgba<0?color[i]:(data.get(p+rgba+i)&255)/255f);
    }
}
