package noel;

import java.io.File;
import java.util.*;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.util.BoundingBox;
import static net.kyori.adventure.text.format.NamedTextColor.*;

/**
 * Village event (config.yml, section "village", off by default). By day, players arrive in the workshop. Clicking
 * the bell puts everyone's belongings aside, brings everyone to the workshop and lets the night fall; then the waves
 * start. Deaths lead back to the workshop, the only place elves cannot enter. The end gives everything back.
 */
final class Village implements Listener {
    /** A player taking part: belongings put aside, equipment of the event. */
    static final class Participant {
        VillageEquipement.Choix choice;
        /** Style of the kit held now. */
        VillageEquipement.Style worn;
        /** Slots of the kit at the last death, to give each item back where it was. */
        Map<String,Integer> places=Map.of();
        final VillageAbri shelter=new VillageAbri();
        BossBar bar;
        /** Server tick until which nothing hurts this player outside. */
        int safeUntil;
    }
    private final Lutins plugin;
    private final World world;
    final VillageAffaires belongings;
    private final VillageHorloge clock=new VillageHorloge();
    /** Server tick of the click that started the event. */
    private int rungAt;
    /** Whole village, for the lights and the ground. */
    private VillageAbri.Zone area;
    private final VillageLumieres lights;
    private final VillageDecor decor;
    private final VillageEntrainement training;
    private final VillageRepas meals;
    /** Tier the stalls were last filled for. */
    private int served;
    private final Map<UUID,Participant> participants=new HashMap<>();
    /** Equipment prepared by day, or held when leaving a running event: given at the next arrival. */
    private final Map<UUID,VillageEquipement.Choix> wishes=new HashMap<>();
    /** Items lying around at the bell: they must still be there at the end. */
    private final Set<UUID> lying=new HashSet<>();
    private final BossBar nightBar=BossBar.bossBar(Component.empty(),1,BossBar.Color.PURPLE,BossBar.Overlay.PROGRESS);
    private int ticks,alone;
    /** Players down in the current wave: tick at which they stand up again. Kept if they leave and come back. */
    private final Map<UUID,Integer> down=new HashMap<>();
    /** Times each player went down in the current wave. */
    private final Map<UUID,Integer> falls=new HashMap<>();
    private boolean firstWave,waveBefore;
    private long hourBefore;
    private VillageAbri.Zone zone,bell;
    private Location arrival,exit;
    private Set<List<Integer>> gifts=Set.of();

    Village(Lutins plugin,World world,VillageAffaires belongings,VillageLumieres.Table table){
        this.plugin=plugin;this.world=world;this.belongings=belongings;
        lights=new VillageLumieres(plugin,world,table,clock::running,plugin.getLogger()::info,this::shine);
        decor=new VillageDecor(plugin,world,this::kept,Lutins::fragile,plugin::admin,clock::running);
        Bukkit.getPluginManager().registerEvents(decor,plugin);
        training=new VillageEntrainement(this,plugin);
        meals=new VillageRepas(plugin,world,decor,this::inWorkshop);
        reload();
        // Whatever a crash left broken.
        decor.repair(exit);
        meals.wholeCakes();
        String missing=problem();
        plugin.getLogger().info("Event du village actif sur "+world.getName()+(missing==null?".":". À compléter : "+missing));
    }

    // ---- Settings ----------------------------------------------------------------------------
    private int number(String key,int normal,int min,int max){return Math.clamp(plugin.getConfig().getInt("village."+key,normal),min,max);}
    private boolean yes(String key,boolean normal){return plugin.getConfig().getBoolean("village."+key,normal);}
    /** "x y z" or "x y z yaw pitch". Null if absent or wrong. */
    private double[] numbers(String text){
        if(text==null || text.isBlank())return null;
        try{
            double[] n=Arrays.stream(text.trim().split("\\s+")).mapToDouble(Double::parseDouble).toArray();
            if(n.length==3 || n.length==5)return n;
        }catch(NumberFormatException ignored){}
        plugin.getLogger().warning("Position du village illisible : « "+text+" » (attendu : x y z, ou x y z yaw pitch)");
        return null;
    }
    private Location place(String key){
        var n=numbers(plugin.getConfig().getString("village."+key));
        return n==null?null:new Location(world,n[0],n[1],n[2],n.length==5?(float)n[3]:0,n.length==5?(float)n[4]:0);
    }
    private VillageAbri.Zone box(String key){
        var a=numbers(plugin.getConfig().getString("village."+key+".coin1"));
        var b=numbers(plugin.getConfig().getString("village."+key+".coin2"));
        return a==null?null:b==null?VillageAbri.Zone.of(a[0],a[1],a[2],a[0],a[1],a[2]):VillageAbri.Zone.of(a[0],a[1],a[2],b[0],b[1],b[2]);
    }
    /** "x y z x y z": two corners. Null if wrong. */
    private VillageAbri.Zone area(String text){
        try{
            double[] n=Arrays.stream(text.trim().split("[\\s,]+")).mapToDouble(Double::parseDouble).toArray();
            if(n.length==6)return VillageAbri.Zone.of(n[0],n[1],n[2],n[3],n[4],n[5]);
        }catch(NumberFormatException ignored){}
        plugin.getLogger().warning("Zone d'étal illisible : « "+text+" » (attendu : x y z x y z)");
        return null;
    }
    void reload(){
        zone=plugin.getConfig().getString("village.atelier.coin2","").isBlank()?null:box("atelier");
        bell=box("cloche");arrival=place("atelier.arrivee");exit=place("atelier.sortie");
        var list=new HashSet<List<Integer>>();
        for(var line:plugin.getConfig().getStringList("village.cadeaux")){
            var n=numbers(line);
            if(n!=null)list.add(List.of((int)Math.floor(n[0]),(int)Math.floor(n[1]),(int)Math.floor(n[2])));
        }
        gifts=list;
        var stalls=new ArrayList<VillageAbri.Zone>();
        for(var line:plugin.getConfig().getStringList("village.etals"))if(area(line) instanceof VillageAbri.Zone stall)stalls.add(stall);
        decor.stalls(stalls);
        area=box("zone");ground=null;
        if(area==null && arrival!=null)area=VillageAbri.Zone.of(arrival.getX()-96,world.getMinHeight(),arrival.getZ()-96,arrival.getX()+96,world.getMaxHeight(),arrival.getZ()+96);
        meals.reload();
        lights.find(area,bell==null?arrival:new Location(world,bell.x1(),bell.y1(),bell.z1()));
        belongings.purge(number("copies-jours",30,1,3650));
    }
    /** What prevents the event from starting, or null. */
    private String problem(){
        if(zone==null)return "la zone de l'atelier (atelier.coin1 et coin2)";
        if(arrival==null || !zone.contains(arrival.getX(),arrival.getY(),arrival.getZ()))return "le point d'arrivée, dans l'atelier (atelier.arrivee)";
        if(exit==null || zone.contains(exit.getX(),exit.getY(),exit.getZ()))return "le point de sortie, hors de l'atelier (atelier.sortie)";
        return null;
    }

