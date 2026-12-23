package noel;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import static net.kyori.adventure.text.format.NamedTextColor.*;

/**
 * Training by day, in front of the workshop, for everyone at once: the equipment of the chosen role at the chosen
 * tier, against elves that really strike but never die. Nobody dies either, and nothing is counted anywhere.
 */
final class VillageEntrainement implements Listener {
    /** What one player did with one role. */
    static final class Score {
        final String role;
        private double dealt,taken;
        private int knockouts,first=-1,last;
        Score(String role){this.role=role;}
        private void at(int tick){if(first<0)first=tick;last=tick;}
        void dealt(double damage,int tick){dealt+=damage;at(tick);}
        void taken(double damage,int tick){taken+=damage;at(tick);}
        void knockout(){knockouts++;}
        boolean empty(){return first<0;}
        double seconds(){return Math.max(1,(last-first)/20.0);}
        double dealtRate(){return dealt/seconds();}
        double takenRate(){return taken/seconds();}
        String summary(int tier){
            return role+", tier "+tier+" : "+n(dealtRate())+" dégâts faits par seconde, "+n(takenRate())+" reçus, "
                +(knockouts==0?"jamais mort":"mort "+knockouts+" fois")+" ("+Math.round(seconds())+" s)";
        }
    }
    static String n(double v){return String.format(Locale.FRENCH,"%.1f",v);}

    private final Village village;
    private final Lutins plugin;
    private final Map<UUID,Village.Participant> members=new HashMap<>();
    private final Map<UUID,Score> scores=new HashMap<>();
    private final Set<UUID> elves=new HashSet<>();
    private int tier,type,count=1;

    VillageEntrainement(Village village,Lutins plugin){
        this.village=village;this.plugin=plugin;
        Bukkit.getPluginManager().registerEvents(this,plugin);
    }
    Village.Participant who(UUID id){return members.get(id);}
    boolean has(Entity e){return members.containsKey(e.getUniqueId());}
    boolean active(){return !members.isEmpty();}
    Set<UUID> elves(){return elves;}
    int tier(){return tier==0?plugin.tier():tier;}
    int count(){return count;}
    Lutins.Role role(){return Lutins.Role.REGULAR.get(type);}

    // ---- Settings, shared by everyone training ---------------------------------------------------
    void changeTier(int step){tellAll();tier=Math.floorMod(tier()-1+step,Progression.TIERS)+1;again();}
    void changeType(int step){tellAll();type=Math.floorMod(type+step,Lutins.Role.REGULAR.size());again();}
    void changeCount(int step){tellAll();count=Math.floorMod(count-1+step,5)+1;again();}
    /** Same players, other elves or other equipment. */
    private void again(){
        removeElves();
        for(var id:members.keySet())if(Bukkit.getPlayer(id) instanceof Player p){village.equip(p,members.get(id));fresh(p);}
        fill();
    }
    void roleChanged(Player p){if(has(p)){tell(p);fresh(p);}}
    private void fresh(Player p){scores.put(p.getUniqueId(),new Score(members.get(p.getUniqueId()).choice.style.label));}
    private void tellAll(){for(var id:members.keySet())if(Bukkit.getPlayer(id) instanceof Player p)tell(p);}
    private void tell(Player p){
        var s=scores.get(p.getUniqueId());
        if(s!=null && !s.empty())p.sendMessage(Component.text("Essai • "+s.summary(tier()),AQUA));
    }

