package noel;

import com.google.gson.GsonBuilder;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import static net.kyori.adventure.text.format.NamedTextColor.*;

/**
 * Automated test bench: the real elves of the plugin, with their real AI, against scripted bots,
 * in a separate flat world. Waves follow the same rules as the game (Horde, Progression, boss scaling)
 * but never touch the progression, the record or the statistics of the server.
 * The bots follow the player profiles of simulations/RAPPORT.md. A live dashboard is served by the
 * pack HTTP server (/banc) and the fight can be watched in spectator mode.
 */
final class Banc implements Listener {
    static final List<String> COMMANDS=List.of("lancer","arreter","voir","retour","vitesse","etat");
    static final String WORLD="banc-essai";
    private static final int CHUNKS=5;

    /** Player profiles of the simulation. Arrays are indexed by tier - 1. */
    record Profile(String id,String label,int[] armor,int[] toughness,double[] weapon,int[] protection,int[] potions,
                   int interval,double accuracy,double skill,double heal,double shield){}
    static final List<Profile> PROFILES=List.of(
        new Profile("debutant","débutant",new int[]{4,8,11,15,15},new int[]{0,0,0,0,0},new double[]{5,5,6,7,8},
            new int[]{0,0,2,4,6},new int[]{0,0,0,1,1},23,.73,.65,.20,.12),
        new Profile("standard","standard",new int[]{7,15,15,20,20},new int[]{0,0,0,2,2},new double[]{5,6,7,8.5,10},
            new int[]{0,2,4,7,10},new int[]{0,0,1,1,2},17,.86,1,.42,.42),
        new Profile("experimente","expérimenté",new int[]{11,15,20,20,20},new int[]{0,0,2,2,3},new double[]{6,7,8.5,10,11},
            new int[]{0,4,7,10,14},new int[]{0,1,1,2,2},14,.94,1.2,.65,.62));

    // Win rates of the simulation, "groupes successifs", standard profile: ordinary waves then boss, for 1 / 2 / 4 players.
    private static final double[][] SIM_WAVES={{100,100,100},{86.3,96.2,99.1},{65,82.8,94.7},{70.3,91.3,97.2},{57.8,91,95}};
    private static final double[][] SIM_BOSS={{37.5,81.3,95.3},{43.8,68.8,89.1},{37.5,54.7,56.3},{40.6,51.6,71.9},{42.2,67.2,70.3}};

    record Scenario(int team,int tier,int wave,int rep){
        String label(){return "T"+tier+" V"+wave+(wave==Progression.WAVES?" (boss)":"")+" • "+team+" bot"+(team>1?"s":"")+" • essai "+rep;}
    }
    record Result(Scenario scenario,String outcome,double seconds,int planned,int spawned,int killed,int summoned,int groups,
                  int maxAlive,double damageTaken,double damageDealt,int deaths,int blocked,double bossStart,double bossEnd,
                  int bossSwings,int bossBlocked,double bossDamage,int parried){}

    private static final class Bot {
        final int index;
        double healBudget=18;
        int potions;
        long nextAttack,nextPotion,retreatUntil,retreatReady,lastHurt=-1000;
        UUID target;
        Bot(int index,int potions){this.index=index;this.potions=potions;}
    }
    private final class Fight {
        final Scenario scenario;
        final double hpFactor,damageFactor,share,size;
        final int cap;
        int planned;
        final Deque<Lutins.Role> pending=new ArrayDeque<>();
        final Map<UUID,Bot> bots=new LinkedHashMap<>();
        final Map<UUID,Lutins.Role> elves=new LinkedHashMap<>();
        final SplittableRandom random;
        long ticks;
        int spawned,killed,summoned,groups,maxAlive,deaths,blocked,lastGroup,bossSwings,bossBlocked,parried;
        double damageTaken,damageDealt,bossStart,bossDamage,bossResistance=.5;
        UUID boss;
        Fight(Scenario s,int planned){
            scenario=s;this.planned=planned;
            share=shares.length>=s.team()?shares[s.team()-1]:Horde.share(s.team());
            size=sizes.length>=s.tier()?sizes[s.tier()-1]:1;
            hpFactor=hpGrowth[s.tier()-1];
            damageFactor=damageGrowth[s.tier()-1];
            cap=caps.length>=s.team()?caps[s.team()-1]:Horde.cap(s.team());
            random=new SplittableRandom(0x1a5e2026L*31+s.team()*1009L+s.tier()*101L+s.wave()*11L+s.rep());
        }
        int second(){return (int)(ticks/20);}
    }
    private record Return(Location location,GameMode mode,Scoreboard scoreboard){}

    private final Lutins plugin;
    private final NamespacedKey botKey,elfKey;
    private final Profile[] chosen={PROFILES.get(1)};
    /** Horde variant of the campaign: false = game rules (one place per elf, next group at half the cap),
     *  true = "paquets" (Coureur half a place, next group at a third of the cap). */
    private boolean packs;
    /** Weight set of the "paquets" variant (Horde.WEIGHTS). */
    private String weights="jeu";
    /** Knockback resistance given to the boss on the bench, to test (the game gives none). */
    private double bossResistance=-1;
    /** Parry under test: a Colosse or a Demolisseur parries 15 % of the bot hits, the boss 25 %. */
    private boolean parry;
    /** Health and damage multipliers of the elves for tiers 1 to 5. The game uses 1 + 0.25 (tier - 1) for both. */
    static final double[] GAME_GROWTH={1,1.25,1.5,1.75,2};
    private double[] hpGrowth=GAME_GROWTH.clone(),damageGrowth=GAME_GROWTH.clone();
    /** Share of the reference wave size for 1, 2, 3, 4... players (empty: the game shares, Horde.share). */
    private double[] shares=new double[0];
    /** Multiplier of the reference wave size for tiers 1 to 5 (empty: 1 for every tier). */
    private double[] sizes=new double[0];
    /** Budget of places of the first wave and growth per wave, tiers 1 to 5 (empty: the game values with a size factor of 1). */
    private double[] starts=new double[0],steps=new double[0];
    /** Elves alive at once for 1, 2, 3, 4... players (empty: the game caps, Horde.cap). */
    private int[] caps=new int[0];
    private World world;
    private Location center;
    private final List<Scenario> queue=new ArrayList<>();
    private final List<Result> results=new ArrayList<>();
    private final Map<UUID,Return> viewers=new HashMap<>();
    private final BossBar bar=BossBar.bossBar(Component.text("Banc d'essai"),0,BossBar.Color.YELLOW,BossBar.Overlay.PROGRESS);
    private Fight fight;
    private BukkitTask task;
    private int total,pause;
    /** Server setting pause-when-empty-seconds, suspended during a campaign: a paused server freezes the worlds. */
    private Integer savedPause;
    private long campaignStart,lastSnapshot;
    private File csv;
    private String status="Inactif";
    private volatile String snapshot="{\"status\":\"Inactif\"}";
    private volatile byte[] csvBytes=new byte[0];

