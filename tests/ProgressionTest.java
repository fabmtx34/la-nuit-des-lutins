package noel;

public class ProgressionTest {
    public static void main(String[] args){
        var p=new Progression(0,0);
        assert p.tier()==1 && p.wave()==1 && !p.boss();
        assert p.size()==2 && p.multiplier()==1 && p.bossType().equals("chef");

        // Waves grow inside tier 1, the sixth is a boss wave.
        int[] t1={2,3,3,4,4};
        for(int w=0;w<5;w++){assert p.size()==t1[w]:"T1 V"+(w+1)+" = "+p.size();p.win();}
        assert p.boss() && p.label().equals("T1 • Vague 6/6 • Boss") && p.size()==2;

        // Tier 2 is stronger and brings Colosses.
        p.win();
        assert p.tier()==2 && p.wave()==1 && p.size()==4 && p.multiplier()==1.25;
        assert p.record()==6;

        // Going back is allowed, never beyond the record.
        assert p.select(2) && p.index()==2 && p.record()==6;
        assert !p.select(7) && p.index()==2;
        assert !p.selectTier(3) && p.selectTier(2) && p.index()==6;
        assert p.selectTier(1) && p.index()==0;

        // Winning an old wave does not lower the record.
        p.win();
        assert p.index()==1 && p.record()==6;

        // The last wave repeats and sizes stay within the limit.
        var end=new Progression(Progression.LAST,Progression.LAST);
        assert end.tier()==5 && end.boss() && end.bossType().equals("perenoel");
        end.win();
        assert end.index()==Progression.LAST;
        for(int i=0;i<=Progression.LAST;i++){
            var q=new Progression(i,i);
            assert q.size()>=1 && q.size()<=32;
        }

        // Each tier only draws the types it has unlocked, with all of them reachable.
        for(int tier=1;tier<=Progression.TIERS;tier++){
            var seen=new java.util.HashSet<String>();
            for(int i=0;i<1000;i++){
                String id=Progression.pick(tier,i/1000.0);
                int k=java.util.Arrays.asList(Progression.TYPES).indexOf(id);
                assert Progression.FROM[k]<=tier:id+" en T"+tier;
                seen.add(id);
            }
            int unlocked=0;for(int f:Progression.FROM)if(f<=tier)unlocked++;
            assert seen.size()==unlocked:"T"+tier+" "+seen;
        }
        assert Progression.pick(1,0).equals("coureur") && Progression.pick(1,.999).equals("traqueur");

        // Saved values are clamped.
        var odd=new Progression(40,3);
        assert odd.record()==3 && odd.index()==3;
        // réglages par configuration
        Progression.configure(new int[]{1,1,1,1,1,1,1,1},new int[]{1,1,1,1,1,1,1,1});
        assert Progression.from("bonhomme")==1;
        assert Progression.pick(1,.999).equals("bonhomme");
        boolean refused=false;
        try{Progression.configure(new int[]{2,2,2,2,2,2,2,2},null);}catch(IllegalArgumentException e){refused=true;}
        assert refused:"aucun type au tier 1";
        refused=false;
        try{Progression.configure(new int[]{1,1},null);}catch(IllegalArgumentException e){refused=true;}
        assert refused:"mauvaise longueur";
        assert Progression.from("bonhomme")==1:"un refus ne change rien";
        Progression.configure(null,null);
        assert Progression.from("bonhomme")==4&&Progression.WEIGHT[1]==40;
        System.out.println("OK: tiers, sizes, boss, record, selection");
    }
}
