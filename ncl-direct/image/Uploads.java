// SPDX-License-Identifier: GPL-2.0-or-later
package ncl;

import java.nio.*;
import java.util.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER_BINDING;
import static org.lwjgl.system.MemoryUtil.memByteBuffer;

// Render thread only. Snapshot at the original upload, while the source is alive.
public final class Uploads {
    private static final Map<Integer,byte[]> buffers = new HashMap<>();
    private static final Map<Integer,Image> images = new HashMap<>();
    private static int bytes;
    private static final int LIMIT = 96 << 20;
    static final class Image {
        final int width, height;
        final byte[] pixels;
        private Image preview;
        void forgetPreview() {
            if (preview!=null) bytes-=preview.pixels.length;
            preview=null;
        }
        Image panorama() {
            if (width<=512 && height<=512) return this;
            if (preview!=null) return preview;
            int w=Math.min(width,512), h=Math.min(height,512);
            if (w*h*4>LIMIT-bytes) throw new IllegalStateException("panorama budget");
            preview=new Image(w,h);
            bytes+=preview.pixels.length;
            for(int y=0;y<h;y++) for(int x=0;x<w;x++) {
                int src=((y*height/h)*width+x*width/w)*4;
                System.arraycopy(pixels,src,preview.pixels,(y*w+x)*4,4);
            }
            return preview;
        }
        Image(int w,int h) {
            width=w;
            height=h;
            pixels=new byte[w*h*4];
        }
    }

    static Image image(int id) { return images.get(id); }
    static ByteBuffer vertices(int id,long offset,int length) {
        byte[] data=buffers.get(id);
        if (data==null || offset<0 || length<0 || offset>data.length-length)
            throw new IllegalStateException("VBO not mirrored");
        return ByteBuffer.wrap(data,(int)offset,length).slice();
    }
    private static void removeBuffer(int id) {
        byte[] old=buffers.remove(id);
        if (old!=null) bytes-=old.length;
    }
    private static void removeImage(int id) {
        Image old=images.remove(id);
        if (old!=null) { old.forgetPreview(); bytes-=old.pixels.length; }
        Direct.invalidate(id);
    }
    public static void glDeleteBuffers(int id) {
        org.lwjgl.opengl.GL15.glDeleteBuffers(id);
        removeBuffer(id);
    }
    public static void glDeleteTextures(int id) {
        org.lwjgl.opengl.GL11.glDeleteTextures(id);
        removeImage(id);
    }
    public static void glDeleteTextures(int[] ids) {
        org.lwjgl.opengl.GL11.glDeleteTextures(ids);
        for (int id:ids) removeImage(id);
    }
    public static void glBufferData(int target,ByteBuffer source,int usage) {
        org.lwjgl.opengl.GL15.glBufferData(target,source,usage);
        if (target!=GL_ARRAY_BUFFER) return;
        int id=glGetInteger(GL_ARRAY_BUFFER_BINDING);
        removeBuffer(id);
        if (id==0 || source.remaining()>LIMIT-bytes) return;
        byte[] copy=new byte[source.remaining()];
        source.duplicate().get(copy);
        buffers.put(id,copy);
        bytes+=copy.length;
    }
    public static void glTexImage2D(int target,int level,int internal,int w,int h,int border,
                                    int format,int type,IntBuffer data) {
        if (target==GL_PROXY_TEXTURE_2D && Boolean.getBoolean("ncl.only")) { NativeState.proxy(w,h); return; }
        org.lwjgl.opengl.GL11.glTexImage2D(target,level,internal,w,h,border,format,type,data);
        if (target!=GL_TEXTURE_2D || level!=0) return;
        int id=glGetInteger(GL_TEXTURE_BINDING_2D);
        removeImage(id);
        if (id==0 || border!=0 || w<1 || h<1 || w>2048 || h>2048 || w*h*4>LIMIT-bytes ||
            glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING)!=0) return;
        Image image=new Image(w,h);
        images.put(id,image);
        bytes+=image.pixels.length;
        if (data!=null) update(id,0,0,w,h,format,type,org.lwjgl.system.MemoryUtil.memAddress(data),
                               data.remaining()*4L);
    }
    public static void glCopyTexSubImage2D(int target,int level,int dx,int dy,int x,int y,int w,int h) {
        org.lwjgl.opengl.GL11.glCopyTexSubImage2D(target,level,dx,dy,x,y,w,h);
        if (target==GL_TEXTURE_2D && level==0) removeImage(glGetInteger(GL_TEXTURE_BINDING_2D));
    }
    public static void glTexSubImage2D(int target,int level,int x,int y,int w,int h,
                                       int format,int type,long address) {
        org.lwjgl.opengl.GL11.glTexSubImage2D(target,level,x,y,w,h,format,type,address);
        if (target==GL_TEXTURE_2D && level==0 && w>0 && h>0)
            update(glGetInteger(GL_TEXTURE_BINDING_2D),x,y,w,h,format,type,address,Integer.MAX_VALUE);
    }
    private static void update(int id,int x,int y,int w,int h,int format,int type,long address,long available) {
        Image image=images.get(id);
        if (image==null) return;
        image.forgetPreview();
        Direct.invalidate(id);
        int channels=format==GL_RGBA || format==0x80e1 ? 4 : format==GL_RGB ? 3 :
            format==GL_LUMINANCE_ALPHA ? 2 : format==GL_LUMINANCE || format==GL_ALPHA || format==GL_RED ? 1 : 0;
        if (address==0 || glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING)!=0 || channels==0 ||
            (type!=GL_UNSIGNED_BYTE && !(type==0x8367 && channels==4)) ||
            x<0 || y<0 || w>image.width-x || h>image.height-y) {
            removeImage(id);
            return;
        }
        int row=glGetInteger(GL_UNPACK_ROW_LENGTH), align=glGetInteger(GL_UNPACK_ALIGNMENT);
        long stride=(((row==0?w:row)*(long)channels+align-1)/align)*align;
        long offset=glGetInteger(GL_UNPACK_SKIP_ROWS)*stride+glGetInteger(GL_UNPACK_SKIP_PIXELS)*(long)channels;
        long end=offset+(h-1)*stride+w*channels;
        if (stride<w*channels || stride>Integer.MAX_VALUE || offset<0 || end>available || end<=0) {
            removeImage(id);
            return;
        }
        ByteBuffer src=memByteBuffer(address,(int)end);
        for (int j=0;j<h;j++) {
            int p=(int)(offset+j*stride), dest=((y+j)*image.width+x)*4;
            if (format==GL_RGBA) {
                src.position(p);
                src.get(image.pixels,dest,w*4);
                continue;
            }
            for (int i=0;i<w;i++,p+=channels,dest+=4) {
                byte r=src.get(p);
                image.pixels[dest]=format==GL_ALPHA ? -1 : format==0x80e1 ? src.get(p+2) : r;
                image.pixels[dest+1]=channels>=3 ? src.get(p+1) : format==GL_ALPHA ? -1 : format==GL_RED ? 0 : r;
                image.pixels[dest+2]=format==0x80e1 ? r : channels>=3 ? src.get(p+2) :
                        format==GL_ALPHA ? -1 : format==GL_RED ? 0 : r;
                image.pixels[dest+3]=channels==4 || channels==2 || format==GL_ALPHA ? src.get(p+channels-1) : -1;
            }
        }
    }
}
