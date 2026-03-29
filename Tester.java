import java.util.*;

/**
 * Main simulation driver.
 *
 * Scenario: Defend Taiwan against Chinese attack using long-range bombers.
 * Target: midpoint of Taiwan Strait (~24.1°N, 119.5°E).
 *
 * Runs:
 *   1) Monte Carlo simulation (n=1000): 14-day campaign with tankers
 *   2) One-at-a-time sensitivity analysis on 10 key variables
 */
public class Tester {

    /* ========== BASELINE PARAMETERS ========== */
    static final int    NUM_B1           = 29;
    static final int    NUM_B52          = 29;
    static final int    NUM_KC135        = 40;
    static final int    NUM_KC46         = 20;

    static final double B1_MC_RATE       = 0.60;
    static final double B52_MC_RATE      = 0.60;
    static final double TANKER_MC_RATE   = 0.60;

    static final double THREAT_RADIUS_SM = 1590.0;
    static final double LOITER_STANDOFF  = 300.0;
    static final double ROUTE_FACTOR     = 1.40;   // 35% over great-circle

    static final double ATTRITION_RATE   = 0.005;
    static final int    INITIAL_STOCKPILE= 15000;
    static final int    DAILY_REPLENISH  = 0;
    static final int    CAMPAIGN_DAYS    = 14;
    static final int    MC_ITERATIONS    = 50;

    static final Missile.Type MISSILE_TYPE = Missile.Type.JASSM;

