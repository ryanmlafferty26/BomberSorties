/**
 * Models air-launched cruise missiles: JASSM, JASSM-ER, LRASM.
 * Ranges in nautical miles converted to statute miles (×1.15078).
 * Effective range applies a doctrinal planning factor (never fire at max theoretical range).
 */
public class Missile {

    public enum Type { JASSM, JASSM_ER, LRASM }

    private final Type type;
    private final String name;
    private final double maxRangeNM;       // nautical miles (published)
    private final double maxRangeSM;       // statute miles
    private final double planningFactor;   // fraction of max range used for mission planning
    private final double effectiveRangeSM; // statute miles, usable in sortie calc

    private static final double NM_TO_SM = 1.15078;

    public Missile(Type type) {
        this.type = type;
        switch (type) {
            case JASSM:
                this.name = "JASSM";
                this.maxRangeNM = 230;
                this.planningFactor = 0.80;
                break;
            case JASSM_ER:
                this.name = "JASSM-ER";
                this.maxRangeNM = 630;
                this.planningFactor = 0.80;
                break;
            case LRASM:
                this.name = "LRASM";
                this.maxRangeNM = 230;
                this.planningFactor = 0.80;
                break;
            default:
                throw new IllegalArgumentException("Unknown missile type: " + type);
        }
        this.maxRangeSM = maxRangeNM * NM_TO_SM;
        this.effectiveRangeSM = maxRangeSM * planningFactor;
    }

    public Type   getType()             { return type; }
    public String getName()             { return name; }
    public double getMaxRangeNM()       { return maxRangeNM; }
    public double getMaxRangeSM()       { return maxRangeSM; }
    public double getPlanningFactor()   { return planningFactor; }
    public double getEffectiveRangeSM() { return effectiveRangeSM; }

    @Override
    public String toString() {
        return String.format("%s (eff %.0f sm)", name, effectiveRangeSM);
    }
}