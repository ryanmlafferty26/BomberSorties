/**
 * Represents a strike target. The default scenario places the target
 * at the midpoint of the Taiwan Strait (~24.1°N, 119.5°E).
 */
public class Target {

    private final String name;
    private final double latitude;
    private final double longitude;

    public Target(String name, double latitude, double longitude) {
        this.name = name;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public String getName()      { return name; }
    public double getLatitude()  { return latitude; }
    public double getLongitude() { return longitude; }

    @Override
    public String toString() {
        return String.format("%s (%.4f, %.4f)", name, latitude, longitude);
    }
}