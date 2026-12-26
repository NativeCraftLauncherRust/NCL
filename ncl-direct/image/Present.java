// SPDX-License-Identifier: GPL-2.0-or-later
package ncl;

import java.nio.ByteBuffer;
import org.lwjgl.opengl.*;

public final class Present {
    private static native ByteBuffer reserve(int slot, int width, int height);
    private static native int send(int slot);
    static volatile Transfers queue;
    static int acquire() {
        if (queue == null) queue = new Transfers(Present::send);
        return queue.acquire();
    }
    static void publish() { queue.submit(); }
    static synchronized void load() {
        if (!loaded) {
            System.load("/opt/ncl/libNCLPresent.so");
            loaded = true;
        }
    }
    private static boolean loaded, disabled, announced;
    private static long next;

    public static void capture(Object source, Object main, int framebuffer, int w, int h) {
        if (source != main) return;
        Monitor.frame();
        if (Boolean.getBoolean("ncl.monitorOnly") || disabled || framebuffer <= 0 || w <= 0 || h <= 0 ||
            w > 8192 || h > 8192) return;
        if (Boolean.getBoolean("ncl.direct")) {
            Direct.finish(framebuffer);
            return;
        }
        if (w > 2048 || h > 2048) return;
        long now = System.nanoTime();
        if (next != 0 && now - next < 0) return;
        next = now + 33_333_333L;
        try {
            load();
            ByteBuffer frame = reserve(acquire(), w, h);
            if (frame == null) throw new IllegalStateException("no guest mapping");
            read(framebuffer, w, h, frame);
            publish();
            if (!announced) {
                System.err.println("NCL: Metal queued main framebuffer " + w + "x" + h);
                announced = true;
            }
        } catch (LinkageError | RuntimeException error) {
            disabled = true;
            System.err.println("NCL: retaining OpenGL presentation (" + error.getClass().getSimpleName() + ")");
        }
    }

    static void read(int framebuffer, int w, int h, ByteBuffer out) {
        int previous = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int pbo = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        int align = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
        int row = GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH);
        int skipRows = GL11.glGetInteger(GL11.GL_PACK_SKIP_ROWS);
        int skipPixels = GL11.glGetInteger(GL11.GL_PACK_SKIP_PIXELS);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, framebuffer);
        int buffer = GL11.glGetInteger(GL11.GL_READ_BUFFER);
        try {
            if (GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("incomplete framebuffer");
            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
            GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, out);
        } finally {
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, align);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, row);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, skipRows);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, skipPixels);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo);
            GL11.glReadBuffer(buffer);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previous);
        }
    }
}
