/**
 * Haversine great-circle distance utility.  All outputs in statute miles.
 */
public final class GeoUtil {

    private static final double EARTH_RADIUS_SM = 3958.8; // statute miles

    private GeoUtil() {}

    /**
     * @return great-circle distance in statute miles
     */
    public static double haversine(double lat1, double lon1,
                                   double lat2, double lon2) {
        double phi1    = Math.toRadians(lat1);
        double phi2    = Math.toRadians(lat2);
        double dPhi    = Math.toRadians(lat2 - lat1);
        double dLambda = Math.toRadians(lon2 - lon1);

        double a = Math.sin(dPhi / 2) * Math.sin(dPhi / 2)
                + Math.cos(phi1) * Math.cos(phi2)
                * Math.sin(dLambda / 2) * Math.sin(dLambda / 2);
        double c = 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a));
        return EARTH_RADIUS_SM * c;
    }
}