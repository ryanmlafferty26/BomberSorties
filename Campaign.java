import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Multi-day campaign model with attrition, stockpile management,
 * MC state machine advancement, and tanker integration.
 */
public class Campaign {

    /* ---- parameters ---- */
    private final int durationDays;
    private final Target target;
    private final List<Base> bases;
    private final double threatRadius;
    private final double loiterStandoff;
    private final double routeFactor;
    private final double attritionRatePerSortie;
    private final int initialStockpile;
    private final int dailyReplenishment;
    private final TankerPool tankerPool; // may be null

    /* ---- state ---- */
    private List<Bomber> activeBombers;
    private int currentStockpile;
    private final List<DailyResult> dailyResults = new ArrayList<>();
    private final Random rng;

    /** Stores one day of results. */
    public static class DailyResult {
        public int day;
        public int aircraftAvailable;
        public int aircraftMC;
        public int aircraftFeasible;
        public double sortiesGenerated;
        public double missilesLaunched;
        public int missilesInStockpile;
        public int aircraftLost;
        public int abortedSorties;
        public int refueledSorties;
        public int tankerSortiesUsed;
        public int tankerSortiesAvailable;

        @Override
        public String toString() {
            return String.format(
                    "Day %2d | AC: %3d | MC: %3d | Feasible: %3d | Sorties: %5.0f | " +
                            "Missiles: %6.0f | Stock: %5d | Lost: %2d | Aborts: %3d | Refueled: %3d",
                    day, aircraftAvailable, aircraftMC, aircraftFeasible,
                    sortiesGenerated, missilesLaunched, missilesInStockpile,
                    aircraftLost, abortedSorties, refueledSorties);
        }
    }

    public Campaign(int durationDays, Target target, List<Base> bases,
                    double threatRadius, double loiterStandoff, double routeFactor,
                    double attritionRate, int initialStockpile, int dailyReplenishment,
                    TankerPool tankerPool, Random rng) {
        this.durationDays = durationDays;
        this.target = target;
        this.bases = bases;
        this.threatRadius = threatRadius;
        this.loiterStandoff = loiterStandoff;
        this.routeFactor = routeFactor;
        this.attritionRatePerSortie = attritionRate;
        this.initialStockpile = initialStockpile;
        this.dailyReplenishment = dailyReplenishment;
        this.tankerPool = tankerPool;
        this.rng = rng;
    }

    /** Run the full campaign. */
    public void run(List<Bomber> allBombers) {
        activeBombers = new ArrayList<>(allBombers);
        currentStockpile = initialStockpile;
        dailyResults.clear();

        for (int day = 1; day <= durationDays; day++) {
            DailyResult result = simulateDay(day);
            dailyResults.add(result);
            currentStockpile += dailyReplenishment;
        }
    }

    private DailyResult simulateDay(int dayNumber) {
        DailyResult r = new DailyResult();
        r.day = dayNumber;
        r.aircraftAvailable = activeBombers.size();

        // Advance MC state machine for all bombers
        for (Bomber b : activeBombers) {
            b.advanceMCState(rng);
        }

        // Reset tanker pool
        if (tankerPool != null) {
            tankerPool.resetDaily(rng);
            r.tankerSortiesAvailable = tankerPool.getSortiesAvailableToday();
        }

        List<Bomber> dailyLosses = new ArrayList<>();
        int mcCount = 0;

        for (Bomber bomber : activeBombers) {
            if (bomber.getBase() == null) continue;
            if (!bomber.isAvailable()) continue;
            mcCount++;

            Sortie sortie = new Sortie(
                    bomber.getBase(), bomber, target,
                    threatRadius, loiterStandoff, routeFactor,
                    tankerPool, rng);
            sortie.fly();

            if (!sortie.isFeasible()) continue;
            r.aircraftFeasible++;

            if (sortie.getNumRefuels() > 0) r.refueledSorties++;

            double bomberSorties = sortie.getSortieRate();
            r.sortiesGenerated += bomberSorties;

            if (sortie.isLaunchSuccessful()) {
                double missiles = sortie.getMissilesPerDay();
                // Stockpile constraint
                if (currentStockpile <= 0) {
                    missiles = 0;
                } else if (missiles > currentStockpile) {
                    missiles = currentStockpile;
                }
                currentStockpile -= (int) missiles;
                if (currentStockpile < 0) currentStockpile = 0;
                r.missilesLaunched += missiles;
            } else {
                r.abortedSorties++;
            }

            // Attrition: discrete per sortie flown
            int discreteSorties = (int) bomberSorties;
            for (int s = 0; s < discreteSorties; s++) {
                if (rng.nextDouble() < attritionRatePerSortie) {
                    dailyLosses.add(bomber);
                    break; // bomber is lost, stop counting sorties
                }
            }
        }

        r.aircraftMC = mcCount;

        // Remove losses
        for (Bomber lost : dailyLosses) {
            lost.kill();
            activeBombers.remove(lost);
            if (lost.getBase() != null) {
                lost.getBase().removeBomber(lost);
            }
        }
        r.aircraftLost = dailyLosses.size();
        r.missilesInStockpile = currentStockpile;
        if (tankerPool != null) {
            r.tankerSortiesUsed = tankerPool.getSortiesUsedToday();
        }
        return r;
    }

