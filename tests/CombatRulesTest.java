package noel;
import static noel.CombatRules.*;
public class CombatRulesTest {
    static boolean near(double a,double b){return Math.abs(a-b)<1e-6;}
    public static void main(String[] args){
        assert hand("SHIELD")==Hand.SHIELD;
        assert hand("IRON_SWORD")==Hand.WEAPON && hand("STONE_AXE")==Hand.WEAPON && hand("COPPER_SWORD")==Hand.WEAPON;
        assert hand("STONE_SPEAR")==Hand.WEAPON && hand("MACE")==Hand.WEAPON;
        for(String s:new String[]{"IRON_PICKAXE","IRON_SHOVEL","BOW","TRIDENT","AIR",null})
            assert hand(s)==Hand.OTHER:s;

        for(String s:new String[]{"IRON_HELMET","DIAMOND_CHESTPLATE","NETHERITE_LEGGINGS","IRON_BOOTS"})assert heavy(s):s;
        for(String s:new String[]{"LEATHER_CHESTPLATE","COPPER_BOOTS","CHAINMAIL_HELMET","GOLDEN_LEGGINGS","IRON_SWORD","TURTLE_HELMET","ELYTRA","AIR",null})
            assert !heavy(s):s;

        double[] parry={.10,.15,.20,.25,.30};
        assert near(tier(parry,1),.10) && near(tier(parry,5),.30) && near(tier(parry,9),.30) && near(tier(parry,0),.10);
        assert tier(new double[0],3)==0;
        assert parries(.10,.0999) && !parries(.10,.10) && !parries(0,0);

        assert inFront(0,1,0,5) && inFront(0,1,4,1) && !inFront(0,1,0,-5) && !inFront(0,1,5,0);

        // Iron sword: 1.6 attacks per second, 12.5 ticks.
        assert near(cooldownTicks(1.6),12.5);
        assert near(charge(12,12.5),1) && near(charge(100,12.5),1);
        assert near(charge(0,12.5),.04);
        assert near(chargeFactor(1),1) && near(chargeFactor(.5),.4) && near(chargeFactor(0),.2);
        assert near(offhandDamage(6,.5,1),3);
        assert near(offhandDamage(6,.8,.5),6*.8*.4);

        assert near(threat(5,20,false,3),5) && near(threat(5,20,true,3),15);
        assert near(threat(50,8,false,3),8) && near(threat(50,8,true,3),24);
        assert threat(-1,8,true,3)==0;

        assert gauge(0,200,336)==0 && gauge(-5,200,336)==0 && gauge(200,200,336)==335 && gauge(100,200,336)==168 && gauge(1,200,336)==16 && gauge(5,0,336)==0;
        assert !ready(59,0,60) && ready(60,0,60) && remaining(20,0,60)==40 && remaining(100,0,60)==0;
    }
}
