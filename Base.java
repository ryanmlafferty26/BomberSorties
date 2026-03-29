import java.util.ArrayList;
import java.util.List;

/**
 * An airfield that can host bombers and/or tankers.
 * Capacity is split: bomberCapacity + tankerCapacity.
 */
public class Base {

    private final String name;
    private final double latitude;
    private final double longitude;
    private final int bomberCapacity;
    private final int tankerCapacity;

    private final List<Bomber> bombers = new ArrayList<>();
    private final List<Tanker> tankers = new ArrayList<>();

    public Base(String name, int bomberCapacity, int tankerCapacity,
                double latitude, double longitude) {
        this.name = name;
        this.bomberCapacity = bomberCapacity;
        this.tankerCapacity = tankerCapacity;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    /* ---- bombers ---- */
    public boolean bomberSlotAvailable() { return bombers.size() < bomberCapacity; }
    public void    addBomber(Bomber b)   { bombers.add(b); }
    public void    removeBomber(Bomber b){ bombers.remove(b); }
    public List<Bomber> getBombers()     { return bombers; }
    public int     bomberCount()         { return bombers.size(); }
    public int     getBomberCapacity()   { return bomberCapacity; }

    /* ---- tankers ---- */
    public boolean tankerSlotAvailable() { return tankers.size() < tankerCapacity; }
    public void    addTanker(Tanker t)   { tankers.add(t); }
    public List<Tanker> getTankers()     { return tankers; }
    public int     tankerCount()         { return tankers.size(); }
    public int     getTankerCapacity()   { return tankerCapacity; }

    /* ---- location ---- */
    public String getName()      { return name; }
    public double getLatitude()  { return latitude; }
    public double getLongitude() { return longitude; }

    public double distanceTo(double lat, double lon) {
        return GeoUtil.haversine(latitude, longitude, lat, lon);
    }

    public double distanceTo(Target t) {
        return distanceTo(t.getLatitude(), t.getLongitude());
    }

    public void clearAll() {
        bombers.clear();
        tankers.clear();
    }

    @Override
    public String toString() {
        return String.format("%-30s  bombers %2d/%2d  tankers %2d/%2d",
                name, bombers.size(), bomberCapacity,
                tankers.size(), tankerCapacity);
    }
}