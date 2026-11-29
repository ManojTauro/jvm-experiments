package varhandle;

import java.util.function.Supplier;

public class VarHandleExperiment {

    record Result(long clicks, long longestLoopNs, boolean overlap) {}

    // Takes a factory, not a Profile: every run must start from a fresh counter at 0,
    // otherwise run 2 would inherit run 1's clicks and "lost" would be meaningless.
    private static Result runOnce(Supplier<Profile> newProfile, int t, int n) throws InterruptedException {
        Profile profile = newProfile.get();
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

        return new Result(profile.getClicks(), longestLoop, overlap);
    }

    private static String time(long ns) {
        if (ns >= 1_000_000) return String.format("%.1f ms", ns / 1_000_000.0);
        return String.format("%.1f µs", ns / 1_000.0);
    }

    public static void main(String[] args) throws InterruptedException {
        // Usage: VarHandleExperiment [plain|sync|atomic] [threads] [increments per thread]
        //        defaults: atomic 5 1000000
        String variant = args.length > 0 ? args[0] : "atomic";
        int t = args.length > 1 ? Integer.parseInt(args[1]) : 5;
        int n = args.length > 2 ? Integer.parseInt(args[2]) : 1_000_000;
        long expected = (long) t * n;

        Supplier<Profile> newProfile = switch (variant) {
            case "plain"  -> ProfileLong::new;
            case "sync"   -> ProfileSynchronized::new;
            case "atomic" -> ProfileAtomicLong::new;
            default -> throw new IllegalArgumentException(
                    "unknown variant '" + variant + "' (expected plain, sync or atomic)");
        };

        System.out.printf("variant=%s  threads=%d  increments per thread=%,d  expected=%,d%n%n",
                variant, t, n, expected);

        for (int run = 1; run <= 10; run++) {
            Result r = runOnce(newProfile, t, n);
            System.out.printf("run=%-2d  lost=%,-10d  longest loop=%-9s  %s%n",
                    run, expected - r.clicks(), time(r.longestLoopNs()),
                    r.overlap() ? "OVERLAP" : "no overlap");
        }
    }
}
