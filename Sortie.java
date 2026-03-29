import java.util.Random;

/**
 * Models a single bomber sortie: launch from base, fly to launch zone,
 * fire missiles, return. Includes route factor, stochastic loiter,
 * refueling integration, and full ground-time computation.
 */
public class Sortie {

    /* ---- inputs ---- */
    private final Base base;
    private final Bomber bomber;
    private final Target target;
    private final Missile missile;
    private final double threatRadiusSM;
    private final double loiterStandoffSM;
    private final double routeFactor;
    private final TankerPool tankerPool; // null → no tanker support
    private final Random rng;

    /* ---- computed distances (after route factor) ---- */
    private double gcBaseToTarget;   // great-circle
    private double routeBaseToTarget;// inflated by routeFactor
    private double launchDistFromBase;
    private double loiterDistFromBase;
    private double loiterToLaunchDist;
    private double launchToBaseDist;

    /* ---- times (hours) ---- */
    private double timeOutToLoiter;
    private double timeLoiter;
    private double timeDash;
    private double timeReturn;
    private double refuelTimeHrs;
    private double flightTimeHrs;
    private double groundTimeHrs;
    private double totalSortieTimeHrs;
    private double sortieRate; // sorties per 24 hrs

    /* ---- outputs ---- */
    private int missilesPerSortie;
    private double missilesPerDay;
    private boolean missionFeasible;
    private boolean launchSuccessful;

    /* ---- refueling tracking ---- */
    private boolean refuelingRequested;
    private boolean refuelingGranted;
    private double rangeExtensionSM;
    private int numRefuels;

    /* ---- constants ---- */
    private static final double REFUEL_OVERHEAD_HRS = 0.5;
    private static final double HOURS_PER_DAY = 24.0;

    public Sortie(Base base, Bomber bomber, Target target,
                  double threatRadiusSM, double loiterStandoffSM,
                  double routeFactor, TankerPool tankerPool, Random rng) {
        this.base = base;
        this.bomber = bomber;
        this.target = target;
        this.missile = bomber.getMissile();
        this.threatRadiusSM = threatRadiusSM;
        this.loiterStandoffSM = loiterStandoffSM;
        this.routeFactor = routeFactor;
        this.tankerPool = tankerPool;
        this.rng = rng;

        this.refuelingRequested = false;
        this.refuelingGranted = false;
        this.rangeExtensionSM = 0;
        this.numRefuels = 0;
        this.missionFeasible = false;
        this.launchSuccessful = false;

        // Compute distances
        gcBaseToTarget = GeoUtil.haversine(
                base.getLatitude(), base.getLongitude(),
                target.getLatitude(), target.getLongitude());
        routeBaseToTarget = gcBaseToTarget * routeFactor;

        double missileRange = missile.getEffectiveRangeSM();
        launchDistFromBase = Math.max(0, routeBaseToTarget - missileRange);

        double threatBoundary = routeBaseToTarget - threatRadiusSM;
        double loiterPoint = Math.max(0, threatBoundary - loiterStandoffSM);
        loiterDistFromBase = loiterPoint;

        if (loiterDistFromBase > launchDistFromBase) {
            loiterDistFromBase = launchDistFromBase;
            loiterToLaunchDist = 0;
        } else {
            loiterToLaunchDist = launchDistFromBase - loiterDistFromBase;
        }
        launchToBaseDist = launchDistFromBase;

        missilesPerSortie = bomber.getMissileCount();
    }

