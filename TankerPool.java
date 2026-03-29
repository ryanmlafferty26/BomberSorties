import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Manages all tankers, handles daily reset and refueling requests.
 * Tankers are assigned to specific bases and their offload capacity
 * degrades with distance to the refueling track.
 */
public class TankerPool {

    private final List<Tanker> tankers;
    private double tankerMCRate;
    private int sortiesUsedToday;
    private int sortiesAvailableToday;
    private static final double TANKER_RANGE_FACTOR = 0.90;
    public TankerPool(List<Tanker> tankers, double tankerMCRate) {
        this.tankers = tankers;
        this.tankerMCRate = tankerMCRate;
    }

    /** Reset all tankers for a new day. */
    public void resetDaily(Random rng) {
        sortiesUsedToday = 0;
        sortiesAvailableToday = 0;
        for (Tanker t : tankers) {
            t.resetDaily(rng, tankerMCRate);
            sortiesAvailableToday += t.getSortiesRemaining();
        }
    }

    /**
     * Request refueling for a bomber on a specific route.
     * The refueling track is placed at a sensible point along the bomber's
     * outbound leg: halfway between the bomber's base and its max unrefueled reach.
     *
     * @param bomber         the bomber needing fuel
     * @param bomberBaseLat  bomber's base latitude
     * @param bomberBaseLon  bomber's base longitude
     * @param targetLat      target latitude
     * @param targetLon      target longitude
     * @param neededExtensionSM  how many extra miles the bomber needs
     * @return actual range extension granted (statute miles), 0 if denied
     */
    /**
     * Request refueling support for a bomber sortie.
     *
     * Key fixes vs. prior version:
     *   1. Track is placed within actual tanker reach, not at 70% of bomber range.
     *   2. Tankers are filtered by whether they can physically reach the track
     *      before any offload calculation is attempted.
     *   3. Per-tanker sortie cap is enforced via useSortie() before committing.
     *   4. Offload is distance-degraded: tankers that fly farther give less fuel.
     *   5. If no single tanker can cover the full deficit, multiple tankers
     *      are chained (up to maxRefuels) and their extensions accumulate.
     *
     * @param bomber             the bomber needing fuel
     * @param bomberBaseLat      bomber base latitude
     * @param bomberBaseLon      bomber base longitude
     * @param targetLat          target latitude
     * @param targetLon          target longitude
     * @param neededExtensionSM  range deficit the bomber needs covered (statute miles)
     * @return total range extension granted in statute miles (may be less than needed)
     */
    public double requestRefueling(Bomber bomber,
                                   double bomberBaseLat, double bomberBaseLon,
                                   double targetLat,     double targetLon,
                                   double neededExtensionSM) {

        // ----------------------------------------------------------------
        // Step 1: Determine the maximum reach of any available tanker today.
        // The refueling track cannot be placed farther from a tanker base
        // than tankers can actually fly to and return from.
        // ----------------------------------------------------------------
        double maxTankerReach = 0.0;
        for (Tanker t : tankers) {
            if (t.isAvailable() && !t.isExhausted() && t.getBase() != null) {
                double reach = TANKER_RANGE_FACTOR * t.getMaxRangeSM();
                if (reach > maxTankerReach) maxTankerReach = reach;
            }
        }

        // If no tankers are available at all, return immediately
        if (maxTankerReach <= 0.0) return 0.0;

        // ----------------------------------------------------------------
        // Step 2: Place the refueling track.
        // Standard planning puts the track at ~70% of the bomber's one-way
        // unrefueled reach along the outbound route. However, the track
        // cannot exceed what any available tanker can reach from its base.
        // We use 90% of maxTankerReach as the outer bound so tankers
        // retain a small fuel reserve.
        // ----------------------------------------------------------------
        double baseToTarget       = GeoUtil.haversine(bomberBaseLat, bomberBaseLon,
                targetLat, targetLon);
        double bomberOneWayRange  = bomber.getUsableRangeSM() / 2.0;
        double idealTrackDist     = bomberOneWayRange * 0.70;
        double tankerLimitedDist  = maxTankerReach * 0.90;

        // Track distance from the bomber's base: the lesser of ideal and
        // what tankers can actually support, capped at half the route
        double trackDistFromBomberBase = Math.min(
                Math.min(idealTrackDist, tankerLimitedDist),
                baseToTarget * 0.50);

        // Guard: track must be a positive distance from the bomber's base
        if (trackDistFromBomberBase <= 0.0) return 0.0;

        // ----------------------------------------------------------------
        // Step 3: Interpolate track coordinates (linear approximation along
        // the great-circle route between bomber base and target).
        // ----------------------------------------------------------------
        double frac     = trackDistFromBomberBase / baseToTarget;
        double trackLat = bomberBaseLat + frac * (targetLat - bomberBaseLat);
        double trackLon = bomberBaseLon + frac * (targetLon - bomberBaseLon);

        // ----------------------------------------------------------------
        // Step 4: Sort candidate tankers by their distance to the track.
        // Prefer closest tankers: they burn less of their own fuel flying
        // to the track and therefore have more to give.
        // ----------------------------------------------------------------
        List<Tanker> candidates = new ArrayList<>(tankers);
        candidates.sort(Comparator.comparingDouble(t -> {
            if (t.getBase() == null) return Double.MAX_VALUE;
            return GeoUtil.haversine(
                    t.getBase().getLatitude(), t.getBase().getLongitude(),
                    trackLat, trackLon);
        }));

        // ----------------------------------------------------------------
        // Step 5: Assign tankers greedily until deficit is covered or
        // the per-sortie refueling cap (3 events) is reached.
        // ----------------------------------------------------------------
        double totalExtension = 0.0;
        int    maxRefuels     = 3;
        int    refuelCount    = 0;

        for (Tanker t : candidates) {

            // Stop if deficit is already covered
            if (totalExtension >= neededExtensionSM) break;

            // Stop if per-sortie refueling cap reached
            if (refuelCount >= maxRefuels) break;

            // Skip tankers that are down or exhausted for today
            if (!t.isAvailable())    continue;
            if (t.isExhausted())     continue;
            if (t.getBase() == null) continue;

            // Compute how far this tanker must fly to reach the track
            double tankerDistToTrack = GeoUtil.haversine(
                    t.getBase().getLatitude(), t.getBase().getLongitude(),
                    trackLat, trackLon);

            // Skip this tanker if it physically cannot reach the track and return
            double tankerMaxReach = TANKER_RANGE_FACTOR * t.getMaxRangeSM();
            if (tankerDistToTrack > tankerMaxReach) continue;

            // Compute distance-degraded offload (less fuel the farther it flies)
            double offloadLbs = t.effectiveOffloadAt(tankerDistToTrack);
            if (offloadLbs <= 0.0) continue;

            // Atomically consume one tanker sortie — if the tanker is
            // exhausted between the check above and this call, skip it
            boolean granted = t.useSortie();
            if (!granted) continue;

            // Convert offload to bomber range extension and accumulate
            double extension   = Tanker.offloadToRangeExtension(offloadLbs, bomber);
            totalExtension    += extension;
            sortiesUsedToday++;
            refuelCount++;
        }

        return totalExtension;
    }

    /* ---- getters ---- */
    public int  getSortiesAvailableToday() { return sortiesAvailableToday; }
    public int  getSortiesUsedToday()      { return sortiesUsedToday; }
    public int  getTotalTankers()          { return tankers.size(); }
    public double getTankerMCRate()        { return tankerMCRate; }
    public void   setTankerMCRate(double r){ this.tankerMCRate = r; }
    public List<Tanker> getTankers()       { return tankers; }

    @Override
    public String toString() {
        return String.format("TankerPool: %d tankers, %d/%d sorties today",
                tankers.size(), sortiesUsedToday, sortiesAvailableToday);
    }
}