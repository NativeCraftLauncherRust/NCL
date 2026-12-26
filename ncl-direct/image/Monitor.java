// SPDX-License-Identifier: GPL-2.0-or-later
package ncl;

import java.lang.management.*;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import org.lwjgl.opengl.GL11;

public final class Monitor {
    private static native int report(int[] metrics);
    private static final AtomicInteger frames = new AtomicInteger(), longest = new AtomicInteger();
    private static volatile long last, loading;
    private static volatile int loadMs, renderer;
    private static volatile boolean active;

    public static void loading() { loading = System.nanoTime(); }
    public static void world() {
        long start = loading;
        if (start == 0) return;
        loadMs = (int)((System.nanoTime()-start)/1000000);
        loading = 0;
        System.err.println("NCL: world request to first render ms=" + loadMs);
    }

    static void frame() {
        if (!active) return;
        long now = System.nanoTime();
        if (last != 0) longest.accumulateAndGet((int)((now-last)/1000000),Math::max);
        last = now;
        frames.incrementAndGet();
        if (renderer == 0) {
            try {
                String name = String.valueOf(GL11.glGetString(GL11.GL_RENDERER));
                System.err.println("NCL: GL_RENDERER=" + name);
                String lower = name.toLowerCase(java.util.Locale.ROOT);
                renderer = Boolean.getBoolean("ncl.only") ? 4 : lower.contains("llvmpipe") || lower.contains("softpipe") ? 1 : 2;
            } catch (RuntimeException | LinkageError e) { renderer = 3; }
        }
    }

    static void start() {
        active = true;
        Thread thread = new Thread(() -> {
            try { sample(); }
            catch (Exception | LinkageError e) { System.err.println("NCL monitor unavailable " + e); }
        },"NCL diagnostics");
        thread.setDaemon(true);
        thread.start();
    }

    static int jit() {
        if (ManagementFactory.getRuntimeMXBean().getInputArguments().contains("-Xint") ||
            System.getProperty("java.vm.info","").contains("interpreted mode")) return -1;
        CompilationMXBean c = ManagementFactory.getCompilationMXBean();
        if (c == null || !c.isCompilationTimeMonitoringSupported()) return -2;
        return (int)Math.min(Integer.MAX_VALUE,c.getTotalCompilationTime());
    }

    private static void sample() throws InterruptedException {
        OperatingSystemMXBean bean = ManagementFactory.getOperatingSystemMXBean();
        com.sun.management.OperatingSystemMXBean os = bean instanceof com.sun.management.OperatingSystemMXBean
                ? (com.sun.management.OperatingSystemMXBean)bean : null;
        Runtime rt = Runtime.getRuntime();
        long before = System.nanoTime(), cpu = os == null ? -1 : os.getProcessCpuTime();
        boolean hud = true;
        try { Present.load(); } catch (LinkageError e) { hud = false; }
        System.err.println("NCL: guest JVM " + System.getProperty("java.vm.info"));
        while (true) {
            Thread.sleep(1000);
            long now = System.nanoTime(), elapsed = now-before;
            long current = os == null ? -1 : os.getProcessCpuTime();
            int usage = current<0 || cpu<0 ? -1 : (int)((current-cpu)*100.0/elapsed);
            cpu = current;
            before = now;
            long start = loading;
            Transfers q = Present.queue;
            int[] values = {(int)Math.round(frames.getAndSet(0)*1e9/elapsed),longest.getAndSet(0),
                usage,(int)((rt.totalMemory()-rt.freeMemory())>>20),(int)(rt.maxMemory()>>20),jit(),
                q==null?0:q.accepted.get(),q==null?0:q.dropped.get(),renderer,
                start==0?loadMs:-(int)((System.nanoTime()-start)/1000000),q==null?0:q.error,
                last==0?0:(int)Math.max(0,(now-last)/1000000)};
            System.err.println("NCL perf fps/maxGapMs/cpu/heapMiB/maxMiB/jitMs/ack/drop/gl/worldMs/error/idleMs " +
                    Arrays.toString(values));
            if (hud && report(values)==0) hud=false;
        }
    }
}