    Banc(Lutins plugin){
        this.plugin=plugin;
        botKey=new NamespacedKey(plugin,"banc_bot");
        elfKey=new NamespacedKey(plugin,"banc_lutin");
        Bukkit.getPluginManager().registerEvents(this,plugin);
        if(plugin.http!=null){
            plugin.http.createContext("/banc",x->{
                try(x){
                    String path=x.getRequestURI().getPath();
                    byte[] body;String type;
                    switch(path){
                        case "/banc","/banc/" -> {body=page();type="text/html; charset=utf-8";}
                        case "/banc.json","/banc/etat.json" -> {body=snapshot.getBytes(StandardCharsets.UTF_8);type="application/json; charset=utf-8";}
                        case "/banc.csv","/banc/resultats.csv" -> {body=csvBytes;type="text/csv; charset=utf-8";}
                        case "/banc/rapport","/banc/rapport/" -> {body=Rapport.page();type="text/html; charset=utf-8";}
                        case "/banc/prevision","/banc/prevision/" -> {body=Rapport.forecast();type="text/html; charset=utf-8";}
                        case "/banc/stats","/banc/stats/" -> {body=Stats.page(rolesJson());type="text/html; charset=utf-8";}
                        case "/banc/lutins.csv" -> {
                            var f=new File(plugin.getDataFolder(),"combats/lutins.csv");
                            body=f.isFile()?java.nio.file.Files.readAllBytes(f.toPath()):"Aucune mesure.\n".getBytes(StandardCharsets.UTF_8);
                            type="text/csv; charset=utf-8";
                        }
                        case "/banc/rapport.json" -> {body=Rapport.json(plugin,new File(plugin.getDataFolder(),"banc"));type="application/json; charset=utf-8";}
                        case "/banc/reglages.json" -> {
                            // Réglages en vigueur sur ce serveur, pour préremplir la page de prévision.
                            body=settings().getBytes(StandardCharsets.UTF_8);
                            type="application/json; charset=utf-8";
                        }
                        default -> {x.sendResponseHeaders(404,-1);return;}
                    }
                    x.getResponseHeaders().set("Content-Type",type);
                    x.getResponseHeaders().set("Cache-Control","no-store");
                    x.sendResponseHeaders(200,body.length);
                    x.getResponseBody().write(body);
                }
            });
        }
    }
    /** Types de lutins (identifiant, nom, boss) pour la page des stats. */
    private static String rolesJson(){
        var sb=new StringBuilder("[");
        for(var r:Lutins.Role.values())sb.append(sb.length()>1?",":"").append("{\"id\":\"").append(r.id).append("\",\"nom\":\"").append(r.label.replace("\"","")).append("\",\"boss\":").append(r.boss()).append('}');
        return sb.append(']').toString();
    }
    /** Réglages en vigueur (lus sur le fil principal du serveur). */
    private String settings(){
        try{return Bukkit.getScheduler().callSyncMethod(plugin,plugin::reglagesJson).get(5,java.util.concurrent.TimeUnit.SECONDS);}
        catch(Exception e){return "{}";}
    }
    private String dashboard(){
        if(plugin.http==null)return "indisponible (url-pack externe)";
        var a=plugin.http.getAddress();
        return "http://"+a.getHostString()+":"+a.getPort()+"/banc";
    }

    boolean bot(Entity e){return e!=null && e.getPersistentDataContainer().has(botKey);}
    boolean elf(Entity e){return e!=null && e.getPersistentDataContainer().has(elfKey);}
    /** Free places for summons in the current fight. */
    int room(int wanted){
        if(fight==null)return 0;
        return Math.max(0,Math.min(wanted,packs?(int)Math.floor((fight.cap-load())/Horde.weight("coureur",weights)+1e-9):fight.cap-fight.elves.size()));
    }
    /** A Coureur summoned by the corrupted Santa joins the fight, within the cap. */
    boolean summon(Mob santa,Location at){
        if(fight==null || !fight.elves.containsKey(santa.getUniqueId()) || fight.elves.size()>=fight.cap)return false;
        if(spawnElf(Lutins.Role.COUREUR,at)==null)return false;
        fight.summoned++;
        return true;
    }