    public static void main(String[] args) {

        System.out.println("╔═══════════════════════════════════════════════════════════╗");
        System.out.println("║  LONG-RANGE BOMBER SORTIE GENERATION MODEL               ║");
        System.out.println("║  Taiwan Strait Defense Scenario                           ║");
        System.out.println("╚═══════════════════════════════════════════════════════════╝");
        System.out.println();

        // ============ PART 1: MONTE CARLO (BASELINE) ============
        System.out.println("========================================================");
        System.out.println("PART 1: MONTE CARLO SIMULATION (n=" + MC_ITERATIONS + ")");
        System.out.println("        14-day campaign, with tanker support");
        System.out.println("========================================================");

        double[] mcTotalMissiles   = new double[MC_ITERATIONS];
        double[] mcAvgMissilesDay  = new double[MC_ITERATIONS];
        double[] mcEndAircraft     = new double[MC_ITERATIONS];
        double[] mcTotalSorties    = new double[MC_ITERATIONS];

        for (int iter = 0; iter < MC_ITERATIONS; iter++) {
            Random rng = new Random(iter); // seeded for reproducibility
            SimResult sr = runOneCampaign(
                    NUM_B1, NUM_B52, NUM_KC135, NUM_KC46,
                    B1_MC_RATE, B52_MC_RATE, TANKER_MC_RATE,
                    THREAT_RADIUS_SM, LOITER_STANDOFF, ROUTE_FACTOR,
                    rng);
            mcTotalMissiles[iter]  = sr.totalMissiles;
            mcAvgMissilesDay[iter] = sr.totalMissiles / CAMPAIGN_DAYS;
            mcEndAircraft[iter]    = sr.endAircraft;
            mcTotalSorties[iter]   = sr.totalSorties;

        }

        Arrays.sort(mcTotalMissiles);
        Arrays.sort(mcAvgMissilesDay);
        Arrays.sort(mcEndAircraft);
        Arrays.sort(mcTotalSorties);

        System.out.println();
        System.out.println("--- Total Missiles Launched (14 days) ---");
        printDistribution(mcTotalMissiles);
        System.out.println();
        System.out.println("--- Total Sorties Generated (14 days) ---");
        printDistribution(mcTotalSorties);
        System.out.println();

        // Print one representative campaign day-by-day
        System.out.println("--- Representative Campaign (seed=42) ---");
        Random repRng = new Random(42);
        SimResult rep = runOneCampaignVerbose(
                NUM_B1, NUM_B52, NUM_KC135, NUM_KC46,
                B1_MC_RATE, B52_MC_RATE, TANKER_MC_RATE,
                THREAT_RADIUS_SM, LOITER_STANDOFF, ROUTE_FACTOR,
                repRng);

        // ============ PART 2: SENSITIVITY ANALYSIS ============
        System.out.println();
        System.out.println("========================================================");
        System.out.println("PART 2: ONE-AT-A-TIME SENSITIVITY ANALYSIS");
        System.out.println("        (each variable swept while others at baseline)");
        System.out.println("========================================================");
        System.out.println();

        // Define sweep parameters: name, baseline, low, high, steps
        runSensitivity("B-1 MC Rate",       0.30, 0.70, 9,
                (val) -> sweep(NUM_B1, NUM_B52, NUM_KC135, NUM_KC46,
                        val, B52_MC_RATE, TANKER_MC_RATE,
                        THREAT_RADIUS_SM, LOITER_STANDOFF, ROUTE_FACTOR));

        runSensitivity("B-52 MC Rate",      0.50, 0.90, 9,
                (val) -> sweep(NUM_B1, NUM_B52, NUM_KC135, NUM_KC46,
                        B1_MC_RATE, val, TANKER_MC_RATE,
                        THREAT_RADIUS_SM, LOITER_STANDOFF, ROUTE_FACTOR));

        runSensitivity("Threat Radius (sm)",1000, 2200, 9,
                (val) -> sweep(NUM_B1, NUM_B52, NUM_KC135, NUM_KC46,
                        B1_MC_RATE, B52_MC_RATE, TANKER_MC_RATE,
                        val, LOITER_STANDOFF, ROUTE_FACTOR));

        runSensitivity("Route Factor",      1.05, 1.35, 7,
                (val) -> sweep(NUM_B1, NUM_B52, NUM_KC135, NUM_KC46,
                        B1_MC_RATE, B52_MC_RATE, TANKER_MC_RATE,
                        THREAT_RADIUS_SM, LOITER_STANDOFF, val));

        runSensitivity("Loiter Standoff (sm)", 100, 600, 6,
                (val) -> sweep(NUM_B1, NUM_B52, NUM_KC135, NUM_KC46,
                        B1_MC_RATE, B52_MC_RATE, TANKER_MC_RATE,
                        THREAT_RADIUS_SM, val, ROUTE_FACTOR));

        runSensitivity("Tanker MC Rate",    0.40, 0.70, 7,
                (val) -> sweep(NUM_B1, NUM_B52, NUM_KC135, NUM_KC46,
                        B1_MC_RATE, B52_MC_RATE, val,
                        THREAT_RADIUS_SM, LOITER_STANDOFF, ROUTE_FACTOR));

        // Integer sweeps for force size
        runSensitivityInt("Number of B-1s",  5, 40, 8,
                (val) -> sweep(val, NUM_B52, NUM_KC135, NUM_KC46,
                        B1_MC_RATE, B52_MC_RATE, TANKER_MC_RATE,
                        THREAT_RADIUS_SM, LOITER_STANDOFF, ROUTE_FACTOR));

        runSensitivityInt("Number of B-52s", 10, 80, 8,
                (val) -> sweep(NUM_B1, val, NUM_KC135, NUM_KC46,
                        B1_MC_RATE, B52_MC_RATE, TANKER_MC_RATE,
                        THREAT_RADIUS_SM, LOITER_STANDOFF, ROUTE_FACTOR));

        runSensitivityInt("Number of KC-135s", 10, 80, 8,
                (val) -> sweep(NUM_B1, NUM_B52, val, NUM_KC46,
                        B1_MC_RATE, B52_MC_RATE, TANKER_MC_RATE,
                        THREAT_RADIUS_SM, LOITER_STANDOFF, ROUTE_FACTOR));

        runSensitivityInt("Number of KC-46s", 5, 60, 8,
                (val) -> sweep(NUM_B1, NUM_B52, NUM_KC135, val,
                        B1_MC_RATE, B52_MC_RATE, TANKER_MC_RATE,
                        THREAT_RADIUS_SM, LOITER_STANDOFF, ROUTE_FACTOR));
    }

    /* ====================================================================
       CAMPAIGN CONSTRUCTION HELPERS
       ==================================================================== */

    static Target buildTarget() {
        return new Target("Taiwan Strait Midpoint", 24.05, 119.50);
    }

