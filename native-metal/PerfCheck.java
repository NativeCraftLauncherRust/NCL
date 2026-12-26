// SPDX-License-Identifier: GPL-2.0-or-later
package ncl;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class PerfCheck {
    static volatile long result;
    static long hot(long x) {
        for(int i=0;i<50;i++) x=(x*31)^i;
        return x;
    }
    public static void main(String[] args) throws Exception {
        int initial = Monitor.jit();
        for(int i=0;i<100000;i++) result += hot(i);
        int after = Monitor.jit();
        System.out.println("guest compilation ms " + initial + " -> " + after + " result=" + result);
        if (args.length>0) {
            if (after!=-1) throw new AssertionError("interpreter detection");
            System.out.println("PASS: interpreter detected");
            return;
        }
        if (after<=0) throw new AssertionError("no compilation observed");
        CountDownLatch busy=new CountDownLatch(1), release=new CountDownLatch(1);
        AtomicInteger held=new AtomicInteger(-1);
        Transfers q=new Transfers(index -> {
            held.set(index);
            busy.countDown();
            try { release.await(); } catch (InterruptedException ex) {return 0;}
            return 1;
        });
        q.acquire();
        q.submit();
        if (!busy.await(5,TimeUnit.SECONDS)) throw new AssertionError();
        for(int n=0;n<10000;n++) {
            if (q.acquire()==held.get()) throw new AssertionError("slot overwritten");
            q.submit();
        }
        if (q.dropped.get()!=9998) throw new AssertionError("backpressure");
        release.countDown();
        for(int n=0;n<500 && q.accepted.get()!=3;n++) Thread.sleep(10);
        if(q.accepted.get()!=3) throw new AssertionError("lost completion");
        System.out.println("PASS: JVM compilation, triple buffering, blocked fence and drop accounting");
    }
}
