import java.util.Random;

/**
 * Models B-1B Lancer or B-52H Stratofortress.
 *
 * Key features:
 *   - Log-normal stochastic maintenance with flight-time-dependent μ shift.
 *   - Mission-capable (MC) state machine: UP, DOWN, or DEGRADED.
 *   - Crew rest constraint (minimum hours between sorties).
 *   - Rearm time proportional to missile count.
 */
public class Bomber {

    public enum BomberType { B1, B52 }

    /**
     * MC state machine:
     *   UP       → can fly, after sortie may transition to DOWN or stay UP
     *   DOWN     → cannot fly, each day has a probability of returning to UP
     *   DEGRADED → can fly at reduced capability (not used in current model but extensible)
     */
    public enum MCState { UP, DOWN, DEGRADED }

    /* ---- identity ---- */
    private final BomberType type;
    private final int id;
    private final String name;
    private double cumulativeFlightHours = 0.0;

    /* ---- performance (statute miles, mph) ---- */
    private final int cruiseSpeedMPH;
    private final int maxRangeSM;          // unrefueled combat radius × 2 (round trip capable)
    private final double rangeFactor;      // planning factor on max range
    private final int internalMissileCount;

    /* ---- fuel ---- */
    private final double fuelCapacityLbs;
    private final double cruiseFuelBurnLbsPerHr;

    /* ---- maintenance log-normal parameters ---- */
    private final double maintMuBase;      // base μ for ln(maintenance hours)
    private final double maintSigma;       // σ for ln(maintenance hours)
    private final double maintFlightSlope; // μ shift per hour of flight time


    /* ---- crew rest ---- */
    private final double crewRestHours;

    /* ---- rearm ---- */
    private final double rearmMinutesPerMissile;

    /* ---- turnaround (non-maint, non-rearm fixed ops) ---- */
    private final double fixedTurnaroundHours;

    /* ---- state ---- */
    private Base base;
    private Missile missile;
    private MCState mcState;
    private double hoursUntilAvailable; // counts down each day
    private boolean alive;

    /* ---- MC rate target (fleet-level stat used by state machine) ---- */
    private double mcRate;

    public Bomber(BomberType type, int id, double mcRate) {
        this.type = type;
        this.id = id;
        this.mcRate = mcRate;
        this.alive = true;
        this.mcState = MCState.UP;
        this.hoursUntilAvailable = 0;
        this.rangeFactor = 0.90;

        switch (type) {
            case B1:
                this.name = "B-1B #" + id;
                this.cruiseSpeedMPH = 560;
                this.maxRangeSM = 5900;          // ~5100 nm unrefueled range → statute
                this.internalMissileCount = 24;
                this.fuelCapacityLbs = 265000;
                this.cruiseFuelBurnLbsPerHr = 25000; // approx at cruise
                this.maintMuBase = 1.6;           // e^1.6 ≈ 5.0 hrs median
                this.maintSigma = 0.6;
                this.maintFlightSlope = 0.04;     // +0.04 to μ per flight hour
                this.crewRestHours = 12.0;
                this.rearmMinutesPerMissile = 8.0;
                this.fixedTurnaroundHours = 1.5;
                break;
            case B52:
                this.name = "B-52H #" + id;
                this.cruiseSpeedMPH = 490;
                this.maxRangeSM = 8800;           // ~7650 nm → statute
                this.internalMissileCount = 20;
                this.fuelCapacityLbs = 312000;
                this.cruiseFuelBurnLbsPerHr = 20000;
                this.maintMuBase = 1.4;           // e^1.4 ≈ 4.1 hrs median
                this.maintSigma = 0.5;
                this.maintFlightSlope = 0.03;
                this.crewRestHours = 16.0;
                this.rearmMinutesPerMissile = 10.0;
                this.fixedTurnaroundHours = 1.5;
                break;
            default:
                throw new IllegalArgumentException("Unknown bomber type");
        }
    }

    /* ---------- range helpers ---------- */

    /** Usable one-way range (statute miles) without refueling. */
    public double getUsableRangeSM() {
        return rangeFactor * maxRangeSM / 2.0; // half for round trip
    }

    /** Fuel burn in lbs per statute mile at cruise. */
    public double getFuelBurnLbsPerMile() {
        return cruiseFuelBurnLbsPerHr / (double) cruiseSpeedMPH;
    }

    /* ---------- maintenance ---------- */

    /**
     * Sample post-sortie maintenance time from a log-normal distribution.
     * μ increases with flight time so longer missions → statistically longer maintenance.
     */
    public double sampleMaintenanceHours(double flightTimeHours, Random rng) {
        // Per-sortie flight time effect (short-term wear from this mission)
        double sortieEffect = maintFlightSlope * flightTimeHours;

        // Cumulative hours effect (long-term wear from campaign fatigue)
        // Scale is deliberately smaller per hour so it builds gradually.
        // Every 100 cumulative flight hours adds ~0.10 to mu (≈10% increase in median).
        double cumulativeEffect = 0.001 * cumulativeFlightHours;

        double mu = maintMuBase + sortieEffect + cumulativeEffect;
        double z  = rng.nextGaussian();
        double hours = Math.exp(mu + maintSigma * z);
        return Math.max(1.0, hours);
    }

