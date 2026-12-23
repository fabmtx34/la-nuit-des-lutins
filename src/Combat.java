package noel;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import static net.kyori.adventure.text.format.NamedTextColor.*;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * Combat by held equipment: shield in the off hand (tank), sword, axe, spear or mace in the off hand (two weapons),
 * anything else (normal game), and the threat of the elves. In the village event the chosen style decides instead. Off unless config.yml sets combat.actif.
 * Calculations: CombatRules and CombatThreat.
 */
final class Combat implements Listener {
    private static final class HandState {
        CombatRules.Hand kind;
        /** Item held: another one starts the delay again, even of the same kind (sword to axe). */
        Material item;
        long since;
        boolean raised;
        long tauntReady,tauntUntil,lastMiss=-1000;
        /** The end of the recharge has been announced. */
        boolean tauntTold=true;
        int tauntCaught;
        long lastSwing=Long.MIN_VALUE/2;
        long lastMessage=Long.MIN_VALUE/2;
        /** Until this tick, an arm swing of the off hand coming back from the client is ignored. */
        long echoUntil=Long.MIN_VALUE/2;
        HandState(CombatRules.Hand kind,Material item,long since){this.kind=kind;this.item=item;this.since=since;}
    }

    private final Lutins plugin;
    private final CombatThreat threat=new CombatThreat();
    private final Map<UUID,HandState> hands=new HashMap<>();
    /** Target chosen by the threat table for each elf. */
    private final Map<UUID,UUID> forced=new HashMap<>();
    /** Tick of the last off hand hit, per player then elf: the half second of invulnerability of that hand. */
    private final Map<UUID,Map<UUID,Long>> offHits=new HashMap<>();
    private final Map<UUID,BossBar> bars=new HashMap<>();
    /** Elf hit by an off hand right now: no knockback. */
    private UUID noKnockback;

    // Settings, read by reload().
    private boolean enabled,measure;
    private long delayTicks,tauntCooldown,tauntDuration;
    private double twoTaken=1,shieldDealt,shieldThreat,shieldRaisedPoints,shieldRaisedRadius,parryPoints,tauntRadius,tauntMinimum;
    private double[] parry,offhandShare;
    private double decay,meleeMargin,rangedMargin,meleeRange,alertRatio;
    private Set<String> ownTarget=Set.of();

    // Cost of the combat system, logged every minute when combat.mesure is true.
    private long nanos,worst,measured;

    Combat(Lutins plugin){this.plugin=plugin;}

