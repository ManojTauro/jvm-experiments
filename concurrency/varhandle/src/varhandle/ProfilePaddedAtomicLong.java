package varhandle;

public class ProfilePaddedAtomicLong implements Profile {
    PaddedAtomicLong paddedAtomicLong = new PaddedAtomicLong();

    @Override
    public void onClick() {
        paddedAtomicLong.incrementAndGet();
    }

    @Override
    public long getClicks() {
        return paddedAtomicLong.get();
    }
}