    static List<Base> buildBases() {
        List<Base> bases = new ArrayList<>();
        //                      Name                         bCap tCap   lat          lon
        // Australia
        bases.add(new Base("RAAF Darwin",                     8,   8, -12.414722,  130.876667));
       bases.add(new Base("RAAF Curtin",                     4,   2, -17.581389,  123.828333));
        bases.add(new Base("RAAF Learmonth",                  4,   2, -22.235833,  114.088611));
        bases.add(new Base("RAAF Amberley",                  15,  15, -27.640556,  152.711944));
        // Pacific
        bases.add(new Base("Wake Island AFB",                 4,   4,  19.282494,  166.636650));
        bases.add(new Base("Midway Atoll",                    2,   2,  28.207222, -177.373889));
        bases.add(new Base("Diego Garcia NSF",               12,   8,  -7.313267,   72.411089));
        // Hawaii
        bases.add(new Base("Pearl Harbor-Hickam AFB",        15,  15,  21.345994, -157.960157));
        bases.add(new Base("Kalaeloa (Barbers Point)",        4,   4,  21.307134, -158.070444));
        // Alaska
        bases.add(new Base("Elmendorf-Richardson AFB",       10,   10,  61.251353, -149.806526));
        bases.add(new Base("Eielson AFB",                    5,   5,  64.665640, -147.101430));
        bases.add(new Base("Eareckson AFS (Shemya)",          3,   3,  52.712258,  174.113589));
        // CONUS
        bases.add(new Base("Lewis-McChord JBLM",            25,   25,  47.147500, -122.479444));
        return bases;
    }

    /**
     * Build the entire force structure and run one 14-day campaign.
     * Returns a lightweight result.
     */
    static SimResult runOneCampaign(int nB1, int nB52, int nKC135, int nKC46,
                                    double b1MC, double b52MC, double tankerMC,
                                    double threat, double loiter, double route,
                                    Random rng) {
        Target target = buildTarget();
        List<Base> bases = buildBases();
        Missile missile = new Missile(MISSILE_TYPE);

        // Create bombers
        List<Bomber> b1List  = new ArrayList<>();
        List<Bomber> b52List = new ArrayList<>();
        for (int i = 0; i < nB1; i++) {
            Bomber b = new Bomber(Bomber.BomberType.B1, i + 1, b1MC);
            b.setMissile(missile);
            b1List.add(b);
        }
        for (int i = 0; i < nB52; i++) {
            Bomber b = new Bomber(Bomber.BomberType.B52, i + 1, b52MC);
            b.setMissile(missile);
            b52List.add(b);
        }

        // Create tankers
        List<Tanker> tankerList = new ArrayList<>();
        for (int i = 0; i < nKC135; i++) tankerList.add(new Tanker(Tanker.TankerType.KC135, i + 1));
        for (int i = 0; i < nKC46; i++)  tankerList.add(new Tanker(Tanker.TankerType.KC46, i + 1));

        // Sort bases by distance to target
        Map<Base, Double> baseDist = new HashMap<>();
        for (Base base : bases) baseDist.put(base, base.distanceTo(target));
        bases.sort(Comparator.comparingDouble(baseDist::get));


        int idx = 0;
        for (Base base : bases) {
            while (idx < b52List.size() && base.bomberSlotAvailable()) {
                base.addBomber(b52List.get(idx));
                b52List.get(idx).setBase(base);
                idx++;
            }
            if (idx >= b52List.size()) break;
        }
        idx = 0;
        for (Base base : bases) {
            while (idx < b1List.size() && base.bomberSlotAvailable()) {
                base.addBomber(b1List.get(idx));
                b1List.get(idx).setBase(base);
                idx++;
            }
            if (idx >= b1List.size()) break;
        }


        // Assign tankers to bases that have tanker capacity, sorted by distance to target
        idx = 0;
        for (Base base : bases) {
            while (idx < tankerList.size() && base.tankerSlotAvailable()) {
                base.addTanker(tankerList.get(idx));
                tankerList.get(idx).setBase(base);
                idx++;
            }
            if (idx >= tankerList.size()) break;
        }

        TankerPool tankerPool = new TankerPool(tankerList, tankerMC);

        List<Bomber> allBombers = new ArrayList<>();
        allBombers.addAll(b1List);
        allBombers.addAll(b52List);

        Campaign campaign = new Campaign(
                CAMPAIGN_DAYS, target, bases,
                threat, loiter, route,
                ATTRITION_RATE, INITIAL_STOCKPILE, DAILY_REPLENISH,
                tankerPool, rng);
        campaign.run(allBombers);

        return new SimResult(
                campaign.getTotalMissilesLaunched(),
                campaign.getTotalSortiesGenerated(),
                campaign.getRemainingAircraft(),
                campaign.getRemainingStockpile());
    }