    // ---- For the rest of the plugin ----------------------------------------------------------
    Location arrival(){return arrival==null?null:arrival.clone();}
    boolean inWorkshop(Location at){return zone!=null && at.getWorld()==world && zone.contains(at.getX(),at.getY(),at.getZ());}
    Location exit(){return exit.clone();}
    boolean takesPart(Player p){return in(p);}
    VillageEntrainement training(){return training;}
    boolean trains(Player p){return training.has(p);}
    boolean eats(Player p){return meals.eats(p);}
    /** In the event or in training. */
    private Participant who(Player p){
        var who=participants.get(p.getUniqueId());
        return who!=null?who:training.who(p.getUniqueId());
    }
    /** Style of a participant, null for anyone else. */
    VillageEquipement.Style style(Player p){
        var who=who(p);
        return who==null?null:who.choice.style;
    }
    /** Down: waiting in the workshop after a death during a wave. */
    boolean down(Player p){return down.containsKey(p.getUniqueId());}
    /** Seconds after which a wave with a stuck elf is called back. Losing depends on the players, not on this. */
    int waveLimit(){return downSeconds()==0?0:number("limite-vague",300,60,1800);}
    private int downSeconds(){return number("a-terre",10,0,60);}
    boolean showsPanel(){return clock.phase()==VillageHorloge.Phase.VAGUES;}
    /** Players counted in the waves. Those in the workshop count: the rest time goes on while they choose. */
    boolean fights(Player p){return clock.phase()==VillageHorloge.Phase.VAGUES && participants.containsKey(p.getUniqueId());}
    /** Whether elves must leave this player alone: not in the event, in the workshop, or just out of it. */
    boolean sheltered(Player p){
        if(p.getWorld()!=world)return false;
        if(training.has(p))return inWorkshop(p.getLocation());
        var who=participants.get(p.getUniqueId());
        return who==null || clock.phase()!=VillageHorloge.Phase.VAGUES || inWorkshop(p.getLocation()) || down(p) || Bukkit.getCurrentTick()<who.safeUntil;
    }
    /** In the village the elves break blocks through smash only: nothing falls, everything comes back. */
    boolean guards(Block b){return b.getWorld()==world;}
    boolean smash(Block b){return decor.smash(b);}
    private void shine(List<Block> around){decor.shine(around,number("lumiere-boules",7,0,15));}
    /** Never broken, whatever the settings. */
    private boolean kept(Block b){return inWorkshop(b.getLocation()) || isBell(b) || isGift(b) || giftBlock(b.getType()) || b.getType()==Material.LIGHT || lights.looksLike(b);}
    /** No elf appears in the workshop or against its walls. */
    boolean noSpawn(Location at){
        if(at.getWorld()!=world)return false;
        return zone!=null && zone.contains(at.getX(),at.getY(),at.getZ(),2) || !onGround(at);
    }
    /** Ground reached on foot from the exit of the workshop, read again every ten seconds at most. */
    private VillageSol ground;
    private int groundTick;
    private boolean onGround(Location at){
        if(exit==null || area==null)return true;
        int now=Bukkit.getCurrentTick();
        if(ground==null || now-groundTick>=200){
            groundTick=now;
            ground=VillageSol.from(exit.getBlockX(),exit.getBlockY(),exit.getBlockZ(),
                (int)area.x1(),(int)area.z1(),(int)area.x2(),(int)area.z2(),this::stands);
        }
        // The exit is closed in: no way to tell the ground from the roofs.
        return ground.size()<400 || ground.has(at.getBlockX(),at.getBlockY(),at.getBlockZ());
    }
    private boolean stands(int x,int y,int z){
        if(!world.isChunkLoaded(x>>4,z>>4))return false;
        var feet=world.getBlockAt(x,y,z);
        var below=feet.getRelative(0,-1,0);
        var m=below.getType();
        return m.isSolid() && !Tag.FENCES.isTagged(m) && !Tag.WALLS.isTagged(m) && !Tag.FENCE_GATES.isTagged(m) && !Tag.LEAVES.isTagged(m)
            && !feet.isLiquid() && free(feet) && free(feet.getRelative(0,1,0));
    }
    private static boolean free(Block b){return b.isPassable() || b.getType()==Material.SNOW || Tag.WOOL_CARPETS.isTagged(b.getType());}
    /** A wave has been won. The last boss, or each boss if asked, ends the event. */
    void won(boolean boss,boolean last){
        if(last){
            finish("Le Père Noël corrompu est vaincu : le village est sauvé !");
            plugin.restartProgression();
        }else if(boss && yes("fin-apres-boss",false))finish("Le boss est vaincu : fin de la nuit !");
    }

