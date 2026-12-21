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
    static int total(int reference,int players){return total(reference,share(players));}
    /** Elves of the whole wave for a given share of the reference size (test bench). */
    static int total(int reference,double share){
        return Math.max(1,(int)Math.round(reference*share));
    }
    /** Elves alive at the same time, boss and summons included. */
    static int cap(int players){
        return players<=1?2:(int)Math.round(1.5*players);
    }
    /** Same rule with the places taken under the cap (elves may take less or more than one place). */
    static boolean reinforce(double load,int pending,int cap,int second,int lastGroup){
        return pending>0 && load<=cap/2+1e-9 && second-lastGroup>=GROUP_DELAY;
    }
    /** A new group comes when at most half the cap is alive, three seconds after the previous one. */
    static boolean reinforce(int living,int pending,int cap,int second,int lastGroup){
        return pending>0 && living<=cap/2 && second-lastGroup>=GROUP_DELAY;
    }

    // ---- "Paquets" variant, under test on the bench (December 2026) ----
    // A Coureur takes half a place under the cap, and the next group waits until a third of the cap is left,
    // so groups come bigger and less often. Not used by the game yet.
    /** Weight sets under test. Bosses and roles not listed take one place. */
    static final java.util.Map<String,java.util.Map<String,Double>> WEIGHTS=java.util.Map.of(
        "paquets",java.util.Map.of("coureur",.5),
        "paquets-gros",java.util.Map.of("coureur",.5,"colosse",1.25,"demolisseur",1.25),
        "paquets-masse",java.util.Map.of("coureur",.25,"colosse",1.5,"demolisseur",1.5));
    /** Place taken under the cap by an elf of this role id, in a weight set. */
    static double weight(String roleId,String set){
        var table=WEIGHTS.get(set);
        return table==null?1:table.getOrDefault(roleId,1.0);
    }
    /** Whether one more elf of this weight still fits under the cap. */
    static boolean fits(double load,double weight,int cap){return load+weight<=cap+1e-9;}
    /** A new pack comes when at most a third of the cap is taken, three seconds after the previous group. */
    static boolean reinforcePack(double load,int pending,int cap,int second,int lastGroup){
        return pending>0 && load<=cap/3.0+1e-9 && second-lastGroup>=GROUP_DELAY;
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