    /**
     * Same as above but prints day-by-day + summary.
     */
    static SimResult runOneCampaignVerbose(int nB1, int nB52, int nKC135, int nKC46,
                                           double b1MC, double b52MC, double tankerMC,
                                           double threat, double loiter, double route,
                                           Random rng) {
        Target target = buildTarget();
        List<Base> bases = buildBases();
        Missile missile = new Missile(MISSILE_TYPE);

        List<Bomber> b1List  = new ArrayList<>();
        List<Bomber> b52List = new ArrayList<>();
        for (int i = 0; i < nB1; i++) {
            Bomber b = new Bomber(Bomber.BomberType.B1, i + 1, b1MC);
            b.setMissile(missile);
            b1List.add(b);
        }
        for (int i = 0; i < nB52; i++) {
            Bomber b = new Bomber(Bomber.BomberType.B52, i + 1, b52MC);
            b.setMissile(missile);
            b52List.add(b);
        }

        List<Tanker> tankerList = new ArrayList<>();
        for (int i = 0; i < nKC135; i++) tankerList.add(new Tanker(Tanker.TankerType.KC135, i + 1));
        for (int i = 0; i < nKC46; i++)  tankerList.add(new Tanker(Tanker.TankerType.KC46, i + 1));

        Map<Base, Double> baseDist = new HashMap<>();
        for (Base base : bases) baseDist.put(base, base.distanceTo(target));
        bases.sort(Comparator.comparingDouble(baseDist::get));

        // Print base allocation
        System.out.println("\n=== BASE DISTANCES TO TARGET ===");
        for (Base base : bases) {
            System.out.printf("  %-30s  %.0f sm%n", base.getName(), baseDist.get(base));
        }

        int bidx = 0;
        for (Base base : bases) {
            while (bidx < b1List.size() && base.bomberSlotAvailable()) {
                base.addBomber(b1List.get(bidx));
                b1List.get(bidx).setBase(base);
                bidx++;
            }
            if (bidx >= b1List.size()) break;
        }
        bidx = 0;
        for (Base base : bases) {
            while (bidx < b52List.size() && base.bomberSlotAvailable()) {
                base.addBomber(b52List.get(bidx));
                b52List.get(bidx).setBase(base);
                bidx++;
            }
            if (bidx >= b52List.size()) break;
        }
        bidx = 0;
        for (Base base : bases) {
            while (bidx < tankerList.size() && base.tankerSlotAvailable()) {
                base.addTanker(tankerList.get(bidx));
                tankerList.get(bidx).setBase(base);
                bidx++;
            }
            if (bidx >= tankerList.size()) break;
        }

        System.out.println("\n=== BASE ALLOCATION ===");
        for (Base base : bases) {
            if (base.bomberCount() > 0 || base.tankerCount() > 0) {
                System.out.println("  " + base);
            }
        }

        TankerPool tankerPool = new TankerPool(tankerList, tankerMC);

        List<Bomber> allBombers = new ArrayList<>();
        allBombers.addAll(b1List);
        allBombers.addAll(b52List);

        // Count unassigned
        int unassigned = 0;
        for (Bomber b : allBombers) if (b.getBase() == null) unassigned++;
        if (unassigned > 0) {
            System.out.printf("\n  WARNING: %d bombers could not be assigned to any base!%n", unassigned);
        }

        Campaign campaign = new Campaign(
                CAMPAIGN_DAYS, target, bases,
                threat, loiter, route,
                ATTRITION_RATE, INITIAL_STOCKPILE, DAILY_REPLENISH,
                tankerPool, rng);
        campaign.run(allBombers);
        campaign.printDailyResults();
        campaign.printSummary();

        return new SimResult(
                campaign.getTotalMissilesLaunched(),
                campaign.getTotalSortiesGenerated(),
                campaign.getRemainingAircraft(),
                campaign.getRemainingStockpile());
    }