    // ---- Course of the event -----------------------------------------------------------------
    private void ring(Player p){
        if(clock.phase()!=VillageHorloge.Phase.JOUR){
            // A second click stops everything. Not right away: a double click must not end the event it has just started.
            if(clock.running() && Bukkit.getCurrentTick()-rungAt>=60)stopFromBell(p);
            return;
        }
        String missing=problem();
        if(missing!=null){p.sendMessage(Component.text("L'event n'est pas prêt. Il manque "+missing+".",RED));return;}
        String wait=plugin.cannotStart();
        if(wait!=null){p.sendMessage(Component.text(wait,RED));return;}
        start();
        if(!clock.running())p.sendMessage(Component.text("Personne ne peut participer : l'event ne démarre pas.",RED));
    }
    /** Anyone may stop the event with the bell: it is day again and everybody is back in the workshop. */
    private void stopFromBell(Player p){
        var present=new ArrayList<Player>();
        for(var id:participants.keySet())if(Bukkit.getPlayer(id) instanceof Player one)present.add(one);
        finish("L'event est arrêté par "+p.getName()+".",2);
        for(var one:present)if(one.isOnline() && !one.isDead() && one.getWorld()==world)one.teleport(arrival);
    }
    /** The ways out: leave alone from the chat, or stop for everyone with the bell. */
    private void offerExit(Player p,String title){
        p.sendMessage(Component.text(title,GOLD));
        p.sendMessage(Component.text("  [Quitter l'event]",GREEN).clickEvent(ClickEvent.runCommand("/hub"))
            .append(Component.text(" retour au hub avec tes affaires (ou /hub)",GRAY)));
        p.sendMessage(Component.text("  Pour arrêter l'event pour tout le monde : clique de nouveau sur la cloche.",GRAY));
    }
    private void start(){
        stopTraining("La cloche sonne : fin de l'entraînement.");
        int entered=0;
        for(var player:world.getPlayers())if(enter(player))entered++;
        if(entered==0)return;
        int seconds=number("compte-a-rebours",45,5,600);
        clock.ring(seconds);rungAt=Bukkit.getCurrentTick();
        served=plugin.tier();
        meals.wholeCakes();
        firstWave=true;waveBefore=false;alone=0;
        hourBefore=world.getTime();
        lights.turn(true,seconds*20);
        for(var item:world.getEntitiesByClass(Item.class))if(!item.isUnlimitedLifetime()){item.setUnlimitedLifetime(true);lying.add(item.getUniqueId());}
        world.playSound(arrival,Sound.BLOCK_BELL_USE,2,.7f);
        say(Component.text("La cloche a sonné ! La nuit tombe... Choisissez votre équipement dans les cadeaux de l'atelier.",GOLD));
        if(plugin.getConfig().getBoolean("village.repas.actif",true))say(Component.text("Blessé ? Reste appuyé sur le clic droit devant un gâteau ou la nourriture d'un étal pour reprendre des cœurs.",GREEN));
        for(var id:participants.keySet())if(Bukkit.getPlayer(id) instanceof Player p)offerExit(p,"Pour sortir :");
        showNight();
        plugin.getLogger().info("Event du village : départ avec "+entered+" joueur(s), vagues dans "+seconds+" s");
    }
    /** Puts the belongings of a player aside and brings the player in. False: the player keeps everything, outside the event. */
    private boolean enter(Player p){
        if(participants.containsKey(p.getUniqueId()))return true;
        if(!p.isOnline() || p.isDead() || p.getWorld()!=world || p.getGameMode()==GameMode.SPECTATOR)return false;
        plugin.endPreview(p);
        p.leaveVehicle();p.eject();
        if(!belongings.store(p)){
            p.sendMessage(Component.text("Tes affaires n'ont pas pu être mises en sécurité : tu gardes tout et tu ne participes pas à l'event.",RED));
            return false;
        }
        var who=new Participant();
        who.choice=wishes.containsKey(p.getUniqueId())?wishes.get(p.getUniqueId()):base();
        try{
            p.setGameMode(GameMode.ADVENTURE);
            participants.put(p.getUniqueId(),who);
            refresh(p,who);
            p.teleport(arrival);
            p.sendMessage(Component.text("Tes affaires sont en sécurité. Elles te seront rendues à la fin de l'event ou si tu quittes le village.",GREEN));
        }catch(RuntimeException e){
            plugin.getLogger().log(java.util.logging.Level.SEVERE,"Entrée de "+p.getName()+" dans l'event",e);
            participants.remove(p.getUniqueId());
            belongings.giveBack(p,true);
            return false;
        }
        return true;
    }
    private void train(Player p){
        if(clock.running() || in(p) || !p.isOnline() || p.isDead() || p.getWorld()!=world || p.getGameMode()==GameMode.SPECTATOR)return;
        String missing=problem();
        if(missing!=null){p.sendMessage(Component.text("L'entraînement n'est pas prêt. Il manque "+missing+".",RED));return;}
        if(world.getDifficulty()==Difficulty.PEACEFUL){p.sendMessage(Component.text("Pas de lutins en difficulté paisible.",RED));return;}
        plugin.endPreview(p);
        p.closeInventory();p.leaveVehicle();p.eject();
        var who=new Participant();
        who.choice=choice(p);
        if(!belongings.store(p)){p.sendMessage(Component.text("Tes affaires n'ont pas pu être mises en sécurité : tu gardes tout, pas d'entraînement.",RED));return;}
        try{
            p.setGameMode(GameMode.ADVENTURE);
            training.join(p,who);
            refresh(p,who);
            p.teleport(exit);
        }catch(RuntimeException e){
            plugin.getLogger().log(java.util.logging.Level.SEVERE,"Entraînement de "+p.getName(),e);
            leave(p,true);
        }
    }
    private void stopTraining(String reason){
        for(var p:List.copyOf(Bukkit.getOnlinePlayers()))if(training.has(p)){p.sendMessage(Component.text(reason,GOLD));leave(p,true);}
    }
    private VillageEquipement.Choix base(){
        var words=plugin.getConfig().getStringList("village.equipement.base");
        return VillageEquipement.Choix.base(words.isEmpty()?List.of("epee","bouclier"):words,number("equipement.melee-max",2,1,4),number("equipement.distance-max",1,0,2));
    }
    /** Full health, and the kit of the current tier. */
    private void refresh(Player p,Participant who){
        p.setHealth(p.getAttribute(Attribute.MAX_HEALTH).getValue());
        p.setFoodLevel(20);p.setSaturation(20);p.setExhaustion(0);p.setFireTicks(0);p.setFallDistance(0);
        equip(p,who);
    }
    /** Out of the event. The belongings follow at once, or after the respawn of a dead player. */
    private void leave(Player p,boolean travel){
        var who=who(p);
        if(who==null)return;
        if(!training.remove(p))participants.remove(p.getUniqueId());
        wishes.put(p.getUniqueId(),who.choice);
        if(who.bar!=null)p.hideBossBar(who.bar);
        p.hideBossBar(nightBar);
        weaken(p,false);
        meals.stop(p.getUniqueId());
        if(p.getOpenInventory().getTopInventory().getHolder() instanceof GiftMenu)p.closeInventory();
        if(!p.isDead())belongings.giveBack(p,travel);
    }
    void finish(String reason){finish(reason,number("retour-jour",10,1,600));}
    private void finish(String reason,int dawn){
        if(!clock.running())return;
        plugin.stopWave();
        hourBefore=world.getTime();
        clock.finish(dawn);
        lights.turn(false,0);
        say(Component.text(reason+" Le jour se lève.",GOLD));
        for(var id:List.copyOf(participants.keySet())){
            var p=Bukkit.getPlayer(id);
            if(p!=null)leave(p,true);else participants.remove(id);
        }
        for(var id:lying)if(Bukkit.getEntity(id) instanceof Item item)item.setUnlimitedLifetime(false);
        lying.clear();down.clear();falls.clear();wishes.clear();
        meals.clear();
        decor.repair(exit);
        meals.wholeCakes();
        plugin.getLogger().info("Event du village terminé : "+reason);
    }
    /** Server stop: everyone gets everything back before the game saves the players. */
    void shutdown(){
        stopTraining("Le serveur s'arrête.");
        for(var id:List.copyOf(participants.keySet())){
            var p=Bukkit.getPlayer(id);
            if(p!=null)leave(p,true);
        }
        meals.clear();
        if(clock.running())decor.repair(exit);
    }
    void tick(){
        ticks++;
        if(ticks%20==0)training.second();
        switch(clock.phase()){
            case JOUR -> {if(ticks%20==0)hold(number("heure-jour",6000,0,23999));}
            case COMPTE -> {
                world.setTime(VillageHorloge.hour(hourBefore,number("heure-nuit",18000,0,23999),clock.progress()));
                if(ticks%20==0){
                    showNight();
                    int left=clock.remainingSeconds();
                    if(left<=5)for(var id:participants.keySet())if(Bukkit.getPlayer(id) instanceof Player p)p.playSound(p.getLocation(),Sound.BLOCK_NOTE_BLOCK_BELL,1,1);
                }
            }
            case VAGUES -> {if(ticks%20==0)hold(number("heure-nuit",18000,0,23999));}
            case AUBE -> world.setTime(VillageHorloge.hour(hourBefore,number("heure-jour",6000,0,23999),clock.progress()));
        }
        if(clock.tick() && clock.phase()==VillageHorloge.Phase.VAGUES)
            for(var id:participants.keySet())if(Bukkit.getPlayer(id) instanceof Player p){
                p.hideBossBar(nightBar);
                p.showTitle(Title.title(Component.text("Les lutins arrivent !",RED),Component.text("Sortez défendre le village",GOLD)));
            }
        if(clock.phase()==VillageHorloge.Phase.VAGUES){
            waves();
            if(ticks%5==0){guard();fallen();shelters();}
        }
        if(clock.running()){
            meals.tick();
            if(served!=plugin.tier()){
                served=plugin.tier();
                meals.refill();
                if(plugin.getConfig().getBoolean("village.repas.actif",true))say(Component.text("Les étals sont de nouveau garnis, sauf ceux qui sont trop abîmés.",GREEN));
            }
        }
        if(ticks%(clock.running()?10:20)==0)meals.write(clock.running());
        if(clock.running() && ticks%20==0)crowd();
        lights.tick(number("lumieres-par-tick",64,1,4096));
    }
    private void hold(long hour){if(VillageHorloge.gap(world.getTime(),hour)>40)world.setTime(hour);}
    private void showNight(){
        nightBar.name(Component.text("La nuit tombe : les lutins arrivent dans "+clock.remainingSeconds()+" s",GOLD));
        nightBar.progress((float)(1-clock.progress()));
        for(var id:participants.keySet())if(Bukkit.getPlayer(id) instanceof Player p)p.showBossBar(nightBar);
    }
    private void waves(){
        boolean now=plugin.waveRunning();
        // The first wave starts with the night; the plugin's own clock handles the next ones.
        if(firstWave && !now && ticks%20==0)plugin.startFirstWave();
        if(now)firstWave=false;
        if(now==waveBefore)return;
        waveBefore=now;
        for(var entry:participants.entrySet()){
            entry.getValue().shelter.reset();
            if(!(Bukkit.getPlayer(entry.getKey()) instanceof Player p))continue;
            if(now && p.getOpenInventory().getTopInventory().getHolder() instanceof GiftMenu)p.closeInventory();
            if(!now)arrows(p);
            else if(entry.getValue().choice.style==VillageEquipement.Style.TANK && plugin.tankDealt()<1)
                p.sendMessage(Component.text("Tank : accroupis-toi (Maj) et lève le bouclier (clic droit) pour provoquer les lutins proches et protéger les autres.",GOLD));
        }
        if(!now)say(Component.text("Répit : les cadeaux de l'atelier sont ouverts, tier "+plugin.tier()+" (armes en "+VillageEquipement.MATERIAL[VillageEquipement.index(plugin.tier())]+").",GREEN));
    }
    /** Elves do not aim at sheltered players and do not stay in the workshop. */
    private void guard(){
        for(var elf:plugin.waveElves())if(elf.getTarget() instanceof Player p && sheltered(p))elf.setTarget(null);
        if(zone==null)return;
        for(var e:world.getNearbyEntities(new BoundingBox(zone.x1(),zone.y1(),zone.z1(),zone.x2()+1,zone.y2()+1,zone.z2()+1)))
            if(e instanceof Mob elf && plugin.role(elf)!=null && !plugin.preview(elf) && inWorkshop(elf.getLocation()))elf.teleport(outside(elf.getLocation()));
    }
    private Location outside(Location at){
        double[] xz=zone.out(at.getX(),at.getZ(),2);
        for(int y=Math.min(zone.y2(),at.getBlockY()+4);y>=zone.y1()-8;y--){
            var feet=world.getBlockAt((int)Math.floor(xz[0]),y,(int)Math.floor(xz[1]));
            if(feet.isPassable() && feet.getRelative(0,1,0).isPassable() && feet.getRelative(0,-1,0).getType().isSolid())
                return new Location(world,xz[0],y,xz[1],at.getYaw(),at.getPitch());
        }
        return exit.clone();
    }
    /** Those who are down wait in the workshop, then go back to the fight. Everyone down at once: the wave is lost. */
    private void fallen(){
        if(!plugin.waveRunning()){
            if(!down.isEmpty())for(var id:List.copyOf(down.keySet()))standUp(id);
            falls.clear();
            return;
        }
        if(everyoneDown() && plugin.allDown()){
            for(var id:participants.keySet())if(Bukkit.getPlayer(id) instanceof Player p)
                p.showTitle(Title.title(Component.text("Vague perdue",RED),Component.text("Tout le monde était à terre",GOLD)));
            for(var id:List.copyOf(down.keySet()))standUp(id);
            falls.clear();
            return;
        }
        int now=Bukkit.getCurrentTick();
        for(var id:List.copyOf(down.keySet())){
            var p=Bukkit.getPlayer(id);
            var who=participants.get(id);
            if(p==null || who==null || p.isDead())continue;
            int left=down.get(id)-now;
            if(left>0){
                if(!inWorkshop(p.getLocation())){p.leaveVehicle();p.teleport(arrival);}
                if(who.bar==null){who.bar=BossBar.bossBar(Component.empty(),1,BossBar.Color.RED,BossBar.Overlay.PROGRESS);p.showBossBar(who.bar);}
                who.bar.color(BossBar.Color.RED);
                who.bar.name(Component.text("À terre : retour au combat dans "+(left+19)/20+" s",RED));
                who.bar.progress(Math.clamp(left/(float)Math.max(1,20*downSeconds()),0f,1f));
                continue;
            }
            standUp(id);
            who.shelter.reset();who.shelter.firstExit();
            who.safeUntil=now+20*number("atelier.protection-sortie",3,0,30);
            p.leaveVehicle();
            p.teleport(exit);
            p.playSound(exit,Sound.BLOCK_WOODEN_DOOR_OPEN,1,.8f);
            p.sendMessage(Component.text("Te revoilà debout : au combat !",GREEN));
        }
    }
    private void standUp(UUID id){
        down.remove(id);
        var who=participants.get(id);
        if(who!=null && who.bar!=null){if(Bukkit.getPlayer(id) instanceof Player p)p.hideBossBar(who.bar);who.bar=null;}
    }
    /** Alone, the first fall of a wave is forgiven: nobody else can hold on meanwhile. */
    private boolean everyoneDown(){
        if(participants.isEmpty())return false;
        for(var id:participants.keySet())if(!down.containsKey(id))return false;
        return participants.size()>1 || falls.getOrDefault(participants.keySet().iterator().next(),0)>1;
    }
    /** Time spent in the workshop during a wave. */
    private void shelters(){
        int protection=number("atelier.protection",5,0,120),delay=number("atelier.delai",15,0,600);
        for(var entry:participants.entrySet()){
            var p=Bukkit.getPlayer(entry.getKey());
            var who=entry.getValue();
            if(p==null || p.isDead() || down(p))continue;
            var state=who.shelter.advance(plugin.waveRunning(),inWorkshop(p.getLocation()),5,protection,delay);
            if(state==VillageAbri.State.LIBRE || state==VillageAbri.State.SORTIR){
                if(who.bar!=null){p.hideBossBar(who.bar);who.bar=null;}
                if(state==VillageAbri.State.LIBRE)continue;
                if(who.shelter.firstExit())who.safeUntil=Bukkit.getCurrentTick()+20*number("atelier.protection-sortie",3,0,30);
                p.leaveVehicle();
                p.teleport(exit);
                p.playSound(exit,Sound.BLOCK_WOODEN_DOOR_CLOSE,1,.8f);
                p.sendMessage(Component.text("L'atelier n'est pas un abri pendant une vague : au combat !",GOLD));
                continue;
            }
            int left=who.shelter.remainingSeconds(protection,delay);
            if(who.bar==null){who.bar=BossBar.bossBar(Component.empty(),1,BossBar.Color.GREEN,BossBar.Overlay.PROGRESS);p.showBossBar(who.bar);}
            who.bar.color(state==VillageAbri.State.PROTEGE?BossBar.Color.GREEN:BossBar.Color.RED);
            who.bar.name(Component.text(state==VillageAbri.State.PROTEGE?"Atelier : reprends ton souffle ("+left+" s)":"Sortie de l'atelier dans "+left+" s",state==VillageAbri.State.PROTEGE?GREEN:RED));
            who.bar.progress(Math.clamp(left/(float)Math.max(1,protection+delay),0f,1f));
        }
    }
    /** Nobody left for a while: the event ends by itself. */
    private void crowd(){
        alone=participants.isEmpty()?alone+1:0;
        if(alone>=number("fin-sans-joueur",60,5,3600))finish("Plus personne au village.");
    }
    private void say(Component message){for(var p:world.getPlayers())p.sendMessage(message);}

