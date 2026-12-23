package noel;
import java.util.*;
public class CombatThreatTest {
    static boolean near(double a,double b){return Math.abs(a-b)<1e-6;}
    public static void main(String[] args){
        UUID mob=id(1),tank=id(2),dps=id(3);
        var all=Set.of(tank,dps);
        var none=Set.<UUID>of();
        var t=new CombatThreat();
        // Without a score: behaviour of the game.
        assert t.choose(mob,null,all,all,1.1,1.3,0)==null;
        assert t.choose(mob,dps,all,all,1.1,1.3,0)==null;

        t.add(mob,tank,100);
        assert tank.equals(t.choose(mob,null,all,all,1.1,1.3,0));
        // A current target without score is left for the first player with one.
        assert tank.equals(t.choose(mob,dps,all,all,1.1,1.3,0));
        // Melee: 110 % is not enough, more is.
        t.add(mob,dps,110);
        assert tank.equals(t.choose(mob,tank,all,all,1.1,1.3,0));
        t.add(mob,dps,.5);
        assert dps.equals(t.choose(mob,tank,all,all,1.1,1.3,0));
        // Ranged: the same scores do not take the elf, 130 % is needed.
        assert tank.equals(t.choose(mob,tank,all,none,1.1,1.3,0));
        t.add(mob,dps,20);
        assert dps.equals(t.choose(mob,tank,all,none,1.1,1.3,0));
        // A player who may not be attacked is ignored, but keeps the score.
        assert tank.equals(t.choose(mob,dps,Set.of(tank),all,1.1,1.3,0));
        assert t.choose(mob,null,none,all,1.1,1.3,0)==null;

        // Warning before taking the elf: tank 100, dps 130.5 is above; set up a fresh table.
        var w=new CombatThreat();
        w.add(mob,tank,100);w.add(mob,dps,98);
        assert !w.nearlyAggro(mob,dps,tank,true,1.1,1.3,.9);
        w.add(mob,dps,2);
        assert w.nearlyAggro(mob,dps,tank,true,1.1,1.3,.9);
        assert !w.nearlyAggro(mob,dps,tank,false,1.1,1.3,.9);
        assert !w.nearlyAggro(mob,tank,tank,true,1.1,1.3,.9);
        assert !w.nearlyAggro(mob,dps,null,true,1.1,1.3,.9);

        // Taunt: highest score, locked 4 s (80 ticks), then the usual margins.
        var p=new CombatThreat();
        p.add(mob,dps,200);
        p.taunt(mob,tank,80,10);
        assert near(p.score(mob,tank),200);
        assert tank.equals(p.choose(mob,dps,all,all,1.1,1.3,0));
        p.add(mob,dps,500);
        assert tank.equals(p.choose(mob,tank,all,all,1.1,1.3,79));
        assert dps.equals(p.choose(mob,tank,all,all,1.1,1.3,80));
        // Taunt on an elf without score.
        var q=new CombatThreat();
        q.taunt(mob,tank,80,10);
        assert near(q.score(mob,tank),10) && tank.equals(q.choose(mob,null,all,all,1.1,1.3,0));

        // Decay of 5 % per second, then forgotten.
        var d=new CombatThreat();
        d.add(mob,dps,100);d.decay(.95);
        assert near(d.score(mob,dps),95);
        for(int i=0;i<200;i++)d.decay(.95);
        assert d.scores(mob).isEmpty() && d.mobs().isEmpty();

        // Death, disconnection, world change; removal of elves.
        var r=new CombatThreat();
        r.add(mob,tank,5);r.add(mob,dps,9);r.add(id(9),dps,1);
        r.taunt(mob,dps,80,1);
        r.removePlayer(dps);
        assert r.score(mob,dps)==0 && r.score(mob,tank)==5 && !r.mobs().contains(id(9)) && r.taunter(mob,0)==null;
        r.keep(Set.of());
        assert r.mobs().isEmpty();

        cost();
    }
    /** 30 elves and 10 players: the threat work of one second stays far below a tick (50 ms). */
    static void cost(){
        var t=new CombatThreat();
        var rng=new Random(1);
        var players=new HashSet<UUID>();
        for(int p=0;p<10;p++)players.add(id(1000+p));
        for(int m=0;m<30;m++)for(var p:players)t.add(id(m),p,1+rng.nextInt(100));
        long best=Long.MAX_VALUE;
        for(int run=0;run<50;run++){
            long start=System.nanoTime();
            for(int m=0;m<30;m++){
                for(int half=0;half<2;half++)t.choose(id(m),id(1000),players,players,1.1,1.3,0);
                for(var p:players){t.add(id(m),p,1);t.nearlyAggro(id(m),p,id(1000),true,1.1,1.3,.9);}
            }
            t.decay(.999);
            best=Math.min(best,System.nanoTime()-start);
        }
        System.out.println("Menace, 30 lutins et 10 joueurs : "+best/1000+" µs par seconde de jeu");
        assert best<10_000_000;
    }
    static UUID id(int n){return new UUID(0,n);}
}
