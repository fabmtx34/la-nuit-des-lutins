package noel;
import java.util.*;
public class PlayerStatsTest {
    public static void main(String[] args){
        var s=new PlayerStats();
        UUID a=new UUID(0,1),b=new UUID(0,2);
        s.present(a,"A","tank");s.present(b,"B","");
        s.dealt(a,4.25);s.dealt(a,1);s.killed(a);s.taken(a,0,true);s.taken(a,3,false);s.died(a);
        s.present(a,"A","");
        s.dealt(new UUID(0,3),9); // jamais présenté : pas de ligne
        var rows=s.rows("i","p;q",2,5,4,"victoire",80,"e");
        assert rows.equals(List.of("i;p q;2;5;4;victoire;80;A;tank;5.3;2;1;3.0;2;1;1;e","i;p q;2;5;4;victoire;80;B;libre;0.0;0;0;0.0;0;0;0;e")):rows;
        for(var r:rows)assert r.split(";").length==PlayerStats.HEADER.split(";").length;
        s.reset();
        assert s.rows("i","",1,1,1,"defaite",1,"e").isEmpty();
        System.out.println("OK: style, dégâts, coups bloqués, morts par joueur");
    }
}
