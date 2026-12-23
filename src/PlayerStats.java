package noel;

import java.util.*;

/** Measures of one wave, player by player: style, damage dealt and taken, kills, blocked blows, deaths. */
final class PlayerStats {
    static final String HEADER="instant;profil;joueurs;tier;vague;resultat;duree_s;joueur;style;degats_infliges;coups_portes;lutins_tues;degats_recus;coups_recus;coups_bloques;morts;empreinte";

    private static final class Acc{String name="",style="";double dealt,taken;int hits,kills,received,blocked,deaths;}
    private final Map<UUID,Acc> players=new LinkedHashMap<>();
    private Acc of(UUID id){return players.computeIfAbsent(id,k->new Acc());}

    void reset(){players.clear();}
    /** Present in the wave, even without a single blow. An empty style keeps the last one known. */
    void present(UUID id,String name,String style){
        var a=of(id);
        a.name=name;
        if(!style.isEmpty())a.style=style;
    }
    void dealt(UUID id,double damage){var a=of(id);a.hits++;a.dealt+=damage;}
    void taken(UUID id,double damage,boolean blocked){var a=of(id);a.received++;a.taken+=damage;if(blocked)a.blocked++;}
    void killed(UUID id){of(id).kills++;}
    void died(UUID id){of(id).deaths++;}

    List<String> rows(String instant,String profile,int count,int tier,int wave,String result,long seconds,String fingerprint){
        var out=new ArrayList<String>();
        for(var a:players.values())if(!a.name.isEmpty())
            out.add(String.join(";",instant,profile.replace(';',' '),""+count,""+tier,""+wave,result,""+seconds,a.name,a.style.isEmpty()?"libre":a.style,
                n(a.dealt),""+a.hits,""+a.kills,n(a.taken),""+a.received,""+a.blocked,""+a.deaths,fingerprint));
        return out;
    }
    private static String n(double v){return String.format(Locale.ROOT,"%.1f",v);}
}
