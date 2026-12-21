package noel;

import java.util.*;

public class RoleStatsTest {
    public static void main(String[] args){
        var s=new RoleStats();
        // Deux artificiers apparaissent (18 PV chacun) ; l'un meurt après 10 s, l'autre survit 30 s.
        s.spawn("artificier",18);s.spawn("artificier",18);s.spawn("colosse",60);
        s.hit("artificier",11,8,false);          // coup touché, 3 absorbés par l'armure
        s.hit("artificier",11,0,true);           // coup bloqué au bouclier
        s.hit("colosse",8,8,false);
        s.taken("artificier",20);s.taken("artificier",16);
        s.died("artificier");
        s.life("artificier",10);s.life("artificier",30);s.life("colosse",25);

        var rows=s.rows("2026-12-21T10:00:00Z","Équilibré v1",2,3,4,"a1b2c3d4");
        assert rows.size()==2:rows;
        var art=rows.stream().filter(r->r.split(";")[5].equals("artificier")).findFirst().orElseThrow().split(";");
        // instant;profil;joueurs;tier;vague;lutin;apparus;morts;coups;degats_bruts;degats_finaux;coups_bloques;temps_vie_s;coups_recus;degats_recus;pv_total
        assert art.length==RoleStats.HEADER.split(";").length:art.length;
        assert art[1].equals("Équilibré v1")&&art[2].equals("2")&&art[3].equals("3")&&art[4].equals("4");
        assert art[6].equals("2")&&art[7].equals("1"):"apparus/morts";
        assert art[8].equals("2")&&art[9].equals("22.0")&&art[10].equals("8.0")&&art[11].equals("1"):String.join(";",art);
        assert art[12].equals("40.0")&&art[13].equals("2")&&art[14].equals("36.0")&&art[15].equals("36.0")&&art[16].equals("a1b2c3d4"):String.join(";",art);

        // Un lutin qui n'a rien fait (ni apparu) n'a pas de ligne ; un point-virgule dans le profil est neutralisé.
        assert new RoleStats().rows("t","",1,1,1,"x").isEmpty();
        s.reset();
        assert s.rows("t","a;b",1,1,1,"x").isEmpty();
        s.spawn("coureur",12);
        assert s.rows("t","a;b",1,1,1,"x").get(0).split(";")[1].equals("a b");
        System.out.println("OK: statistiques par lutin");
    }
}
