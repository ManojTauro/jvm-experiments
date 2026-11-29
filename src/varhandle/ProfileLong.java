package varhandle;

public class ProfileLong implements Profile {
    long clicks;

    public void onClick() {
        clicks++;
    }

    @Override
    public long getClicks() {
        return this.clicks;
    }
}
