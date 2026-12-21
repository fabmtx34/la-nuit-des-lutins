package noel;

import java.util.*;

/** Mesures d'une vague, lutin par lutin (type de lutin) : coups, dégâts avant et après armure, coups bloqués, temps de vie, dégâts reçus. */
final class RoleStats {
    static final String HEADER="instant;profil;joueurs;tier;vague;lutin;apparus;morts;coups;degats_bruts;degats_finaux;coups_bloques;temps_vie_s;coups_recus;degats_recus;pv_total;empreinte";

    private static final class Acc{int spawned,dead,hits,blocked,hitsTaken;double raw,fin,taken,hp,life;}
    private final Map<String,Acc> m=new LinkedHashMap<>();
    private Acc of(String role){return m.computeIfAbsent(role,k->new Acc());}

    void spawn(String role,double maxHp){var a=of(role);a.spawned++;a.hp+=maxHp;}
    void died(String role){of(role).dead++;}
    /** Un coup du lutin sur un joueur : dégâts de base, dégâts réellement subis, bloqué au bouclier ou non. */
    void hit(String role,double raw,double fin,boolean blocked){var a=of(role);a.hits++;a.raw+=raw;a.fin+=fin;if(blocked)a.blocked++;}
    /** Dégâts que les joueurs ont fait à ce lutin. */
    void taken(String role,double damage){var a=of(role);a.hitsTaken++;a.taken+=damage;}
    /** Secondes passées en vie par un lutin (à sa mort, sa disparition ou la fin de la vague). */
    void life(String role,double seconds){of(role).life+=Math.max(0,seconds);}
    void reset(){m.clear();}

    /** Une ligne par type de lutin qui est apparu pendant la vague. */
    List<String> rows(String instant,String profile,int players,int tier,int wave,String fingerprint){
        var out=new ArrayList<String>();
        String p=profile.replace(';',' ');
        for(var e:m.entrySet()){
            var a=e.getValue();
            if(a.spawned==0)continue;
            out.add(String.join(";",instant,p,""+players,""+tier,""+wave,e.getKey(),""+a.spawned,""+a.dead,""+a.hits,n(a.raw),n(a.fin),""+a.blocked,n(a.life),""+a.hitsTaken,n(a.taken),n(a.hp),fingerprint));
        }
        return out;
    }
    private static String n(double v){return String.format(Locale.ROOT,"%.1f",v);}
}