    void start(){
        reload();
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,()->timed(this::track),4,4);
        Bukkit.getScheduler().runTaskTimer(plugin,()->timed(this::retarget),10,10);
        Bukkit.getScheduler().runTaskTimer(plugin,()->{timed(this::second);report();},20,20);
    }

    void reload(){
        FileConfiguration c=plugin.getConfig();
        enabled=c.getBoolean("combat.actif",false);
        measure=c.getBoolean("combat.mesure",false);
        delayTicks=Math.round(Math.max(0,c.getDouble("combat.delai-main-gauche",0))*20);
        twoTaken=Math.max(0,c.getDouble("combat.deux-armes.degats-recus",1.2));
        shieldDealt=Math.max(0,c.getDouble("combat.bouclier.degats-infliges",.8));
        shieldThreat=Math.max(0,c.getDouble("combat.bouclier.menace",3));
        parry=list(c,"combat.bouclier.parade",new double[]{.10,.15,.20,.25,.30});
        offhandShare=list(c,"combat.deux-armes.degats-main-gauche",new double[]{1,1,1,1,1});
        shieldRaisedPoints=c.getDouble("combat.aggro.bouclier-leve-points",4);
        shieldRaisedRadius=c.getDouble("combat.aggro.bouclier-leve-rayon",6);
        parryPoints=c.getDouble("combat.aggro.parade-points",10);
        decay=Math.clamp(c.getDouble("combat.aggro.baisse",.05),0,1);
        meleeMargin=Math.max(1,c.getDouble("combat.aggro.seuil-contact",1.1));
        rangedMargin=Math.max(1,c.getDouble("combat.aggro.seuil-distance",1.3));
        meleeRange=c.getDouble("combat.aggro.portee-contact",5);
        alertRatio=c.getDouble("combat.aggro.alerte",.9);
        ownTarget=new HashSet<>(c.isList("combat.aggro.cible-propre")?c.getStringList("combat.aggro.cible-propre"):List.of("voleur","traqueur"));
        tauntRadius=c.getDouble("combat.provocation.rayon",8);
        tauntDuration=Math.round(Math.max(0,c.getDouble("combat.provocation.duree",4))*20);
        tauntCooldown=Math.round(Math.max(0,c.getDouble("combat.provocation.recharge",10))*20);
        tauntMinimum=c.getDouble("combat.provocation.menace-minimale",10);
        if(!enabled)reset();
    }
    private static double[] list(FileConfiguration c,String path,double[] fallback){
        var l=c.getDoubleList(path);
        return l.isEmpty()?fallback:l.stream().mapToDouble(Double::doubleValue).toArray();
    }

    boolean enabled(){return enabled;}
    /** Share of the damage dealt by a tank. 1 when the combat rules are off. */
    double tankDealt(){return enabled?shieldDealt:1;}
    /** Figures of the styles, for their sheet. */
    VillageFiche.Chiffres figures(int protection,int tier){
        return new VillageFiche.Chiffres(tier,protection,(int)Math.round(100*CombatRules.tier(parry,tier)),(int)Math.round(100*(1-tankDealt())),
            (int)Math.round(100*(twoWeaponsTaken()-1)),(int)Math.round(tauntRadius),(int)(tauntDuration/20),(int)(tauntCooldown/20));
    }
    /** Share of the damage taken with the two-weapon style. 1 when the combat rules are off. */
    double twoWeaponsTaken(){return enabled?twoTaken:1;}
    /**
     * Two-weapon style: everything hurts more, counted on what is left after the armour. More raw damage also goes
     * through the armour better, so the raw value is searched for.
     */
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void exposed(EntityDamageEvent e){
        if(!enabled || twoTaken==1 || !(e.getEntity() instanceof Player p) || plugin.style(p)!=VillageEquipement.Style.AMBIDEXTRE)return;
        if(e.getCause()==EntityDamageEvent.DamageCause.VOID || e.getCause()==EntityDamageEvent.DamageCause.KILL)return;
        double wanted=e.getFinalDamage()*twoTaken;
        for(int i=0;i<6 && e.getFinalDamage()>0 && Math.abs(e.getFinalDamage()-wanted)>.01;i++)e.setDamage(e.getDamage()*wanted/e.getFinalDamage());
    }

    void stop(){reset();}

    private void reset(){
        threat.clear();forced.clear();offHits.clear();hands.clear();
        for(var e:bars.entrySet()){var p=Bukkit.getPlayer(e.getKey());if(p!=null)p.hideBossBar(e.getValue());}
        bars.clear();
    }

    private long now(){return Bukkit.getCurrentTick();}
    /** A player the combat applies to: a fighter of the plugin, during a wave. */
    private boolean fighting(Player p){return enabled && plugin.waveActive() && plugin.combatant(p);}

    /** The off hand of the player, kept up to date. The first sight counts as already held long enough. */
    private HandState hand(Player p){
        var item=p.getInventory().getItemInOffHand();
        var kind=CombatRules.hand(item.getType().name());
        var state=hands.get(p.getUniqueId());
        if(state==null){
            state=new HandState(kind,item.getType(),now()-delayTicks);
            hands.put(p.getUniqueId(),state);
        }else if(state.item!=item.getType()){
            state.kind=kind;state.item=item.getType();state.since=now();
            if(kind==CombatRules.Hand.WEAPON && delayTicks>0 && fighting(p)){
                p.setCooldown(item.getType(),(int)delayTicks);
                if(plugin.style(p)==null && heavy(p))refuse(p,state);
            }
        }
        return state;
    }
    private boolean active(HandState s,CombatRules.Hand kind){return s.kind==kind && CombatRules.ready(now(),s.since,delayTicks);}
    private boolean tank(Player p){
        var style=plugin.style(p);
        return fighting(p) && active(hand(p),CombatRules.Hand.SHIELD) && (style==null || style==VillageEquipement.Style.TANK);
    }
    /** Two weapons strike all the time in the world of the elves, wave or not. A builder in creative keeps the normal clicks. */
    private boolean twoWeapons(Player p){
        if(!enabled || p.getWorld()!=plugin.lutinWorld() || p.isDead() || hand(p).kind!=CombatRules.Hand.WEAPON
            || p.getGameMode()!=GameMode.SURVIVAL && p.getGameMode()!=GameMode.ADVENTURE)return false;
        var style=plugin.style(p);
        if(style==null || style==VillageEquipement.Style.AMBIDEXTRE)return true;
        var s=hand(p);
        if(now()-s.lastMessage>=200){
            s.lastMessage=now();
            p.sendMessage(Component.text("La main gauche ne frappe qu'avec le style ambidextre (cadeaux de l'atelier).",GRAY));
        }
        return false;
    }
    private static boolean heavy(Player p){
        for(var item:p.getInventory().getArmorContents())
            if(item!=null && CombatRules.heavy(item.getType().name()))return true;
        return false;
    }
    private void refuse(Player p,HandState s){
        if(now()-s.lastMessage<60)return;
        s.lastMessage=now();
        p.sendMessage(Component.text("Armure trop lourde pour frapper avec deux armes (fer, diamant, netherite). Cuir, cuivre, mailles ou or uniquement.",RED));
        p.playSound(p.getLocation(),Sound.BLOCK_NOTE_BLOCK_BASS,.6f,.8f);
    }

    // ---- Tank: parry, damage dealt and taunt ----------------------------------------------------

    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true)
    public void parry(EntityDamageByEntityEvent e){
        if(!(e.getEntity() instanceof Player p) || !tank(p) || p.isBlocking() || e.getDamage()<=0)return;
        var cause=e.getCause();
        if(cause!=EntityDamageEvent.DamageCause.ENTITY_ATTACK && cause!=EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK
            && cause!=EntityDamageEvent.DamageCause.PROJECTILE)return;
        Entity attacker=e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Entity s?s:e.getDamager();
        var role=plugin.role(attacker);
        if(role==null)return;
        var look=p.getLocation().getDirection();
        var to=e.getDamager().getLocation().toVector().subtract(p.getLocation().toVector());
        if(!CombatRules.inFront(look.getX(),look.getZ(),to.getX(),to.getZ()))return;
        if(!CombatRules.parries(CombatRules.tier(parry,plugin.tier(p)),ThreadLocalRandom.current().nextDouble()))return;
        e.setCancelled(true);
        // A parried assassin has still struck: it must show itself.
        plugin.assassinAttack(e);
        plugin.parried(role,p,e.getDamage());
        if(plugin.waveMembers().contains(attacker.getUniqueId()))threat.add(attacker.getUniqueId(),p.getUniqueId(),parryPoints);
        var at=p.getEyeLocation().add(look.multiply(.7));
        p.getWorld().playSound(p.getLocation(),Sound.ITEM_SHIELD_BLOCK,1f,1.3f);
        p.getWorld().spawnParticle(Particle.CRIT,at,8,.15,.15,.15,.1);
    }

    @EventHandler(priority=EventPriority.NORMAL,ignoreCancelled=true)
    public void tankDamage(EntityDamageByEntityEvent e){
        if(plugin.role(e.getEntity())==null)return;
        var p=attacker(e);
        if(p!=null && (tank(p) || fighting(p) && plugin.style(p)==VillageEquipement.Style.TANK))e.setDamage(e.getDamage()*shieldDealt);
    }
    private static Player attacker(EntityDamageByEntityEvent e){
        Entity a=e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Entity s?s:e.getDamager();
        return a instanceof Player p?p:null;
    }

    private void taunt(Player p,HandState s){
        int caught=0;
        for(var id:plugin.waveMembers()){
            if(!(Bukkit.getEntity(id) instanceof Mob m) || m.getWorld()!=p.getWorld() || exempt(m)
                || m.getLocation().distanceSquared(p.getLocation())>tauntRadius*tauntRadius)continue;
            threat.taunt(id,p.getUniqueId(),now()+tauntDuration,tauntMinimum);
            force(m,p);
            p.getWorld().spawnParticle(Particle.ANGRY_VILLAGER,m.getEyeLocation().add(0,.5,0),6,.3,.2,.3,0);
            // Those taken are outlined as long as the taunt lasts. A boss or a last elf already is.
            if(!m.isGlowing()){
                m.setGlowing(true);
                Bukkit.getScheduler().runTaskLater(plugin,()->{if(m.isValid())m.setGlowing(false);},Math.max(1,tauntDuration));
            }
            caught++;
        }
        if(caught==0){
            if(now()-s.lastMiss>=60){
                s.lastMiss=now();
                p.sendMessage(Component.text("Provocation : aucun lutin à moins de "+Math.round(tauntRadius)+" blocs. Elle reste prête.",GOLD));
            }
            return;
        }
        s.tauntReady=now()+tauntCooldown;s.tauntUntil=now()+tauntDuration;s.tauntCaught=caught;s.tauntTold=false;
        // A ring on the ground shows the reach to everyone.
        for(int i=0;i<48;i++){
            double a=Math.PI*2*i/48;
            for(double r=tauntRadius/3;r<=tauntRadius+.01;r+=tauntRadius/3)
                p.getWorld().spawnParticle(Particle.FLAME,p.getLocation().add(Math.cos(a)*r,.3,Math.sin(a)*r),1,0,0,0,0);
        }
        p.getWorld().playSound(p.getLocation(),Sound.ITEM_GOAT_HORN_SOUND_0,1f,1f);
        p.showTitle(net.kyori.adventure.title.Title.title(Component.text("PROVOCATION !",RED),
            Component.text(caught+(caught>1?" lutins t'attaquent":" lutin t'attaque"),GOLD),
            net.kyori.adventure.title.Title.Times.times(java.time.Duration.ZERO,java.time.Duration.ofMillis(1200),java.time.Duration.ofMillis(300))));
    }

    // ---- Two weapons ------------------------------------------------------------------------------

    @EventHandler(priority=EventPriority.HIGH)
    public void offhandClick(PlayerInteractEvent e){
        var action=e.getAction();
        if(action!=Action.RIGHT_CLICK_AIR && action!=Action.RIGHT_CLICK_BLOCK)return;
        // A spear in the main hand would take the click for its charge, and the off hand would never be asked.
        boolean spear=e.getItem()!=null && e.getItem().getType().name().endsWith("_SPEAR");
        if(e.getHand()!=EquipmentSlot.OFF_HAND && !spear)return;
        var p=e.getPlayer();
        if(!twoWeapons(p) || plugin.eats(p))return;
        // The right click strikes: an axe must not strip logs nor scrape copper.
        // Nor must a spear start its charge.
        if(action==Action.RIGHT_CLICK_BLOCK || spear)e.setUseItemInHand(Event.Result.DENY);
        strike(p);
    }
    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true)
    public void offhandClick(PlayerInteractEntityEvent e){
        if(e.getHand()!=EquipmentSlot.OFF_HAND || plugin.role(e.getRightClicked())==null)return;
        var p=e.getPlayer();
        if(twoWeapons(p) && !plugin.eats(p))strike(p);
    }

    private void strike(Player p){
        var s=hand(p);
        if(!active(s,CombatRules.Hand.WEAPON))return;
        // One click may arrive as two events (the elf and the air).
        if(now()-s.lastSwing<2)return;
        if(plugin.style(p)==null && heavy(p)){refuse(p,s);return;}
        var item=p.getInventory().getItemInOffHand();
        double cooldown=CombatRules.cooldownTicks(4+modifiers(item,Attribute.ATTACK_SPEED,4));
        double charge=CombatRules.charge(now()-s.lastSwing,cooldown);
        // The button may be held, like a shield: the hand strikes again once it is ready, never with a weak blow.
        if(charge<1)return;
        s.lastSwing=now();
        s.echoUntil=now()+40;
        p.swingOffHand();
        // The game shows the charge of the main hand only: this one is drawn on the icon of the weapon.
        p.setCooldown(item,Math.max(1,(int)Math.ceil(cooldown-.5)));

        var eye=p.getEyeLocation();
        var range=p.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        RayTraceResult hit=p.getWorld().rayTrace(eye,eye.getDirection(),range==null?3:range.getValue(),
            FluidCollisionMode.NEVER,true,0,x->x instanceof Mob && plugin.role(x)!=null);
        if(hit==null || !(hit.getHitEntity() instanceof Mob m))return;

        var hits=offHits.computeIfAbsent(p.getUniqueId(),k->new HashMap<>());
        if(now()-hits.getOrDefault(m.getUniqueId(),Long.MIN_VALUE/2)<10)return;
        double full=1+modifiers(item,Attribute.ATTACK_DAMAGE,1);
        var strong=p.getPotionEffect(PotionEffectType.STRENGTH);
        if(strong!=null)full+=3*(strong.getAmplifier()+1);
        var weak=p.getPotionEffect(PotionEffectType.WEAKNESS);
        if(weak!=null)full-=4*(weak.getAmplifier()+1);
        double damage=CombatRules.offhandDamage(full,CombatRules.tier(offhandShare,plugin.tier(p)),charge);
        if(damage<=0)return;
        hits.put(m.getUniqueId(),now());

        // The off hand has its own invulnerability: set aside the one of the other blows, then give it back.
        int ticks=m.getNoDamageTicks();
        double last=m.getLastDamage();
        m.setNoDamageTicks(0);
        noKnockback=m.getUniqueId();
        try{m.damage(damage,p);}
        finally{noKnockback=null;}
        m.setNoDamageTicks(ticks);
        m.setLastDamage(last);
        m.getWorld().playSound(m.getLocation(),charge>.9?Sound.ENTITY_PLAYER_ATTACK_STRONG:Sound.ENTITY_PLAYER_ATTACK_WEAK,.8f,1.1f);
    }
    /**
     * The client may send the animation of the off hand back. The server would then restart the charge of the
     * main hand, which must stay independent: that packet is dropped.
     */
    @EventHandler public void swingEcho(io.papermc.paper.event.player.PlayerArmSwingEvent e){
        if(e.getHand()!=EquipmentSlot.OFF_HAND)return;
        var s=hands.get(e.getPlayer().getUniqueId());
        if(s!=null && now()<s.echoUntil)e.setCancelled(true);
    }

    /** Sum added by the item to an attribute of the player, whose base value is given. */
    private static double modifiers(ItemStack item,Attribute attribute,double base){
        var meta=item.getItemMeta();
        var all=meta!=null && meta.hasAttributeModifiers()?meta.getAttributeModifiers(EquipmentSlot.HAND)
            :item.getType().getDefaultAttributeModifiers(EquipmentSlot.HAND);
        double add=0,scale=0,product=1;
        for(var m:all.get(attribute)){
            if(m.getOperation()==AttributeModifier.Operation.ADD_NUMBER)add+=m.getAmount();
            else if(m.getOperation()==AttributeModifier.Operation.ADD_SCALAR)scale+=m.getAmount();
            else product*=1+m.getAmount();
        }
        return (base+add)*(1+scale)*product-base;
    }

    @EventHandler(ignoreCancelled=true)
    public void knockback(io.papermc.paper.event.entity.EntityKnockbackEvent e){
        if(noKnockback!=null && noKnockback.equals(e.getEntity().getUniqueId()))e.setCancelled(true);
    }

    // ---- Threat -----------------------------------------------------------------------------------

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void damageThreat(EntityDamageByEntityEvent e){
        if(!enabled || !(e.getEntity() instanceof LivingEntity victim) || !plugin.waveMembers().contains(victim.getUniqueId()))return;
        var p=attacker(e);
        if(p==null || !fighting(p))return;
        // A tank multiplies the threat of the damage already reduced.
        threat.add(victim.getUniqueId(),p.getUniqueId(),
            CombatRules.threat(e.getFinalDamage(),victim.getHealth(),tank(p),shieldThreat));
    }

    /** The game turns a mob against whoever hits it: the threat table decides instead. */
    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true)
    public void keepTarget(EntityTargetLivingEntityEvent e){
        UUID wanted=forced.get(e.getEntity().getUniqueId());
        if(wanted==null)return;
        var p=Bukkit.getPlayer(wanted);
        if(p==null || !fighting(p) || p.getWorld()!=e.getEntity().getWorld())return;
        if(e.getTarget()!=p)e.setTarget(p);
    }

    private boolean exempt(Entity mob){
        var role=plugin.role(mob);
        return role==null || ownTarget.contains(role.id);
    }
    private void force(Mob m,Player p){
        forced.put(m.getUniqueId(),p.getUniqueId());
        if(m.getTarget()!=p)m.setTarget(p);
    }

    private void retarget(){
        if(!enabled || !plugin.waveActive())return;
        var fighters=new ArrayList<Player>();
        for(var p:plugin.lutinWorld().getPlayers()){
            if(plugin.combatant(p)){fighters.add(p);continue;}
            // Sheltered in the workshop, or out of the fight: the elves forget this player.
            threat.removePlayer(p.getUniqueId());
            forced.values().removeIf(p.getUniqueId()::equals);
        }
        for(var id:List.copyOf(threat.mobs())){
            if(!(Bukkit.getEntity(id) instanceof Mob m) || !m.isValid() || !m.isAware())continue;
            if(exempt(m)){forced.remove(id);continue;}
            var allowed=new HashSet<UUID>();
            var close=new HashSet<UUID>();
            for(var p:fighters){
                if(p.getWorld()!=m.getWorld())continue;
                allowed.add(p.getUniqueId());
                if(p.getLocation().distanceSquared(m.getLocation())<=meleeRange*meleeRange)close.add(p.getUniqueId());
            }
            UUID current=forced.get(id);
            if(current==null && m.getTarget() instanceof Player t)current=t.getUniqueId();
            UUID chosen=threat.choose(id,current,allowed,close,meleeMargin,rangedMargin,now());
            var p=chosen==null?null:Bukkit.getPlayer(chosen);
            if(p==null)forced.remove(id);
            else force(m,p);
        }
        forced.keySet().retainAll(threat.mobs());
    }

    private void second(){
        if(!enabled)return;
        var members=plugin.waveMembers();
        if(!plugin.waveActive()){
            threat.clear();forced.clear();offHits.clear();
        }else{
            threat.decay(1-decay);
            threat.keep(members);
            forced.keySet().retainAll(threat.mobs());
            for(var hits:offHits.values())hits.values().removeIf(t->now()-t>20);
            // A raised shield draws the elves around.
            for(var p:plugin.lutinWorld().getPlayers()){
                if(!tank(p) || !p.isBlocking())continue;
                for(var id:members)
                    if(Bukkit.getEntity(id) instanceof Mob m && m.getWorld()==p.getWorld()
                        && m.getLocation().distanceSquared(p.getLocation())<=shieldRaisedRadius*shieldRaisedRadius)
                        threat.add(id,p.getUniqueId(),shieldRaisedPoints);
            }
        }
    }

    // ---- Hands and display ------------------------------------------------------------------------

    private void track(){
        if(!enabled)return;
        var shown=new HashSet<UUID>();
        var mobs=new ArrayList<Mob>();
        if(plugin.waveActive())for(var id:plugin.waveMembers())if(Bukkit.getEntity(id) instanceof Mob m)mobs.add(m);
        for(var p:plugin.lutinWorld().getPlayers()){
            var s=hand(p);
            gauge(p,s);
            aimedAt(p,mobs,fighting(p));
            if(!fighting(p)){s.raised=false;continue;}
            boolean raised=p.isSneaking() && p.isHandRaised() && p.getActiveItem().getType()==Material.SHIELD;
            if(raised && !s.raised && !plugin.eats(p) && now()>=s.tauntReady && tank(p))taunt(p,s);
            s.raised=raised;
            if(show(p,s,mobs))shown.add(p.getUniqueId());
        }
        for(var it=bars.entrySet().iterator();it.hasNext();){
            var e=it.next();
            if(shown.contains(e.getKey()))continue;
            var p=Bukkit.getPlayer(e.getKey());
            if(p!=null)p.hideBossBar(e.getValue());
            it.remove();
        }
    }

    /** Own scoreboard of each fighter: its only team turns the names of the elves after this player red, for them alone. */
    private final Map<UUID,org.bukkit.scoreboard.Scoreboard> boards=new HashMap<>(),boardsBefore=new HashMap<>();
    private void aimedAt(Player p,List<Mob> mobs,boolean on){
        UUID id=p.getUniqueId();
        if(!on){
            var before=boardsBefore.remove(id);
            if(boards.remove(id)!=null && before!=null)p.setScoreboard(before);
            return;
        }
        var board=boards.get(id);
        if(board==null){
            board=Bukkit.getScoreboardManager().getNewScoreboard();
            board.registerNewTeam("vise").color(RED);
            boards.put(id,board);boardsBefore.put(id,p.getScoreboard());
            p.setScoreboard(board);
        }
        var team=board.getTeam("vise");
        var wanted=new HashSet<String>();
        for(var m:mobs)if(m.getTarget()==p)wanted.add(m.getUniqueId().toString());
        for(var name:List.copyOf(team.getEntries()))if(!wanted.remove(name))team.removeEntry(name);
        for(var name:wanted)team.addEntry(name);
    }

    /**
     * Recharge of the taunt on the icon of the shield: the bar under it fills up, and the shield shines once ready.
     * A cooldown of the game would do it too, but it would keep the shield from being raised.
     */
    private void gauge(Player p,HandState s){
        if(plugin.style(p)!=VillageEquipement.Style.TANK)return;
        var item=p.getInventory().getItemInOffHand();
        if(item.getType()!=Material.SHIELD || !(item.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable meta) || meta.isUnbreakable())return;
        int wanted=CombatRules.gauge(s.tauntReady-now(),tauntCooldown,Material.SHIELD.getMaxDurability());
        if(meta.getDamage()==wanted && meta.hasEnchantmentGlintOverride() && meta.getEnchantmentGlintOverride()==(wanted==0))return;
        meta.setDamage(wanted);
        meta.setEnchantmentGlintOverride(wanted==0);
        item.setItemMeta(meta);
    }

    /** One discreet line above the screen: the action bar already carries the panel of the waves. */
    private boolean show(Player p,HandState s,List<Mob> mobs){
        long wait=CombatRules.remaining(now(),s.since,delayTicks);
        UUID id=p.getUniqueId();
        String text=null;
        var color=BossBar.Color.BLUE;
        float progress=1;
        if(wait>0 && s.kind!=CombatRules.Hand.OTHER){
            text=(s.kind==CombatRules.Hand.SHIELD?"Bouclier":"Seconde arme")+" : bonus dans "+(wait+19)/20+" s";
            color=BossBar.Color.YELLOW;
            progress=1-(float)wait/delayTicks;
        }else if(tank(p)){
            int drawn=0;
            for(var m:mobs)if(m.getTarget()==p)drawn++;
            long rest=Math.max(0,s.tauntReady-now());
            String count=drawn+(drawn>1?" lutins":" lutin")+" sur toi";
            long left=s.tauntUntil-now();
            if(left>0){
                text="PROVOCATION : "+(left+19)/20+" s • "+count;
                color=BossBar.Color.RED;
                progress=(float)left/Math.max(1,tauntDuration);
            }else if(rest>0){
                text="Provocation dans "+(rest+19)/20+" s • "+count;
                progress=1-(float)rest/Math.max(1,tauntCooldown);
            }else{
                text="Provocation prête : Maj + clic droit • "+count;
                color=BossBar.Color.GREEN;
                if(!s.tauntTold){s.tauntTold=true;p.playSound(p.getLocation(),Sound.BLOCK_NOTE_BLOCK_BELL,.8f,1.6f);}
            }
        }else{
            for(var m:mobs){
                if(exempt(m) || !(m.getTarget() instanceof Player other))continue;
                boolean close=m.getWorld()==p.getWorld() && p.getLocation().distanceSquared(m.getLocation())<=meleeRange*meleeRange;
                if(threat.nearlyAggro(m.getUniqueId(),id,other.getUniqueId(),close,meleeMargin,rangedMargin,alertRatio)){
                    text="Attention : tu vas prendre l'aggro";
                    color=BossBar.Color.RED;
                    break;
                }
            }
        }
        if(text==null)return false;
        var bar=bars.get(id);
        if(bar==null){
            bar=BossBar.bossBar(Component.text(text),Math.clamp(progress,0f,1f),color,BossBar.Overlay.PROGRESS);
            bars.put(id,bar);
            p.showBossBar(bar);
        }else{
            bar.name(Component.text(text));bar.color(color);bar.progress(Math.clamp(progress,0f,1f));
        }
        return true;
    }

    /** Title of the boss bar, with the player the boss is after. */
    String bossTitle(String title,Entity boss){
        return boss instanceof Mob m && m.getTarget() instanceof Player p?title+" • vise "+p.getName():title;
    }

    // ---- Forgetting -------------------------------------------------------------------------------

    private void forgetPlayer(Player p){
        threat.removePlayer(p.getUniqueId());
        forced.values().removeIf(p.getUniqueId()::equals);
        offHits.remove(p.getUniqueId());
        hands.remove(p.getUniqueId());
        var bar=bars.remove(p.getUniqueId());
        if(bar!=null)p.hideBossBar(bar);
    }
    @EventHandler(priority=EventPriority.MONITOR) public void died(PlayerDeathEvent e){if(!e.isCancelled())forgetPlayer(e.getEntity());}
    @EventHandler public void left(PlayerQuitEvent e){aimedAt(e.getPlayer(),List.of(),false);forgetPlayer(e.getPlayer());}
    @EventHandler public void changedWorld(PlayerChangedWorldEvent e){aimedAt(e.getPlayer(),List.of(),false);forgetPlayer(e.getPlayer());}

    // ---- Cost -------------------------------------------------------------------------------------

    private void timed(Runnable task){
        if(!measure){task.run();return;}
        long start=System.nanoTime();
        task.run();
        long took=System.nanoTime()-start;
        nanos+=took;worst=Math.max(worst,took);
    }
    private void report(){
        if(!measure || ++measured<60)return;
        plugin.getLogger().info(String.format(Locale.ROOT,"Combat : %.3f ms par seconde, pointe %.3f ms (%d lutins, %d joueurs)",
            nanos/1e6/measured,worst/1e6,plugin.waveMembers().size(),plugin.lutinWorld().getPlayers().size()));
        nanos=0;worst=0;measured=0;
    }
}