    // ---- In and out ------------------------------------------------------------------------------
    void join(Player p,Village.Participant who){
        members.put(p.getUniqueId(),who);
        fresh(p);
        fill();
        p.sendMessage(Component.text("Entraînement : personne ne meurt, rien ne compte. L'atelier est un abri. Pour arrêter : les cadeaux de l'atelier.",GREEN));
    }
    /** False: this player was not training. */
    boolean remove(Player p){
        if(!has(p))return false;
        tell(p);
        members.remove(p.getUniqueId());scores.remove(p.getUniqueId());
        if(members.isEmpty()){removeElves();tier=0;}
        return true;
    }
    private void removeElves(){
        for(var id:elves)if(Bukkit.getEntity(id) instanceof Entity e){plugin.forget(e);e.remove();}
        elves.clear();
    }
    private void fill(){
        elves.removeIf(id->!(Bukkit.getEntity(id) instanceof Mob m) || !m.isValid());
        for(int i=elves.size();active() && i<count;i++){
            var mob=plugin.trainingElf(place(),role(),tier());
            if(mob.isValid())elves.add(mob.getUniqueId());
        }
    }
    /** In front of the workshop, on the ground. */
    private Location place(){
        var exit=village.exit();
        var rng=ThreadLocalRandom.current();
        for(int i=0;i<40;i++){
            double angle=rng.nextDouble()*2*Math.PI,far=rng.nextDouble(5,10);
            var at=plugin.ground(exit.clone().add(Math.cos(angle)*far,0,Math.sin(angle)*far));
            if(at!=null && !village.noSpawn(at))return at;
        }
        return exit;
    }
    /** Every second: elves stay around, healthy, and after someone. */
    void second(){
        if(!active())return;
        fill();
        var ready=new ArrayList<Player>();
        for(var id:members.keySet())if(Bukkit.getPlayer(id) instanceof Player p && !village.sheltered(p))ready.add(p);
        for(var id:elves){
            if(!(Bukkit.getEntity(id) instanceof Mob m))continue;
            m.setHealth(m.getAttribute(Attribute.MAX_HEALTH).getValue());
            if(m.getLocation().distanceSquared(village.exit())>35*35)m.teleport(place());
            if(m.getTarget()==null && !ready.isEmpty())
                m.setTarget(Collections.min(ready,Comparator.comparingDouble(p->p.getLocation().distanceSquared(m.getLocation()))));
        }
    }

    // ---- Blows -----------------------------------------------------------------------------------
    private static Entity author(EntityDamageEvent e){
        if(!(e instanceof EntityDamageByEntityEvent by))return null;
        return by.getDamager() instanceof Projectile p && p.getShooter() instanceof Entity s?s:by.getDamager();
    }
    @EventHandler(priority=EventPriority.LOWEST,ignoreCancelled=true)
    public void stranger(EntityDamageEvent e){
        if(elves.contains(e.getEntity().getUniqueId()) && !(author(e) instanceof Player p && has(p)))e.setCancelled(true);
    }
    /** Last word on each blow: it is shown, and nobody dies of it. */
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void blow(EntityDamageEvent e){
        if(!active() || e.getCause()==EntityDamageEvent.DamageCause.VOID || e.getCause()==EntityDamageEvent.DamageCause.KILL)return;
        int now=Bukkit.getCurrentTick();
        double damage=e.getFinalDamage();
        if(elves.contains(e.getEntity().getUniqueId())){
            if(author(e) instanceof Player p && scores.get(p.getUniqueId()) instanceof Score s){s.dealt(damage,now);show(p,s,"Coup donné : "+n(damage));}
            return;
        }
        if(!(e.getEntity() instanceof Player p) || !(scores.get(p.getUniqueId()) instanceof Score s))return;
        s.taken(Math.min(damage,p.getHealth()+p.getAbsorptionAmount()),now);
        show(p,s,"Coup reçu : "+n(damage));
        if(damage<p.getHealth()+p.getAbsorptionAmount())return;
        s.knockout();
        e.setDamage(0);
        p.setHealth(p.getAttribute(Attribute.MAX_HEALTH).getValue());
        p.showTitle(Title.title(Component.text("Tu serais mort",RED),Component.text("Ta vie est remplie, continue",GOLD)));
    }
    private void show(Player p,Score s,String last){
        p.sendActionBar(Component.text(last,GOLD).append(Component.text("   Faits : "+n(s.dealtRate())+"/s   Reçus : "+n(s.takenRate())+"/s",GRAY)));
    }
}
