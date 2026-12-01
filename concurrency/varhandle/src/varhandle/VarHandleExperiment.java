package varhandle;

import java.util.Arrays;
import java.util.function.Supplier;

public class VarHandleExperiment {

    public static void main(String[] args) throws InterruptedException {
        // Usage: VarHandleExperiment [plain|sync|atomic|atomic-own|atomic-own-pad] [threads] [increments per thread]
        //        defaults: atomic 5 1000000
        String variant = args.length > 0 ? args[0] : "atomic";
        int t = args.length > 1 ? Integer.parseInt(args[1]) : 5;
        int n = args.length > 2 ? Integer.parseInt(args[2]) : 1_000_000;

        Supplier<Profile[]> setup = profileSupplier(variant, t);

        System.out.printf("variant=%s  threads=%d  increments per thread=%,d  expected=%,d%n%n",
                variant, t, n, (long) t * n);

        Harness.run(setup, n);
    }

    private static Supplier<Profile[]> profileSupplier(String variant, int t) {
        Supplier<Profile> make = switch (variant) {
            case "plain"                -> ProfileLong::new;
            case "sync"                 -> ProfileSynchronized::new;
            case "atomic", "atomic-own" -> ProfileAtomicLong::new;
            case "atomic-own-pad"       -> ProfilePaddedAtomicLong::new;
            default -> throw new IllegalArgumentException("unknown variant '" + variant
                    + "' (expected plain, sync, atomic, atomic-own or atomic-own-pad)");
        };

        boolean perThread = variant.endsWith("-own") || variant.endsWith("-own-pad");

        // fresh counters every run, or run 2 starts from run 1's clicks
        return perThread ? () -> own(t, make) : () -> shared(t, make);
    }

    private static Profile[] shared(int t, Supplier<Profile> make) {
        Profile[] counters = new Profile[t];
        Arrays.fill(counters, make.get());
        return counters;
    }

    private static Profile[] own(int t, Supplier<Profile> make) {
        Profile[] counters = new Profile[t];
        for (int i = 0; i < t; i++) counters[i] = make.get();
        return counters;
    }
}
