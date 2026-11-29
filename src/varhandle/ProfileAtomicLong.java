package varhandle;

import java.util.concurrent.atomic.AtomicLong;

public class ProfileAtomicLong implements Profile {
    AtomicLong clicks = new AtomicLong();

    public void onClick() {
        clicks.incrementAndGet();
    }

    @Override
    public long getClicks() {
        return this.clicks.get();
    }
}