    // ---- Equipment ---------------------------------------------------------------------------
    /** Gives the kit of the choice, at the current tier. Each item keeps the slot where the player had put it. */
    void equip(Player p,Participant who){
        var inventory=p.getInventory();
        var before=new HashMap<String,Integer>();
        for(int i=0;i<inventory.getSize();i++){String tag=belongings.tag(inventory.getItem(i));if(tag!=null)before.putIfAbsent(tag,i);}
        if(before.isEmpty())before.putAll(who.places);
        who.places=Map.of();
        // Another style: other hands, everything goes back to its usual slot.
        if(who.worn!=who.choice.style)before.clear();
        who.worn=who.choice.style;
        belongings.clean(p);
        boolean tank=who.choice.style==VillageEquipement.Style.TANK;
        if(tank)before.remove("bouclier");
        weaken(p,tank && plugin.tankDealt()<1);
        who.choice.kit(plugin.tier(p),number("equipement.masse-palier",4,1,5)).forEach((tag,name)->{
            var type=Material.matchMaterial(name);
            if(type==null){plugin.getLogger().warning("Objet inconnu du jeu : "+name);return;}
            var stack=belongings.mark(ItemStack.of(type,tag.equals("fleches")?number("equipement.fleches",32,1,64):1),tag);
            var meta=stack.getItemMeta();
            boolean gauge=tank && tag.equals("bouclier") && plugin.tankDealt()<1;
            // The wear of the tank's shield shows the recharge of the taunt (src/Combat.java): see worn() below.
            if(gauge)meta.setEnchantmentGlintOverride(true);
            else if(yes("equipement.incassable",true) && type.getMaxDurability()>0)meta.setUnbreakable(true);
            meta.lore(List.of(Component.text("Matériel de l'event",GRAY)));
            if(tag.startsWith("melee")){
                // Its own recharge, not shared with the same weapon in the other hand.
                var recharge=meta.getUseCooldown();
                recharge.setCooldownSeconds(1);
                recharge.setCooldownGroup(new NamespacedKey(plugin,tag));
                meta.setUseCooldown(recharge);
            }
            if(tag.equals("plastron") && who.choice.style==VillageEquipement.Style.AMBIDEXTRE && plugin.twoWeaponsTaken()>1)
                meta.lore(List.of(Component.text("+"+Math.round(100*(plugin.twoWeaponsTaken()-1))+" % de dégâts reçus (ambidextre)",RED),Component.text("Matériel de l'event",GRAY)));
            if(tank && ARMOR_TAGS.contains(tag) && number("equipement.protection-tank",3,0,4)>0)
                meta.addEnchant(org.bukkit.enchantments.Enchantment.PROTECTION,number("equipement.protection-tank",3,0,4),true);
            if(tank && tag.startsWith("melee") && plugin.tankDealt()<1)
                meta.lore(List.of(Component.text("−"+Math.round(100*(1-plugin.tankDealt()))+" % de dégâts (tank)",RED),Component.text("Matériel de l'event",GRAY)));
            stack.setItemMeta(meta);
            int slot=before.getOrDefault(tag,who.choice.slot(tag));
            if(inventory.getItem(slot) instanceof ItemStack taken && !taken.isEmpty())slot=inventory.firstEmpty();
            if(slot>=0)inventory.setItem(slot,stack);
        });
    }
    private static final Set<String> ARMOR_TAGS=Set.of("casque","plastron","jambieres","bottes");
    /**
     * The tank sees its weakness as an effect. The game takes 4 points off each blow, whatever the weapon: they are
     * given back here, and src/Combat.java takes the real share off the damage.
     */
    private void weaken(Player p,boolean on){
        var key=new NamespacedKey(plugin,"tank");
        var attack=p.getAttribute(Attribute.ATTACK_DAMAGE);
        attack.removeModifier(key);
        p.removePotionEffect(org.bukkit.potion.PotionEffectType.WEAKNESS);
        if(!on)return;
        p.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.WEAKNESS,org.bukkit.potion.PotionEffect.INFINITE_DURATION,0,false,false,true));
        attack.addTransientModifier(new org.bukkit.attribute.AttributeModifier(key,4,org.bukkit.attribute.AttributeModifier.Operation.ADD_NUMBER));
    }
    /** The shield of a tank never wears out: its bar tells something else. */
    @EventHandler(ignoreCancelled=true) public void worn(PlayerItemDamageEvent e){
        if(style(e.getPlayer())==VillageEquipement.Style.TANK && "bouclier".equals(belongings.tag(e.getItem())))e.setCancelled(true);
    }
    /** The shield of the tank stays in its left hand. */
    private boolean holdsShield(Player p){return style(p)==VillageEquipement.Style.TANK && "bouclier".equals(belongings.tag(p.getInventory().getItemInOffHand()));}
    @EventHandler(ignoreCancelled=true) public void swap(PlayerSwapHandItemsEvent e){if(holdsShield(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void moveShield(InventoryClickEvent e){
        if(!(e.getWhoClicked() instanceof Player p) || !holdsShield(p))return;
        if(e.getClick()==ClickType.SWAP_OFFHAND || e.getClickedInventory()==p.getInventory() && e.getSlot()==40)e.setCancelled(true);
    }
    /** Arrows are filled up between two waves. */
    private void arrows(Player p){
        var who=participants.get(p.getUniqueId());
        if(who==null || p.isDead() || who.choice.ranged.isEmpty())return;
        var inventory=p.getInventory();
        int slot=-1;
        for(int i=0;i<inventory.getSize();i++)if("fleches".equals(belongings.tag(inventory.getItem(i)))){
            if(slot<0)slot=i;else inventory.setItem(i,null);
        }
        if(slot<0)slot=inventory.getItem(8)==null?8:inventory.firstEmpty();
        if(slot<0)return;
        var stack=belongings.mark(ItemStack.of(Material.ARROW,number("equipement.fleches",32,1,64)),"fleches");
        stack.editMeta(m->m.lore(List.of(Component.text("Matériel de l'event",GRAY))));
        inventory.setItem(slot,stack);
    }
    private boolean shopOpen(){return clock.running() && !plugin.waveRunning() && !(firstWave && clock.phase()==VillageHorloge.Phase.VAGUES);}
    private final class GiftMenu implements InventoryHolder {
        final Inventory inv=Bukkit.createInventory(this,45,Component.text("Cadeaux de l'atelier"));
        @Override public Inventory getInventory(){return inv;}
        private void button(int slot,String item,String title,boolean chosen,String... lines){
            var type=Material.matchMaterial(item);
            var stack=ItemStack.of(type==null?Material.PAPER:type);
            var meta=stack.getItemMeta();
            meta.displayName(Component.text(title,chosen?GREEN:GOLD));
            meta.lore(Arrays.stream(lines).map(l->(Component)Component.text(l,GRAY)).toList());
            if(chosen)meta.setEnchantmentGlintOverride(true);
            stack.setItemMeta(meta);
            inv.setItem(slot,stack);
        }
        private void style(int slot,String item,VillageEquipement.Style style,VillageEquipement.Choix c,int tier,String... lines){
            var all=new ArrayList<>(List.of(lines));
            all.add("Cliquer : voir la fiche du rôle");
            all.add("Armure : "+VillageEquipement.armorName(tier));
            button(slot,item,"Rôle "+style.label.toLowerCase(Locale.ROOT)+(c.style==style?" (choisi)":""),c.style==style,all.toArray(String[]::new));
        }
        void render(VillageEquipement.Choix c,Player p){
            inv.clear();
            int tier=plugin.tier(p),mace=number("equipement.masse-palier",4,1,5);
            button(4,"SPRUCE_SAPLING","Tier "+tier+" : armes en "+VillageEquipement.MATERIAL[VillageEquipement.index(tier)],false,
                clock.running()?"Tout est gratuit et changeable entre deux vagues.":"Prépare ton équipement : tu le recevras quand la cloche sonnera.","Clique sur un rôle pour voir sa fiche.");
            style(11,"IRON_SWORD",VillageEquipement.Style.NORMAL,c,tier,"Équipement libre : armes, arc, bouclier","La main gauche ne frappe pas");
            style(13,"SHIELD",VillageEquipement.Style.TANK,c,tier,"Une arme et un bouclier, armure enchantée Protection","Pare tout seul, attire les lutins, frappe moins fort","Provocation (Maj + clic droit) : les lutins à 8 blocs t'attaquent");
            style(15,"GOLDEN_AXE",VillageEquipement.Style.AMBIDEXTRE,c,tier,"Une arme dans chaque main, au choix","Arc ou arbalète en plus. Reçoit plus de dégâts, pas de bouclier","Clic gauche : main droite. Clic droit : main gauche");
            boolean free=c.style==VillageEquipement.Style.NORMAL;
            int slot=19;
            for(var a:VillageEquipement.Arme.values()){
                if(!a.allowed(tier,mace))button(slot,"GRAY_STAINED_GLASS_PANE",a.label,false,"À partir du tier "+mace);
                else if(c.max(a)==0)button(slot,"GRAY_STAINED_GLASS_PANE",a.label,false,"Pas d'arme à distance pour le tank");
                else{
                    int n=c.count(a);
                    button(slot,a.item(tier),a.label+(n>0?" (prise"+(n>1?" ×"+n:"")+")":""),n>0,"Clic gauche : prendre",free || !a.melee?"Clic droit : rendre":"Remplace la plus ancienne",
                        (a.melee?"Armes de mêlée : "+c.melee.size():"Armes à distance : "+c.ranged.size())+" sur "+c.max(a)+(a.melee?"":", flèches comprises"));
                }
                slot++;
            }
            if(free)button(31,"SHIELD","Bouclier"+(c.shield?" (pris)":""),c.shield,"Clic gauche : prendre","Clic droit : rendre","Bouclier simple : pas de parade automatique");
            else button(31,"GRAY_STAINED_GLASS_PANE","Bouclier",false,c.shield?"Fourni avec le style tank":"Pas de bouclier avec deux armes");
            button(39,"CHEST","Équipement de base",false,"Celui du début de l'event");
            button(41,"BARRIER","Fermer",false);
            if(clock.running())return;
            boolean on=training.has(p);
            button(36,"EXPERIENCE_BOTTLE","Entraînement : tier "+training.tier(),false,"Clic gauche : plus. Clic droit : moins","Armes, armures et force des lutins");
            button(37,training.role().icon.name(),"Entraînement : "+training.role().label,false,"Clic : changer de lutin");
            button(38,"ZOMBIE_HEAD","Entraînement : "+training.count()+" lutin"+(training.count()>1?"s":""),false,"De 1 à 5","Prends-en 3 ou plus pour essayer la provocation");
            button(43,on?"RED_DYE":"LIME_DYE",on?"Arrêter l'entraînement":"M'entraîner",on,on?"Tes affaires te sont rendues":"Essaie ton rôle devant l'atelier, sans mourir",on?"":"Tes affaires sont mises de côté","À plusieurs : les lutins et les réglages sont communs");
        }
    }
    private void openGifts(Player p){
        var who=participants.get(p.getUniqueId());
        if(who==null && clock.running()){p.sendMessage(Component.text("Tu ne participes pas à cet event.",GRAY));return;}
        if(who!=null && !shopOpen()){p.sendMessage(Component.text("Les cadeaux ne s'ouvrent qu'entre deux vagues.",GOLD));return;}
        var menu=new GiftMenu();
        menu.render(choice(p),p);
        p.openInventory(menu.inv);
    }
    /** Equipment of a participant; by day, the one prepared for the next event. */
    private VillageEquipement.Choix choice(Player p){
        var who=who(p);
        return who!=null?who.choice:wishes.computeIfAbsent(p.getUniqueId(),k->base());
    }
    /** By day anyone looks and prepares; during the event, only between two waves and from the workshop. */
    private boolean mayChoose(Player p){return !clock.running() || in(p) && shopOpen() && inWorkshop(p.getLocation());}
    private void sheet(Player p,VillageEquipement.Style style){
        Bukkit.getScheduler().runTask(plugin,()->{
            if(!p.isOnline() || !mayChoose(p))return;
            p.closeInventory();
            VillageFiche.show(p,style,plugin.figures(number("equipement.protection-tank",3,0,4),plugin.tier(p)),choice(p).style==style,()->choose(p,style),()->back(p));
        });
    }
    private void back(Player p){if(p.isOnline() && !p.isDead() && p.getWorld()==world)openGifts(p);}
    private void choose(Player p,VillageEquipement.Style style){
        if(!p.isOnline() || p.isDead() || p.getWorld()!=world)return;
        if(!mayChoose(p)){p.sendMessage(Component.text("Trop tard : on change de rôle entre deux vagues, dans l'atelier.",GOLD));return;}
        choice(p).change(style);
        if(who(p) instanceof Participant who){equip(p,who);training.roleChanged(p);}
        else p.sendMessage(Component.text("Rôle "+style.label.toLowerCase(Locale.ROOT)+" prêt pour le prochain event.",GREEN));
        p.playSound(p.getLocation(),Sound.ITEM_ARMOR_EQUIP_GENERIC,.8f,1);
        openGifts(p);
    }
    @EventHandler public void menuDrag(InventoryDragEvent e){
        if(e.getView().getTopInventory().getHolder() instanceof GiftMenu)e.setCancelled(true);
    }
    @EventHandler public void menuClick(InventoryClickEvent e){
        if(!(e.getView().getTopInventory().getHolder() instanceof GiftMenu menu))return;
        e.setCancelled(true);
        if(!(e.getWhoClicked() instanceof Player p) || !e.isLeftClick() && !e.isRightClick())return;
        var who=who(p);
        int slot=e.getRawSlot();
        if(!mayChoose(p) || slot==41){
            Bukkit.getScheduler().runTask(plugin,()->{if(p.getOpenInventory().getTopInventory()==menu.inv)p.closeInventory();});
            return;
        }
        int tier=plugin.tier(p);
        var c=choice(p);
        if(!clock.running() && (slot>=36 && slot<=38 || slot==43)){
            int step=e.isLeftClick()?1:-1;
            if(slot==43){
                Bukkit.getScheduler().runTask(plugin,()->{if(training.has(p))leave(p,true);else train(p);});
                return;
            }
            if(slot==36)training.changeTier(step);else if(slot==37)training.changeType(step);else training.changeCount(step);
            menu.render(c,p);
            return;
        }
        if(slot==11 || slot==13 || slot==15){
            sheet(p,slot==11?VillageEquipement.Style.NORMAL:slot==13?VillageEquipement.Style.TANK:VillageEquipement.Style.AMBIDEXTRE);
            return;
        }
        if(slot==31){if(c.style!=VillageEquipement.Style.NORMAL)return;c.shield=e.isLeftClick();}
        else if(slot==39){
            c=base();
            if(who!=null)who.choice=c;else wishes.put(p.getUniqueId(),c);
        }
        else if(slot>=19 && slot<19+VillageEquipement.Arme.values().length){
            var a=VillageEquipement.Arme.values()[slot-19];
            if(!a.allowed(tier,number("equipement.masse-palier",4,1,5)))return;
            if(c.max(a)==0)return;
            if(e.isLeftClick())c.take(a);
            else if(!c.giveBack(a))return;
        }else return;
        if(who!=null)equip(p,who);
        menu.render(c,p);
        p.playSound(p.getLocation(),Sound.ITEM_ARMOR_EQUIP_GENERIC,.8f,1);
    }

    // ---- Bell, gifts, village blocks -----------------------------------------------------------
    private boolean isBell(Block b){
        return bell==null?b.getType()==Material.BELL:bell.contains(b.getX(),b.getY(),b.getZ());
    }
    private static boolean giftBlock(Material m){return m==Material.RED_MUSHROOM_BLOCK || m==Material.BROWN_MUSHROOM_BLOCK || m==Material.MUSHROOM_STEM;}
    /** A listed block, or without a list any gift block of the pack (mushroom block) in the workshop. */
    private boolean isGift(Block b){
        if(!gifts.isEmpty())return gifts.contains(List.of(b.getX(),b.getY(),b.getZ()));
        return inWorkshop(b.getLocation()) && giftBlock(b.getType());
    }
    @EventHandler(priority=EventPriority.LOW)
    public void interact(PlayerInteractEvent e){
        var b=e.getClickedBlock();
        var p=e.getPlayer();
        if(b==null || b.getWorld()!=world)return;
        if(e.getAction()==Action.RIGHT_CLICK_BLOCK && e.useInteractedBlock()!=Event.Result.DENY){
            if(isGift(b)){
                e.setCancelled(true);
                if(e.getHand()==EquipmentSlot.HAND)openGifts(p);
                return;
            }
            if(isBell(b) && p.getGameMode()!=GameMode.SPECTATOR){
                if(e.getHand()==EquipmentSlot.HAND)ring(p);
                return;
            }
        }
        if(e.getAction()==Action.RIGHT_CLICK_BLOCK && participants.containsKey(p.getUniqueId()) && !down(p) && meals.click(p,b,e))return;
        // Cakes are only eaten through the meals of the event, and a cauldron keeps its water, even for an administrator.
        if(e.getAction()==Action.RIGHT_CLICK_BLOCK && (b.getType()==Material.CAKE || b.getType()==Material.WATER_CAULDRON && meals.guards(b)))
            e.setUseInteractedBlock(Event.Result.DENY);
        // Chests, shelves, pots...: nothing of the event may be stored, nothing may be taken. Doors stay usable.
        if(in(p) && e.getAction()==Action.RIGHT_CLICK_BLOCK && b.getType().isInteractable() && !opens(b.getType()))
            e.setUseInteractedBlock(Event.Result.DENY);
    }
    private static boolean opens(Material m){
        return Tag.DOORS.isTagged(m) || Tag.TRAPDOORS.isTagged(m) || Tag.FENCE_GATES.isTagged(m) || Tag.BUTTONS.isTagged(m) || m==Material.LEVER || m==Material.BELL;
    }

    // ---- Lights: strings that are not strings ---------------------------------------------------
    @EventHandler(ignoreCancelled=true) public void through(io.papermc.paper.event.entity.EntityInsideBlockEvent e){if(lights.looksLike(e.getBlock()))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void flood(org.bukkit.event.block.BlockFromToEvent e){if(lights.looksLike(e.getToBlock()))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void push(org.bukkit.event.block.BlockPistonExtendEvent e){
        if(lights.looksLike(e.getBlock().getRelative(e.getDirection())))e.setCancelled(true);
        for(var b:e.getBlocks())if(lights.looksLike(b.getRelative(e.getDirection())))e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true) public void physics(org.bukkit.event.block.BlockPhysicsEvent e){
        if(e.getBlock().getWorld()!=world)return;
        lights.doubt(e.getBlock());
        if(e.getSourceBlock()!=e.getBlock())lights.doubt(e.getSourceBlock());
    }
    /** Food of the event and its signs: they are changed in the map, not by hand. */
    @EventHandler(priority=EventPriority.LOWEST,ignoreCancelled=true) public void keepFood(org.bukkit.event.block.BlockBreakEvent e){
        if(e.getBlock().getWorld()!=world || !meals.guards(e.getBlock()))return;
        e.setCancelled(true);
        if(plugin.admin(e.getPlayer()))e.getPlayer().sendMessage(Component.text("Protégé : à changer dans l'éditeur.",GOLD));
    }
    /** An administrator may have placed or removed a light, whatever the way. */
    @EventHandler(priority=EventPriority.MONITOR) public void placed(PlayerInteractEvent e){
        if(e.getClickedBlock() instanceof Block b && b.getWorld()==world && !clock.running() && plugin.admin(e.getPlayer()))lights.changed(b);
    }
    @EventHandler(priority=EventPriority.MONITOR) public void removed(org.bukkit.event.block.BlockBreakEvent e){
        if(e.getBlock().getWorld()==world && !clock.running())lights.changed(e.getBlock());
    }

    // ---- Death, arrivals, departures -----------------------------------------------------------
    private boolean in(Entity e){return participants.containsKey(e.getUniqueId()) || training.has(e);}
    @EventHandler(priority=EventPriority.HIGH)
    public void death(PlayerDeathEvent e){
        var p=e.getEntity();
        if(!in(p))return;
        if(training.has(p)){
            // Out of the world or killed by a command: the belongings come back after the respawn.
            if(!e.getKeepInventory())for(var stack:e.getDrops())if(!belongings.marked(stack))e.getItemsToKeep().add(stack);
            e.getDrops().clear();e.setDroppedExp(0);
            leave(p,true);
            return;
        }
        // The kit comes back after the respawn, each item in its slot.
        var places=new HashMap<String,Integer>();
        for(int i=0;i<p.getInventory().getSize();i++){String tag=belongings.tag(p.getInventory().getItem(i));if(tag!=null)places.putIfAbsent(tag,i);}
        participants.get(p.getUniqueId()).places=places;
        if(plugin.waveRunning() && downSeconds()>0 && !down(p)){
            down.put(p.getUniqueId(),Bukkit.getCurrentTick()+20*downSeconds());
            falls.merge(p.getUniqueId(),1,Integer::sum);
            boolean alone=participants.size()==1;
            if(alone && falls.get(p.getUniqueId())==1)p.sendMessage(Component.text("Tu es seul : tu te relèves une fois par vague. À la prochaine chute, elle est perdue.",GOLD));
            for(var id:participants.keySet())if(!down.containsKey(id) && Bukkit.getPlayer(id) instanceof Player other)
                other.sendMessage(Component.text(p.getName()+" est à terre : tiens bon "+downSeconds()+" s !",GOLD));
        }
        // Nothing falls. An item without a mark (given by an administrator) stays with the player.
        if(!e.getKeepInventory())for(var stack:e.getDrops())if(!belongings.marked(stack))e.getItemsToKeep().add(stack);
        e.getDrops().clear();
        e.setDroppedExp(0);
        Bukkit.getScheduler().runTaskLater(plugin,()->{if(p.isOnline() && p.isDead())p.spigot().respawn();},2);
    }
    @EventHandler(priority=EventPriority.HIGH)
    public void respawn(PlayerRespawnEvent e){
        if(e.getPlayer().getWorld()==world && arrival!=null)e.setRespawnLocation(arrival.clone());
    }
    @EventHandler public void respawned(com.destroystokyo.paper.event.player.PlayerPostRespawnEvent e){
        var p=e.getPlayer();
        var who=participants.get(p.getUniqueId());
        if(who==null){arrive(p);return;}
        who.shelter.reset();who.safeUntil=0;
        refresh(p,who);
        if(clock.phase()==VillageHorloge.Phase.COMPTE)p.showBossBar(nightBar);
    }
    /** Someone comes to the village while the event runs: same treatment as at the bell. */
    private void arrive(Player p){
        if(!clock.running())return;
        Bukkit.getScheduler().runTask(plugin,()->{
            if(!clock.running() || in(p) || !enter(p))return;
            if(clock.phase()==VillageHorloge.Phase.COMPTE)p.showBossBar(nightBar);
            p.sendMessage(Component.text("L'event est en cours : tu rejoins la défense du village.",GOLD));
        });
    }
    @EventHandler public void join(PlayerJoinEvent e){if(e.getPlayer().getWorld()==world)arrive(e.getPlayer());}
    @EventHandler(priority=EventPriority.LOWEST)
    public void moved(PlayerChangedWorldEvent e){
        if(e.getFrom()==world)leave(e.getPlayer(),false);
        else if(e.getPlayer().getWorld()==world)arrive(e.getPlayer());
    }
    @EventHandler(priority=EventPriority.LOWEST)
    public void quit(PlayerQuitEvent e){leave(e.getPlayer(),false);}

    // ---- The equipment of the event stays in the event ------------------------------------------
    @EventHandler(ignoreCancelled=true) public void drop(PlayerDropItemEvent e){
        if(in(e.getPlayer()) || belongings.marked(e.getItemDrop().getItemStack()))e.setCancelled(true);
    }
    /** Last net, whatever the reason: an item of the event never lies on the ground. */
    @EventHandler(priority=EventPriority.LOWEST) public void onGround(ItemSpawnEvent e){
        if(belongings.marked(e.getEntity().getItemStack()))e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true) public void pickup(EntityPickupItemEvent e){if(in(e.getEntity()))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void pickupArrow(PlayerPickupArrowEvent e){if(in(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void open(InventoryOpenEvent e){
        if(in(e.getPlayer()) && !(e.getInventory().getHolder() instanceof GiftMenu) && !plugin.adminMenu(e.getInventory()))e.setCancelled(true);
    }
    @EventHandler public void prepare(PrepareItemCraftEvent e){
        if(e.getView().getPlayer() instanceof Player p && in(p))e.getInventory().setResult(null);
    }
    @EventHandler(ignoreCancelled=true) public void craft(CraftItemEvent e){if(in(e.getWhoClicked()))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void touch(PlayerInteractEntityEvent e){entity(e.getPlayer(),e.getRightClicked(),e);}
    @EventHandler(ignoreCancelled=true) public void touchAt(PlayerInteractAtEntityEvent e){entity(e.getPlayer(),e.getRightClicked(),e);}
    @EventHandler(ignoreCancelled=true) public void stand(PlayerArmorStandManipulateEvent e){entity(e.getPlayer(),e.getRightClicked(),e);}
    /** Frames, stands, animals: they could take an item. Elves are left to the fight. */
    private void entity(Player p,Entity target,Cancellable e){if(in(p) && plugin.role(target)==null)e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void hanging(HangingBreakByEntityEvent e){if(e.getRemover()!=null && in(e.getRemover()))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void mode(PlayerGameModeChangeEvent e){
        if(!in(e.getPlayer()))return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(Component.text("Mode de jeu bloqué pendant l'event : quitte le village (/hub) pour retrouver le tien.",GOLD));
    }
    @EventHandler(ignoreCancelled=true) public void hunger(FoodLevelChangeEvent e){
        if(in(e.getEntity()) && !yes("faim",false) && e.getFoodLevel()<e.getEntity().getFoodLevel())e.setCancelled(true);
    }

    // ---- Workshop ------------------------------------------------------------------------------
    private static Entity author(Entity e){return e instanceof Projectile p && p.getShooter() instanceof Entity s?s:e;}
    private boolean firing(Player p){return in(p) && (plugin.waveRunning() || training.has(p)) && (inWorkshop(p.getLocation()) || down(p));}
    @EventHandler(ignoreCancelled=true,priority=EventPriority.LOW)
    public void harm(EntityDamageEvent e){
        if(e.getEntity().getWorld()!=world)return;
        Entity from=e instanceof EntityDamageByEntityEvent by?author(by.getDamager()):null;
        if(from instanceof Player attacker){
            if(firing(attacker)){e.setCancelled(true);return;}
            // Item frames and armour stands would drop what they hold.
            if(in(attacker) && (!(e.getEntity() instanceof LivingEntity) || e.getEntity() instanceof ArmorStand)){e.setCancelled(true);return;}
        }
        if(!(e.getEntity() instanceof Player p) || e.getCause()==EntityDamageEvent.DamageCause.VOID || e.getCause()==EntityDamageEvent.DamageCause.KILL)return;
        boolean elf=from!=null && plugin.role(from)!=null;
        if(elf && plugin.preview(from))return;
        // Outside the event only the elves are held back; in the event a shelter stops everything.
        if(sheltered(p) && (elf || in(p)))e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true) public void aim(EntityTargetLivingEntityEvent e){
        if(e.getTarget() instanceof Player p && plugin.role(e.getEntity())!=null && !plugin.preview(e.getEntity()) && sheltered(p))e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true) public void splash(PotionSplashEvent e){
        if(!(e.getEntity().getShooter() instanceof Entity from) || plugin.role(from)==null || plugin.preview(from))return;
        for(var hit:e.getAffectedEntities())if(hit instanceof Player p && sheltered(p))e.setIntensity(p,0);
    }
    @EventHandler(ignoreCancelled=true) public void shoot(EntityShootBowEvent e){
        if(e.getEntity() instanceof Player p && firing(p)){
            e.setCancelled(true);
            p.sendMessage(Component.text("On ne tire pas depuis l'atelier : sors défendre le village.",GOLD));
        }
    }
    @EventHandler(ignoreCancelled=true) public void launch(ProjectileLaunchEvent e){
        if(!(e.getEntity().getShooter() instanceof Player p) || !in(p))return;
        if(firing(p)){e.setCancelled(true);return;}
        if(e.getEntity() instanceof AbstractArrow arrow)arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
    }
    @EventHandler(ignoreCancelled=true) public void walk(io.papermc.paper.event.entity.EntityMoveEvent e){
        if(zone==null || e.getTo().getWorld()!=world || !e.hasChangedPosition() || !inWorkshop(e.getTo()) || inWorkshop(e.getFrom()))return;
        if(plugin.role(e.getEntity())!=null && !plugin.preview(e.getEntity()))e.setCancelled(true);
    }
    /** Remains of the elves: nobody may pick them up, so they do not litter the snow. */
    @EventHandler(ignoreCancelled=true) public void remains(EntityDeathEvent e){
        if(clock.running() && e.getEntity().getWorld()==world && plugin.role(e.getEntity())!=null){e.getDrops().clear();e.setDroppedExp(0);}
    }

    // ---- /lutins village -------------------------------------------------------------------------
    static final List<String> COMMANDS=List.of("etat","lancer","arreter","point");
    static final List<String> POINTS=List.of("arrivee","sortie","atelier1","atelier2","cloche1","cloche2","cadeau");
    void command(CommandSender sender,String[] args){
        String what=args.length==0?"etat":args[0].toLowerCase(Locale.ROOT);
        switch(what){
            case "etat" -> {
                String missing=problem();
                sender.sendMessage("Village : "+switch(clock.phase()){
                    case JOUR -> "de jour, en attente de la cloche";
                    case COMPTE -> "nuit dans "+clock.remainingSeconds()+" s";
                    case VAGUES -> "vagues en cours";
                    case AUBE -> "le jour se lève";
                }+", "+participants.size()+" participant(s), "+lights.size()+" lumière(s)"+(lights.scanning()?" (recherche en cours)":"")+", "+decor.broken()+" bloc(s) à remettre."+(missing==null?"":" Il manque "+missing+"."));
            }
            case "lancer" -> {
                String missing=problem(),wait=plugin.cannotStart();
                if(clock.phase()!=VillageHorloge.Phase.JOUR)sender.sendMessage("L'event est déjà en cours.");
                else if(missing!=null)sender.sendMessage("Il manque "+missing+".");
                else if(wait!=null)sender.sendMessage(wait);
                else{start();sender.sendMessage(clock.running()?"Event lancé.":"Personne ne peut participer dans le village.");}
            }
            case "arreter" -> {
                if(!clock.running())sender.sendMessage("Aucun event en cours.");
                else{finish("L'event est arrêté.");sender.sendMessage("Event arrêté, affaires rendues.");}
            }
            case "point" -> {
                if(!(sender instanceof Player p) || p.getWorld()!=world){sender.sendMessage("À faire en jeu, dans le village.");return;}
                if(args.length<2 || !POINTS.contains(args[1])){sender.sendMessage("/lutins village point "+String.join("|",POINTS));return;}
                if(clock.running()){sender.sendMessage("Impossible pendant l'event.");return;}
                setPoint(p,args[1]);
            }
            default -> sender.sendMessage("/lutins village "+String.join("|",COMMANDS));
        }
    }
    /** Standing place for arrivee and sortie, block looked at for the others. */
    private void setPoint(Player p,String point){
        String value;
        if(point.equals("arrivee") || point.equals("sortie")){
            var l=p.getLocation();
            value=String.format(Locale.ROOT,"%.1f %.1f %.1f %.0f 0",Math.floor(l.getX())+.5,l.getY(),Math.floor(l.getZ())+.5,l.getYaw());
        }else{
            var b=p.getTargetBlockExact(8);
            if(b==null){p.sendMessage("Vise un bloc à moins de 8 blocs.");return;}
            value=b.getX()+" "+b.getY()+" "+b.getZ();
        }
        var config=plugin.getConfig();
        if(point.equals("cadeau")){
            var list=new ArrayList<>(config.getStringList("village.cadeaux"));
            if(!list.remove(value))list.add(value);
            config.set("village.cadeaux",list);
        }else config.set("village."+switch(point){
            case "arrivee" -> "atelier.arrivee";
            case "sortie" -> "atelier.sortie";
            case "atelier1" -> "atelier.coin1";
            case "atelier2" -> "atelier.coin2";
            case "cloche1" -> "cloche.coin1";
            default -> "cloche.coin2";
        },value);
        plugin.saveConfig();
        reload();
        String missing=problem();
        p.sendMessage("Enregistré : "+point+" = "+value+(missing==null?". L'event est prêt.":". Il manque encore "+missing+"."));
    }
}
