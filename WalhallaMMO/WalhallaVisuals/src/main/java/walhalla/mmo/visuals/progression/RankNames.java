package walhalla.mmo.visuals.progression;

/**
 * Canonical rank names for levels 10, 20, 30 … 100.
 * Any level above 100 clamps to the last rank ("Ascendido").
 */
public final class RankNames {

    private static final String[] RANKS = {
            "Novato",    //  10
            "Recluta",   //  20
            "Soldado",   //  30
            "Veterano",  //  40
            "Élite",     //  50
            "Campeón",   //  60
            "Leyenda",   //  70
            "Mito",      //  80
            "Divino",    //  90
            "Ascendido"  // 100+
    };

    private RankNames() {}

    /**
     * Rank label for a level that is a multiple of 10 (i.e. a rank-up trigger).
     * Non-multiples clamp to the nearest lower bucket; levels above 100 return
     * the final rank.
     */
    public static String forLevel(int level) {
        if (level < 10) return RANKS[0];
        int idx = Math.min(RANKS.length - 1, (level / 10) - 1);
        if (idx < 0) idx = 0;
        return RANKS[idx];
    }
}
