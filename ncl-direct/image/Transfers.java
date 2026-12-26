// SPDX-License-Identifier: GPL-2.0-or-later
package ncl;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntUnaryOperator;

// One render producer, one fence worker. Only queued (never in-flight) frames can be replaced.
final class Transfers {
    private final ArrayBlockingQueue<Integer> free = new ArrayBlockingQueue<>(3);
    private final ArrayBlockingQueue<Integer> ready = new ArrayBlockingQueue<>(3);
    private final IntUnaryOperator send;
    final AtomicInteger dropped = new AtomicInteger(), accepted = new AtomicInteger();
    volatile int error;
    private int writing = -1;

    Transfers(IntUnaryOperator send) {
        this.send = send;
        for (int i=0;i<3;i++) free.add(i);
        Thread worker = new Thread(this::run,"NCL transfer");
        worker.setDaemon(true);
        worker.start();
    }

    int acquire() {
        if (error != 0) throw new IllegalStateException("transfer failed " + error);
        if (writing >= 0) return writing;
        Integer slot = free.poll();
        if (slot == null) {
            slot = ready.poll();
            if (slot != null) dropped.incrementAndGet();
            else slot = free.remove();
        }
        writing = slot;
        return writing;
    }

    void submit() {
        if (writing < 0) throw new IllegalStateException("missing slot");
        ready.add(writing);
        writing = -1;
    }

    private void run() {
        try {
            for (;;) {
                int slot = ready.take();
                int result = send.applyAsInt(slot);
                if (result == 1) accepted.incrementAndGet();
                else if (result == 3) dropped.incrementAndGet();
                else {
                    error = result == 0 ? -1 : result;
                    return; // quarantine mapping on failed fence
                }
                free.add(slot);
            }
        } catch (InterruptedException | RuntimeException | LinkageError ex) {
            error = -2;
        }
    }
}
