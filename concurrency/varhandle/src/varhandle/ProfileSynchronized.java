package varhandle;

public class ProfileSynchronized implements Profile {
    long clicks;

    public synchronized void onClick() {
        clicks++;
    }

    @Override
    public long getClicks() {
        return this.clicks;
    }
}