    // ---- Commands ----------------------------------------------------------------------------
    void command(CommandSender sender,String[] args){
        String sub=args.length==0?"etat":args[0].toLowerCase(Locale.ROOT);
        switch(sub){
            case "lancer" -> start(sender,Arrays.copyOfRange(args,1,args.length));
            case "arreter" -> {stop("arrêté à la demande");sender.sendMessage(Component.text("Banc d'essai arrêté.",GOLD));}
            case "voir" -> {if(sender instanceof Player p)watch(p);else sender.sendMessage("Commande réservée à un joueur.");}
            case "retour" -> {if(sender instanceof Player p)leave(p);}
            case "vitesse" -> {
                int speed;
                try{speed=Integer.parseInt(args.length>1?args[1]:"1");}catch(NumberFormatException e){speed=0;}
                if(speed<1 || speed>10){sender.sendMessage("Vitesse de 1 à 10 (1 = jeu normal, 20 ticks par seconde).");return;}
                Bukkit.getServerTickManager().setTickRate(20f*speed);
                sender.sendMessage(Component.text("Vitesse du serveur ×"+speed+" ("+20*speed+" ticks par seconde). Elle s'applique à tout le serveur.",GOLD));
            }
            default -> {
                sender.sendMessage(Component.text("Banc d'essai : "+status+" • "+results.size()+"/"+total+" combat(s)",GOLD));
                sender.sendMessage(Component.text("Tableau de bord : "+dashboard(),YELLOW));
                sender.sendMessage(Component.text("/lutins banc lancer [debutant|standard|experimente] [j=1,2,4] [t=1-5] [v=1-6] [r=2]",GRAY));
                sender.sendMessage(Component.text("/lutins banc voir • retour • vitesse 1-10 • arreter",GRAY));
            }
        }
    }
    /** Five multipliers "1,1.25,1.5,2,2.5" for tiers 1 to 5, or one growth per tier "+40%" (1 + 0.40 (tier - 1)). */
    static double[] growth(String text){
        double[] out=new double[Progression.TIERS];
        if(text.startsWith("+")){
            double g=Double.parseDouble(text.substring(1).replace("%",""))/100;
            for(int t=0;t<out.length;t++)out[t]=1+g*t;
            return out;
        }
        String[] parts=text.split(",");
        if(parts.length!=out.length)throw new NumberFormatException();
        for(int t=0;t<out.length;t++)out[t]=Math.clamp(Double.parseDouble(parts[t]),.1,10);
        return out;
    }
    private static String growthLabel(double[] g){
        var parts=new ArrayList<String>();
        for(double v:g)parts.add(String.format(Locale.ROOT,"%.2f",v));
        return String.join("/",parts);
    }
    private static List<Integer> range(String text,int min,int max){
        var values=new ArrayList<Integer>();
        for(String part:text.split(",")){
            String[] ends=part.split("-");
            int a=Integer.parseInt(ends[0].trim()),b=ends.length>1?Integer.parseInt(ends[1].trim()):a;
            for(int i=Math.max(min,a);i<=Math.min(max,b);i++)if(!values.contains(i))values.add(i);
        }
        if(values.isEmpty())throw new NumberFormatException();
        return values;
    }
    private void start(CommandSender sender,String[] args){
        if(!queue.isEmpty() || fight!=null){sender.sendMessage("Une campagne est déjà en cours : /lutins banc arreter pour l'interrompre.");return;}
        Profile profile=PROFILES.get(1);
        List<Integer> teams=List.of(1,2,4),tiers=List.of(1,2,3,4,5),waves=List.of(1,2,3,4,5,6);
        int reps=2;
        String wantHorde="jeu";
        double wantResistance=-1;
        boolean wantParry=false;
        double[] wantHp=GAME_GROWTH.clone(),wantDamage=GAME_GROWTH.clone(),wantShares=new double[0],wantSizes=new double[0];
        int[] wantCaps=new int[0];
        double[] wantStarts=new double[0],wantSteps=new double[0];
        try{
            for(String a:args){
                String v=a.toLowerCase(Locale.ROOT);
                var match=PROFILES.stream().filter(p->p.id().equals(v)).findFirst();
                if(match.isPresent())profile=match.get();
                else if(v.startsWith("j="))teams=range(v.substring(2),1,8);
                else if(v.startsWith("t="))tiers=range(v.substring(2),1,Progression.TIERS);
                else if(v.startsWith("v="))waves=range(v.substring(2),1,Progression.WAVES);
                else if(v.startsWith("r="))reps=Math.clamp(Integer.parseInt(v.substring(2)),1,50);
                else if(v.equals("parade"))wantParry=true;
                else if(v.startsWith("pv="))wantHp=growth(v.substring(3));
                else if(v.startsWith("plafond="))wantCaps=Arrays.stream(v.substring(8).split(",")).mapToInt(x->Math.clamp(Integer.parseInt(x.trim()),1,40)).toArray();
                else if(v.startsWith("taille="))wantSizes=Arrays.stream(v.substring(7).split(",")).mapToDouble(x->Math.clamp(Double.parseDouble(x.trim()),.1,4)).toArray();
                else if(v.startsWith("depart="))wantStarts=Arrays.stream(v.substring(7).split(",")).mapToDouble(x->Math.clamp(Double.parseDouble(x.trim()),.05,60)).toArray();
                else if(v.startsWith("montee="))wantSteps=Arrays.stream(v.substring(7).split(",")).mapToDouble(x->Math.clamp(Double.parseDouble(x.trim()),0,30)).toArray();
                else if(v.startsWith("part="))wantShares=Arrays.stream(v.substring(5).split(",")).mapToDouble(x->Math.clamp(Double.parseDouble(x),.05,20)).toArray();
                else if(v.startsWith("degats="))wantDamage=growth(v.substring(7));
                else if(v.startsWith("recul="))wantResistance=Math.clamp(Double.parseDouble(v.substring(6)),0,1);
                else if(v.startsWith("horde=") && (v.equals("horde=jeu") || Horde.WEIGHTS.containsKey(v.substring(6))))wantHorde=v.substring(6);
                else throw new NumberFormatException();
            }
        }catch(RuntimeException e){
            sender.sendMessage("Exemple : /lutins banc lancer standard j=1,2,4 t=1-5 v=1-6 r=2 [horde=paquets|paquets-gros|paquets-masse] [recul=0.6] [parade] [pv=+25%] [degats=1,1.25,1.5,2,2.5] [part=.28,.5,.65,.8] [taille=1.5,1.3,1,1,1] [plafond=2,3,5,6]");return;
        }
        chosen[0]=profile;
        packs=!wantHorde.equals("jeu");
        weights=wantHorde;
        bossResistance=wantResistance;
        parry=wantParry;
        hpGrowth=wantHp;damageGrowth=wantDamage;shares=wantShares;sizes=wantSizes;caps=wantCaps;starts=wantStarts;steps=wantSteps;
        ensureWorld();
        if(savedPause==null){savedPause=Bukkit.getPauseWhenEmptyTime();Bukkit.setPauseWhenEmptyTime(0);}
        results.clear();
        for(int team:teams)for(int tier:tiers)for(int wave:waves)for(int rep=1;rep<=reps;rep++)
            queue.add(new Scenario(team,tier,wave,rep));
        total=queue.size();
        campaignStart=System.nanoTime();
        var dir=new File(plugin.getDataFolder(),"banc");
        dir.mkdirs();
        csv=new File(dir,"banc-"+new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date())+".csv");
        writeCsv("profil;horde;recul_boss;parade;mult_pv;mult_degats;part_horde;taille_vague;plafond;joueurs;tier;vague;essai;resultat;duree_s;prevus;apparus;tues;invoques;groupes;max_simultanes;"
            +"degats_recus;degats_infliges;morts_bots;coups_bloques;boss_pv_depart;boss_pv_fin;boss_coups;boss_bloques;boss_degats;parades");
        status="Campagne "+profile.label()+(packs?" (horde "+weights+")":"")+" en cours";
        pause=20;
        if(task==null)task=Bukkit.getScheduler().runTaskTimer(plugin,this::tick,1,1);
        plugin.getLogger().info("Banc d'essai : "+total+" combats, profil "+profile.label()+", joueurs "+teams+", tiers "+tiers
            +", vagues "+waves+", "+reps+" essai(s). Résultats : "+csv.getName());
        sender.sendMessage(Component.text("Banc d'essai lancé : "+total+" combats. Tableau de bord : "+dashboard()
            +" • /lutins banc voir pour regarder.",GOLD));
    }
    private void stop(String why){
        if(fight!=null)record("interrompu");
        fight=null;
        queue.clear();
        clearArena();
        status="Arrêté ("+why+")";
        Bukkit.getServerTickManager().setTickRate(20f);
        restorePause();
        publish();
    }
    private void restorePause(){
        if(savedPause!=null)Bukkit.setPauseWhenEmptyTime(savedPause);
        savedPause=null;
    }
    void shutdown(){
        queue.clear();fight=null;
        clearArena();
        Bukkit.getServerTickManager().setTickRate(20f);
        restorePause();
        for(var id:List.copyOf(viewers.keySet()))if(Bukkit.getPlayer(id) instanceof Player p)leave(p);
        if(world!=null)world.removePluginChunkTickets(plugin);
        if(task!=null)task.cancel();
        HandlerList.unregisterAll(this);
        if(plugin.http!=null)try{plugin.http.removeContext("/banc");}catch(IllegalArgumentException ignored){}
    }

    // ---- World -------------------------------------------------------------------------------
    private void ensureWorld(){
        if(world!=null)return;
        world=Bukkit.getWorld(WORLD);
        if(world==null)world=new WorldCreator(WORLD).type(WorldType.FLAT).generateStructures(false).createWorld();
        world.setDifficulty(Difficulty.NORMAL);
        world.setGameRule(GameRules.ADVANCE_TIME,false);
        world.setGameRule(GameRules.ADVANCE_WEATHER,false);
        world.setGameRule(GameRules.SPAWN_MOBS,false);
        world.setGameRule(GameRules.SPAWN_MONSTERS,false);
        world.setGameRule(GameRules.KEEP_INVENTORY,true);
        world.setTime(6000);
        world.setStorm(false);
        // Arena chunks stay loaded and ticking without any player.
        for(int x=-CHUNKS;x<=CHUNKS;x++)for(int z=-CHUNKS;z<=CHUNKS;z++)world.addPluginChunkTicket(x,z,plugin);
        center=new Location(world,.5,world.getHighestBlockYAt(0,0)+1,.5);
    }
    private void clearArena(){
        if(world==null)return;
        for(var e:world.getEntities()){
            if(e instanceof Player)continue;
            if(bot(e) || elf(e) || e instanceof Projectile || e instanceof Item || e instanceof ExperienceOrb || plugin.role(e)!=null)e.remove();
        }
    }

    // ---- Fights ------------------------------------------------------------------------------
    private void tick(){
        if(fight==null){
            if(queue.isEmpty()){
                if(total>0 && results.size()>=total && !status.startsWith("Terminé")){
                    status="Terminé : "+results.size()+" combats";
                    Bukkit.getServerTickManager().setTickRate(20f);
                    restorePause();
                    plugin.getLogger().info("Banc d'essai terminé, résultats dans "+csv.getName());
                    for(var id:viewers.keySet())if(Bukkit.getPlayer(id) instanceof Player p)
                        p.sendMessage(Component.text("Banc d'essai terminé : "+results.size()+" combats.",GOLD));
                }
                refreshViews();
                return;
            }
            if(--pause>0){if(pause%10==0)refreshViews();return;}
            begin(queue.removeFirst());
            return;
        }
        fight.ticks++;
        bots();
        if(fight.ticks%20==0)second();
        if(fight==null)return;
        long alive=fight.bots.keySet().stream().filter(id->Bukkit.getEntity(id) instanceof LivingEntity l && l.isValid() && !l.isDead()).count();
        if(alive==0)end("défaite");
        else if(fight.pending.isEmpty() && fight.elves.isEmpty() && fight.spawned>0)end("victoire");
        else if(fight.second()>=plugin.getConfig().getInt("duree-max",90))end("temps écoulé");
        if(fight!=null && fight.ticks%10==0)refreshViews();
    }
    /** Places of the first wave of a tier on the bench: the given budget, else the game's with the old size factor. */
    private double start(int tier){
        return starts.length>=tier?starts[tier-1]:WaveBudget.legacyStart(tier,sizes.length>=tier?sizes[tier-1]:1);
    }
    private double step(int tier){
        return steps.length>=tier?steps[tier-1]:WaveBudget.legacyStep(tier,sizes.length>=tier?sizes[tier-1]:1);
    }
    private void begin(Scenario s){
        clearArena();
        var profile=chosen[0];
        double share=shares.length>=s.team()?shares[s.team()-1]:Horde.share(s.team());
        boolean bossWave=s.wave()==Progression.WAVES;
        double[] allStarts=new double[Progression.TIERS],allSteps=new double[Progression.TIERS];
        for(int t=1;t<=Progression.TIERS;t++){allStarts[t-1]=start(t);allSteps[t-1]=step(t);}
        double budget=WaveBudget.budget(allStarts,allSteps,s.tier(),s.wave(),bossWave)*share;
        fight=new Fight(s,0);
        var composition=WaveBudget.fill(budget,s.tier(),id->plugin.place(Lutins.Role.of(id)),fight.random::nextDouble);
        fight.planned=composition.size()+(bossWave?1:0);
        for(var id:composition)fight.pending.add(Lutins.Role.of(id));
        for(int i=0;i<s.team();i++)spawnBot(i,profile,s.tier());
        if(bossWave){
            var role=Lutins.Role.of(s.tier()==Progression.TIERS?"perenoel":"chef");
            var leader=spawnElf(role,ring());
            if(leader!=null){
                var f=Horde.boss(s.tier(),s.team());
                plugin.scaleBoss(leader,f[0],f[1],s.team());
                if(bossResistance>=0)set(leader,Attribute.KNOCKBACK_RESISTANCE,bossResistance);
                var resistance=leader.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
                fight.bossResistance=resistance==null?0:resistance.getValue();
                fight.boss=leader.getUniqueId();
                fight.bossStart=leader.getHealth();
            }
        }
        group();
        status="Combat "+(results.size()+1)+"/"+total;
        publish();
    }
    private Location ring(){return ring(Double.NaN);}
    /** A free spot 24 to 36 blocks from the centre, towards this angle (random when NaN). */
    private Location ring(double towards){
        for(int i=0;i<20;i++){
            double angle=Double.isNaN(towards)?fight.random.nextDouble()*2*Math.PI:towards+(fight.random.nextDouble()-.5)*.5;
            double distance=24+fight.random.nextDouble()*12;
            var at=center.clone().add(Math.cos(angle)*distance,0,Math.sin(angle)*distance);
            at.setY(world.getHighestBlockYAt(at)+1);
            if(at.getBlock().isPassable() && at.clone().add(0,1,0).getBlock().isPassable())return at;
        }
        return center.clone().add(30,0,0);
    }
    /** Next group: up to the cap, around one spot of the ring, like the waves of the game. */
    private void group(){
        // Game rules: the whole group around one spot. "Paquets": small packs from two or three
        // directions far apart, so that the players have to split instead of all hitting the same elf.
        var anchors=new ArrayList<Location>();
        if(packs){
            int n=Math.max(1,Math.min(3,(int)Math.ceil(fight.pending.size()/2.0)));
            double base=fight.random.nextDouble()*2*Math.PI;
            for(int i=0;i<n;i++)anchors.add(ring(base+i*2*Math.PI/n));
        }else anchors.add(ring());
        int called=0;
        while(!fight.pending.isEmpty() && (packs?Horde.fits(load(),Horde.weight(fight.pending.peek().id,weights),fight.cap):fight.elves.size()<fight.cap)){
            var role=fight.pending.poll();
            var spot=anchors.get(called%anchors.size()).clone().add(fight.random.nextInt(-3,4),0,fight.random.nextInt(-3,4));
            spot.setY(world.getHighestBlockYAt(spot)+1);
            if(spawnElf(role,spot)==null){fight.pending.addFirst(role);break;}
            called++;
        }
        if(called>0){fight.groups++;fight.lastGroup=fight.second();}
        fight.maxAlive=Math.max(fight.maxAlive,fight.elves.size());
    }
    private double load(){
        double load=0;
        for(var role:fight.elves.values())load+=packs?Horde.weight(role.id,weights):1;
        return load;
    }
    private Mob spawnElf(Lutins.Role role,Location at){
        double hp=fight.hpFactor,damage=fight.damageFactor;
        Mob mob=world.spawn(at,role.type,CreatureSpawnEvent.SpawnReason.CUSTOM,false,m->{
            plugin.dress(m,role,hp,damage);
            m.setRemoveWhenFarAway(false);
            m.getPersistentDataContainer().set(elfKey,PersistentDataType.BYTE,(byte)1);
            if(role==Lutins.Role.ASSASSIN)plugin.hideAssassin(m);
        });
        if(!mob.isValid())return null;
        plugin.track(mob,role);
        fight.elves.put(mob.getUniqueId(),role);
        fight.spawned++;
        fight.maxAlive=Math.max(fight.maxAlive,fight.elves.size());
        aim(mob);
        return mob;
    }
    private void aim(Mob mob){
        LivingEntity best=null;double distance=Double.MAX_VALUE;
        for(var id:fight.bots.keySet()){
            if(!(Bukkit.getEntity(id) instanceof LivingEntity b) || b.isDead())continue;
            double d=b.getLocation().distanceSquared(mob.getLocation());
            if(d<distance){distance=d;best=b;}
        }
        if(best!=null)mob.setTarget(best);
    }
    private void spawnBot(int index,Profile profile,int tier){
        int t=tier-1;
        var at=center.clone().add(2*index-(fight.scenario.team()-1),0,0);
        var mannequin=world.spawn(at,Mannequin.class,m->{
            m.getPersistentDataContainer().set(botKey,PersistentDataType.BYTE,(byte)1);
            m.setImmovable(false);
            m.setRemoveWhenFarAway(false);
            m.setDescription(Component.text("Profil "+profile.label(),GRAY));
            set(m,Attribute.MAX_HEALTH,20);m.setHealth(20);
            // Armour points and toughness of the profile; the pieces only show it, they add nothing.
            set(m,Attribute.ARMOR,profile.armor()[t]);
            set(m,Attribute.ARMOR_TOUGHNESS,profile.toughness()[t]);
            var eq=m.getEquipment();
            String metal=profile.armor()[t]<=7?"LEATHER":profile.armor()[t]<=11?"GOLDEN":profile.armor()[t]<=15?"IRON":"DIAMOND";
            int epf=profile.protection()[t];
            var slots=new EquipmentSlot[]{EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
            var names=new String[]{"HELMET","CHESTPLATE","LEGGINGS","BOOTS"};
            for(int i=0;i<4;i++){
                var piece=new ItemStack(Material.valueOf(metal+"_"+names[i]));
                piece.setData(io.papermc.paper.datacomponent.DataComponentTypes.ATTRIBUTE_MODIFIERS,
                    io.papermc.paper.datacomponent.item.ItemAttributeModifiers.itemAttributes().build());
                // Protection: 4 % per level, the profile total spread over the four pieces.
                int level=epf/4+(i<epf%4?1:0);
                if(level>0)piece.addUnsafeEnchantment(Enchantment.PROTECTION,level);
                eq.setItem(slots[i],piece);
            }
            eq.setItemInMainHand(new ItemStack(tier>=4?Material.DIAMOND_SWORD:tier>=2?Material.IRON_SWORD:Material.STONE_SWORD));
            eq.setItemInOffHand(new ItemStack(Material.SHIELD));
        });
        fight.bots.put(mannequin.getUniqueId(),new Bot(index,profile.potions()[t]));
        name(mannequin,fight.bots.get(mannequin.getUniqueId()));
    }
    private static void set(LivingEntity e,Attribute a,double value){
        var instance=e.getAttribute(a);
        if(instance!=null)instance.setBaseValue(value);
    }
    private void name(LivingEntity b,Bot s){
        b.customName(Component.text("Bot "+(s.index+1)+" ",AQUA).append(Component.text((int)Math.ceil(b.getHealth())+"/20",
            b.getHealth()>10?GREEN:b.getHealth()>5?YELLOW:RED)).append(Component.text(s.potions>0?" • "+s.potions+" potion(s)":"",GRAY)));
        b.setCustomNameVisible(true);
    }
    private static final Map<Lutins.Role,Integer> PRIORITY=Map.of(
        Lutins.Role.GLACE,9,Lutins.Role.ARTIFICIER,8,Lutins.Role.BONHOMME,6,Lutins.Role.ASSASSIN,9,Lutins.Role.COUREUR,5,
        Lutins.Role.TRAQUEUR,4,Lutins.Role.COLOSSE,3,Lutins.Role.DEMOLISSEUR,5,Lutins.Role.CHEF,2,Lutins.Role.PERENOEL,9);

    /** Scripted players, every tick: heal, retreat, choose a target, move, strike. */
    private void bots(){
        var profile=chosen[0];
        int t=fight.scenario.tier()-1;
        long now=fight.ticks;
        var living=new ArrayList<LivingEntity>();
        for(var id:fight.elves.keySet())if(Bukkit.getEntity(id) instanceof LivingEntity e && e.isValid() && !e.isDead())living.add(e);
        for(var entry:fight.bots.entrySet()){
            if(!(Bukkit.getEntity(entry.getKey()) instanceof LivingEntity b) || b.isDead() || !b.isValid())continue;
            Bot s=entry.getValue();
            double hp=b.getHealth();
            // Regeneration after 3 s without damage, within a budget; a healing potion below 8 health.
            if(now-s.lastHurt>=60 && s.healBudget>0 && hp<20){
                double heal=Math.min(Math.min(20-hp,s.healBudget),profile.heal()/20);
                b.setHealth(hp+heal);s.healBudget-=heal;hp+=heal;
            }
            if(hp<8 && s.potions>0 && now>=s.nextPotion){
                b.setHealth(Math.min(20,hp+6));hp=b.getHealth();
                s.potions--;s.nextPotion=now+120;s.nextAttack=Math.max(s.nextAttack,now+10);
                world.spawnParticle(Particle.HEART,b.getLocation().add(0,2,0),3,.3,.2,.3);
                name(b,s);
            }
            var at=b.getLocation();
            int close=0;LivingEntity nearest=null;double nearestDistance=Double.MAX_VALUE;
            for(var e:living){
                double d=e.getLocation().distance(at);
                if(d<2.8)close++;
                if(d<nearestDistance){nearestDistance=d;nearest=e;}
            }
            if(now%2==0 && (close>=3 || hp<8) && now>=s.retreatReady && fight.random.nextDouble()<.45*profile.skill()){
                s.retreatUntil=now+44;s.retreatReady=now+100;
            }
            boolean retreating=now<s.retreatUntil;
            // Target: ranged and dangerous elves first, nearby ones get a bonus. A hidden Assassin is not seen.
            LivingEntity target=null;double best=-Double.MAX_VALUE;
            for(var e:living){
                if(plugin.assassinHidden(e))continue;
                double d=e.getLocation().distance(at);
                double score=PRIORITY.getOrDefault(plugin.role(e),4)+(d<2.8?5:0)-d*.2;
                if(score>best){best=score;target=e;}
            }
            s.target=target==null?null:target.getUniqueId();
            boolean slowed=b.hasPotionEffect(PotionEffectType.SLOWNESS);
            double speed=(slowed?3.0:5.35)*profile.skill()/20;
            // Movement right after a hit is left to knockback.
            if(now-s.lastHurt>=8){
                org.bukkit.util.Vector dir=null;double pace=0;
                if(retreating && nearest!=null){dir=at.toVector().subtract(nearest.getLocation().toVector());pace=.82;}
                else if(target!=null && target.getLocation().distance(at)>2.65){dir=target.getLocation().toVector().subtract(at.toVector());pace=.83;}
                if(at.distance(center)>45){dir=center.toVector().subtract(at.toVector());pace=.9;}
                var velocity=b.getVelocity();
                if(dir!=null && dir.setY(0).lengthSquared()>.01){
                    dir.normalize().multiply(speed*pace);
                    b.setVelocity(new org.bukkit.util.Vector(dir.getX(),velocity.getY(),dir.getZ()));
                }else b.setVelocity(new org.bukkit.util.Vector(0,velocity.getY(),0));
            }
            if(target!=null){
                var look=target.getEyeLocation().toVector().subtract(b.getEyeLocation().toVector());
                b.setRotation((float)Math.toDegrees(Math.atan2(-look.getX(),look.getZ())),
                    (float)-Math.toDegrees(Math.atan2(look.getY(),Math.hypot(look.getX(),look.getZ()))));
            }
            if(target!=null && !retreating && now>=s.nextAttack && target.getLocation().distance(at)<=3 && b.hasLineOfSight(target)){
                s.nextAttack=now+profile.interval();
                b.swingMainHand();
                double chance=profile.accuracy()*(slowed?.9:1)*(close>2?.9:1);
                if(fight.random.nextDouble()<chance){
                    double damage=profile.weapon()[t]*(fight.random.nextDouble()<.12?1.5:1);
                    target.damage(damage,b);
                }
            }
        }
    }
    private void second(){
        fight.elves.keySet().removeIf(id->!(Bukkit.getEntity(id) instanceof LivingEntity e) || e.isDead() || !e.isValid());
        for(var id:fight.elves.keySet()){
            if(!(Bukkit.getEntity(id) instanceof Mob m))continue;
            var target=m.getTarget();
            if(target==null || target.isDead() || !target.isValid() || !bot(target))aim(m);
        }
        if(packs?Horde.reinforcePack(load(),fight.pending.size(),fight.cap,fight.second(),fight.lastGroup)
            :Horde.reinforce(fight.elves.size(),fight.pending.size(),fight.cap,fight.second(),fight.lastGroup))group();
        fight.maxAlive=Math.max(fight.maxAlive,fight.elves.size());
    }
    private void end(String outcome){
        record(outcome);
        fight=null;
        pause=40;
        publish();
    }
    private void record(String outcome){
        var f=fight;
        double bossEnd=0;
        if(f.boss!=null && Bukkit.getEntity(f.boss) instanceof LivingEntity l && !l.isDead())bossEnd=l.getHealth();
        var r=new Result(f.scenario,outcome,f.ticks/20.0,f.planned,f.spawned,f.killed,f.summoned,f.groups,f.maxAlive,
            f.damageTaken,f.damageDealt,f.deaths,f.blocked,f.bossStart,bossEnd,f.bossSwings,f.bossBlocked,f.bossDamage,f.parried);
        results.add(r);
        var s=r.scenario();
        writeCsv(String.join(";",chosen[0].id(),weights,num(f.bossResistance),parry?"oui":"non",num2(f.hpFactor),num2(f.damageFactor),num2(f.share),num2(f.size),""+f.cap,""+s.team(),""+s.tier(),""+s.wave(),""+s.rep(),outcome,num(r.seconds()),
            ""+r.planned(),""+r.spawned(),""+r.killed(),""+r.summoned(),""+r.groups(),""+r.maxAlive(),num(r.damageTaken()),
            num(r.damageDealt()),""+r.deaths(),""+r.blocked(),num(r.bossStart()),num(r.bossEnd()),""+r.bossSwings(),""+r.bossBlocked(),
            num(r.bossDamage()),""+r.parried()));
        plugin.getLogger().info("Banc "+s.label()+" : "+outcome+" en "+num(r.seconds())+" s, "+r.killed()+"/"+r.spawned()
            +" lutins tués, "+num(r.damageTaken())+" dégâts reçus, "+r.deaths()+" bot(s) mort(s)");
    }
    private static String num2(double v){return String.format(Locale.ROOT,"%.2f",v);}
    private static String num(double v){return String.format(Locale.ROOT,"%.1f",v);}
    private void writeCsv(String line){
        if(csv==null)return;
        try(var out=new OutputStreamWriter(new FileOutputStream(csv,true),StandardCharsets.UTF_8)){out.write(line+"\n");}
        catch(IOException e){plugin.getLogger().warning("Banc : écriture impossible de "+csv+" : "+e.getMessage());}
        try{csvBytes=java.nio.file.Files.readAllBytes(csv.toPath());}catch(IOException ignored){}
    }

    // ---- Events ------------------------------------------------------------------------------
    // The shield of the profile blocks a share of melee hits, projectiles and explosions, not magic or poison.
    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGH)
    public void shield(EntityDamageEvent e){
        if(fight==null || !bot(e.getEntity()))return;
        var cause=e.getCause();
        boolean blockable=cause==EntityDamageEvent.DamageCause.ENTITY_ATTACK || cause==EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK
            || cause==EntityDamageEvent.DamageCause.PROJECTILE || cause==EntityDamageEvent.DamageCause.ENTITY_EXPLOSION
            || cause==EntityDamageEvent.DamageCause.BLOCK_EXPLOSION;
        var s=fight.bots.get(e.getEntity().getUniqueId());
        if(!blockable || s==null)return;
        double chance=chosen[0].shield()*(fight.ticks<s.retreatUntil?.9:1);
        boolean fromBoss=fight.boss!=null && e instanceof EntityDamageByEntityEvent hit && fight.boss.equals(hit.getDamager().getUniqueId());
        if(fromBoss)fight.bossSwings++;
        if(fight.random.nextDouble()<chance){
            e.setCancelled(true);fight.blocked++;
            if(fromBoss)fight.bossBlocked++;
            world.playSound(e.getEntity().getLocation(),Sound.ITEM_SHIELD_BLOCK,.7f,1f);
        }
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.MONITOR)
    public void hurt(EntityDamageEvent e){
        if(fight==null || !(e.getEntity() instanceof LivingEntity b) || !bot(b))return;
        var s=fight.bots.get(b.getUniqueId());
        if(s==null)return;
        double taken=Math.min(b.getHealth(),e.getFinalDamage());
        fight.damageTaken+=taken;
        if(fight.boss!=null && e instanceof EntityDamageByEntityEvent hit && fight.boss.equals(hit.getDamager().getUniqueId()))fight.bossDamage+=taken;
        s.lastHurt=fight.ticks;
        Bukkit.getScheduler().runTask(plugin,()->{if(b.isValid() && !b.isDead())name(b,s);});
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGH)
    public void parry(EntityDamageByEntityEvent e){
        if(fight==null || !parry || !bot(e.getDamager()) || !elf(e.getEntity()))return;
        var role=fight.elves.get(e.getEntity().getUniqueId());
        double chance=role==null?0:role.boss()?.25:role==Lutins.Role.COLOSSE || role==Lutins.Role.DEMOLISSEUR?.15:0;
        if(chance>0 && fight.random.nextDouble()<chance){
            e.setCancelled(true);fight.parried++;
            world.playSound(e.getEntity().getLocation(),Sound.ITEM_SHIELD_BLOCK,.8f,.8f);
        }
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.MONITOR)
    public void dealt(EntityDamageByEntityEvent e){
        if(fight!=null && bot(e.getDamager()) && e.getEntity() instanceof LivingEntity l)
            fight.damageDealt+=Math.min(l.getHealth(),e.getFinalDamage());
    }
    @EventHandler public void died(EntityDeathEvent e){
        var entity=e.getEntity();
        if(bot(entity)){
            e.getDrops().clear();e.setDroppedExp(0);
            if(fight!=null && fight.bots.containsKey(entity.getUniqueId()))fight.deaths++;
        }else if(elf(entity)){
            e.getDrops().clear();e.setDroppedExp(0);
            if(fight!=null && fight.elves.remove(entity.getUniqueId())!=null)fight.killed++;
        }
    }
    @EventHandler public void quit(PlayerQuitEvent e){
        if(viewers.containsKey(e.getPlayer().getUniqueId()))leave(e.getPlayer());
    }

    // ---- Watching ----------------------------------------------------------------------------
    private void watch(Player p){
        ensureWorld();
        viewers.putIfAbsent(p.getUniqueId(),new Return(p.getLocation(),p.getGameMode(),p.getScoreboard()));
        p.setGameMode(GameMode.SPECTATOR);
        var eye=center.clone().add(0,16,-20);
        eye.setDirection(center.toVector().subtract(eye.toVector()));
        p.teleport(eye);
        var board=Bukkit.getScoreboardManager().getNewScoreboard();
        p.setScoreboard(board);
        p.showBossBar(bar);
        p.sendMessage(Component.text("Vue spectateur du banc d'essai. Tableau de bord : "+dashboard()+" • /lutins banc retour pour revenir.",GOLD));
        refreshViews();
    }
    private void leave(Player p){
        var back=viewers.remove(p.getUniqueId());
        p.hideBossBar(bar);
        if(back==null)return;
        p.setScoreboard(back.scoreboard());
        p.teleport(back.location());
        p.setGameMode(back.mode());
    }
    private void refreshViews(){
        long now=System.nanoTime();
        if(now-lastSnapshot>250_000_000L){lastSnapshot=now;publish();}
        if(viewers.isEmpty())return;
        var lines=new ArrayList<String>();
        lines.add(status);
        lines.add("Profil "+chosen[0].label()+" • "+results.size()+"/"+total);
        if(fight!=null){
            var s=fight.scenario;
            lines.add("T"+s.tier()+" V"+s.wave()+(s.wave()==6?" boss":"")+" • "+s.team()+" bot(s) • essai "+s.rep());
            lines.add("Temps "+fight.second()+" / "+plugin.getConfig().getInt("duree-max",90)+" s");
            lines.add("Lutins en vie "+fight.elves.size()+" (max "+fight.cap+")");
            lines.add("Renforts à venir "+fight.pending.size());
            lines.add("Tués "+fight.killed+" / "+fight.spawned+" apparus");
            lines.add("Dégâts reçus "+num(fight.damageTaken)+" • bloqués "+fight.blocked);
            for(var entry:fight.bots.entrySet()){
                var b=Bukkit.getEntity(entry.getKey()) instanceof LivingEntity l && !l.isDead()?l:null;
                lines.add("Bot "+(entry.getValue().index+1)+" : "+(b==null?"mort":(int)Math.ceil(b.getHealth())+" PV"));
            }
        }
        long wins=results.stream().filter(r->r.outcome().equals("victoire")).count();
        if(!results.isEmpty())lines.add("Victoires "+wins+"/"+results.size());
        for(var id:viewers.keySet()){
            if(!(Bukkit.getPlayer(id) instanceof Player p))continue;
            var board=p.getScoreboard();
            var old=board.getObjective("banc");
            if(old!=null)old.unregister();
            Objective o=board.registerNewObjective("banc",org.bukkit.scoreboard.Criteria.DUMMY,Component.text("Banc d'essai",GOLD));
            o.numberFormat(io.papermc.paper.scoreboard.numbers.NumberFormat.blank());
            o.setDisplaySlot(DisplaySlot.SIDEBAR);
            int score=lines.size();
            var used=new HashSet<String>();
            for(String line:lines){
                String text=line.length()>40?line.substring(0,40):line;
                while(!used.add(text))text+=" ";
                o.getScore(text).setScore(score--);
            }
        }
        float progress=total==0?0:Math.min(1,(results.size()+(fight==null?0:Math.min(1f,fight.second()/(float)plugin.getConfig().getInt("duree-max",90))))/(float)total);
        bar.progress(progress);
        bar.name(Component.text("Banc d'essai • "+(fight==null?status:fight.scenario.label())+" • "+results.size()+"/"+total));
    }

    // ---- Dashboard ---------------------------------------------------------------------------
    private void publish(){
        var data=new LinkedHashMap<String,Object>();
        data.put("status",status);
        data.put("profile",chosen[0].label()+(packs?" • horde "+weights:"")+(Arrays.equals(hpGrowth,GAME_GROWTH)?"":" • PV "+growthLabel(hpGrowth))+(Arrays.equals(damageGrowth,GAME_GROWTH)?"":" • dégâts "+growthLabel(damageGrowth))+(shares.length==0?"":" • part de horde "+growthLabel(shares))+(sizes.length==0?"":" • taille des vagues "+growthLabel(sizes))+(caps.length==0?"":" • plafond "+Arrays.toString(caps))+(parry?" • parade des tanks et du boss":"")+(bossResistance>=0?" • boss résistant au recul "+Math.round(bossResistance*100)+" %":""));
        data.put("speed",Bukkit.getServerTickManager().getTickRate()/20);
        data.put("done",results.size());
        data.put("total",total);
        data.put("csv",csv==null?null:csv.getName());
        double elapsed=(System.nanoTime()-campaignStart)/1e9;
        data.put("eta",results.isEmpty() || total==0?null:Math.round(elapsed/results.size()*(total-results.size())));
        data.put("duration",plugin.getConfig().getInt("duree-max",90));
        if(fight!=null){
            var f=new LinkedHashMap<String,Object>();
            var s=fight.scenario;
            f.put("label",s.label());f.put("team",s.team());f.put("tier",s.tier());f.put("wave",s.wave());f.put("rep",s.rep());
            f.put("seconds",fight.second());f.put("cap",fight.cap);f.put("planned",fight.planned);f.put("pending",fight.pending.size());
            f.put("alive",fight.elves.size());f.put("spawned",fight.spawned);f.put("killed",fight.killed);f.put("summoned",fight.summoned);
            f.put("groups",fight.groups);f.put("damageTaken",Math.round(fight.damageTaken*10)/10.0);f.put("blocked",fight.blocked);f.put("parried",fight.parried);
            var bots=new ArrayList<Map<String,Object>>();
            for(var entry:fight.bots.entrySet()){
                var b=Bukkit.getEntity(entry.getKey()) instanceof LivingEntity l && !l.isDead()?l:null;
                bots.add(Map.of("name","Bot "+(entry.getValue().index+1),"hp",b==null?0:Math.round(b.getHealth()*10)/10.0,
                    "potions",entry.getValue().potions));
            }
            f.put("bots",bots);
            var types=new TreeMap<String,Integer>();
            for(var role:fight.elves.values())types.merge(role.label,1,Integer::sum);
            f.put("elves",types);
            if(fight.boss!=null){
                var b=Bukkit.getEntity(fight.boss) instanceof LivingEntity l && !l.isDead()?l:null;
                f.put("boss",Map.of("hp",b==null?0:Math.round(b.getHealth()),"max",Math.round(fight.bossStart),
                    "swings",fight.bossSwings,"blocked",fight.bossBlocked,"damage",Math.round(fight.bossDamage*10)/10.0));
            }
            data.put("fight",f);
        }
        var table=new ArrayList<Map<String,Object>>();
        var keys=new TreeSet<String>();
        for(var r:results)keys.add(r.scenario().tier()+"|"+r.scenario().team()+"|"+(r.scenario().wave()==6?"boss":"vagues"));
        for(String k:keys){
            String[] p=k.split("\\|");
            int tier=Integer.parseInt(p[0]),team=Integer.parseInt(p[1]);boolean boss=p[2].equals("boss");
            var list=results.stream().filter(r->r.scenario().tier()==tier && r.scenario().team()==team
                && (r.scenario().wave()==6)==boss && !r.outcome().equals("interrompu")).toList();
            if(list.isEmpty())continue;
            var row=new LinkedHashMap<String,Object>();
            row.put("tier",tier);row.put("team",team);row.put("kind",boss?"Boss":"Vagues 1-5");row.put("n",list.size());
            row.put("win",Math.round(1000.0*list.stream().filter(r->r.outcome().equals("victoire")).count()/list.size())/10.0);
            row.put("timeout",list.stream().filter(r->r.outcome().equals("temps écoulé")).count());
            row.put("time",Math.round(list.stream().mapToDouble(Result::seconds).average().orElse(0)*10)/10.0);
            row.put("damage",Math.round(list.stream().mapToDouble(Result::damageTaken).average().orElse(0)*10)/10.0);
            row.put("deaths",Math.round(list.stream().mapToInt(Result::deaths).average().orElse(0)*100)/100.0);
            int column=team==1?0:team==2?1:team==4?2:-1;
            row.put("sim",column<0 || !chosen[0].id().equals("standard")?null:(boss?SIM_BOSS:SIM_WAVES)[tier-1][column]);
            table.add(row);
        }
        data.put("table",table);
        var last=new ArrayList<Map<String,Object>>();
        for(int i=results.size()-1;i>=0 && last.size()<15;i--){
            var r=results.get(i);
            var row=new LinkedHashMap<String,Object>();
            row.put("label",r.scenario().label());row.put("outcome",r.outcome());row.put("seconds",Math.round(r.seconds()*10)/10.0);
            row.put("killed",r.killed());row.put("spawned",r.spawned());row.put("groups",r.groups());
            row.put("damage",Math.round(r.damageTaken()*10)/10.0);row.put("deaths",r.deaths());
            last.add(row);
        }
        data.put("last",last);
        snapshot=new GsonBuilder().serializeNulls().create().toJson(data);
    }
    private byte[] page(){
        return """
<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><title>Banc d'essai • La Nuit des Lutins</title>
<meta name="viewport" content="width=device-width,initial-scale=1">
<style>
*{box-sizing:border-box}
body{margin:0;font:15px/1.45 system-ui,Segoe UI,sans-serif;background:#0f131a;color:#e8e6df}
header{padding:20px 24px 12px;display:flex;gap:16px;align-items:center;flex-wrap:wrap;border-bottom:1px solid #2c3544}
h1{font-size:22px;margin:0;color:#ffc14b;letter-spacing:.2px}nav{display:flex;gap:14px}nav a{color:#9fb3c8;text-decoration:none;padding-bottom:2px}nav a:hover{color:#e8e6df}nav a.on{color:#e8e6df;border-bottom:2px solid #ffc14b}h2{font-size:16px;margin:0 0 10px;color:#e8e6df;font-weight:600}
main{display:grid;grid-template-columns:minmax(320px,1fr) minmax(320px,1.4fr);gap:16px;padding:18px 22px 60px;max-width:1240px;margin:0 auto}
section{background:#1d2430;border:1px solid #2c3544;border-radius:14px;padding:18px 20px}
.full{grid-column:1/-1}.muted{color:#8e9aab}.bar{height:10px;background:#2c3544;border-radius:5px;overflow:hidden;margin:4px 0 10px}
.bar>div{height:100%;background:#62ee8a}.boss>div{background:#ff6564}.prog>div{background:#ffc14b}
table{border-collapse:collapse;width:100%;font-variant-numeric:tabular-nums}th,td{padding:5px 8px;border-bottom:1px solid #2c3544;text-align:right}
th:first-child,td:first-child{text-align:left}th{color:#9fb3c8;font-weight:600}
.v{color:#62ee8a}.d{color:#ff6564}.t{color:#ffc14b}.kv{display:grid;grid-template-columns:auto 1fr;gap:2px 14px}
.chip{display:inline-block;background:#2c3544;border-radius:10px;padding:1px 9px;margin:2px 4px 2px 0}
</style></head><body>
<header><h1>Banc d'essai</h1><nav><a class="on" href="/banc">Combat en direct</a><a href="/banc/rapport">Rapport</a><a href="/banc/prevision">Prévision et réglages</a><a href="/banc/stats">Stats par lutin</a></nav><span id="status"></span><span class="muted" id="meta"></span></header>
<main>
<section><h2>Combat en cours</h2><div id="fight" class="muted">Aucun combat.</div></section>
<section><h2>Progression de la campagne</h2><div id="progress"></div></section>
<section class="full"><h2>Résultats par tier et nombre de bots</h2>
<table><thead><tr><th>Tier</th><th>Bots</th><th>Vagues</th><th>Combats</th><th>Victoires</th><th>Simulation</th><th>Écart</th><th>Temps écoulé</th><th>Durée moy.</th><th>Dégâts reçus moy.</th><th>Bots morts moy.</th></tr></thead><tbody id="table"></tbody></table>
<p class="muted">Simulation : taux de victoire du rapport (groupes successifs, profil standard). Comparaison affichée seulement pour le profil standard et 1, 2 ou 4 bots.</p></section>
<section class="full"><h2>Derniers combats</h2><table><thead><tr><th>Scénario</th><th>Résultat</th><th>Durée</th><th>Tués</th><th>Groupes</th><th>Dégâts reçus</th><th>Bots morts</th></tr></thead><tbody id="last"></tbody></table>
<p class="muted">Résultats complets : <a style="color:#ffc14b" href="/banc.csv">banc.csv</a></p></section>
</main>
<script>
const esc=s=>String(s).replace(/[&<>]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;'}[c]));
const cls=o=>o==='victoire'?'v':o==='défaite'?'d':'t';
const fmt=s=>s==null?'—':s>=3600?Math.floor(s/3600)+' h '+Math.floor(s%3600/60)+' min':s>=60?Math.floor(s/60)+' min '+(s%60)+' s':s+' s';
async function refresh(){
  let d;try{d=await (await fetch('/banc.json',{cache:'no-store'})).json();}catch(e){document.getElementById('status').textContent='Serveur injoignable';return;}
  document.getElementById('status').textContent=d.status;
  document.getElementById('meta').textContent=d.profile?('Profil '+d.profile+' • vitesse ×'+d.speed+' • durée max '+d.duration+' s'):'';
  const pct=d.total?Math.round(100*d.done/d.total):0;
  document.getElementById('progress').innerHTML='<div class="kv"><span>Combats</span><b>'+d.done+' / '+d.total+'</b><span>Temps restant estimé</span><b>'+fmt(d.eta)+'</b><span>Fichier</span><span>'+esc(d.csv||'—')+'</span></div><div class="bar prog"><div style="width:'+pct+'%"></div></div>';
  const f=d.fight;
  if(f){
    let h='<div class="kv"><span>Scénario</span><b>'+esc(f.label)+'</b><span>Temps</span><b>'+f.seconds+' / '+d.duration+' s</b>'
      +'<span>Lutins en vie</span><b>'+f.alive+' (au plus '+f.cap+' en même temps)</b><span>Renforts à venir</span><b>'+f.pending+'</b>'
      +'<span>Tués</span><b>'+f.killed+' / '+f.spawned+' apparus'+(f.summoned?' dont '+f.summoned+' invoqués':'')+'</b>'
      +'<span>Groupes</span><b>'+f.groups+'</b><span>Dégâts reçus</span><b>'+f.damageTaken+' ('+f.blocked+' coups bloqués)</b>'+(f.parried?'<span>Parades des lutins</span><b>'+f.parried+'</b>':'')+'</div>';
    if(f.boss)h+='<div style="margin-top:8px">Boss '+f.boss.hp+' / '+f.boss.max+' PV • '+f.boss.swings+' coup(s) portés, '+f.boss.blocked+' bloqué(s), '+f.boss.damage+' dégâts</div><div class="bar boss"><div style="width:'+(f.boss.max?100*f.boss.hp/f.boss.max:0)+'%"></div></div>';
    for(const b of f.bots)h+='<div style="margin-top:6px">'+esc(b.name)+' : '+b.hp+' / 20 PV'+(b.potions?' • '+b.potions+' potion(s)':'')+'</div><div class="bar"><div style="width:'+5*b.hp+'%"></div></div>';
    h+='<div>'+Object.entries(f.elves).map(([k,v])=>'<span class="chip">'+esc(k)+' ×'+v+'</span>').join('')+'</div>';
    document.getElementById('fight').innerHTML=h;
  }else document.getElementById('fight').textContent='Aucun combat en cours.';
  document.getElementById('table').innerHTML=(d.table||[]).map(r=>{
    const gap=r.sim==null?'':(r.win-r.sim).toFixed(1);
    return '<tr><td>T'+r.tier+'</td><td>'+r.team+'</td><td>'+r.kind+'</td><td>'+r.n+'</td><td><b>'+r.win+' %</b></td><td>'+(r.sim==null?'—':r.sim+' %')
      +'</td><td class="'+(gap===''?'':Math.abs(gap)>20?'d':Math.abs(gap)>10?'t':'v')+'">'+(gap===''?'—':(gap>0?'+':'')+gap)+'</td><td>'+r.timeout+'</td><td>'+r.time+' s</td><td>'+r.damage+'</td><td>'+r.deaths+'</td></tr>';}).join('');
  document.getElementById('last').innerHTML=(d.last||[]).map(r=>'<tr><td>'+esc(r.label)+'</td><td class="'+cls(r.outcome)+'">'+esc(r.outcome)+'</td><td>'+r.seconds+' s</td><td>'+r.killed+' / '+r.spawned+'</td><td>'+r.groups+'</td><td>'+r.damage+'</td><td>'+r.deaths+'</td></tr>').join('');
}
refresh();setInterval(refresh,1000);
</script></body></html>
""".getBytes(StandardCharsets.UTF_8);
    }
}
