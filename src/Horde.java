package noel;

/**
 * Horde size by number of players, successive groups within a wave and boss scaling.
 * Values come from the "groupes successifs" variant of simulations/RAPPORT.md (1, 2 and 4 players).
 * Three players and more than four players are interpolated or extrapolated, not simulated.
 */
final class Horde {
    private Horde(){}

    /** Seconds between two groups of the same wave, at least. */
    static final int GROUP_DELAY=3;

    /** Share of the reference wave size (Progression.size) for this many players. */
    static double share(int players){
        return switch(Math.max(1,players)){
            case 1 -> .28;
            case 2 -> .50;
            case 3 -> .65;
            case 4 -> .80;
            default -> Math.min(1,.80+.10*(players-4));
        };
    }
    /** Elves of the whole wave, boss excluded, all groups included. */
    static int total(int reference,int players){
        return Math.max(1,(int)Math.round(reference*share(players)));
    }
    /** Elves alive at the same time, boss and summons included. */
    static int cap(int players){
        return players<=1?2:(int)Math.round(1.5*players);
    }
    /** A new group comes when at most half the cap is alive, three seconds after the previous one. */
    static boolean reinforce(int living,int pending,int cap,int second,int lastGroup){
        return pending>0 && living<=cap/2 && second-lastGroup>=GROUP_DELAY;
    }

    // Boss health and damage factors for 1, 2 and 4 players, by tier. Index 0: health, 1: damage.
    private static final double[][] CHEF={{.30,.65},{.50,.75},{.85,.90}};
    private static final double[][] CHEF_T3={{.24,.50},{.45,.65},{.85,.90}};
    private static final double[][] SANTA={{.16,.40},{.32,.55},{.60,.73}};

    /** Health and damage factors of the tier boss, applied after the tier multiplier. */
    static double[] boss(int tier,int players){
        double[][] table=tier>=Progression.TIERS?SANTA:tier==3?CHEF_T3:CHEF;
        int n=Math.max(1,players);
        double hp,damage;
        if(n==1){hp=table[0][0];damage=table[0][1];}
        else if(n==2){hp=table[1][0];damage=table[1][1];}
        else if(n==3){hp=(table[1][0]+table[2][0])/2;damage=(table[1][1]+table[2][1])/2;}
        else{
            hp=Math.min(1,table[2][0]+.10*(n-4));
            damage=Math.min(1,table[2][1]+.05*(n-4));
        }
        return new double[]{hp,damage};
    }
}
