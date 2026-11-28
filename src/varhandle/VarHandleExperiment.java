package varhandle;

public class VarHandleExperiment {

    record Result(long clicks, long longestLoopNs, boolean overlap) {}

    private static Result runOnce(int t, int n) throws InterruptedException {
        Profile profile = new Profile();
        long[] startNs = new long[t];
        long[] endNs = new long[t];
        Thread[] threads = new Thread[t];

        for (int i = 0; i < t; i++) {
            int index = i;
            Thread thread = new Thread(() -> {
                startNs[index] = System.nanoTime();

                for (int j = 1; j <= n; j++) {
                    profile.onClick();
                }

                endNs[index] = System.nanoTime();
            });

            threads[i] = thread;
        }

        for (int i = 0; i < t; i++) {
            threads[i].start();
        }

        for (int i = 0; i < t; i++) {
            threads[i].join();
        }

        long longestLoop = 0;
        boolean overlap = false;
        for (int i = 0; i < t; i++) {
            longestLoop = Math.max(longestLoop, endNs[i] - startNs[i]);
            for (int k = i + 1; k < t; k++) {
                // two windows overlap if each starts before the other ends
                if (startNs[i] <= endNs[k] && startNs[k] <= endNs[i]) overlap = true;
            }
        }

        return new Result(profile.clicks, longestLoop, overlap);
    }

    private static String time(long ns) {
        if (ns >= 1_000_000) return String.format("%.1f ms", ns / 1_000_000.0);
        return String.format("%.1f µs", ns / 1_000.0);
    }

    public static void main(String[] args) throws InterruptedException {
        int t = 5;
        int n = 1_000_000;
        long expected = (long) t * n;

        System.out.printf("threads=%d  increments per thread=%,d  expected=%,d%n%n", t, n, expected);

        for (int run = 1; run <= 10; run++) {
            Result r = runOnce(t, n);
            System.out.printf("run=%-2d  lost=%,-10d  longest loop=%-9s  %s%n",
                    run, expected - r.clicks(), time(r.longestLoopNs()),
                    r.overlap() ? "OVERLAP" : "no overlap");
        }
    }
}
