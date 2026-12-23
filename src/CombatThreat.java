package noel;

import java.util.*;

/**
 * Threat table of the elves: one score per elf and per player, as in World of Warcraft. Without the game.
 * An elf without any score keeps the behaviour of the game.
 */
final class CombatThreat {
    /** Below this, a score is forgotten. */
    private static final double FLOOR=.1;
    private final Map<UUID,Map<UUID,Double>> table=new HashMap<>();
    private record Taunt(UUID player,long until){}
    private final Map<UUID,Taunt> taunts=new HashMap<>();

    void add(UUID mob,UUID player,double points){
        if(points<=0)return;
        table.computeIfAbsent(mob,k->new HashMap<>()).merge(player,points,Double::sum);
    }

    double score(UUID mob,UUID player){return scores(mob).getOrDefault(player,0.0);}

    /** Scores of this elf; do not modify. */
    Map<UUID,Double> scores(UUID mob){
        var m=table.get(mob);
        return m==null?Map.of():m;
    }

    Set<UUID> mobs(){return table.keySet();}

    /** Every score is multiplied by keep (0.95 for -5 %). */
    void decay(double keep){
        for(var it=table.values().iterator();it.hasNext();){
            var scores=it.next();
            scores.replaceAll((p,v)->v*keep);
            scores.values().removeIf(v->v<FLOOR);
            if(scores.isEmpty())it.remove();
        }
    }

    /** Raises this player to the highest score (at least minimum) and locks the elf on the player until then. */
    void taunt(UUID mob,UUID player,long until,double minimum){
        double top=Math.max(minimum,scores(mob).values().stream().mapToDouble(Double::doubleValue).max().orElse(0));
        table.computeIfAbsent(mob,k->new HashMap<>()).merge(player,top,Math::max);
        taunts.put(mob,new Taunt(player,until));
    }

    UUID taunter(UUID mob,long now){
        var t=taunts.get(mob);
        if(t==null)return null;
        if(now>=t.until){taunts.remove(mob);return null;}
        return t.player;
    }

    /**
     * Target of an elf: null when nobody allowed has a score (behaviour of the game).
     * The current target is kept until a player passes its score by the margin of the range:
     * melee when close to the elf, ranged otherwise (1.1 and 1.3).
     *
     * @param current the present target, or null
     * @param allowed players the elf may attack now
     * @param close   players in melee range of the elf
     */
    UUID choose(UUID mob,UUID current,Set<UUID> allowed,Set<UUID> close,double meleeMargin,double rangedMargin,long now){
        UUID forced=taunter(mob,now);
        if(forced!=null && allowed.contains(forced))return forced;
        var scores=scores(mob);
        double base=current!=null && allowed.contains(current)?scores.getOrDefault(current,0.0):0;
        UUID best=null;double bestScore=0;
        for(var e:scores.entrySet()){
            UUID p=e.getKey();
            double v=e.getValue();
            if(!allowed.contains(p) || v<=bestScore || p.equals(current))continue;
            if(v>base*(close.contains(p)?meleeMargin:rangedMargin)){best=p;bestScore=v;}
        }
        if(best!=null)return best;
        return base>0?current:null;
    }

    /** True when this player, not the target, is close to taking the elf: ratio of the score needed (0.9). */
    boolean nearlyAggro(UUID mob,UUID player,UUID target,boolean close,double meleeMargin,double rangedMargin,double ratio){
        if(target==null || player.equals(target))return false;
        double mine=score(mob,player),theirs=score(mob,target);
        return theirs>0 && mine>=theirs*(close?meleeMargin:rangedMargin)*ratio;
    }

    /** Death, disconnection or change of world. */
    void removePlayer(UUID player){
        for(var scores:table.values())scores.remove(player);
        table.values().removeIf(Map::isEmpty);
        taunts.values().removeIf(t->t.player.equals(player));
    }

    void removeMob(UUID mob){table.remove(mob);taunts.remove(mob);}

    /** Forgets the elves that are not in this set. */
    void keep(Set<UUID> mobs){table.keySet().retainAll(mobs);taunts.keySet().retainAll(mobs);}

    void clear(){table.clear();taunts.clear();}
}
