// SPDX-License-Identifier: GPL-2.0-or-later
public final class Probe {
    static int hot(int v) {
        for (int i = 0; i < 64; i++) v = Integer.rotateLeft(v * 31 + i, 7);
        return v;
    }
    public static void premain(String args) {
        Thread worker = new Thread(() -> {
            try { Thread.sleep(1000); }
            catch (InterruptedException e) { return; }
            main(new String[0]);
        }, "mc1165-probe");
        worker.start();
    }
    public static void main(String[] args) {
        System.out.println("PROBE " + System.getProperty("os.name") + " "
            + System.getProperty("os.arch") + " " + System.getProperty("java.vm.version"));
        int n = 1;
        for (int i = 0; i < 100000; i++) n = hot(n);
        System.out.println("RESULT=" + n);
    }
}
