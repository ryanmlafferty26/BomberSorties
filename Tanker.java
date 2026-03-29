import java.util.Random;

/**
 * Models KC-135 Stratotanker or KC-46 Pegasus.
 *
 * Key improvement: offload capacity is reduced by the fuel the tanker
 * itself burns flying to and from the refueling track.
 *
 * tankerBurnToTrack = 2 × trackDistance × tankerBurnLbsPerMile
 * effectiveOffload  = maxOffload - tankerBurnToTrack
 */
public class Tanker {

    public enum TankerType { KC135, KC46 }

    private final TankerType type;
    private final int id;
    private final String name;

    /* ---- performance ---- */
    private final int cruiseSpeedMPH;
    private final double maxRangeSM;          // one-way ferry range (statute mi)
    private final double maxOffloadLbs;       // max transferable fuel at zero ferry distance
    private final double tankerBurnLbsPerHr;  // tanker's own fuel consumption

    /* ---- state ---- */
    private Base base;
    private boolean available;       // MC state for today
    private int sortiesRemainingToday;

    /* ---- constants ---- */
    private static final double TANKER_TURNAROUND_HRS = 3.0;
    private static final double TANKER_SORTIE_FLY_HRS = 6.0;
    private static final double TANKER_RANGE_FACTOR   = 0.90;

    // ADD these fields with the other private fields in Tanker.java:
    private double cumulativeFlightHours = 0.0;

    // Log-normal maintenance parameters for tankers
    private final double maintMuBase;    // base mu for ln(maintenance hours)
    private final double maintSigma;     // sigma for ln(maintenance hours)

    // Crew rest for tanker crews
    private static final double TANKER_CREW_REST_HRS = 10.0;

    public Tanker(TankerType type, int id) {
        this.type = type;
        this.id = id;
        this.available = true;

        // FIND the switch block in the Tanker constructor.
// REPLACE it entirely with this:
        switch (type) {
            case KC135:
                this.name = "KC-135 #" + id;
                this.cruiseSpeedMPH = 530;
                this.maxRangeSM = 3500;
                this.maxOffloadLbs = 120000;
                this.tankerBurnLbsPerHr = 10000;
                this.maintMuBase = 1.2;   // e^1.2 ≈ 3.3 hrs median maintenance
                this.maintSigma  = 0.5;
                break;
            case KC46:
                this.name = "KC-46 #" + id;
                this.cruiseSpeedMPH = 530;
                this.maxRangeSM = 3000;
                this.maxOffloadLbs = 207000;
                this.tankerBurnLbsPerHr = 11000;
                this.maintMuBase = 1.1;   // e^1.1 ≈ 3.0 hrs median maintenance
                this.maintSigma  = 0.45;
                break;
            default:
                throw new IllegalArgumentException("Unknown tanker type");
        }
    }

    /**
     * Compute how many lbs this tanker can actually offload to a bomber
     * at a refueling track located trackDistSM miles from the tanker's base.
     * The tanker must fly out and return, burning its own fuel both ways.
     *
     * @return effective offload in lbs, or 0 if track is unreachable
     */
    public double effectiveOffloadAt(double trackDistSM) {
        double maxReach = TANKER_RANGE_FACTOR * maxRangeSM;
        if (trackDistSM > maxReach) return 0.0; // can't reach and return

        double roundTripDist = 2.0 * trackDistSM;
        double flyTimeHrs = roundTripDist / (double) cruiseSpeedMPH;
        double fuelBurnedByTanker = flyTimeHrs * tankerBurnLbsPerHr;
        double effective = maxOffloadLbs - fuelBurnedByTanker;
        return Math.max(0.0, effective);
    }

    /**
     * Convert an offload amount (lbs) to bomber range extension (statute miles).
     */
    public static double offloadToRangeExtension(double offloadLbs, Bomber bomber) {
        double burnPerMile = bomber.getFuelBurnLbsPerMile();
        if (burnPerMile <= 0) return 0;
        return offloadLbs / burnPerMile;
    }

    /* ---- daily reset ---- */

    // REPLACE the existing resetDaily() method entirely with this:

    /**
     * Reset tanker availability for a new day.
     * Sortie capacity is computed stochastically: each potential sortie
     * slot samples its own ground time, so some tankers will fit 1 sortie
     * per day and others 2, depending on maintenance draws.
     *
     * @param rng     random number generator
     * @param mcRate  probability this tanker is mission-capable today
     */
    public void resetDaily(Random rng, double mcRate) {
        this.available = rng.nextDouble() < mcRate;
        this.sortiesRemainingToday = 0;

        if (!available) return;

        // Simulate how many sorties fit into 24 hours given stochastic ground times
        double hoursRemaining = 24.0;
        int maxPossibleSorties = 4; // hard cap — no tanker flies more than 4 sorties/day

        for (int slot = 0; slot < maxPossibleSorties; slot++) {
            // Each sortie consumes flight time + stochastic ground time
            double groundTime  = computeGroundTime(rng);
            double totalCycle  = TANKER_SORTIE_FLY_HRS + groundTime;

            if (hoursRemaining >= totalCycle) {
                sortiesRemainingToday++;
                hoursRemaining -= totalCycle;
            } else {
                break; // not enough hours left for another full cycle
            }
        }
    }

    public boolean canFlyToday() {
        return available && sortiesRemainingToday > 0;
    }

    /**
     * Sample post-sortie maintenance time from a log-normal distribution.
     * Tanker maintenance does not scale with cumulative hours (simpler model
     * than bombers) but does include stochastic variability.
     *
     * @param rng random number generator
     * @return maintenance time in hours (minimum 0.5 hrs)
     */
    public double sampleMaintenanceHours(Random rng) {
        double z     = rng.nextGaussian();
        double hours = Math.exp(maintMuBase + maintSigma * z);
        return Math.max(0.5, hours);
    }

    /**
     * Compute full tanker ground time after one sortie:
     * max(crew rest, maintenance) so that both constraints are respected
     * simultaneously (crew rests while maintenance happens).
     */
    public double computeGroundTime(Random rng) {
        double maint = sampleMaintenanceHours(rng);
        return Math.max(TANKER_CREW_REST_HRS, maint);
    }

    // ADD cumulative flight hour tracking for tankers:
    public void recordFlightHours(double flightHrs) {
        this.cumulativeFlightHours += flightHrs;
    }

    public double getCumulativeFlightHours() {
        return cumulativeFlightHours;
    }

    public boolean useSortie() {
        if (sortiesRemainingToday > 0) {
            sortiesRemainingToday--;
            return true;   // sortie granted
        }
        return false;      // tanker is exhausted for today
    }

    /* ---- getters / setters ---- */

    public TankerType getType()          { return type; }
    public int        getId()            { return id; }
    public String     getName()          { return name; }
    public int        getCruiseSpeedMPH(){ return cruiseSpeedMPH; }
    public double     getMaxRangeSM()    { return maxRangeSM; }
    public double     getMaxOffloadLbs() { return maxOffloadLbs; }
    public Base       getBase()          { return base; }
    public void       setBase(Base b)    { this.base = b; }
    public boolean    isAvailable()      { return available; }
    public int        getSortiesRemaining() { return sortiesRemainingToday; }

    public boolean isExhausted() {
        return sortiesRemainingToday <= 0;
    }

    @Override
    public String toString() {
        return String.format("%s at %s [%s, %d sorties left]",
                name, base != null ? base.getName() : "unassigned",
                available ? "UP" : "DOWN", sortiesRemainingToday);
    }
}