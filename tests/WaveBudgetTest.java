package noel;

import java.util.*;

public class WaveBudgetTest {
    static double sum(List<String> ids,Map<String,Double> place){double s=0;for(var id:ids)s+=place.get(id);return s;}
    public static void main(String[] args){
        double[] start={2,4,6,8,10},step={.5,1,1.5,2,2.5};

        // Budget of a wave: start + (wave - 1) × step; boss escort = half the last normal wave.
        assert WaveBudget.budget(start,step,1,1,false)==2;
        assert WaveBudget.budget(start,step,2,3,false)==6;
        assert WaveBudget.budget(start,step,1,Progression.WAVES,true)==(2+(Progression.WAVES-2)*.5)/2;

        // Places by type: the Coureur is small, the Colosse big.
        Map<String,Double> place=new HashMap<>();
        for(var id:Progression.TYPES)place.put(id,1.0);
        place.put("coureur",.25);place.put("traqueur",.75);place.put("colosse",1.25);

        // Tier 1, budget 3: only coureur and traqueur exist. The total never goes over the budget
        // and the room left is smaller than the cheapest type.
        for(int seed=0;seed<200;seed++){
            var r=new Random(seed);
            var ids=WaveBudget.fill(3,1,place::get,r::nextDouble);
            assert !ids.isEmpty();
            double s=sum(ids,place);
            assert s<=3+1e-9:"dépasse "+s;
            assert 3-s<.25-1e-9:"reste "+(3-s)+" "+ids;
            for(var id:ids)assert id.equals("coureur")||id.equals("traqueur"):id;
        }

        // A budget of 3.75 out of 4 is topped up with a 0.25 elf when one is available (here the tier has Coureurs).
        var odd=WaveBudget.fill(3.75,1,place::get,new Random(1)::nextDouble);
        assert 3.75-sum(odd,place)<.25-1e-9;

        // A budget smaller than the cheapest elf still gives one elf (the cheapest of the tier).
        var tiny=WaveBudget.fill(.1,1,place::get,new Random(2)::nextDouble);
        assert tiny.equals(List.of("coureur")):tiny;
        // A solo player at tier 1 wave 1 with budget 0.75: either a Traqueur or up to three Coureurs.
        var solo=WaveBudget.fill(.75,1,place::get,new Random(3)::nextDouble);
        assert sum(solo,place)<=.75+1e-9 && !solo.isEmpty();

        // The big types appear when the budget allows it and the tier unlocks them.
        boolean colosse=false;
        for(int seed=0;seed<300;seed++)if(WaveBudget.fill(8,2,place::get,new Random(seed)::nextDouble).contains("colosse"))colosse=true;
        assert colosse;
        for(int seed=0;seed<100;seed++)assert !WaveBudget.fill(8,1,place::get,new Random(seed)::nextDouble).contains("colosse");

        // Safety limit on the number of elves.
        place.put("coureur",.05);
        for(int seed=0;seed<20;seed++)assert WaveBudget.fill(30,1,place::get,new Random(seed)::nextDouble).size()<=WaveBudget.MAX;

        // Old files: start and step derived from the old size factor.
        double[] f={1.5,1.25,1,1,1};
        assert WaveBudget.legacyStart(1,f[0])==3 && WaveBudget.legacyStep(1,f[0])==.75;
        assert WaveBudget.legacyStart(2,f[1])==5 && WaveBudget.legacyStep(2,f[1])==1.25;
        System.out.println("OK: budget de vague");
    }
}