    /** Execute the sortie. */
    public void fly() {
        // Step 1: total mission distance (out + back)
        double outboundDist = loiterDistFromBase + loiterToLaunchDist;
        double roundTripDist = outboundDist + launchToBaseDist;

        // Conservative loiter fuel estimate: ~1 hr at cruise
        double estimatedLoiterMiles = bomber.getCruiseSpeedMPH() * 1.0;
        double totalRequiredRange = roundTripDist + estimatedLoiterMiles;
        double usableRange = bomber.getUsableRangeSM() * 2.0; // full round-trip range

        // Step 2: check if refueling is needed
        if (totalRequiredRange > usableRange) {
            refuelingRequested = true;
            if (tankerPool != null) {
                double deficit = totalRequiredRange - usableRange;
                rangeExtensionSM = tankerPool.requestRefueling(
                        bomber,
                        base.getLatitude(), base.getLongitude(),
                        target.getLatitude(), target.getLongitude(),
                        deficit);
                if (rangeExtensionSM >= deficit) {
                    refuelingGranted = true;
                    numRefuels = Math.min(3, (int) Math.ceil(deficit / 1000.0));
                    if (numRefuels < 1) numRefuels = 1;
                } else {
                    missionFeasible = false;
                    zeroOutputs();
                    return;
                }
            } else {
                missionFeasible = false;
                zeroOutputs();
                return;
            }
        }

        // Step 3: verify range sufficiency
        double effectiveRange = usableRange + rangeExtensionSM;
        if (roundTripDist > effectiveRange) {
            missionFeasible = false;
            zeroOutputs();
            return;
        }

        missionFeasible = true;

        // Step 4: flight time segments
        double speed = bomber.getCruiseSpeedMPH();
        timeOutToLoiter = loiterDistFromBase / speed;
        timeLoiter = sampleLoiterHrs();
        timeDash = loiterToLaunchDist / speed;
        timeReturn = launchToBaseDist / speed;
        refuelTimeHrs = numRefuels * REFUEL_OVERHEAD_HRS;
        flightTimeHrs = timeOutToLoiter + timeLoiter + timeDash + timeReturn + refuelTimeHrs;

        // Step 5: launch window probability
        double pWindow = sampleWindowProbability();
        launchSuccessful = rng.nextDouble() < pWindow;

        // Step 6: ground time (stochastic maintenance + crew rest + rearm)
        groundTimeHrs = bomber.computeGroundTime(flightTimeHrs, rng);
        bomber.recordFlightHours(flightTimeHrs);

        // Step 7: post-sortie MC check
        bomber.postSortieMCCheck(groundTimeHrs, rng);

        // Step 8: total sortie cycle and rate
        totalSortieTimeHrs = flightTimeHrs + groundTimeHrs;
        // A bomber can only fly as many sorties as fit in 24 hrs,
        // but crew rest is already baked into groundTimeHrs
        sortieRate = Math.floor(HOURS_PER_DAY / totalSortieTimeHrs);
        if (sortieRate < 1.0 && missionFeasible) sortieRate = 1.0; // at least attempted 1

        // Step 9: missiles per day
        if (launchSuccessful) {
            missilesPerDay = sortieRate * missilesPerSortie;
        } else {
            missilesPerDay = 0;
        }
    }

    private void zeroOutputs() {
        flightTimeHrs = 0; groundTimeHrs = 0; totalSortieTimeHrs = 0;
        sortieRate = 0; missilesPerDay = 0;
    }

    private double sampleLoiterHrs() {
        return triangular(0.0, 1.0, 4.0);
    }

    private double sampleWindowProbability() {
        return triangular(0.50, 0.80, 0.95);
    }

    private double triangular(double a, double c, double b) {
        double u = rng.nextDouble();
        double fc = (c - a) / (b - a);
        if (u < fc) return a + Math.sqrt(u * (b - a) * (c - a));
        else        return b - Math.sqrt((1.0 - u) * (b - a) * (b - c));
    }

    /* ---- getters ---- */
    public boolean isFeasible()           { return missionFeasible; }
    public boolean isLaunchSuccessful()   { return launchSuccessful; }
    public boolean isRefuelingRequested() { return refuelingRequested; }
    public boolean isRefuelingGranted()   { return refuelingGranted; }
    public int     getNumRefuels()        { return numRefuels; }
    public double  getRangeExtensionSM()  { return rangeExtensionSM; }
    public double  getGCBaseToTarget()    { return gcBaseToTarget; }
    public double  getRouteBaseToTarget() { return routeBaseToTarget; }
    public double  getFlightTimeHrs()     { return flightTimeHrs; }
    public double  getGroundTimeHrs()     { return groundTimeHrs; }
    public double  getTotalSortieTimeHrs(){ return totalSortieTimeHrs; }
    public double  getSortieRate()        { return sortieRate; }
    public int     getMissilesPerSortie() { return missilesPerSortie; }
    public double  getMissilesPerDay()    { return missilesPerDay; }
    public Base    getBase()              { return base; }
    public Bomber  getBomber()            { return bomber; }

    @Override
    public String toString() {
        if (!missionFeasible) {
            String reason = refuelingRequested && !refuelingGranted
                    ? "(refueling denied)" : "(out of range)";
            return String.format("INFEASIBLE %s | %s from %s | GC: %.0f mi | Usable: %.0f mi",
                    reason, bomber.getName(), base.getName(),
                    gcBaseToTarget, bomber.getUsableRangeSM());
        }
        return String.format("%s from %s | FT: %.1fh | GT: %.1fh | Rate: %.0f/day | " +
                        "Launch: %s | Missiles/day: %.0f | Refuels: %d",
                bomber.getName(), base.getName(),
                flightTimeHrs, groundTimeHrs, sortieRate,
                launchSuccessful ? "YES" : "ABORT",
                missilesPerDay, numRefuels);
    }
}