    /* ---- reporting ---- */

    public void printDailyResults() {
        System.out.println("═══════════════════════════════════════════════════════" +
                "═══════════════════════════════════════════════════════");
        System.out.println("DAY-BY-DAY CAMPAIGN RESULTS (" + durationDays + " days)");
        System.out.println("═══════════════════════════════════════════════════════" +
                "═══════════════════════════════════════════════════════");
        for (DailyResult dr : dailyResults) {
            System.out.println(dr);
        }
    }

    public void printSummary() {
        double totalMissiles = 0, totalSorties = 0;
        int totalLost = 0, totalAborts = 0, totalRefueled = 0;
        for (DailyResult dr : dailyResults) {
            totalMissiles += dr.missilesLaunched;
            totalSorties += dr.sortiesGenerated;
            totalLost += dr.aircraftLost;
            totalAborts += dr.abortedSorties;
            totalRefueled += dr.refueledSorties;
        }
        int startAC = dailyResults.isEmpty() ? 0 : dailyResults.get(0).aircraftAvailable;
        int endAC = activeBombers.size();

        System.out.println();
        System.out.println("╔═══════════════════════════════════════════════╗");
        System.out.println("║           CAMPAIGN SUMMARY                   ║");
        System.out.println("╠═══════════════════════════════════════════════╣");
        System.out.printf( "Duration:            %3d days                ║%n", durationDays);
        System.out.printf( "Starting aircraft:   %3d                     ║%n", startAC);
        System.out.printf( "Ending aircraft:     %3d                     ║%n", endAC);
        System.out.printf( "Total losses:        %3d                     ║%n", totalLost);
        System.out.printf( "Total sorties:       %6.0f                  ║%n", totalSorties);
        System.out.printf( "Total missiles:      %6.0f                  ║%n", totalMissiles);
        System.out.printf( "Avg missiles/day:    %6.1f                  ║%n", totalMissiles / durationDays);
        System.out.printf( "Total aborts:        %3d                     ║%n", totalAborts);
        System.out.printf( "Refueled sorties:    %3d                     ║%n", totalRefueled);
        System.out.printf( "Final stockpile:     %5d                   ║%n", currentStockpile);
        System.out.println("╚═══════════════════════════════════════════════╝");
    }


    public double getTotalSortiesGenerated() {
        double total = 0;
        for (DailyResult dr : dailyResults) total += dr.sortiesGenerated;
        return total;
    }

    public double getTotalMissilesLaunched() {
        double t = 0;
        for (DailyResult dr : dailyResults) t += dr.missilesLaunched;
        return t;
    }

    public List<DailyResult> getDailyResults() { return dailyResults; }
    public int getRemainingAircraft()           { return activeBombers.size(); }
    public int getRemainingStockpile()          { return currentStockpile; }
}