    public void recordFlightHours(double flightTimeHours) {
        this.cumulativeFlightHours += flightTimeHours;
    }

    public double getCumulativeFlightHours() {
        return cumulativeFlightHours;
    }

    /** Full ground time after a sortie. */
    public double computeGroundTime(double flightTimeHours, Random rng) {
        double maint = sampleMaintenanceHours(flightTimeHours, rng);
        double rearm = (rearmMinutesPerMissile * internalMissileCount) / 60.0;
        double crew  = crewRestHours;
        double fixed = fixedTurnaroundHours;
        // Ground time = max(crewRest, maint + rearm + fixed)
        // Crew rests while maintenance happens, but if maint+rearm+fixed < crewRest,
        // the binding constraint is crew rest.
        return Math.max(crew, maint + rearm + fixed);
    }

    /* ---------- MC state machine ---------- */

    /**
     * Advance MC state at the start of each day.
     *   If UP: small chance of spontaneous breakdown → DOWN
     *   If DOWN: probability of repair proportional to mcRate
     */
    public void advanceMCState(Random rng) {
        if (!alive) { mcState = MCState.DOWN; return; }
        switch (mcState) {
            case UP:
                // Probability of breaking down on any given day:
                // chosen so that long-run fraction in UP ≈ mcRate
                double pBreak = 1.0 - mcRate;  // simplified steady-state
                if (rng.nextDouble() < pBreak * 0.3) {
                    // Partial daily chance (0.3 factor slows state transitions for realism)
                    mcState = MCState.DOWN;
                    hoursUntilAvailable = sampleRepairTime(rng);
                }
                break;
            case DOWN:
                hoursUntilAvailable -= 24.0;
                if (hoursUntilAvailable <= 0) {
                    mcState = MCState.UP;
                    hoursUntilAvailable = 0;
                }
                break;
            case DEGRADED:
                mcState = MCState.UP; // simplification
                break;
        }
    }

    /**
     * After a sortie, maintenance may push bomber to DOWN state.
     */
    public void postSortieMCCheck(double groundTimeHours, Random rng) {
        // If ground time exceeds 20 hours, high chance of going DOWN next day
        if (groundTimeHours > 20.0 && rng.nextDouble() < 0.5) {
            mcState = MCState.DOWN;
            hoursUntilAvailable = groundTimeHours; // stay down for the maint duration
        }
    }

    private double sampleRepairTime(Random rng) {
        // Repair time: 24-96 hours, triangular distribution centered at 48
        return triangular(rng, 24.0, 48.0, 96.0);
    }

    private double triangular(Random rng, double a, double c, double b) {
        double u = rng.nextDouble();
        double fc = (c - a) / (b - a);
        if (u < fc) return a + Math.sqrt(u * (b - a) * (c - a));
        else        return b - Math.sqrt((1.0 - u) * (b - a) * (b - c));
    }

    /* ---------- getters / setters ---------- */

    public BomberType getType()             { return type; }
    public int        getId()               { return id; }
    public String     getName()             { return name; }
    public int        getCruiseSpeedMPH()   { return cruiseSpeedMPH; }
    public int        getMaxRangeSM()       { return maxRangeSM; }
    public double     getRangeFactor()      { return rangeFactor; }
    public int        getMissileCount()     { return internalMissileCount; }
    public double     getFuelCapacityLbs()  { return fuelCapacityLbs; }
    public double     getCruiseBurnPerHr()  { return cruiseFuelBurnLbsPerHr; }
    public double     getCrewRestHours()    { return crewRestHours; }
    public double     getMcRate()           { return mcRate; }
    public void       setMcRate(double r)   { this.mcRate = r; }

    public Base    getBase()                { return base; }
    public void    setBase(Base b)          { this.base = b; }
    public Missile getMissile()             { return missile; }
    public void    setMissile(Missile m)    { this.missile = m; }

    public MCState getMCState()             { return mcState; }
    public void    setMCState(MCState s)    { this.mcState = s; }
    public boolean isAvailable()            { return alive && mcState == MCState.UP; }
    public boolean isAlive()                { return alive; }
    public void    kill()                   { alive = false; mcState = MCState.DOWN; }
    public double  getHoursUntilAvailable() { return hoursUntilAvailable; }
    public void    setHoursUntilAvailable(double h) { hoursUntilAvailable = h; }

    @Override
    public String toString() {
        return String.format("%s [%s] at %s", name, mcState,
                base != null ? base.getName() : "unassigned");
    }
}