package noel;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;
import java.util.function.ToDoubleFunction;

/**
 * Wave size as a budget of places. Each tier has a starting budget and a growth per wave; the horde share
 * (by number of players) is applied by the caller. Each elf costs its place; elves are drawn among the types
 * of the tier that still fit, until nothing fits any more.
 */
final class WaveBudget {
    private WaveBudget(){}

    /** Safety limit: elves in one wave. */
    static final int MAX=60;

    /** Places of the wave before the horde share. A boss wave brings half of the last normal wave as escort. */
    static double budget(double[] start,double[] step,int tier,int wave,boolean boss){
        int t=Math.clamp(tier,1,start.length)-1;
        int w=boss?Progression.WAVES-1:wave;
        double value=start[t]+(Math.max(1,w)-1)*step[t];
        return boss?value/2:value;
    }

    /** Starting budget and growth of files written before budgets existed: old reference size × size factor. */
    static double legacyStart(int tier,double factor){return 2.0*tier*factor;}
    static double legacyStep(int tier,double factor){return tier/2.0*factor;}

    /**
     * Elf type ids of a wave. Types are drawn by weight among the unlocked ones whose place still fits in the
     * room left; the wave has at least one elf, the cheapest one of the tier when the budget is tiny.
     */
    static List<String> fill(double budget,int tier,ToDoubleFunction<String> place,DoubleSupplier random){
        var ids=new ArrayList<String>();
        double left=budget;
        while(ids.size()<MAX){
            int total=0;
            for(int i=0;i<Progression.TYPES.length;i++)
                if(Progression.FROM[i]<=tier && place.applyAsDouble(Progression.TYPES[i])<=left+1e-9)total+=Progression.WEIGHT[i];
            if(total==0)break;
            double roll=random.getAsDouble()*total;
            String chosen=null;
            for(int i=0;i<Progression.TYPES.length;i++){
                if(Progression.FROM[i]>tier || place.applyAsDouble(Progression.TYPES[i])>left+1e-9)continue;
                chosen=Progression.TYPES[i];
                roll-=Progression.WEIGHT[i];
                if(roll<0)break;
            }
            ids.add(chosen);
            left-=place.applyAsDouble(chosen);
        }
        if(ids.isEmpty()){
            String cheapest=null;
            for(int i=0;i<Progression.TYPES.length;i++)
                if(Progression.FROM[i]<=tier && (cheapest==null || place.applyAsDouble(Progression.TYPES[i])<place.applyAsDouble(cheapest)))
                    cheapest=Progression.TYPES[i];
            ids.add(cheapest);
        }
        return ids;
    }
}
