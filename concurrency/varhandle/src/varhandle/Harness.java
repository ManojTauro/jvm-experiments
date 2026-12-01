package varhandle;

import java.util.Arrays;
import java.util.function.Supplier;

final class Harness {
    record Result(long clicks, long longestLoopNs, boolean overlap) {}

    private static final int RUNS = 10;

    static void run(Supplier<Profile[]> setup, int n) throws InterruptedException {
        for (int run = 1; run <= RUNS; run++) {
            Profile[] counters = setup.get();
            long expected = (long) counters.length * n;

            Result r = runOnce(counters, n);
            System.out.printf("run=%-2d  lost=%,-10d  longest loop=%-9s  %s%n",
                    run, expected - r.clicks(), time(r.longestLoopNs()),
                    r.overlap() ? "OVERLAP" : "no overlap");
        }
    }

    private static Result runOnce(Profile[] counters, int n) throws InterruptedException {
        int t = counters.length;
        long[] startNs = new long[t];
        long[] endNs = new long[t];
        Thread[] threads = new Thread[t];

        for (int i = 0; i < t; i++) {
            int index = i;
            Profile counter = counters[index];

            threads[i] = new Thread(() -> {
                startNs[index] = System.nanoTime();

                for (int j = 1; j <= n; j++) {
                    counter.onClick();
                }

                endNs[index] = System.nanoTime();
            });
        }

        startAndJoin(threads);

        // distinct(): a shared counter sits in every slot (identity equals)
        long totalClicks = Arrays.stream(counters)
                .distinct()
                .mapToLong(Profile::getClicks)
                .sum();

        return result(startNs, endNs, totalClicks);
    }

    private static void startAndJoin(Thread[] threads) throws InterruptedException {
        for (Thread thread : threads) thread.start();
        for (Thread thread : threads) thread.join();
    }

    private static Result result(long[] startNs, long[] endNs, long totalClicks) {
        int t = startNs.length;
        long longestLoop = 0;
        boolean overlap = false;
        for (int i = 0; i < t; i++) {
            longestLoop = Math.max(longestLoop, endNs[i] - startNs[i]);
            for (int k = i + 1; k < t; k++) {
                // two windows overlap if each starts before the other ends
                if (startNs[i] <= endNs[k] && startNs[k] <= endNs[i]) overlap = true;
            }
        }
        return new Result(totalClicks, longestLoop, overlap);
    }

    private static String time(long ns) {
        if (ns >= 1_000_000) return String.format("%.1f ms", ns / 1_000_000.0);
        return String.format("%.1f µs", ns / 1_000.0);
    }
}