    /* ====================================================================
       SENSITIVITY ANALYSIS
       ==================================================================== */

    /** Functional interface for sweep evaluation */
    @FunctionalInterface
    interface SweepFunction {
        double evaluate(double value);
    }

    @FunctionalInterface
    interface SweepFunctionInt {
        double evaluate(int value);
    }

    /**
     * Run a sweep for one continuous variable.
     * At each value, run 100 MC iterations and report mean.
     */
    static void runSensitivity(String varName, double low, double high, int steps,
                               SweepFunction fn) {
        System.out.printf("--- Sensitivity: %s (%.2f to %.2f) ---%n", varName, low, high);
        System.out.printf("  %-20s  %15s%n", "Value", "Mean Missiles (14d)");
        System.out.printf("  %-20s  %15s%n", "--------------------", "---------------");

        double step = (high - low) / (steps - 1);
        for (int i = 0; i < steps; i++) {
            double val = low + i * step;
            double result = fn.evaluate(val);
            System.out.printf("  %-20.4f  %15.0f%n", val, result);
        }
        System.out.println();
    }

    static void runSensitivityInt(String varName, int low, int high, int steps,
                                  SweepFunctionInt fn) {
        System.out.printf("--- Sensitivity: %s (%d to %d) ---%n", varName, low, high);
        System.out.printf("  %-20s  %15s%n", "Value", "Mean Missiles (14d)");
        System.out.printf("  %-20s  %15s%n", "--------------------", "---------------");

        int step = Math.max(1, (high - low) / (steps - 1));
        for (int i = 0; i < steps; i++) {
            int val = low + i * step;
            if (val > high) val = high;
            double result = fn.evaluate(val);
            System.out.printf("  %-20d  %15.0f%n", val, result);
        }
        System.out.println();
    }

    /**
     * Run 100 MC iterations for a given parameter set, return mean total missiles.
     */
    static double sweep(int nB1, int nB52, int nKC135, int nKC46,
                        double b1MC, double b52MC, double tankerMC,
                        double threat, double loiter, double route) {
        int SWEEP_ITER = 100;
        double sum = 0; int x = 0;
        for (int i = 0; i < SWEEP_ITER; i++) {
            Random rng = new Random(1000 + i);
            SimResult sr = runOneCampaign(nB1, nB52, nKC135, nKC46,
                    b1MC, b52MC, tankerMC, threat, loiter, route, rng);
            sum += sr.totalMissiles;
        }
        return sum / SWEEP_ITER;
    }

    /* ====================================================================
       UTILITY
       ==================================================================== */

    static class SimResult {
        double totalMissiles;
        double totalSorties;   // ADD THIS FIELD
        int endAircraft;
        int endStockpile;
        SimResult(double m, double so, int a, int s) {
            totalMissiles = m; totalSorties = so; endAircraft = a; endStockpile = s;
        }
    }

    static void printDistribution(double[] sorted) {
        System.out.printf("  Mean:     %10.0f%n", mean(sorted));
        System.out.printf("  Median:   %10.0f%n", percentile(sorted, 0.50));
        System.out.printf("  5th %%:    %10.0f%n", percentile(sorted, 0.05));
        System.out.printf("  25th %%:   %10.0f%n", percentile(sorted, 0.25));
        System.out.printf("  75th %%:   %10.0f%n", percentile(sorted, 0.75));
        System.out.printf("  95th %%:   %10.0f%n", percentile(sorted, 0.95));
        System.out.printf("  Min:      %10.0f%n", sorted[0]);
        System.out.printf("  Max:      %10.0f%n", sorted[sorted.length - 1]);
    }

    static double mean(double[] arr) {
        double s = 0;
        for (double v : arr) s += v;
        return s / arr.length;
    }

    static double percentile(double[] sorted, double p) {
        double idx = p * (sorted.length - 1);
        int lo = (int) Math.floor(idx);
        int hi = (int) Math.ceil(idx);
        if (lo == hi) return sorted[lo];
        double w = idx - lo;
        return sorted[lo] * (1 - w) + sorted[hi] * w;
    }
}