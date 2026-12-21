package noel;

/**
 * Wave progression: TIERS tiers of WAVES waves, the last wave of a tier is a boss wave.
 * Waves are indexed from 0. The record is the highest index ever reached:
 * administrators may move back freely but never past the record.
 */
final class Progression {
    static final int TIERS=5, WAVES=6, LAST=TIERS*WAVES-1;
    private int current, record;

    Progression(int current,int record){
        this.record=Math.clamp(record,0,LAST);
        this.current=Math.clamp(current,0,this.record);
    }

    int index(){return current;}
    int record(){return record;}
    int tier(){return current/WAVES+1;}
    int wave(){return current%WAVES+1;}
    boolean boss(){return wave()==WAVES;}

    /** Elves in the wave, boss excluded. Grows with each wave and each tier. */
    int size(){
        int t=tier(),w=boss()?WAVES-1:wave();
        int n=(int)Math.round(2*t+(w-1)*t/2.0);
        return Math.min(32,boss()?Math.max(1,n/2):n);
    }
    /** Health and damage multiplier: +25 % per tier. */
    double multiplier(){return 1+.25*(tier()-1);}
    /** Elf types of the waves: id, first tier, weight. New types join as tiers go up. */
    static final String[] TYPES={"coureur","traqueur","colosse","glace","artificier","voleur","demolisseur","bonhomme"};
    static final int[] DEFAULT_FROM={1,1,2,2,3,3,4,4}, DEFAULT_WEIGHT={30,40,15,12,10,8,8,8};
    /** Current values: those of the game, unless config.yml changes them (see configure). */
    static int[] FROM=DEFAULT_FROM.clone(), WEIGHT=DEFAULT_WEIGHT.clone();
    /** Replaces the first tier and weight of each type. A null array keeps the game value. Refuses bad lengths and values. */
    static void configure(int[] from,int[] weight){
        int[] f=from==null?DEFAULT_FROM.clone():from.clone(),w=weight==null?DEFAULT_WEIGHT.clone():weight.clone();
        if(f.length!=TYPES.length||w.length!=TYPES.length)throw new IllegalArgumentException("une valeur par type attendue");
        for(int i=0;i<f.length;i++)if(f[i]<1||f[i]>TIERS||w[i]<1)throw new IllegalArgumentException("tier 1 à "+TIERS+", fréquence 1 ou plus");
        if(java.util.Arrays.stream(f).noneMatch(x->x==1))throw new IllegalArgumentException("au moins un type dès le tier 1");
        FROM=f;WEIGHT=w;
    }

    /** Elf type for a random value in [0,1), among the types unlocked in this tier. */
    /** First tier of a wave type, or a tier after the last one for an unknown id. */
    static int from(String id){
        for(int i=0;i<TYPES.length;i++)if(TYPES[i].equals(id))return FROM[i];
        return TIERS+1;
    }
    static String pick(int tier,double random){
        int total=0;
        for(int i=0;i<TYPES.length;i++)if(FROM[i]<=tier)total+=WEIGHT[i];
        double roll=random*total;
        for(int i=0;i<TYPES.length;i++){
            if(FROM[i]>tier)continue;
            roll-=WEIGHT[i];
            if(roll<0)return TYPES[i];
        }
        return TYPES[0];
    }
    String pick(double random){return pick(tier(),random);}
    /** Boss of the tier: the Chef, and the corrupted Santa for the final tier. */
    String bossType(){return tier()==TIERS?"perenoel":"chef";}

    /** All elves killed: next wave, or the last one again at the end. */
    void win(){
        if(current<LAST)current++;
        record=Math.max(record,current);
    }
    /** Administrators can pick any wave up to the record. */
    boolean select(int index){
        if(index<0 || index>record)return false;
        current=index;
        return true;
    }
    boolean selectTier(int tier){return select((tier-1)*WAVES);}

    String label(){return "T"+tier()+" • Vague "+wave()+"/"+WAVES+(boss()?" • Boss":"");}
    static String label(int index){return "T"+(index/WAVES+1)+" V"+(index%WAVES+1);}
}
