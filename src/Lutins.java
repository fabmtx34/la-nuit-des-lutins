package noel;

import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.*;
import com.destroystokyo.paper.entity.ai.Goal;
import com.destroystokyo.paper.entity.ai.GoalKey;
import com.destroystokyo.paper.entity.ai.GoalType;
import com.destroystokyo.paper.entity.ai.VanillaGoal;
import net.kyori.adventure.text.Component;
import static net.kyori.adventure.text.format.NamedTextColor.*;

public final class Lutins extends JavaPlugin implements Listener {
    enum Role {
        // Balancing of simulations/RAPPORT.md (21 December 2026): base health and damage at tier 1,
        // movement speed attribute and ticks between two attacks (20 ticks = 1 s). Health and damage
        // grow by 25 % per tier; speed and attack interval stay the same at every tier.
        COUREUR("Coureur","coureur","coureur",Zombie.class,Material.RED_WOOL,.79,12,.35,2,16),
        TRAQUEUR("Traqueur","traqueur","traqueur",Zombie.class,Material.LIME_WOOL,.93,24,.27,4.5,20),
        COLOSSE("Colosse","colosse","colosse",Zombie.class,Material.PURPLE_WOOL,1.11,48,.21,8,32),
        // Ranged elves are skeletons: their bow AI keeps its distance. The bow is replaced by gifts or potions.
        // Ice elf damage: an instant damage potion deals twice this value, ignoring armour.
        GLACE("Lutin de glace","glace","glace",Skeleton.class,Material.LIGHT_BLUE_WOOL,.93,18,.25,2,60),
        // Artificer damage: explosion of the gift, from 110 % at the centre to 55 % at 3 blocks.
        ARTIFICIER("Artificier","artificier","artificier",Skeleton.class,Material.YELLOW_WOOL,.85,18,.24,11,70),
        ASSASSIN("Assassin","voleur","voleur",Zombie.class,Material.BLACK_WOOL,.8,12,.37,8,27),
        DEMOLISSEUR("Démolisseur","demolisseur","demolisseur",Zombie.class,Material.ORANGE_WOOL,1.1,42,.22,7,28),
        // Vanilla snow golem look: the game cannot dress it without a client mod.
        BONHOMME("Bonhomme de neige","bonhomme",null,Snowman.class,Material.SNOW_BLOCK,1.3,30,.22,4,20),
        // Bosses: the Chef for tiers 1 to 4, the corrupted Santa for the final tier.
        // Their health and damage are then scaled to the number of players (Horde.boss).
        CHEF("Chef des lutins","chef","colosse",Zombie.class,Material.WITHER_SKELETON_SKULL,1.5,135,.25,11,30),
        PERENOEL("Père Noël corrompu","perenoel","perenoel",Zombie.class,Material.CAKE,1.6,300,.25,12,20);
        static final List<Role> REGULAR=List.of(COUREUR,TRAQUEUR,COLOSSE,GLACE,ARTIFICIER,ASSASSIN,DEMOLISSEUR,BONHOMME);
        final String label,id,model;
        final Class<? extends Mob> type;
        final Material icon;
        final double scale,hp,speed,damage;
        /** Ticks between two attacks or two throws. */
        final int attack;
        Role(String label,String id,String model,Class<? extends Mob> type,Material icon,double scale,double hp,double speed,double damage,int attack){
            this.label=label;this.id=id;this.model=model;this.type=type;this.icon=icon;
            this.scale=scale;this.hp=hp;this.speed=speed;this.damage=damage;this.attack=attack;
        }
        boolean boss(){return this==CHEF || this==PERENOEL;}
        static Role of(String id){
            for(var r:values())if(r.id.equals(id))return r;
            return null;
        }
    }
    // Base health and damage, editable in /lutins, before the tier multiplier.
    double baseHp(Role r){return getConfig().getDouble("lutins."+r.id+".pv",r.hp);}
    /** Ticks between two attacks: config.yml (lutins.<id>.cadence, in seconds) or the game value. */
    int attackTicks(Role r){return (int)Math.round(Math.clamp(getConfig().getDouble("lutins."+r.id+".cadence",r.attack/20.0),.2,10)*20);}
    /** Applies lutins.<id>.apparition (first tier) and .frequence (weight) to the wave draw. A bad value keeps the game's. */
    void applyProgression(){
        int n=Progression.TYPES.length;
        int[] from=new int[n],weight=new int[n];
        for(int i=0;i<n;i++){
            from[i]=getConfig().getInt("lutins."+Progression.TYPES[i]+".apparition",Progression.DEFAULT_FROM[i]);
            weight[i]=getConfig().getInt("lutins."+Progression.TYPES[i]+".frequence",Progression.DEFAULT_WEIGHT[i]);
        }
        try{Progression.configure(from,weight);}
        catch(IllegalArgumentException e){getLogger().warning("Apparition ou fréquence ignorées : "+e.getMessage());Progression.configure(null,null);}
    }
    double baseDamage(Role r){return getConfig().getDouble("lutins."+r.id+".degats",r.damage);}
    // ---- Balance settings of config.yml, section "reglages" (tab "Prévision et réglages" of the bench) ----
    // A missing or empty value keeps the game value. Lists are by tier (1 to 5) or by number of players (1, 2, 3, 4...).
    /** Place taken under the cap by an elf of this role (the game counts 1). Bosses always take 1. */
    double place(Role r){return r.boss()?1:Math.max(.05,getConfig().getDouble("lutins."+r.id+".place",1));}
    /** Health multiplier of a tier: 1 + growth × (tier − 1), growth +25 % by default. */
    double hpFactor(int tier){return 1+getConfig().getDouble("reglages.pv-par-tier",.25)*(tier-1);}
    /** Damage multiplier of a tier, by default the same as the health one at +25 %. */
    double damageFactor(int tier){
        var list=getConfig().getDoubleList("reglages.degats-par-tier");
        return list.size()>=tier?list.get(tier-1):1+.25*(tier-1);
    }
    /** Multiplier of the reference wave size of a tier (1 by default). */
    double sizeFactor(int tier){
        var list=getConfig().getDoubleList("reglages.taille-vagues");
        return list.size()>=tier?Math.max(.1,list.get(tier-1)):1;
    }
    /** Share of the reference wave size for this many players. Past the list, it grows in proportion. */
    double share(int players){
        var list=getConfig().getDoubleList("reglages.part-horde");
        int n=Math.max(1,players);
        if(list.isEmpty())return Horde.share(n);
        return n<=list.size()?list.get(n-1):list.getLast()*n/list.size();
    }
    /** Elves alive at the same time, counted in places. Past the list, it grows in proportion. */
    int cap(int players){
        var list=getConfig().getIntegerList("reglages.plafond");
        int n=Math.max(1,players);
        if(list.isEmpty())return Horde.cap(n);
        return n<=list.size()?list.get(n-1):(int)Math.round(list.getLast()*(double)n/list.size());
    }
    /** Places of the first wave of a tier (before the horde share): the file, else the old size factor. */
    double waveStart(int tier){
        var list=getConfig().getDoubleList("reglages.vagues-depart");
        return list.size()>=tier?Math.max(.05,list.get(tier-1)):WaveBudget.legacyStart(tier,sizeFactor(tier));
    }
    /** Places added by each following wave of a tier. */
    double waveStep(int tier){
        var list=getConfig().getDoubleList("reglages.vagues-montee");
        return list.size()>=tier?Math.max(0,list.get(tier-1)):WaveBudget.legacyStep(tier,sizeFactor(tier));
    }
    double[] waveStarts(){double[] a=new double[Progression.TIERS];for(int t=1;t<=a.length;t++)a[t-1]=waveStart(t);return a;}
    double[] waveSteps(){double[] a=new double[Progression.TIERS];for(int t=1;t<=a.length;t++)a[t-1]=waveStep(t);return a;}
    /** Places of the current wave for this many players, boss excluded. */
    double waveBudget(int players){
        return WaveBudget.budget(waveStarts(),waveSteps(),progression.tier(),progression.wave(),progression.boss())*share(players);
    }
    /** Elf types of the whole wave for this many players, boss excluded: the budget filled with what fits. */
    List<String> composeWave(int players){
        return WaveBudget.fill(waveBudget(players),progression.tier(),id->place(Role.of(id)),()->ThreadLocalRandom.current().nextDouble());
    }
    /** Places taken by the elves alive in the wave. */
    private double load(){
        double l=0;
        for(var id:members){var r=memberRole.get(id);l+=r==null?1:place(r);}
        return l;
    }
    /** Whether the next pending elf fits under the cap. */
    private boolean room(){return !pending.isEmpty() && Horde.fits(load(),place(pending.peek()),waveCap);}
    private static String decimal(double v){
        return new java.text.DecimalFormat("0.##",java.text.DecimalFormatSymbols.getInstance(Locale.FRANCE)).format(v);
    }
    private NamespacedKey key;
    private World world;
    private File file;
    private YamlConfiguration stats;
    private boolean dirty;
    HttpServer http;
    /** Automated test bench in a separate flat world (src/Banc.java). */
    Banc banc;
    private DecoJeu deco;
    /** Village event (src/Village*.java): null unless village.actif. The belongings outlive it while something is owed. */
    Village village;
    private VillageAffaires villageBelongings;
    private String url;
    private byte[] hash;
    private final UUID packId=UUID.fromString("33c37ca5-e132-4c64-b180-46108b795444");

    @Override public void onEnable(){
        saveDefaultConfig();
        hudWidth=new NamespacedKey(this,"hud_width");
        String name=getConfig().getString("monde","");
        world=name.isBlank()?Bukkit.getWorlds().getFirst():loadWorld(name);
        if(world==null) throw new IllegalStateException("Monde absent : "+name+" (ajouter monde-graine dans config.yml pour le créer)");
        key=new NamespacedKey(this,"role");
        file=new File(getDataFolder(),"statistiques-"+world.getUID()+".yml");
        stats=YamlConfiguration.loadConfiguration(file);
        progression=new Progression(stats.getInt("progression.vague"),stats.getInt("progression.record"));
        try {startPack();} catch(Exception e){throw new IllegalStateException("Vérifier adresse, port et url-pack",e);}
        // The bench dashboard is served from the start; its world is only created by a campaign.
        banc=new Banc(this);
        Bukkit.getPluginManager().registerEvents(this,this);
        // Décors de Noël posés par les administrateurs (/lutins blocs).
        deco=new DecoJeu(this,this::admin);
        Bukkit.getPluginManager().registerEvents(deco,this);
        waveKey=new NamespacedKey(this,"wave");
        damageKey=new NamespacedKey(this,"degats");
        giftKey=new NamespacedKey(this,"cadeau");
        iceHarmKey=new NamespacedKey(this,"fiole_degats");
        assassinHiddenKey=new NamespacedKey(this,"assassin_hidden");
        testArmorKey=new NamespacedKey(this,"test_armor");
        applyProgression();
        clock=new WaveClock(getConfig().getInt("groupe",3),getConfig().getInt("intervalle",120),
            getConfig().getInt("duree-max",90),getConfig().getBoolean("vagues-actives",true));
        clock.stopped=!clock.enabled && getConfig().getBoolean("vagues-arretees",false);
        Bukkit.getScheduler().runTask(this,()->world.getEntitiesByClass(Mob.class).forEach(this::checkLoaded));
        Bukkit.getScheduler().runTaskTimer(this,this::advance,20,20);
        Bukkit.getScheduler().runTaskTimer(this,this::behaviours,20,20);
        Bukkit.getScheduler().runTaskTimer(this,this::display,20,20);
        Bukkit.getScheduler().runTaskTimer(this,this::saveStats,100,100);
        startVillage();
        // Combat by held equipment and threat (src/Combat.java), off unless combat.actif.
        combat=new Combat(this);
        combat.start();
        getLogger().info("Lutins actifs sur "+world.getName()+" | Pack "+url+" | "+progression.label()
            +" | Record "+Progression.label(progression.record()));
    }
    // ---- Village event: everything the plugin lends to src/Village.java --------------------------------
    private void startVillage(){
        boolean on=getConfig().getBoolean("village.actif",false);
        if(!on && VillageDecor.pending(this))new VillageDecor(this,world,b->false,Lutins::fragile,this::admin,()->false).repair(null);
        if(!on && !new File(getDataFolder(),"village/affaires").isDirectory())return;
        villageBelongings=new VillageAffaires(this,p->village!=null && village.takesPart(p));
        if(!on && !villageBelongings.anyOwed()){villageBelongings=null;return;}
        Bukkit.getPluginManager().registerEvents(villageBelongings,this);
        Bukkit.getScheduler().runTaskTimer(this,villageBelongings::second,20,20);
        if(!on){getLogger().warning("Event du village désactivé, mais des affaires restent à rendre : elles le seront à la connexion des joueurs.");return;}
        village=new Village(this,world,villageBelongings,villageLights());
        Bukkit.getPluginManager().registerEvents(village,this);
        Bukkit.getScheduler().runTaskTimer(this,village::tick,1,1);
        clock.limit=village.waveLimit();
    }
    /** Which blocks are lights: the table of the pack. Balls also light their surroundings. */
    private VillageLumieres.Table villageLights(){
        var t=DecoTable.commune();
        return new VillageLumieres.Table(){
            @Override public String lit(String state){return t.allumer(state);}
            @Override public String unlit(String state){return t.eteindre(state);}
            @Override public boolean glows(String state){var e=t.lire(state);return e!=null && e.objet().boule();}
        };
    }
    /** Why the waves cannot start, or null. */
    String cannotStart(){
        if(!clock.enabled)return "Les vagues sont arrêtées ou en pause : relance-les avec /lutins.";
        return canSpawn()?null:"Il faut les apparitions actives et une difficulté non paisible.";
    }
    int tier(){return progression.tier();}
    /** Tier this player fights at: the one of the training, or the one of the waves. */
    int tier(Player p){return village!=null && village.trains(p)?village.training().tier():tier();}
    boolean waveRunning(){return clock.active();}
    void startFirstWave(){startWave(null);}
    /** Village event: every defender is down at the same time. False: the last elf fell too, the wave is won. */
    boolean allDown(){
        if(!clock.active() || members.isEmpty() && pending.isEmpty())return false;
        report("ratée, tous à terre avec "+members.size()+" survivant(s)");
        retreat();
        announce("Tout le monde est à terre : vague perdue. "+progression.label()+" recommence dans "+clock.rest+" s.");
        return true;
    }
    void stopWave(){
        if(clock.active())report("interrompue par la fin de l'event avec "+members.size()+" survivant(s)");
        retreat();
    }
    void restartProgression(){progression.select(0);saveProgression();}
    List<Mob> waveElves(){
        var elves=new ArrayList<Mob>();
        for(var id:members)if(Bukkit.getEntity(id) instanceof Mob m)elves.add(m);
        return elves;
    }
    void endPreview(Player p){clearPreview(previews.get(p.getUniqueId()));}
    boolean adminMenu(Inventory inventory){return inventory.getHolder() instanceof AdminMenu;}
    /** Monde des lutins : déjà chargé, sinon créé (ou rechargé depuis le disque) à partir de monde-graine. Fait avant tout le reste du démarrage. */
    private World loadWorld(String name){
        World found=Bukkit.getWorld(name);
        if(found!=null)return found;
        if(!getConfig().isSet("monde-graine"))return null;
        var creator=new WorldCreator(name).environment(World.Environment.NORMAL)
            .seed(getConfig().getLong("monde-graine")).generateStructures(getConfig().getBoolean("monde-structures",false));
        World created=creator.createWorld();
        if(created!=null)getLogger().info("Monde des lutins « "+name+" » chargé (graine "+getConfig().getLong("monde-graine")+").");
        return created;
    }
    /** Point d'arrivée dans le monde des lutins : « arrivee » de config.yml, sinon le point d'apparition du monde. */
    private Location arrival(){
        if(village!=null && village.arrival()!=null)return village.arrival();
        var c=getConfig().getConfigurationSection("arrivee");
        if(c==null||!c.isSet("x"))return world.getSpawnLocation();
        double y=c.isSet("y")?c.getDouble("y"):world.getHighestBlockYAt((int)Math.floor(c.getDouble("x")),(int)Math.floor(c.getDouble("z")))+1;
        return new Location(world,c.getDouble("x"),y,c.getDouble("z"),(float)c.getDouble("yaw",0),(float)c.getDouble("pitch",0));
    }
    private boolean canTravel(Player p){
        if(p.getWorld().getName().equals("attente")){p.sendMessage("Tu es en attente de validation : pas de voyage possible.");return false;}
        return true;
    }
    /** /lutins noel [joueur] et /lutins hub [joueur] : aller au monde des lutins ou revenir au monde d'accueil. */
    private void travel(CommandSender sender,String[] args,boolean toLutins){
        Player target;
        if(args.length>=2){
            if(sender instanceof Player p && !admin(p)){sender.sendMessage("Accès réservé aux administrateurs des lutins.");return;}
            target=Bukkit.getPlayerExact(args[1]);
            if(target==null){sender.sendMessage("Joueur introuvable : "+args[1]);return;}
        }else if(sender instanceof Player p)target=p;
        else{sender.sendMessage("Depuis la console : /lutins "+(toLutins?"noel":"hub")+" <joueur>");return;}
        if(!canTravel(target))return;
        var hub=Bukkit.getWorlds().getFirst();
        if(hub==world){sender.sendMessage("Le monde des lutins est aussi le monde d'accueil : rien à faire.");return;}
        target.teleportAsync(toLutins?arrival():hub.getSpawnLocation()).thenAccept(ok->{
            if(!ok)sender.sendMessage("Téléportation impossible pour "+target.getName()+".");
            else target.sendMessage(toLutins?"Bienvenue au monde de Noël.":"Retour au monde d'accueil.");
        });
    }
    private void startPack() throws Exception {
        byte[] zip;
        try(var in=Objects.requireNonNull(getResource("lutins.zip"))){zip=in.readAllBytes();}
        hash=MessageDigest.getInstance("SHA-1").digest(zip);
        url=getConfig().getString("url-pack","").trim();
        if(url.matches("https://github[.]com/fabmtx34/la-nuit-des-lutins/releases/download/v1[.][01][.]0/lutins[.]zip"))
            url="";
        if(!url.isEmpty()){
            if(!url.startsWith("https://") && !url.startsWith("http://")) throw new IOException("URL invalide");
            URI.create(url).toURL();
            return;
        }
        String ip=getConfig().getString("adresse","127.0.0.1").trim();
        int port=getConfig().getInt("port",8127);
        var bind=new InetSocketAddress(ip,port);
        if(bind.isUnresolved() || bind.getAddress().isAnyLocalAddress()) throw new IOException("Adresse locale précise requise");
        http=HttpServer.create(bind,8);
        http.createContext("/lutins.zip",x->{
            try(x){
                if(!x.getRequestURI().getPath().equals("/lutins.zip")){x.sendResponseHeaders(404,-1);return;}
                boolean head=x.getRequestMethod().equals("HEAD");
                if(!head && !x.getRequestMethod().equals("GET")){x.sendResponseHeaders(405,-1);return;}
                x.getResponseHeaders().set("Content-Type","application/zip");
                x.sendResponseHeaders(200,head?-1:zip.length);
                if(!head)x.getResponseBody().write(zip);
            }
        });
        http.start();
        url="http://"+ip+":"+port+"/lutins.zip";
    }
    @Override public void onDisable(){
        if(village!=null)village.shutdown();
        for(var session:List.copyOf(previews.values()))clearPreview(session);
        if(banc!=null)banc.shutdown();
        for(var p:Bukkit.getOnlinePlayers())if(p.getOpenInventory().getTopInventory().getHolder() instanceof AdminMenu)p.closeInventory();
        if(http!=null)http.stop(0);
        if(bossBar!=null)bossBar.removeAll();
        if(combat!=null)combat.stop();
        saveStats();
    }
    private void saveStats(){
        if(!dirty)return;
        try {stats.save(file);dirty=false;}catch(IOException e){getLogger().warning(e.toString());}
    }
    @EventHandler public void join(PlayerJoinEvent e){
        Player p=e.getPlayer();
        String from=url;
        byte[] deliveredHash=hash;
        if(remote(p)){
            String version=getConfig().getString("pack-public-version",getPluginMeta().getVersion());
            from="https://github.com/fabmtx34/la-nuit-des-lutins/releases/download/v"+version+"/lutins.zip";
            // Le pack publié peut différer du pack local en cours d'essai : il garde alors sa propre empreinte.
            String sha=getConfig().getString("pack-public-sha1","").trim();
            if(sha.matches("[0-9a-fA-F]{40}"))deliveredHash=HexFormat.of().parseHex(sha);
            if(version.equals("1.4.1"))
                deliveredHash=HexFormat.of().parseHex("09cf3b47faae8c9fded93f78ac6a0b2ed7abfa05");
        }
        p.addResourcePack(packId,from,deliveredHash,"Accepte le pack pour voir les lutins de Noël.",true);
    }
    private boolean remote(Player p){
        if(!url.startsWith("http://127.0.0.1:"))return false;
        var address=p.getAddress();
        return address==null || !(address.getAddress().isLoopbackAddress()
            || address.getAddress().getHostAddress().equals(Bukkit.getIp()));
    }
    @EventHandler public void status(PlayerResourcePackStatusEvent e){
        if(!packId.equals(e.getID()))return;
        if(e.getStatus()==PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED)ready.add(e.getPlayer().getUniqueId());
        getLogger().info("Pack "+e.getPlayer().getName()+" : "+e.getStatus());
    }
    Role role(Entity e){
        if(!(e instanceof Mob))return null;
        String id=e.getPersistentDataContainer().get(key,PersistentDataType.STRING);
        return id==null?null:Role.of(id);
    }
    private void change(Role r,String type){
        String path=r.id+"."+type;
        stats.set(path,stats.getInt(path)+1);
        dirty=true;
    }
    private final Set<UUID> ready=new HashSet<>();
    private NamespacedKey hudWidth;
    @EventHandler public void quit(PlayerQuitEvent e){
        ready.remove(e.getPlayer().getUniqueId());
        clearPreview(previews.get(e.getPlayer().getUniqueId()));
    }

    // Each line starts and ends at the action bar centre. Font ascent sets its Y.
    private Component shift(int n){
        StringBuilder text=new StringBuilder();
        for(int step=16;step>0;step/=2){
            while(Math.abs(n)>=step){
                int dx=Integer.signum(n)*step;
                text.append((char)(0xe100+dx));
                n-=dx;
            }
        }
        return Component.text(text.toString()).font(net.kyori.adventure.key.Key.key("noel:shift"));
    }
    private static String number(int n){return n>999999?"99999+":Integer.toString(n);}
    private static String row(String name,String alive,String dead){
        return String.format(Locale.ROOT,"%-11s%6s %5s",name,alive,dead);
    }
    private static String hudName(Role r){
        return switch(r){
            case GLACE -> "GLACE";
            case DEMOLISSEUR -> "DEMOLISSEUR";
            case BONHOMME -> "BONHOMME";
            case CHEF -> "CHEF";
            case PERENOEL -> "PERE NOEL";
            default -> r.label.toUpperCase(Locale.ROOT);
        };
    }
    /** Panel tints. Each one is listed in the text shader, which anchors only these colours. */
    private static int hudColor(Role r){
        return switch(r){
            case COUREUR,PERENOEL -> 0xff6564;
            case TRAQUEUR -> 0x62ee8a;
            case COLOSSE,CHEF -> 0xdd86fe;
            case GLACE -> 0x7fd3fe;
            case ARTIFICIER -> 0xfff25c;
            case ASSASSIN -> 0xc1bfd2;
            case DEMOLISSEUR -> 0xff9b3d;
            case BONHOMME -> 0xfff9e7;
        };
    }
    /** Elves of the current wave still alive, by type. */
    private int alive(Role r){
        int n=0;
        for(var id:members)if(memberRole.get(id)==r)n++;
        return n;
    }
    /**
     * Top-right panel: elves alive and killed in the current wave, by type. The types shown are those
     * of the current tier, the boss of a boss wave, and any type with elves in the wave.
     */
    private Component panel(boolean targets){
        var lines=new ArrayList<String>();
        var colors=new ArrayList<Integer>();
        lines.add(row("LUTIN","EN VIE","MORTS"));colors.add(0xfff9e7);
        int living=0,killed=0;
        for(var r:Role.values()){
            int alive=alive(r),dead=waveDead.getOrDefault(r,0);
            boolean expected=r.boss()?progression.boss() && r.id.equals(progression.bossType())
                :Progression.from(r.id)<=progression.tier();
            if(!expected && alive==0 && dead==0)continue;
            lines.add(row(hudName(r),number(alive),number(dead)));colors.add(hudColor(r));
            living+=alive;killed+=dead;
        }
        if(!pending.isEmpty()){lines.add(row("RENFORTS",number(pending.size()),""));colors.add(0xfff9e7);}
        lines.add(row("TOTAL",number(living),number(killed)));colors.add(0xfff9e7);
        boolean urgent=clock.enabled && !clock.active() && targets && clock.remaining()<=10;
        lines.add(clock.countdown(targets,false));colors.add(urgent?0xff6564:0xfff9e7);
        lines.add(String.format(Locale.ROOT,"%-17s%6s","T"+progression.tier()+" VAGUE "+progression.wave()+"/"+Progression.WAVES,
            progression.boss()?"BOSS":""));
        colors.add(progression.boss()?0xff6564:0xffc14b);
        // One font per line, 10 pixels apart: noel:h166 is the top line, noel:h36 the 14th.
        int x=426/2-100;
        var result=Component.text();
        result.append(shift(x));
        for(int i=0;i<lines.size();i++){
            if(i>0)result.append(shift(-92));
            result.append(Component.text(lines.get(i),net.kyori.adventure.text.format.TextColor.color(colors.get(i)))
                .shadowColor(net.kyori.adventure.text.format.ShadowColor.shadowColor(0xff181327))
                .font(net.kyori.adventure.key.Key.key("noel:h"+(166-10*i))));
        }
        return result.append(shift(-x-92)).build();
    }
    private void display(){
        if(village!=null && !village.showsPanel())return;
        Component panel=null;
        boolean targets=canSpawn() && world.getPlayers().stream().anyMatch(this::eligible);
        for(var p:world.getPlayers()){
            if(!ready.contains(p.getUniqueId()))continue;
            var data=p.getPersistentDataContainer();
            int w=data.getOrDefault(hudWidth,PersistentDataType.INTEGER,426);
            if(w==0)continue;
            if(panel==null)panel=panel(targets);
            p.sendActionBar(panel);
        }
    }
    private void configureHud(Player player,String[] args){
        var data=player.getPersistentDataContainer();
        boolean visible=data.getOrDefault(hudWidth,PersistentDataType.INTEGER,426)!=0;
        if(args.length==2){
            if(args[1].equalsIgnoreCase("on"))visible=true;
            else if(args[1].equalsIgnoreCase("off"))visible=false;
            else {player.sendMessage("/lutins hud [on|off]");return;}
        }else if(args.length==1)visible=!visible;
        else {player.sendMessage("/lutins hud [on|off]");return;}
        data.set(hudWidth,PersistentDataType.INTEGER,visible?426:0);
        if(!visible)player.sendActionBar(Component.empty());
        player.sendMessage(visible?"Tableau affiché.":"Tableau masqué.");
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command cmd,String label,String[] args){
        if(!cmd.getName().equalsIgnoreCase("lutins"))return null;
        var choices=new ArrayList<String>();
        if(args.length==1 && sender instanceof Player p){
            choices.add("help");choices.add("noel");choices.add("hub");
            if(admin(p)){choices.add("hud");choices.add("arrivee");choices.add("blocs");}
        }else if(args.length==2 && args[0].equalsIgnoreCase("hud") && sender instanceof Player p && admin(p)){
            choices.add("on");choices.add("off");
        }else if(args.length==2 && args[0].equalsIgnoreCase("blocs") && sender instanceof Player p && admin(p)){
            choices.addAll(deco.completer(args));
        }else if(village!=null && args.length>=2 && args.length<=3 && args[0].equalsIgnoreCase("village") && (!(sender instanceof Player p) || admin(p))){
            if(args.length==2)choices.addAll(Village.COMMANDS);else if(args[1].equalsIgnoreCase("point"))choices.addAll(Village.POINTS);
        }else if(args.length==2 && args[0].equalsIgnoreCase("banc")){
            choices.addAll(Banc.COMMANDS);
        }
        if(args.length>0)choices.removeIf(choice->!choice.startsWith(args[args.length-1].toLowerCase(Locale.ROOT)));
        return choices;
    }
    /** Relit config.yml. Les réglages d'équilibrage sont lus à chaque usage ; seul le rythme est copié en mémoire. */
    public void recharger(){
        reloadConfig();
        clock.rest=Math.clamp(getConfig().getInt("intervalle",120),15,900);
        clock.duration=Math.clamp(getConfig().getInt("duree-max",90),30,300);
        applyProgression();
        if(village!=null){village.reload();clock.limit=village.waveLimit();}
        combat.reload();
        getLogger().info("Réglages rechargés.");
    }
    /** Valeurs en vigueur (celles du fichier, sinon celles du jeu), pour la page d'administration du serveur. */
    public String reglagesJson(){
        var sb=new StringBuilder("{\"types\":{");
        boolean first=true;
        for(var r:Role.values()){
            if(!first)sb.append(',');first=false;
            sb.append('"').append(r.id).append("\":{\"nom\":\"").append(r.label.replace("\"","")).append("\",\"boss\":").append(r.boss())
              .append(",\"pv\":").append(baseHp(r)).append(",\"degats\":").append(baseDamage(r)).append(",\"place\":").append(place(r)).append(",\"cadence\":").append(attackTicks(r)/20.0).append(r.boss()?"":",\"apparition\":"+Progression.from(r.id)+",\"frequence\":"+Progression.WEIGHT[java.util.Arrays.asList(Progression.TYPES).indexOf(r.id)]).append('}');
        }
        sb.append("},\"pv-par-tier\":").append(getConfig().getDouble("reglages.pv-par-tier",.25));
        sb.append(",\"degats-par-tier\":[");
        for(int t=1;t<=5;t++)sb.append(t>1?",":"").append(damageFactor(t));
        sb.append("],\"vagues-depart\":[");
        for(int t=1;t<=5;t++)sb.append(t>1?",":"").append(waveStart(t));
        sb.append("],\"vagues-montee\":[");
        for(int t=1;t<=5;t++)sb.append(t>1?",":"").append(waveStep(t));
        sb.append("],\"part-horde\":[");
        for(int n=1;n<=4;n++)sb.append(n>1?",":"").append(share(n));
        sb.append("],\"plafond\":[");
        for(int n=1;n<=4;n++)sb.append(n>1?",":"").append(cap(n));
        sb.append("],\"intervalle\":").append(clock.rest).append(",\"duree-max\":").append(clock.duration).append('}');
        return sb.toString();
    }
    @Override public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args){
        // Raccourcis /noel et /hub : même effet que /lutins noel et /lutins hub.
        if(cmd.getName().equalsIgnoreCase("noel")||cmd.getName().equalsIgnoreCase("hub")){
            var full=new String[args.length+1];
            full[0]=cmd.getName().toLowerCase(Locale.ROOT);
            System.arraycopy(args,0,full,1,args.length);
            travel(sender,full,full[0].equals("noel"));
            return true;
        }
        if(args.length==0){openAdmin(sender);return true;}
        if(args.length==1 && (args[0].equalsIgnoreCase("help")||args[0].equalsIgnoreCase("aide"))){help(sender);return true;}
        if(args.length==1 && args[0].equalsIgnoreCase("recharger")){
            if(sender instanceof Player player && !admin(player)){sender.sendMessage("Accès réservé aux administrateurs des lutins.");return true;}
            recharger();
            sender.sendMessage("Réglages rechargés : "+clock.rest+" s de répit, "+clock.duration+" s de combat maximum.");
            return true;
        }
        if(args.length==1 && args[0].equalsIgnoreCase("reset-test")){
            if(sender instanceof Player player && admin(player))resetPreview(player);
            else sender.sendMessage("Accès réservé aux administrateurs des lutins.");
            return true;
        }
        if(args[0].equalsIgnoreCase("blocs")){deco.commande(sender,args);return true;}
        if(village!=null && args[0].equalsIgnoreCase("village")){
            if(sender instanceof Player player && !admin(player))sender.sendMessage("Accès réservé aux administrateurs des lutins.");
            else village.command(sender,Arrays.copyOfRange(args,1,args.length));
            return true;
        }
        if(args[0].equalsIgnoreCase("banc")){
            if(sender instanceof Player player && !admin(player)){sender.sendMessage("Accès réservé aux administrateurs des lutins.");return true;}
            if(banc==null)banc=new Banc(this);
            banc.command(sender,Arrays.copyOfRange(args,1,args.length));
            return true;
        }
        if(args[0].equalsIgnoreCase("noel")||args[0].equalsIgnoreCase("hub")){
            travel(sender,args,args[0].equalsIgnoreCase("noel"));
            return true;
        }
        if(args.length==1 && args[0].equalsIgnoreCase("arrivee")){
            if(!(sender instanceof Player player && admin(player))){sender.sendMessage("Accès réservé aux administrateurs des lutins, en jeu.");return true;}
            if(player.getWorld()!=world){sender.sendMessage("À faire depuis le monde des lutins ("+world.getName()+").");return true;}
            var l=player.getLocation();
            getConfig().set("arrivee.x",Math.floor(l.getX())+.5);getConfig().set("arrivee.y",l.getY());getConfig().set("arrivee.z",Math.floor(l.getZ())+.5);
            getConfig().set("arrivee.yaw",(double)l.getYaw());getConfig().set("arrivee.pitch",0.0);
            saveConfig();
            sender.sendMessage(String.format(Locale.ROOT,"Point d'arrivée enregistré : %.1f %.1f %.1f.",Math.floor(l.getX())+.5,l.getY(),Math.floor(l.getZ())+.5));
            return true;
        }
        if(args[0].equalsIgnoreCase("hud") && sender instanceof Player player){
            if(!admin(player)){sender.sendMessage("Accès réservé aux administrateurs des lutins.");return true;}
            configureHud(player,args);
            return true;
        }
        help(sender);
        return true;
    }
    /** Récapitulatif des commandes : chacun voit ce qu'il a le droit d'utiliser. */
    private void help(CommandSender sender){
        sender.sendMessage(Component.text("La Nuit des Lutins : commandes",GOLD));
        sender.sendMessage("/noel : aller au monde de Noël (vagues de lutins)");
        sender.sendMessage("/hub : revenir au monde d'accueil");
        if(sender instanceof Player p && !admin(p))return;
        if(sender instanceof Player)sender.sendMessage("/lutins : menu d'administration (vagues, répit, durée, aperçu des lutins)");
        sender.sendMessage("/lutins noel|hub <joueur> : envoyer un joueur dans l'un des deux mondes");
        if(sender instanceof Player){
            sender.sendMessage("/lutins arrivee : enregistrer ton emplacement comme point d'arrivée du monde de Noël");
            sender.sendMessage("/lutins hud [on|off] : afficher ou masquer le tableau des lutins pour toi");
        }
        sender.sendMessage("/lutins recharger : relire config.yml (sauf le choix du monde)");
        if(village!=null)sender.sendMessage("/lutins village [etat|lancer|arreter|point] : event du village");
        sender.sendMessage("PV et dégâts des lutins : page d'administration web");
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGH)
    public void filter(CreatureSpawnEvent e){
        if(e.getEntity().getWorld()==world && e.getEntity() instanceof Enemy && role(e.getEntity())==null)e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true)
    public void convert(EntityTransformEvent e){if(role(e.getEntity())!=null)e.setCancelled(true);}
    // Elves never burn in daylight. setShouldBurnInDay alone let the invisible Assassin arrive in flames.
    // Only the plain event is daylight; fire from a block or an entity comes through its subclasses.
    @EventHandler(ignoreCancelled=true)
    public void sunlight(EntityCombustEvent e){
        if(e.getClass()==EntityCombustEvent.class && role(e.getEntity())!=null)e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.MONITOR)
    public void death(EntityDeathEvent e){
        var r=role(e.getEntity());
        if(r==null)return;
        if(preview(e.getEntity()) || banc!=null && banc.elf(e.getEntity())){
            e.getDrops().clear();e.setDroppedExp(0);forget(e.getEntity());return;
        }
        change(r,"morts");
        endLife(e.getEntity().getUniqueId(),r,true);
        if(members.remove(e.getEntity().getUniqueId())){
            waveKilled++;waveDead.merge(r,1,Integer::sum);
            if(e.getEntity().getKiller() instanceof Player killer)playerStats.killed(killer.getUniqueId());
        }
        forget(e.getEntity());
        if(e.getEntity().getUniqueId().equals(boss)){
            clearBoss();
            announce(r.label+" est vaincu !");
        }
    }
    @EventHandler public void removed(EntityRemoveEvent e){
        var r=role(e.getEntity());
        var cause=e.getCause();
        if(r==null)return;
        if(preview(e.getEntity()) || banc!=null && banc.elf(e.getEntity())){forget(e.getEntity());return;}
        if(cause==EntityRemoveEvent.Cause.UNLOAD || cause==EntityRemoveEvent.Cause.DEATH)return;
        change(r,"disparus");
        endLife(e.getEntity().getUniqueId(),r,false);
        forget(e.getEntity());
        // A wave member that vanishes without dying is recorded with its cause.
        if(e.getEntity().getUniqueId().equals(boss))clearBoss();
        if(members.remove(e.getEntity().getUniqueId())){
            waveLost.merge(cause.name(),1,Integer::sum);
            getLogger().info("Vague "+waveName+" : lutin "+r.id+" retiré sans mourir ("+cause.name()+")");
        }
    }
    // Health bar shown above the head as the custom name, updated on damage and healing.
    void healthBar(LivingEntity e,Role r,double health){
        if(r==Role.ASSASSIN && assassinHidden(e))return;
        double max=e.getAttribute(Attribute.MAX_HEALTH).getValue(),ratio=Math.clamp(health/max,0,1);
        int filled=health<=0?0:Math.max(1,(int)Math.ceil(10*ratio));
        var color=ratio>.5?GREEN:ratio>.25?YELLOW:RED;
        // No colour of its own: white, or red for the player this elf is after (src/Combat.java).
        var name=Component.text(r.label+" ");
        e.customName((r.boss()?name.decorate(net.kyori.adventure.text.format.TextDecoration.BOLD):name)
            .append(Component.text("■".repeat(filled),color))
            .append(Component.text("■".repeat(10-filled),DARK_GRAY))
            .append(Component.text(" "+(int)Math.ceil(Math.max(0,health)),GRAY)));
        e.setCustomNameVisible(true);
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.MONITOR)
    public void damaged(EntityDamageEvent e){
        if(e.getEntity() instanceof LivingEntity l && role(l) instanceof Role r){
            healthBar(l,r,l.getHealth()-e.getFinalDamage());
            if(preview(l) && e instanceof EntityDamageByEntityEvent hit && hit.getDamager() instanceof Player p && e.getFinalDamage()>0)
                getLogger().info("Résistance test "+r.label+" : "+decimal(e.getFinalDamage())+" PV reçus de "+p.getName()+" | PV "+decimal(Math.max(0,l.getHealth()-e.getFinalDamage()))+"/"+decimal(l.getAttribute(Attribute.MAX_HEALTH).getValue()));
        }
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.MONITOR)
    public void healed(EntityRegainHealthEvent e){
        if(e.getEntity() instanceof LivingEntity l && role(l) instanceof Role r)
            Bukkit.getScheduler().runTask(this,()->{if(l.isValid())healthBar(l,r,l.getHealth());});
    }
    /** Role of an elf, or of the elf that shot a projectile. */
    private Role source(Entity e){
        if(e instanceof Projectile p && p.getShooter() instanceof Entity shooter)return role(shooter);
        return role(e);
    }
    private static String killer(Role r){
        if(r.boss())return "le "+r.label;
        if(r==Role.BONHOMME)return "un bonhomme de neige maléfique";
        String name=r.label.toLowerCase(Locale.ROOT);
        return name.startsWith("lutin")?"un "+name:"un lutin "+name;
    }
    // The health bar is part of the name: keep death messages readable.
    /** Damage measured during a real wave, for the recording of fights (combats/combats.csv). */
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void measureDamage(EntityDamageByEntityEvent e){
        if(!clock.active())return;
        double d=e.getFinalDamage();
        if(e.getEntity() instanceof Player pl && source(e.getDamager()) instanceof Role r){
            waveDamageTaken+=d;
            boolean blocked=pl.isBlocking()&&d<=0.05;
            roleStats.hit(r.id,e.getDamage(),d,blocked);
            playerStats.taken(pl.getUniqueId(),Math.min(d,pl.getHealth()+pl.getAbsorptionAmount()),blocked);
        }else if(members.contains(e.getEntity().getUniqueId())){
            Entity who=e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Entity sh?sh:e.getDamager();
            if(who instanceof Player hitter){
                double dealt=Math.min(d,e.getEntity() instanceof LivingEntity l?l.getHealth():d);
                waveDamageDealt+=dealt;
                playerStats.dealt(hitter.getUniqueId(),dealt);
                var role=memberRole.get(e.getEntity().getUniqueId());
                if(role!=null)roleStats.taken(role.id,dealt);
            }
        }
    }
    @EventHandler public void playerDeath(PlayerDeathEvent e){
        if(clock.active()){wavePlayerDeaths++;playerStats.died(e.getEntity().getUniqueId());}
        if(e.getEntity().getLastDamageCause() instanceof EntityDamageByEntityEvent d && source(d.getDamager()) instanceof Role r)
            e.deathMessage(Component.text(e.getEntity().getName()+" a été tué par "+killer(r),RED));
    }
    // Elves never hurt each other: gifts, potions and snowballs only hit players and their allies.
    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGH)
    public void friendly(EntityDamageByEntityEvent e){
        if(role(e.getEntity())!=null && source(e.getDamager())!=null)e.setCancelled(true);
        Entity attacker=e.getDamager();
        if(attacker instanceof Projectile projectile && projectile.getShooter() instanceof Entity shooter)attacker=shooter;
        if(preview(attacker)){
            var session=previewOwner(attacker);
            if(session==null || !session.active.contains(attacker.getUniqueId()) || !session.owner.equals(e.getEntity().getUniqueId()))e.setCancelled(true);
        }
    }
    @EventHandler(ignoreCancelled=true)
    public void splash(PotionSplashEvent e){
        if(source(e.getEntity())==null)return;
        PreviewSession session=e.getEntity().getShooter() instanceof Entity shooter && preview(shooter)?previewOwner(shooter):null;
        for(var t:e.getAffectedEntities())if(role(t)!=null || (session!=null && !session.owner.equals(t.getUniqueId())))e.setIntensity(t,0);
    }
    // The snow golem does not melt in rain or in warm biomes.
    @EventHandler(ignoreCancelled=true,priority=EventPriority.LOW)
    public void melt(EntityDamageEvent e){
        if(role(e.getEntity())==Role.BONHOMME && (e.getCause()==EntityDamageEvent.DamageCause.MELTING
            || e.getCause()==EntityDamageEvent.DamageCause.DROWNING))e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true)
    public void target(EntityTargetLivingEntityEvent e){
        var r=role(e.getEntity());
        if(preview(e.getEntity()) && e.getTarget()!=null){
            var session=previewOwner(e.getEntity());
            if(session==null || !session.active.contains(e.getEntity().getUniqueId()) || !session.owner.equals(e.getTarget().getUniqueId()))e.setCancelled(true);
            return;
        }
        if(r==Role.BONHOMME && e.getTarget()!=null && !(e.getTarget() instanceof Player) && !fighter(e.getTarget()))e.setCancelled(true);
    }

    private void attribute(LivingEntity e,Attribute a,double value){
        var instance=e.getAttribute(a);
        if(instance!=null)instance.setBaseValue(value);
    }
    /**
     * Full health of an elf, within the maximum of the server (spigot.yml, 1024 by default): asking for more
     * is refused with an exception, which used to stop the wave. The base keeps the wanted value, so that
     * {@link #scaleBoss} still reduces a boss from its real total.
     */
    private static void healthUpTo(LivingEntity e,double hp){
        var max=e.getAttribute(Attribute.MAX_HEALTH);
        if(max!=null)max.setBaseValue(hp);
        e.setHealth(max==null?hp:Math.min(hp,max.getValue()));
    }
    private ItemStack prop(Material type,String model){
        var stack=new ItemStack(type);
        var meta=stack.getItemMeta();
        meta.setItemModel(NamespacedKey.minecraft(model));
        stack.setItemMeta(meta);
        return stack;
    }
    private ItemStack weapon(Material material,String fallback,String model){
        var stack=prop(material,fallback);
        var meta=stack.getItemMeta();
        var data=meta.getCustomModelDataComponent();
        data.setStrings(List.of("noel:"+model));
        meta.setCustomModelDataComponent(data);
        stack.setItemMeta(meta);
        return stack;
    }
    private ItemStack assassinDagger(){
        var dagger=weapon(Material.STICK,"iron_sword","assassin_dagger");
        dagger.setData(io.papermc.paper.datacomponent.DataComponentTypes.SWING_ANIMATION,
            io.papermc.paper.datacomponent.item.SwingAnimation.swingAnimation()
                .type(io.papermc.paper.datacomponent.item.SwingAnimation.Animation.STAB).duration(8));
        return dagger;
    }
    private void dress(Mob m,Role r){dress(m,r,hpFactor(progression.tier()),damageFactor(progression.tier()));}
    /** Dresses an elf with the health and damage of a tier multiplier. */
    void dress(Mob m,Role r,double factor){dress(m,r,factor,factor);}
    /** Dresses an elf with separate health and damage multipliers (test bench). */
    void dress(Mob m,Role r,double hpFactor,double damageFactor){
        m.getPersistentDataContainer().set(key,PersistentDataType.STRING,r.id);
        m.setCanPickupItems(false);m.setRemoveWhenFarAway(true);
        if(m instanceof Zombie z){z.setAdult();z.setShouldBurnInDay(false);}
        if(m instanceof AbstractSkeleton sk)sk.setShouldBurnInDay(false);
        if(m instanceof Snowman snow)snow.setDerp(false);
        double hp=Math.max(1,baseHp(r)*hpFactor),damage=Math.max(0,baseDamage(r)*damageFactor);
        attribute(m,Attribute.SCALE,r.scale);
        healthUpTo(m,hp);
        healthBar(m,r,m.getHealth());
        attribute(m,Attribute.MOVEMENT_SPEED,r.speed);
        attribute(m,Attribute.ATTACK_DAMAGE,damage);
        attribute(m,Attribute.FOLLOW_RANGE,48);
        // Damage of thrown gifts, potions and snowballs.
        m.getPersistentDataContainer().set(damageKey,PersistentDataType.DOUBLE,damage);
        if(r==Role.ASSASSIN)m.setSilent(true);
        if(r==Role.COLOSSE || r==Role.DEMOLISSEUR){
            attribute(m,Attribute.ATTACK_KNOCKBACK,2);
            // Tanks recoil three quarters of a normal elf (resistance 0.25); the boss half (0.5).
            attribute(m,Attribute.KNOCKBACK_RESISTANCE,.25);
        }
        if(r.boss()){
            attribute(m,Attribute.ATTACK_KNOCKBACK,3);
            // Half the recoil of a normal elf: still visible when hit (0.8 hid it, 0 let the bench bots
            // push the boss back at every sword hit, so that it almost never struck).
            attribute(m,Attribute.KNOCKBACK_RESISTANCE,.5);
            m.setGlowing(true);
        }
        equipCostume(m,r);
    }
    private void equipCostume(Mob m,Role r){
        if(r.model==null){
            if(r==Role.BONHOMME){
                var eq=m.getEquipment();
                var ball=weapon(Material.SNOWBALL,"snowball","frost_ball");
                eq.setItemInMainHand(ball);eq.setItemInOffHand(ball.clone());
                eq.setItemInMainHandDropChance(0f);eq.setItemInOffHandDropChance(0f);
            }
            return;
        }
        var model=NamespacedKey.fromString("noel:"+r.model);
        var eq=m.getEquipment();eq.clear();
        for(var slot:new EquipmentSlot[]{EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET}){
            var stack=new ItemStack(Material.PAPER);
            var meta=stack.getItemMeta();
            if(slot==EquipmentSlot.HEAD)meta.setItemModel(model);
            else {
                var part=meta.getEquippable();
                part.setSlot(slot);part.setModel(model);part.setSwappable(false);part.setDamageOnHurt(false);
                meta.setEquippable(part);
            }
            stack.setItemMeta(meta);eq.setItem(slot,stack);eq.setDropChance(slot,0f);
        }
        // The skeleton AI needs a bow: it is drawn as a gift or a potion. The demolisher's axe is a stick
        // drawn as an axe, so it does not add the axe damage.
        ItemStack hand=switch(r){
            case COUREUR -> weapon(Material.STICK,"iron_sword","candy_cane");
            case TRAQUEUR -> weapon(Material.STICK,"iron_sword","serrated_sword");
            case COLOSSE -> weapon(Material.STICK,"iron_sword","christmas_hammer");
            case ARTIFICIER -> weapon(Material.STICK,"red_shulker_box","christmas_gift");
            case GLACE -> weapon(Material.STICK,"splash_potion","ice_staff");
            case DEMOLISSEUR -> weapon(Material.STICK,"iron_sword","demolition_mace");
            case ASSASSIN -> assassinDagger();
            case CHEF -> weapon(Material.STICK,"iron_sword","chief_axe");
            case PERENOEL -> weapon(Material.STICK,"iron_sword","santa_sceptre");
            default -> null;
        };
        if(hand!=null){
            eq.setItemInMainHand(hand);eq.setItemInMainHandDropChance(0f);
            if(r==Role.ASSASSIN || r==Role.COUREUR){eq.setItemInOffHand(hand.clone());eq.setItemInOffHandDropChance(0f);}
        }
    }
    boolean assassinHidden(Entity assassin){
        return assassin.getPersistentDataContainer().has(assassinHiddenKey,PersistentDataType.BYTE);
    }

    void hideAssassin(Mob assassin){
        assassin.getPersistentDataContainer().set(assassinHiddenKey,PersistentDataType.BYTE,(byte)1);
        assassin.getEquipment().clear();
        assassin.customName(null);
        assassin.setCustomNameVisible(false);
        assassin.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY,-1,0,false,false,false));
        assassin.setInvisible(true);
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void assassinAttack(EntityDamageByEntityEvent event){
        if(!(event.getDamager() instanceof Mob assassin) || role(assassin)!=Role.ASSASSIN
            || !assassinHidden(assassin) || !(event.getEntity() instanceof LivingEntity))return;
        assassin.getPersistentDataContainer().remove(assassinHiddenKey);
        assassin.removePotionEffect(PotionEffectType.INVISIBILITY);
        assassin.setInvisible(false);
        equipCostume(assassin,Role.ASSASSIN);
        healthBar(assassin,Role.ASSASSIN,assassin.getHealth());
        if(preview(assassin) && event.getEntity() instanceof Player p){
            p.sendMessage(Component.text("L'Assassin vient de frapper : il est visible !",RED));
            getLogger().info("Test Assassin : révélé à sa première attaque sur "+p.getName());
        }
    }

    private boolean spawn(Location pos,Role r,Player target,boolean auto){
        Mob z=world.spawn(pos,r.type,CreatureSpawnEvent.SpawnReason.CUSTOM,false,m->{
            dress(m,r);
            // Wave elves must not despawn when the player dies or moves away:
            // that ended waves silently. The max combat time recalls them instead.
            m.setRemoveWhenFarAway(!auto);
            m.getPersistentDataContainer().set(waveKey,PersistentDataType.STRING,auto?"auto":"manual");
            if(r==Role.ASSASSIN)hideAssassin(m);
        });
        if(!z.isValid())return false;
        if(auto){
            members.add(z.getUniqueId());memberRole.put(z.getUniqueId(),r);
            roleStats.spawn(r.id,z.getAttribute(Attribute.MAX_HEALTH).getValue());bornAt.put(z.getUniqueId(),System.currentTimeMillis());
        }
        if(auto && r.boss())boss=z.getUniqueId();
        track(z,r);
        if(getConfig().getBoolean("debug-equipement",false)){
            var id=z.getUniqueId();
            for(int delay:new int[]{20,100,300}){
                Bukkit.getScheduler().runTaskLater(this,()->{
                    var e=Bukkit.getEntity(id);
                    if(!(e instanceof Mob mob)){getLogger().info("Équipement "+r.id+" +"+delay/20+" s : lutin disparu");return;}
                    var hand=mob.getEquipment().getItemInMainHand();
                    var meta=hand.hasItemMeta()?hand.getItemMeta():null;
                    getLogger().info("Équipement "+r.id+" +"+delay/20+" s : main="+hand.getType()+", modèle="+(meta!=null&&meta.hasItemModel()?meta.getItemModel():"aucun")
                        +", données="+(meta!=null?meta.getCustomModelDataComponent().getStrings():"aucune")+", tête="+mob.getEquipment().getHelmet().getType()
                        +", monde="+mob.getWorld().getName()+", cible="+(mob.getTarget()==null?"aucune":mob.getTarget().getName()));
                },delay);
            }
        }
        change(r,"apparus");
        if(target!=null)z.setTarget(target);
        return true;
    }

    // ---- Special behaviours ------------------------------------------------------------------
    private NamespacedKey damageKey,giftKey,iceHarmKey,assassinHiddenKey,testArmorKey;
    /** Loaded elves with a periodic behaviour: demolisher, snowman, corrupted Santa. */
    private final Map<UUID,Role> specials=new HashMap<>();
    private final Map<UUID,Long> lastThrow=new HashMap<>();
    private int ticks;
    // Replace the zombie's melee goal so both daggers have their own alternating attack animation.
    // The native attack API retains armor, damage events, configured attack damage and invulnerability ticks.
    private final class ArmedMeleeGoal implements Goal<Zombie> {
        private final Zombie assassin;
        private final GoalKey<Zombie> key;
        private final Role role;
        private boolean mainHand=true;
        private long nextAttack,nextPath;

        ArmedMeleeGoal(Zombie assassin,Role role){
            this.role=role;
            this.assassin=assassin;
            key=GoalKey.of(Zombie.class,new NamespacedKey(Lutins.this,"armed_melee"));
        }
        @Override public GoalKey<Zombie> getKey(){return key;}
        @Override public EnumSet<GoalType> getTypes(){return EnumSet.of(GoalType.MOVE,GoalType.LOOK);}
        @Override public boolean shouldActivate(){
            var target=assassin.getTarget();
            return assassin.isAware() && target!=null && target.isValid() && !target.isDead()
                && target.getWorld()==assassin.getWorld()
                && (!(target instanceof Player p)||p.getGameMode()==GameMode.SURVIVAL||p.getGameMode()==GameMode.ADVENTURE);
        }
        @Override public boolean shouldStayActive(){return shouldActivate();}
        @Override public void start(){assassin.setAggressive(role!=Role.ASSASSIN);nextPath=0;}
        @Override public void stop(){assassin.getPathfinder().stopPathfinding();assassin.setAggressive(false);}
        @Override public void tick(){
            if(!shouldActivate())return;
            LivingEntity target=assassin.getTarget();
            long now=assassin.getWorld().getGameTime();
            assassin.lookAt(target,30,30);
            boolean withinReach=assassin.getBoundingBox().clone().expand(.9,.2,.9).overlaps(target.getBoundingBox())
                && assassin.hasLineOfSight(target);
            if(!withinReach){
                if(now>=nextPath){assassin.getPathfinder().moveTo(target,1);nextPath=now+6;}
                return;
            }
            assassin.getPathfinder().stopPathfinding();
            if(now<nextAttack)return;
            nextAttack=now+attackTicks(role);
            // DoHurtTarget does not swing the main hand itself; animate the selected hand explicitly.
            boolean right=mainHand;
            assassin.attack(target);
            if(right)assassin.swingMainHand();else assassin.swingOffHand();
            if(role==Role.ASSASSIN || role==Role.COUREUR)mainHand=!mainHand;
            if(role==Role.CHEF)cleave(assassin,target);
            if(role==Role.ASSASSIN && preview(assassin))getLogger().info("Test Assassin : attaque "+(right?"droite":"gauche"));
        }
    }

    private void cleave(Mob attacker,LivingEntity primary){
        double damage=attacker.getPersistentDataContainer().getOrDefault(damageKey,PersistentDataType.DOUBLE,4.0)*.5;
        for(var victim:attacker.getLocation().getNearbyLivingEntities(3)){
            if(victim.equals(primary) || !fighter(victim) || !attacker.hasLineOfSight(victim))continue;
            victim.damage(damage,attacker);
        }
        attacker.getWorld().spawnParticle(Particle.SWEEP_ATTACK,attacker.getLocation().add(0,1.3,0),1);
    }
    private void installWeaponGoal(Entity entity,Role role){
        // Every melee elf uses this goal, so its attack interval is the one of its role.
        if(role==null || role==Role.GLACE || role==Role.ARTIFICIER || role==Role.BONHOMME)return;
        if(!(entity instanceof Zombie assassin))return;
        var goals=Bukkit.getMobGoals();
        var goal=new ArmedMeleeGoal(assassin,role);
        if(goals.hasGoal(assassin,goal.getKey()))return;
        goals.removeGoal(assassin,VanillaGoal.ZOMBIE_ATTACK);
        goals.addGoal(assassin,2,goal);
    }

    /** Ranged fighters use normal pathfinding and keep space from their target while throwing. */
    private final class RangedCombatGoal implements Goal<Mob> {
        private final Mob mob;
        private final Role role;
        private final GoalKey<Mob> key;
        private long nextPath,nextShot;
        RangedCombatGoal(Mob mob,Role role){
            this.mob=mob;this.role=role;
            key=GoalKey.of(Mob.class,new NamespacedKey(Lutins.this,"ranged_combat"));
        }
        @Override public GoalKey<Mob> getKey(){return key;}
        @Override public EnumSet<GoalType> getTypes(){return EnumSet.of(GoalType.MOVE,GoalType.LOOK);}
        @Override public boolean shouldActivate(){
            var target=mob.getTarget();
            return mob.isAware() && target!=null && target.isValid() && !target.isDead()
                && target.getWorld()==mob.getWorld() && fighter(target);
        }
        @Override public boolean shouldStayActive(){return shouldActivate();}
        @Override public void start(){nextPath=0;nextShot=mob.getWorld().getGameTime()+20;}
        @Override public void stop(){mob.getPathfinder().stopPathfinding();}
        @Override public void tick(){
            if(!shouldActivate())return;
            LivingEntity target=mob.getTarget();
            long now=mob.getWorld().getGameTime();
            double distance=mob.getLocation().distance(target.getLocation());
            double min=role==Role.ARTIFICIER?7:5, max=role==Role.ARTIFICIER?11:9;
            boolean visible=mob.hasLineOfSight(target);
            mob.lookAt(target,30,30);
            if(now>=nextPath){
                nextPath=now+10;
                if(distance<min){
                    if(!retreatFrom(mob,target,role==Role.ARTIFICIER?.72:.82))
                        mob.getPathfinder().stopPathfinding();
                }else if(distance>max || !visible){
                    mob.getPathfinder().moveTo(target,.9);
                }else{
                    mob.getPathfinder().stopPathfinding();
                }
            }
            if(visible && distance<=15 && now>=nextShot){
                nextShot=now+attackTicks(role);
                throwRanged(mob,target,role);
            }
        }
    }

    private boolean retreatFrom(Mob mob,LivingEntity target,double speed){
        var origin=mob.getLocation();
        var away=origin.toVector().subtract(target.getLocation().toVector()).setY(0);
        if(away.lengthSquared()<.01)away=origin.getDirection().setY(0).multiply(-1);
        if(away.lengthSquared()<.01)away.setX(1);
        away.normalize();
        for(double angle:new double[]{0,Math.PI/4,-Math.PI/4,Math.PI/2,-Math.PI/2}){
            var candidate=ground(origin.clone().add(away.clone().rotateAroundY(angle).multiply(5)));
            if(candidate==null || !mob.getWorld().isChunkLoaded(candidate.getBlockX()>>4,candidate.getBlockZ()>>4)
                || !mob.getWorld().getWorldBorder().isInside(candidate) || Math.abs(candidate.getY()-origin.getY())>2
                || candidate.distanceSquared(target.getLocation())<=origin.distanceSquared(target.getLocation()))continue;
            if(mob.getPathfinder().moveTo(candidate,speed))return true;
        }
        return false;
    }

    private void installRangedGoal(Entity entity,Role role){
        if(role!=Role.GLACE && role!=Role.ARTIFICIER && role!=Role.BONHOMME)return;
        if(!(entity instanceof Mob mob))return;
        var goals=Bukkit.getMobGoals();
        var goal=new RangedCombatGoal(mob,role);
        if(goals.hasGoal(mob,goal.getKey()))return;
        if(mob instanceof Skeleton skeleton){
            goals.removeGoal(skeleton,VanillaGoal.RANGED_BOW_ATTACK);
            goals.removeGoal(skeleton,VanillaGoal.SKELETON_MELEE);
        }
        if(mob instanceof Snowman snowman)goals.removeGoal(snowman,VanillaGoal.RANGED_ATTACK);
        goals.addGoal(mob,2,goal);
    }
    void track(Entity e,Role r){
        installRangedGoal(e,r);
        installWeaponGoal(e,r);
        if(r==Role.DEMOLISSEUR || r==Role.BONHOMME || r==Role.PERENOEL)specials.put(e.getUniqueId(),r);
    }
    void forget(Entity e){
        UUID id=e.getUniqueId();
        specials.remove(id);lastThrow.remove(id);
    }
    static boolean fragile(Material m){
        if(m.isAir() || !m.isBlock())return false;
        if(Tag.PLANKS.isTagged(m) || Tag.LOGS.isTagged(m) || Tag.WOODEN_DOORS.isTagged(m) || Tag.WOODEN_TRAPDOORS.isTagged(m)
            || Tag.WOODEN_FENCES.isTagged(m) || Tag.FENCE_GATES.isTagged(m) || Tag.WOOL.isTagged(m) || Tag.WOODEN_SLABS.isTagged(m)
            || Tag.WOODEN_STAIRS.isTagged(m) || Tag.LEAVES.isTagged(m) || Tag.DIRT.isTagged(m))return true;
        String name=m.name();
        return name.endsWith("GLASS") || name.endsWith("GLASS_PANE") || name.equals("HAY_BLOCK") || name.equals("SNOW_BLOCK");
    }
    private void breakFragile(Location center,int radius){
        for(int x=-radius;x<=radius;x++)for(int y=-radius;y<=radius;y++)for(int z=-radius;z<=radius;z++){
            if(x*x+y*y+z*z>radius*radius+1)continue;
            var block=center.getBlock().getRelative(x,y,z);
            if(village!=null && village.guards(block)){village.smash(block);continue;}
            if(fragile(block.getType()))block.breakNaturally();
        }
    }
    private void throwRanged(Mob m,LivingEntity target,Role r){
        var from=m.getEyeLocation().toVector();
        var to=target.getEyeLocation().toVector().subtract(new org.bukkit.util.Vector(0,.4,0));
        var dir=to.clone().subtract(from);
        double flat=Math.hypot(dir.getX(),dir.getZ());
        dir.setY(dir.getY()+flat*.2).normalize().multiply(.75+flat*.02);
        if(r==Role.GLACE){
            var potion=m.launchProjectile(ThrownPotion.class,dir);
            var item=weapon(Material.SPLASH_POTION,"splash_potion","ice_shard");
            var meta=(org.bukkit.inventory.meta.PotionMeta)item.getItemMeta();
            int strong=progression.tier()>=3?1:0;
            double roll=ThreadLocalRandom.current().nextDouble();
            if(roll<.6)meta.addCustomEffect(new PotionEffect(PotionEffectType.SLOWNESS,120,strong),true);
            else if(roll<.8)meta.addCustomEffect(new PotionEffect(PotionEffectType.POISON,100,0),true);
            // Instant damage is handled by the plugin on impact: twice the elf's damage, armour ignored.
            else potion.getPersistentDataContainer().set(iceHarmKey,PersistentDataType.DOUBLE,
                2*m.getPersistentDataContainer().getOrDefault(damageKey,PersistentDataType.DOUBLE,2.0));
            meta.setColor(Color.fromRGB(0x6fc3e8));
            item.setItemMeta(meta);
            potion.setItem(item);
            m.swingMainHand();
            m.getWorld().playSound(m.getLocation(),Sound.ENTITY_WITCH_THROW,1f,1.2f);
        }else if(r==Role.BONHOMME){
            var snowball=m.launchProjectile(Snowball.class,dir.clone().normalize().multiply(1.25));
            snowball.setItem(weapon(Material.SNOWBALL,"snowball","frost_ball"));
            m.getWorld().playSound(m.getLocation(),Sound.ENTITY_SNOWBALL_THROW,.7f,1.3f);
        }else{
            var gift=m.launchProjectile(Snowball.class,dir);
            gift.setItem(weapon(Material.RED_SHULKER_BOX,"red_shulker_box","christmas_gift"));
            m.swingMainHand();
            gift.getPersistentDataContainer().set(giftKey,PersistentDataType.BYTE,(byte)1);
            m.getWorld().playSound(m.getLocation(),Sound.ENTITY_SNOWBALL_THROW,1f,.6f);
        }
    }
    @EventHandler public void projectileHit(ProjectileHitEvent e){
        var p=e.getEntity();
        if(!(p.getShooter() instanceof Mob shooter))return;
        var r=role(shooter);
        if(village!=null && r!=null && !preview(shooter) && village.inWorkshop(p.getLocation())){p.remove();return;}
        double damage=shooter.getPersistentDataContainer().getOrDefault(damageKey,PersistentDataType.DOUBLE,2.0);
        if(p instanceof ThrownPotion potion && r==Role.GLACE){
            var harm=potion.getPersistentDataContainer().get(iceHarmKey,PersistentDataType.DOUBLE);
            if(harm!=null)iceHarm(shooter,potion,e.getHitEntity(),harm);
            return;
        }
        if(!(p instanceof Snowball))return;
        if(r==Role.ARTIFICIER && p.getPersistentDataContainer().has(giftKey)){
            explodeGift(shooter,p,e.getHitEntity(),damage);
        }else if((r==Role.BONHOMME || r==Role.PERENOEL) && e.getHitEntity() instanceof LivingEntity target && fighter(target)){
            target.damage(r==Role.PERENOEL?damage*.6:damage,shooter);
        }
    }
    /** Players a projectile of this elf may hurt: fighters in survival or adventure, only the tester for a preview. */
    private List<LivingEntity> victims(Mob shooter,Location at,double radius){
        PreviewSession session=preview(shooter)?previewOwner(shooter):null;
        return at.getNearbyLivingEntities(radius).stream()
            .filter(this::fighter)
            .filter(v->!preview(shooter) || session!=null && session.owner.equals(v.getUniqueId()))
            .toList();
    }
    // Instant damage of an ice potion: like vanilla, full on a direct hit, less up to 4 blocks away.
    private void iceHarm(Mob shooter,ThrownPotion potion,Entity hit,double amount){
        var at=potion.getLocation();
        var source=org.bukkit.damage.DamageSource.builder(org.bukkit.damage.DamageType.INDIRECT_MAGIC)
            .withCausingEntity(shooter).withDirectEntity(potion).build();
        for(var v:victims(shooter,at,4)){
            double intensity=v.equals(hit)?1:1-v.getBoundingBox().getCenter().distance(at.toVector())/4;
            if(intensity>0)v.damage(amount*intensity,source);
        }
    }
    // Exploding gift: blast effect without vanilla explosion damage, so the damage setting controls it.
    // The player hit, or the nearest one, takes 110 % at the centre down to 55 % at 3 blocks; others take half.
    private void explodeGift(Mob shooter,Projectile gift,Entity hit,double damage){
        var at=gift.getLocation();
        at.getWorld().spawnParticle(Particle.EXPLOSION,at,1);
        at.getWorld().playSound(at,Sound.ENTITY_GENERIC_EXPLODE,1f,1.1f);
        breakFragile(at,1);
        var source=org.bukkit.damage.DamageSource.builder(org.bukkit.damage.DamageType.EXPLOSION)
            .withCausingEntity(shooter).withDirectEntity(gift).withDamageLocation(at).build();
        var nearby=new ArrayList<>(victims(shooter,at,3));
        if(nearby.isEmpty())return;
        nearby.sort(Comparator.comparingDouble(v->v.getBoundingBox().getCenter().distanceSquared(at.toVector())));
        LivingEntity main=hit instanceof LivingEntity h && nearby.contains(h)?h:nearby.getFirst();
        for(var v:nearby){
            var center=v.getBoundingBox().getCenter();
            double distance=center.distance(at.toVector());
            double amount=damage*Math.clamp(1.1-.55*distance/3,.55,1.1)*(v.equals(main)?1:.5);
            v.damage(amount,source);
            var push=center.subtract(at.toVector()).setY(0);
            if(push.lengthSquared()>.01)v.setVelocity(v.getVelocity().add(push.normalize().multiply(.35).setY(.25)));
        }
    }
    // One step per second for the elves with a behaviour of their own.
    private void behaviours(){
        ticks++;
        for(var entry:List.copyOf(specials.entrySet())){
            if(!(Bukkit.getEntity(entry.getKey()) instanceof Mob m) || !m.isValid() || !m.isAware())continue;
            switch(entry.getValue()){
                case DEMOLISSEUR -> demolish(m);
                case BONHOMME -> {
                    if(!(m.getTarget() instanceof Player)){
                        var near=m.getLocation().getNearbyPlayers(24).stream().filter(this::eligible)
                            .min(Comparator.comparingDouble(p->p.getLocation().distanceSquared(m.getLocation())));
                        near.ifPresent(m::setTarget);
                    }
                }
                case PERENOEL -> {
                    if(ticks%15==0 && m.getTarget()!=null)summon(m);
                    if(ticks%3==0)castSanta(m);
                }
                default -> {}
            }
        }
    }
    @EventHandler(ignoreCancelled=true)
    public void snowballModel(ProjectileLaunchEvent event){
        if(event.getEntity() instanceof Snowball ball && ball.getShooter() instanceof Mob mob && role(mob)==Role.BONHOMME)
            ball.setItem(weapon(Material.SNOWBALL,"snowball","frost_ball"));
    }
    private void castSanta(Mob santa){
        if(!(santa.getTarget() instanceof LivingEntity target) || !fighter(target) || !santa.hasLineOfSight(target))return;
        double distance=santa.getLocation().distance(target.getLocation());
        if(distance<3 || distance>24)return;
        var aim=target.getEyeLocation().toVector().subtract(santa.getEyeLocation().toVector());
        if(aim.lengthSquared()<.01)return;
        aim.setY(aim.getY()+Math.hypot(aim.getX(),aim.getZ())*.12);
        var bolt=santa.launchProjectile(Snowball.class,aim.normalize().multiply(1.05));
        bolt.setItem(weapon(Material.SNOWBALL,"snowball","dark_magic"));
        santa.swingMainHand();
        santa.getWorld().playSound(santa.getLocation(),Sound.ENTITY_EVOKER_CAST_SPELL,.8f,.8f);
    }
    private void demolish(Mob m){
        if(!(m.getTarget() instanceof LivingEntity target))return;
        var dir=target.getLocation().toVector().subtract(m.getLocation().toVector()).setY(0);
        if(dir.lengthSquared()<2.5)return;
        var front=m.getLocation().add(dir.normalize().multiply(.9)).getBlock();
        for(int dy=0;dy<3;dy++){
            var block=front.getRelative(0,dy,0);
            boolean guarded=village!=null && village.guards(block);
            if(guarded?!village.smash(block):!fragile(block.getType()))continue;
            if(!guarded)block.breakNaturally();
            block.getWorld().playSound(block.getLocation(),Sound.ENTITY_ZOMBIE_BREAK_WOODEN_DOOR,.8f,1f);
            return;
        }
    }
    // The corrupted Santa calls two Coureurs every 15 seconds. They join the wave.
    private void summon(Mob santa){
        var rng=ThreadLocalRandom.current();
        int called=0;
        // Summons count in the simultaneous cap of the wave.
        int room=banc!=null && banc.elf(santa)?banc.room(2)
            :members.contains(santa.getUniqueId())?Math.min(2,waveCap-members.size()):2;
        if(room<=0)return;
        for(int i=0;i<10 && called<room;i++){
            var pos=santa.getLocation().getBlock().getRelative(rng.nextInt(-3,4),0,rng.nextInt(-3,4));
            for(int dy=-1;dy<=1;dy++){
                var feet=pos.getRelative(0,dy,0);
                if(feet.isPassable() && feet.getRelative(0,1,0).isPassable() && feet.getRelative(0,-1,0).getType().isSolid()){
                    boolean auto=members.contains(santa.getUniqueId());
                    var recruitPosition=feet.getLocation().add(.5,0,.5);
                    if(village!=null && village.noSpawn(recruitPosition))break;
                    boolean created=banc!=null && banc.elf(santa)?banc.summon(santa,recruitPosition)
                        :preview(santa)?previewReinforcement(santa,recruitPosition):spawn(recruitPosition,Role.COUREUR,santa.getTarget() instanceof Player p?p:null,auto);
                    if(created){
                        called++;
                        if(auto)waveSize++;
                    }
                    break;
                }
            }
        }
        if(called>0)santa.getWorld().playSound(santa.getLocation(),Sound.ENTITY_EVOKER_PREPARE_SUMMON,1f,.8f);
    }
    private Location spawnNear(Player p,Role role,Location leader,boolean auto){
        var rng=ThreadLocalRandom.current();
        // In the village many places are refused (roofs): more tries.
        for(int i=0;i<(village==null?12:40);i++){
            double angle=rng.nextDouble()*2*Math.PI;
            int distance=rng.nextInt(24,36);
            int x=p.getLocation().getBlockX()+(int)Math.round(Math.cos(angle)*distance);
            int z=p.getLocation().getBlockZ()+(int)Math.round(Math.sin(angle)*distance);
            if(leader!=null){x=leader.getBlockX()+rng.nextInt(-4,5);z=leader.getBlockZ()+rng.nextInt(-4,5);}
            if(!world.isChunkLoaded(x>>4,z>>4))continue;
            var ground=world.getHighestBlockAt(x,z,HeightMap.MOTION_BLOCKING_NO_LEAVES);
            var pos=ground.getLocation().add(.5,1,.5);
            if(village!=null && village.noSpawn(pos))continue;
            if(!ground.getType().isSolid() || Math.abs(pos.getY()-p.getY())>16 || !world.getWorldBorder().isInside(pos)
                || !world.getNearbyPlayers(pos,16).isEmpty())continue;
            boolean ok=true;
            for(int j=1;j<=(role.scale>1?3:2);j++){
                var block=ground.getRelative(0,j,0);
                if(!block.isPassable()||block.isLiquid())ok=false;
            }
            if(ok && world.getNearbyEntitiesByType(Mob.class,pos,0.9).isEmpty() && spawn(pos,role,p,auto))return pos;
        }
        return null;
    }
    private WaveClock clock;
    private NamespacedKey waveKey;
    private final Set<UUID> members=new HashSet<>();
    /** Type of each elf of the current wave, and the wave's kills by type, for the panel. */
    private final Map<UUID,Role> memberRole=new HashMap<>();
    private final EnumMap<Role,Integer> waveDead=new EnumMap<>(Role.class);
    /** Elves of the wave still to come, the simultaneous cap and the players counted at the start. */
    private final Deque<Role> pending=new ArrayDeque<>();
    private int waveCap=Integer.MAX_VALUE,wavePlayers,combatSecond,lastGroup;
    // Current wave report, written to the console when the wave ends.
    private String waveName="";
    private int wave,waveSize,waveKilled,waveMaxAlive,wavePlayerDeaths;
    private double waveDamageTaken,waveDamageDealt;
    /** Per-type measures of the wave (combats/lutins.csv) and the moment each wave elf appeared. */
    private final RoleStats roleStats=new RoleStats();
    private final PlayerStats playerStats=new PlayerStats();
    private final Map<UUID,Long> bornAt=new HashMap<>();
    private void endLife(UUID id,Role r,boolean died){
        Long born=bornAt.remove(id);
        if(born==null)return;
        roleStats.life(r.id,(System.currentTimeMillis()-born)/1000.0);
        if(died)roleStats.died(r.id);
    }
    private Progression progression;
    // Tier boss of the current wave, with its health bar shown to every player of the world.
    private UUID boss;
    private org.bukkit.boss.BossBar bossBar;
    private long waveStart;
    private final Map<String,Integer> waveLost=new TreeMap<>();
    private boolean eligible(Player p){
        return p.getWorld()==world && !previews.containsKey(p.getUniqueId()) && ready.contains(p.getUniqueId()) && !p.isDead()
            && (p.getGameMode()==GameMode.SURVIVAL || p.getGameMode()==GameMode.ADVENTURE)
            && (village==null || village.fights(p));
    }
    private boolean canSpawn(){
        return world.getDifficulty()!=Difficulty.PEACEFUL && Boolean.TRUE.equals(world.getGameRuleValue(GameRules.SPAWN_MOBS));
    }
    // ---- What src/Combat.java reads ----
    private Combat combat;
    private boolean training(){return village!=null && village.training().active();}
    Set<UUID> waveMembers(){return training()?village.training().elves():members;}
    boolean waveActive(){return training() || clock.enabled && clock.active();}
    boolean combatant(Player p){return training()?village.trains(p) && !p.isDead() && !village.sheltered(p):eligible(p) && (village==null || !village.sheltered(p));}
    World lutinWorld(){return world;}
    /** Style chosen for the village event, null outside it: the held equipment decides alone. */
    VillageFiche.Chiffres figures(int protection,int tier){return combat.figures(protection,tier);}
    double twoWeaponsTaken(){return combat==null?1:combat.twoWeaponsTaken();}
    double tankDealt(){return combat==null?1:combat.tankDealt();}
    /** Eating at a stall: the right button is for the food. */
    boolean eats(Player p){return village!=null && village.eats(p);}
    VillageEquipement.Style style(Player p){return village==null?null:village.style(p);}
    /** A parried blow counts as a blocked blow in the measures of the wave. */
    void parried(Role r,Player p,double damage){
        roleStats.hit(r.id,damage,0,true);
        if(clock.active())playerStats.taken(p.getUniqueId(),0,true);
    }
    /** Everyone taking part in the wave gets a line, with the style held at that moment. */
    private void countPlayers(){
        for(var p:world.getPlayers())if(eligible(p) || village!=null && village.fights(p)){
            var style=style(p);
            playerStats.present(p.getUniqueId(),p.getName(),style==null?"":style.name().toLowerCase(Locale.ROOT));
        }
    }
    private void announce(String message){
        for(var p:world.getPlayers())p.sendMessage(Component.text(message,GOLD));
    }
    private void advance(){
        // Deaths and removals are tracked by events. A null lookup only means the
        // chunk is unloaded: the elf still exists and must keep the wave alive.
        members.removeIf(id->{
            var mob=Bukkit.getEntity(id);
            if(mob==null || (mob.isValid() && !mob.isDead()))return false;
            waveLost.merge("INVALIDE",1,Integer::sum);
            return true;
        });
        updateBossBar();
        boolean targets=canSpawn() && world.getPlayers().stream().anyMatch(this::eligible);
        if(clock.enabled && clock.active()){
            combatSecond++;
            countPlayers();
            if(clock.limit>0 && pending.isEmpty() && members.size()<=3 && combatSecond-lastGroup>=30)
                for(var id:members)if(Bukkit.getEntity(id) instanceof Mob m && !m.isGlowing())m.setGlowing(true);
            waveMaxAlive=Math.max(waveMaxAlive,members.size());
            if(Horde.reinforce(load(),pending.size(),waveCap,combatSecond,lastGroup))reinforce();
        }
        // A wave goes on while elves are alive or still to come.
        switch(clock.second(targets,!members.isEmpty() || !pending.isEmpty())){
            case START -> startWave(null);
            case END -> {
                int lost=waveLost.values().stream().mapToInt(Integer::intValue).sum();
                // A wave counts only if the players killed elves. Vanished elves alone do not unlock anything.
                if(waveKilled>0){
                    report("réussie");
                    int tier=progression.tier();
                    boolean bossWave=progression.boss(),last=progression.index()==Progression.LAST;
                    progression.win();
                    saveProgression();
                    if(progression.tier()>tier)announce("Tier "+tier+" terminé ! Tier "+progression.tier()+" débloqué.");
                    announce("Vague réussie"+(lost>0?" ("+lost+" lutin(s) disparu(s) sans combat)":"")
                        +". Prochaine : "+progression.label()+" dans "+clock.rest+" s.");
                    if(village!=null)village.won(bossWave,last);
                }else{
                    report("terminée sans combat");
                    announce("Les lutins ont disparu sans combat. "+progression.label()+" recommence dans "+clock.rest+" s.");
                }
            }
            case RETREAT -> {
                report("ratée, rappelée avec "+members.size()+" survivant(s)");
                retreat();
                announce("Vague ratée, les lutins se retirent. "+progression.label()+" recommence dans "+clock.rest+" s.");
            }
            default -> {}
        }
        for(var player:Bukkit.getOnlinePlayers()){
            if(player.getOpenInventory().getTopInventory().getHolder() instanceof AdminMenu menu)
                menu.status();
        }
    }
    private void saveProgression(){
        stats.set("progression.vague",progression.index());
        stats.set("progression.record",progression.record());
        dirty=true;
    }
    private void updateBossBar(){
        if(bossBar==null)return;
        var e=boss==null?null:Bukkit.getEntity(boss);
        if(e instanceof LivingEntity l){
            double max=l.getAttribute(Attribute.MAX_HEALTH).getValue();
            bossBar.setProgress(Math.clamp(l.getHealth()/max,0,1));
        }
        for(var p:world.getPlayers())if(!bossBar.getPlayers().contains(p))bossBar.addPlayer(p);
        // Combat: the title tells whom the boss is after.
        if(combat.enabled())bossBar.setTitle(combat.bossTitle(Role.of(progression.bossType()).label+" • Tier "+progression.tier(),e));
    }
    private void clearBoss(){
        if(bossBar!=null)bossBar.removeAll();
        bossBar=null;boss=null;
    }
    /** Short fingerprint of the settings in force, written with each fight to tell which settings it was played with. */
    private String fingerprint(){
        try{
            var md=java.security.MessageDigest.getInstance("SHA-1").digest(reglagesJson().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return String.format("%02x%02x%02x%02x",md[0],md[1],md[2],md[3]);
        }catch(Exception e){return "";}
    }
    private static final String FIGHT_HEADER="instant;profil;joueurs;tier;vague;resultat;duree_s;prevus;tues;disparus;max_simultanes;plafond;degats_recus;degats_infliges;morts_joueurs;boss;empreinte";
    /** Appends one line per real wave to combats/combats.csv (same vocabulary as the bench CSV). */
    private void recordFight(String outcome,long seconds){
        try{
            var dir=new File(getDataFolder(),"combats");
            if(!dir.isDirectory()&&!dir.mkdirs())return;
            var file=new File(dir,"combats.csv");
            boolean fresh=!file.exists();
            String result=outcome.startsWith("réussie")?"victoire":outcome.startsWith("ratée")?"defaite":"sans_combat";
            int lost=waveLost.values().stream().mapToInt(Integer::intValue).sum();
            String profile=getConfig().getString("profil-actif","").replace(';',' ');
            String now=java.time.Instant.now().toString();
            String line=String.join(";",now,profile,""+wavePlayers,""+progression.tier(),""+progression.wave(),result,""+seconds,
                ""+waveSize,""+waveKilled,""+lost,""+waveMaxAlive,""+waveCap,String.format(Locale.ROOT,"%.1f",waveDamageTaken),String.format(Locale.ROOT,"%.1f",waveDamageDealt),
                ""+wavePlayerDeaths,progression.boss()?"oui":"non",fingerprint());
            java.nio.file.Files.writeString(file.toPath(),(fresh?FIGHT_HEADER+"\n":"")+line+"\n",java.nio.charset.StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);
            // Survivors: their life lasted until now. Then one line per elf type for the stats page.
            for(var id:List.copyOf(bornAt.keySet())){var role=memberRole.get(id);if(role!=null)endLife(id,role,false);else bornAt.remove(id);}
            countPlayers();
            var perPlayer=playerStats.rows(now,profile,wavePlayers,progression.tier(),progression.wave(),result,seconds,fingerprint());
            if(!perPlayer.isEmpty()&&!result.equals("sans_combat")){
                var players=new File(dir,"joueurs.csv");
                boolean freshPlayers=!players.exists();
                java.nio.file.Files.writeString(players.toPath(),(freshPlayers?PlayerStats.HEADER+"\n":"")+String.join("\n",perPlayer)+"\n",java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);
            }
            var stats=roleStats.rows(now,profile,wavePlayers,progression.tier(),progression.wave(),fingerprint());
            if(!stats.isEmpty()&&!result.equals("sans_combat")){
                var perElf=new File(dir,"lutins.csv");
                boolean freshElf=!perElf.exists();
                java.nio.file.Files.writeString(perElf.toPath(),(freshElf?RoleStats.HEADER+"\n":"")+String.join("\n",stats)+"\n",java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);
            }
        }catch(IOException|RuntimeException ex){getLogger().warning("Combat non enregistré : "+ex);}
    }
    /** Live state of the current wave, for the administration page. */
    public String directJson(){
        var sb=new StringBuilder("{");
        sb.append("\"phase\":\"").append(phase().replace("\"","'")).append("\",\"actif\":").append(clock.active())
          .append(",\"restant\":").append(clock.remaining()).append(",\"tier\":").append(progression.tier()).append(",\"vague\":").append(progression.wave())
          .append(",\"boss\":").append(progression.boss()).append(",\"joueurs\":").append(wavePlayers).append(",\"plafond\":").append(waveCap)
          .append(",\"attente\":").append(pending.size()).append(",\"prevus\":").append(waveSize).append(",\"tues\":").append(waveKilled)
          .append(",\"max\":").append(waveMaxAlive).append(",\"degatsRecus\":").append(String.format(Locale.ROOT,"%.1f",waveDamageTaken))
          .append(",\"degatsInfliges\":").append(String.format(Locale.ROOT,"%.1f",waveDamageDealt)).append(",\"mortsJoueurs\":").append(wavePlayerDeaths)
          .append(",\"profil\":\"").append(getConfig().getString("profil-actif","").replace("\"","").replace("\\","")).append("\",\"lutins\":[");
        boolean first=true;
        for(var r:Role.values()){
            int alive=alive(r),dead=waveDead.getOrDefault(r,0);
            if(alive==0&&dead==0)continue;
            sb.append(first?"":",").append("{\"id\":\"").append(r.id).append("\",\"nom\":\"").append(r.label.replace("\"","")).append("\",\"vivants\":").append(alive).append(",\"morts\":").append(dead).append('}');
            first=false;
        }
        return sb.append("]}").toString();
    }
    private void report(String outcome){
        long seconds=(System.currentTimeMillis()-waveStart)/1000;
        recordFight(outcome,seconds);
        getLogger().info("Vague "+waveName+" "+outcome+" après "+seconds+" s : "+waveSize+" apparu(s), "
            +waveKilled+" tué(s), disparus sans mourir "+(waveLost.isEmpty()?"aucun":waveLost));
    }
    private void retreat(){
        // Clear first so the removal events below are not counted as losses.
        var ids=List.copyOf(members);
        members.clear();
        pending.clear();
        clearBoss();
        for(UUID id:ids){
            var e=Bukkit.getEntity(id);
            if(e!=null && !e.isDead() && role(e)!=null)e.remove();
        }
        clock.finish();
    }
    // A previous wave must not reappear when a distant chunk is loaded.
    private void checkLoaded(Entity e){
        if(role(e)==null || e.getWorld()!=world)return;
        if(preview(e)){
            if(previewOwner(e)==null)e.remove();
            return;
        }
        if(e instanceof Mob assassin && role(assassin)==Role.ASSASSIN && assassinHidden(assassin))hideAssassin(assassin);
        if("manual".equals(e.getPersistentDataContainer().get(waveKey,PersistentDataType.STRING))){
            installWeaponGoal(e,role(e));
            installRangedGoal(e,role(e));
            return;
        }
        if(!members.contains(e.getUniqueId()) && e.isValid() && !e.isDead())e.remove();
        else if(e instanceof Mob m){
            if(members.contains(m.getUniqueId()))m.setAware(!paused());
            track(m,role(m));
        }
    }
    // Paused: waves disabled without a stop. Wave elves stay in place, frozen.
    private boolean paused(){return !clock.enabled && !clock.stopped;}
    private void freeze(boolean frozen){
        for(UUID id:members)if(Bukkit.getEntity(id) instanceof Mob m)m.setAware(!frozen);
    }
    @EventHandler public void loaded(org.bukkit.event.world.EntitiesLoadEvent e){
        if(e.getWorld()!=world)return;
        var elves=e.getEntities().stream().filter(m->role(m)!=null).toList();
        if(!elves.isEmpty())Bukkit.getScheduler().runTask(this,()->elves.forEach(this::checkLoaded));
    }
    private void startWave(Player admin){
        if(!clock.enabled || clock.active() || !members.isEmpty())return;
        var targets=new ArrayList<>(world.getPlayers().stream().filter(this::eligible).toList());
        if(!canSpawn() || targets.isEmpty()){
            if(admin!=null)admin.sendMessage("Il faut un joueur en survie ou aventure, les apparitions actives et une difficulté non paisible.");
            return;
        }
        Collections.shuffle(targets);
        // Share one budget between all players. Nearby players form a single group.
        clearBoss();
        // The horde depends on the players present at the start: a share of the reference size,
        // with at most waveCap elves alive at once. The others come in successive groups.
        wavePlayers=targets.size();
        waveCap=cap(wavePlayers);
        var composition=composeWave(wavePlayers);
        int size=composition.size();
        var groups=new ArrayList<Player>();
        for(var p:targets){
            if(groups.stream().noneMatch(g->g.getLocation().distanceSquared(p.getLocation())<64*64))groups.add(p);
            if(groups.size()>=size)break;
        }
        var centers=new HashMap<UUID,Location>();
        memberRole.clear();waveDead.clear();pending.clear();roleStats.reset();playerStats.reset();bornAt.clear();
        combatSecond=0;lastGroup=0;
        for(var id:composition)pending.add(Role.of(id));
        // The boss comes first, in the first group, its escort gathers around it.
        if(progression.boss()){
            Player p=groups.getFirst();
            Location pos=spawnNear(p,Role.of(progression.bossType()),null,true);
            if(pos!=null)centers.put(p.getUniqueId(),pos);
            if(boss!=null && Bukkit.getEntity(boss) instanceof Mob leader){
                var factor=Horde.boss(progression.tier(),wavePlayers);
                scaleBoss(leader,factor[0],factor[1],wavePlayers);
            }
        }
        for(int i=0;room();i++){
            Player p=groups.get(i%groups.size());
            Role r=pending.poll();
            Location pos=spawnNear(p,r,centers.get(p.getUniqueId()),true);
            // No free spot: this elf waits for a later group.
            if(pos==null){pending.addLast(r);if(i>=4*size)break;continue;}
            centers.putIfAbsent(p.getUniqueId(),pos);
        }
        if(members.isEmpty()){
            pending.clear();
            if(admin!=null)admin.sendMessage("Aucun emplacement libre. Essaie en surface sur un terrain dégagé.");
            return;
        }
        clock.begin();
        wave++;waveName=Progression.label(progression.index());
        waveSize=members.size()+pending.size();waveKilled=0;waveMaxAlive=members.size();wavePlayerDeaths=0;waveDamageTaken=0;waveDamageDealt=0;waveLost.clear();waveStart=System.currentTimeMillis();
        getLogger().info("Vague "+waveName+" (n° "+wave+" depuis le démarrage) : "+waveSize+" lutin(s) pour "
            +targets.size()+" joueur(s), "+members.size()+" au premier groupe, "+waveCap+" places en même temps au plus, PV ×"
            +decimal(hpFactor(progression.tier()))+", dégâts ×"+decimal(damageFactor(progression.tier()))+(boss!=null?", avec boss":""));
        for(var p:targets)p.playSound(p.getLocation(),Sound.BLOCK_BELL_USE,.6f,1.5f);
        if(boss!=null){
            bossBar=Bukkit.createBossBar(Role.of(progression.bossType()).label+" • Tier "+progression.tier(),
                org.bukkit.boss.BarColor.RED,org.bukkit.boss.BarStyle.SEGMENTED_10);
            for(var p:world.getPlayers()){
                bossBar.addPlayer(p);
                p.playSound(p.getLocation(),Sound.ENTITY_RAVAGER_ROAR,.8f,.8f);
            }
        }
        announce("Début de vague "+progression.label()+" • "+waveSize+" lutin(s)"
            +(pending.isEmpty()?"":", en groupes de "+waveCap+" au plus")+" !"
            +(boss!=null?(progression.tier()==Progression.TIERS?" Le Père Noël corrompu arrive !":" Le Chef des lutins mène l'attaque !"):""));
    }

    /** Next group of the wave, around a random fighter, up to the simultaneous cap. */
    private void reinforce(){
        var targets=new ArrayList<>(world.getPlayers().stream().filter(this::eligible).toList());
        // Not around someone waiting in the workshop.
        if(village!=null)targets.removeIf(village::down);
        if(targets.isEmpty())return;
        Collections.shuffle(targets);
        Location center=null;
        int called=0;
        for(int tries=0;room() && tries<waveCap*4;tries++){
            Role r=pending.poll();
            Location pos=spawnNear(targets.getFirst(),r,center,true);
            if(pos==null){pending.addFirst(r);continue;}
            if(center==null)center=pos;
            called++;
        }
        if(called==0)return;
        lastGroup=combatSecond;
        getLogger().info("Vague "+waveName+" : renfort de "+called+" lutin(s), "+pending.size()+" encore à venir");
        for(var p:targets)p.playSound(p.getLocation(),Sound.BLOCK_BELL_USE,.4f,1.2f);
    }
    /** Boss health and damage for the number of players, after the tier multiplier. */
    void scaleBoss(Mob leader,double health,double damage,int players){
        var max=leader.getAttribute(Attribute.MAX_HEALTH);
        if(max!=null){
            double hp=Math.max(1,max.getBaseValue()*health);
            healthUpTo(leader,hp);
            if(hp>leader.getHealth())getLogger().warning("Boss "+role(leader).label+" : "+decimal(hp)+" PV voulus, ramenés à "+decimal(leader.getHealth())
                +", le maximum du serveur (settings.attribute.maxHealth.max dans spigot.yml).");
        }
        var attack=leader.getAttribute(Attribute.ATTACK_DAMAGE);
        if(attack!=null)attack.setBaseValue(attack.getBaseValue()*damage);
        var data=leader.getPersistentDataContainer();
        data.set(damageKey,PersistentDataType.DOUBLE,data.getOrDefault(damageKey,PersistentDataType.DOUBLE,0.0)*damage);
        healthBar(leader,role(leader),leader.getHealth());
        getLogger().info("Boss "+role(leader).label+" pour "+players+" joueur(s) : PV ×"+decimal(health)+" = "
            +decimal(leader.getHealth())+", dégâts ×"+decimal(damage)+" = "+decimal(data.get(damageKey,PersistentDataType.DOUBLE)));
    }
    /** Something an elf may hurt: a player in survival or adventure, or a bot of the test bench. */
    boolean fighter(Entity e){
        if(e instanceof Player p)return p.getGameMode()==GameMode.SURVIVAL || p.getGameMode()==GameMode.ADVENTURE;
        return banc!=null && banc.bot(e);
    }
    boolean admin(Player p){
        return p.hasPermission("lutins.admin") || getConfig().getStringList("administrateurs").contains(p.getUniqueId().toString());
    }
    private void persist(){
        getConfig().set("intervalle",clock.rest);
        getConfig().set("duree-max",clock.duration);
        getConfig().set("vagues-actives",clock.enabled);
        getConfig().set("vagues-arretees",clock.stopped);
        saveConfig();
    }
    private String phase(){
        if(clock.stopped)return "Vagues arrêtées";
        if(!clock.enabled)return "Vagues en pause"+(clock.active()?" • "+members.size()+" lutin(s) figé(s)":"");
        if(clock.active())return "Combat • "+members.size()+" restant(s) • "+clock.remaining()+" s max";
        if(!canSpawn() || world.getPlayers().stream().noneMatch(this::eligible))return "En attente de joueurs en survie";
        return "Prochaine vague dans "+clock.remaining()+" s";
    }
    private boolean testArmor(ItemStack stack){
        return stack!=null && stack.hasItemMeta()
            && stack.getItemMeta().getPersistentDataContainer().has(testArmorKey,PersistentDataType.BYTE);
    }
    private boolean wearingTestArmor(Player player){
        return testArmor(player.getInventory().getChestplate());
    }
    private void toggleTestArmor(Player player){
        var inventory=player.getInventory();
        if(wearingTestArmor(player)){
            inventory.setChestplate(null);
            player.sendMessage(Component.text("Armure de test retirée. Tu peux remettre ton plastron habituel.",GOLD));
            return;
        }
        var previous=inventory.getChestplate();
        if(previous!=null && !previous.getType().isAir()){
            int empty=inventory.firstEmpty();
            if(empty<0){player.sendMessage("Libère une case dans ton inventaire avant de mettre l'armure de test.");return;}
            inventory.setItem(empty,previous.clone());
        }
        var armor=new ItemStack(Material.LEATHER_CHESTPLATE);
        var meta=(org.bukkit.inventory.meta.LeatherArmorMeta)armor.getItemMeta();
        meta.setColor(Color.fromRGB(0x24B8CF));
        meta.displayName(Component.text("Armure de test",AQUA));
        meta.lore(List.of(Component.text("Annule les dégâts pendant un combat d'aperçu.",GRAY),
            Component.text("Indique les dégâts de chaque attaque.",GRAY)));
        meta.setUnbreakable(true);
        meta.setEnchantmentGlintOverride(true);
        meta.addAttributeModifier(Attribute.ARMOR,new org.bukkit.attribute.AttributeModifier(
            new NamespacedKey(this,"test_armor_defense"),0,org.bukkit.attribute.AttributeModifier.Operation.ADD_NUMBER,EquipmentSlotGroup.CHEST));
        meta.getPersistentDataContainer().set(testArmorKey,PersistentDataType.BYTE,(byte)1);
        armor.setItemMeta(meta);
        inventory.setChestplate(armor);
        player.sendMessage(Component.text("Armure de test équipée. Tu seras protégé pendant l'aperçu.",AQUA));
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void protectTestPlayer(EntityDamageEvent event){
        if(!(event.getEntity() instanceof Player player) || !admin(player)
            || !previews.containsKey(player.getUniqueId()) || !wearingTestArmor(player))return;
        double damage=event.getFinalDamage();
        String sourceName=event.getCause().name();
        if(event instanceof EntityDamageByEntityEvent attack){
            var attacker=source(attack.getDamager());
            if(attacker!=null)sourceName=attacker.label;
            // A suppressed hit must still reveal the Assassin.
            assassinAttack(attack);
        }
        event.setCancelled(true);
        if(damage>0){
            player.sendMessage(Component.text("Test • "+sourceName+" : "+decimal(damage)+" PV bloqués",AQUA));
            getLogger().info("Test "+player.getName()+" : "+sourceName+" - "+decimal(damage)+" PV bloqués");
        }
    }
    boolean preview(Entity e){
        return "apercu".equals(e.getPersistentDataContainer().get(waveKey,PersistentDataType.STRING));
    }
    /** A free spot for an elf near a position: two passable blocks above a solid one. */
    Mob trainingElf(Location at,Role r,int tier){
        var mob=world.spawn(at,r.type,CreatureSpawnEvent.SpawnReason.CUSTOM,false,m->{
            dress(m,r,hpFactor(tier),damageFactor(tier));
            // No blow may kill it before it is healed.
            attribute(m,Attribute.MAX_HEALTH,1000);m.setHealth(1000);healthBar(m,r,1000);
            m.setPersistent(false);m.setRemoveWhenFarAway(false);
            m.getPersistentDataContainer().set(waveKey,PersistentDataType.STRING,"entrainement");
        });
        track(mob,r);
        return mob;
    }
    Location ground(Location around){
        var column=around.getBlock();
        for(int dy=3;dy>=-4;dy--){
            var feet=column.getRelative(0,dy,0);
            if(feet.isPassable() && feet.getRelative(0,1,0).isPassable() && feet.getRelative(0,-1,0).getType().isSolid())
                return feet.getLocation().add(.5,0,.5);
        }
        return null;
    }
    private static final class PreviewSession {
        final UUID owner;
        final Set<UUID> waiting=new HashSet<>();
        final Set<UUID> active=new HashSet<>();
        PreviewSession(Player owner){this.owner=owner.getUniqueId();}
    }
    private final Map<UUID,PreviewSession> previews=new HashMap<>();
    private PreviewSession previewOwner(Entity mob){
        UUID id=mob.getUniqueId();
        for(var session:previews.values())
            if(session.waiting.contains(id)||session.active.contains(id))return session;
        return null;
    }
    private void clearActivePreview(PreviewSession session){
        if(!session.active.isEmpty())for(Projectile projectile:world.getEntitiesByClass(Projectile.class)){
            if(projectile.getShooter() instanceof Entity shooter && session.active.contains(shooter.getUniqueId()))projectile.remove();
        }
        for(UUID id:List.copyOf(session.active)){
            var entity=Bukkit.getEntity(id);
            if(entity!=null && entity.isValid()){forget(entity);entity.remove();}
        }
        session.active.clear();
    }
    private void clearPreview(PreviewSession session){
        if(session==null)return;
        clearActivePreview(session);
        for(UUID id:session.waiting){
            var entity=Bukkit.getEntity(id);
            if(entity!=null && entity.isValid())entity.remove();
        }
        previews.remove(session.owner,session);
    }
    private void resetPreview(Player player){
        var session=previews.get(player.getUniqueId());
        if(session==null){player.sendMessage("Aucun test actif.");return;}
        clearPreview(session);
        player.setGameMode(GameMode.CREATIVE);
        player.sendMessage(Component.text("Test terminé. Tous tes lutins de test ont été retirés. Relance le test avec /lutins.",GOLD));
    }
    private Mob previewMob(Location spot,Role r,boolean active){
        return world.spawn(spot,r.type,CreatureSpawnEvent.SpawnReason.CUSTOM,false,m->{
            dress(m,r);
            m.getPersistentDataContainer().set(waveKey,PersistentDataType.STRING,"apercu");
            m.setAware(active);m.setInvulnerable(!active);m.setPersistent(false);
            m.setSilent(!active||r==Role.ASSASSIN);
            m.setCanPickupItems(false);
        });
    }
    private boolean previewReinforcement(Mob santa,Location position){
        var session=previewOwner(santa);
        if(session==null || !(santa.getTarget() instanceof Player owner) || !session.owner.equals(owner.getUniqueId()))return false;
        Mob recruit=previewMob(position,Role.COUREUR,true);
        if(!recruit.isValid())return false;
        session.active.add(recruit.getUniqueId());
        track(recruit,Role.COUREUR);
        recruit.setTarget(owner);
        return true;
    }
    private Location assassinTestStart(Player player,Mob assassin){
        Location origin=player.getLocation();
        var direction=assassin.getLocation().toVector().subtract(origin.toVector()).setY(0);
        if(direction.lengthSquared()<.01)direction=origin.getDirection().setY(0);
        if(direction.lengthSquared()<.01)direction.setZ(1);
        direction.normalize();
        for(int i=0;i<8;i++){
            var heading=direction.clone().rotateAroundY(i*Math.PI/4);
            var position=ground(origin.clone().add(heading.multiply(16)));
            if(position!=null && world.isChunkLoaded(position.getBlockX()>>4,position.getBlockZ()>>4)
                && world.getWorldBorder().isInside(position) && Math.abs(position.getY()-origin.getY())<=3
                && world.getNearbyEntitiesByType(Mob.class,position,1).isEmpty()){
                position.setDirection(origin.toVector().subtract(position.toVector()));
                return position;
            }
        }
        return null;
    }
    @EventHandler(ignoreCancelled=true)
    public void activatePreview(PlayerInteractEntityEvent event){
        if(!preview(event.getRightClicked()))return;
        event.setCancelled(true);
        if(event.getHand()!=EquipmentSlot.HAND || !(event.getRightClicked() instanceof Mob mob))return;
        Player player=event.getPlayer();
        var session=previews.get(player.getUniqueId());
        if(session==null || !admin(player) || !session.waiting.contains(mob.getUniqueId()))return;
        var role=role(mob);
        if(role==Role.ASSASSIN){
            Location start=assassinTestStart(player,mob);
            if(start==null){player.sendMessage("Terrain insuffisant pour tester la furtivité. Place-toi dans une zone dégagée.");return;}
            if(!mob.teleport(start)){player.sendMessage("Impossible de placer l'Assassin.");return;}
        }
        clearActivePreview(session);
        session.waiting.remove(mob.getUniqueId());
        session.active.add(mob.getUniqueId());
        player.setGameMode(GameMode.SURVIVAL);
        mob.setInvulnerable(false);
        mob.setAware(true);
        mob.setSilent(role==Role.ASSASSIN);
        if(role==Role.ASSASSIN){
            hideAssassin(mob);
            player.sendMessage(Component.text("L'Assassin est invisible à 16 blocs. Attends son attaque.",GOLD));
            getLogger().info("Test Assassin : approche furtive de "+mob.getLocation().distance(player.getLocation())+" blocs");
        }
        track(mob,role);
        mob.setTarget(player);
        player.sendMessage(Component.text(role.label+" activé. Clic droit sur un autre lutin pour changer. /creatif pour revenir.",GOLD));
    }
    @EventHandler public void previewMode(PlayerGameModeChangeEvent event){
        if(event.getNewGameMode()!=GameMode.CREATIVE)return;
        var session=previews.get(event.getPlayer().getUniqueId());
        if(session!=null)clearActivePreview(session);
    }
    /** The line remains available for ten minutes. Each right click starts one combat test. */
    private int preview(Player p){
        clearPreview(previews.get(p.getUniqueId()));
        var session=new PreviewSession(p);
        previews.put(session.owner,session);
        var dir=p.getLocation().getDirection().setY(0);
        if(dir.lengthSquared()<1e-4)dir=new org.bukkit.util.Vector(0,0,1);
        dir.normalize();
        var side=new org.bukkit.util.Vector(-dir.getZ(),0,dir.getX());
        var roles=Role.values();
        for(int i=0;i<roles.length;i++){
            Role r=roles[i];
            var spot=ground(p.getLocation().add(dir.clone().multiply(7)).add(side.clone().multiply((i-(roles.length-1)/2.0)*2.4)));
            if(spot==null)continue;
            spot.setDirection(p.getLocation().toVector().subtract(spot.toVector()));
            Mob mob=previewMob(spot,r,false);
            if(mob.isValid())session.waiting.add(mob.getUniqueId());
        }
        Bukkit.getScheduler().runTaskLater(this,()->{
            if(previews.get(session.owner)==session){
                var tester=Bukkit.getPlayer(session.owner);
                if(tester!=null)resetPreview(tester);else clearPreview(session);
            }
        },20*600);
        return session.waiting.size();
    }
    /** Menu slots of the elf settings: the eight wave types on row 5, the Chef next to them, the final boss below. */
    private static final Map<Integer,Role> ROLE_SLOTS=new LinkedHashMap<>();
    static {
        for(int i=0;i<Role.REGULAR.size();i++)ROLE_SLOTS.put(36+i,Role.REGULAR.get(i));
        ROLE_SLOTS.put(44,Role.CHEF);
        ROLE_SLOTS.put(51,Role.PERENOEL);
    }
    private final class AdminMenu implements InventoryHolder {
        final Inventory inv=Bukkit.createInventory(this,54,Component.text("Lutins • Administration"));
        @Override public Inventory getInventory(){return inv;}
        private void button(int slot,Material material,String title,String... hints){
            var stack=new ItemStack(material);
            var meta=stack.getItemMeta();
            meta.displayName(Component.text(title,GOLD));
            meta.lore(Arrays.stream(hints).map(h->(Component)Component.text(h,GRAY)).toList());
            stack.setItemMeta(meta);
            if(!stack.equals(inv.getItem(slot)))inv.setItem(slot,stack);
        }
        void status(){
            button(4,Material.BELL,phase(),"Vague en cours : "+progression.label(),
                "Record : "+Progression.label(progression.record()));
        }
        void controls(int slot,Material icon,String text,String info,int step){
            String action="Maj + clic pour modifier de "+step;
            button(slot-1,Material.ORANGE_STAINED_GLASS_PANE,"− 1",action);
            button(slot-2,Material.RED_STAINED_GLASS_PANE,"− "+step,"Diminuer");
            button(slot,icon,text,info);
            button(slot+2,Material.GREEN_STAINED_GLASS_PANE,"+ "+step,"Augmenter");
            button(slot+1,Material.LIME_STAINED_GLASS_PANE,"+ 1",action);
        }
        private void move(int slot,boolean allowed,Material color,String title,String target){
            if(allowed)button(slot,color,title,"Aller à "+target);
            else button(slot,Material.GRAY_STAINED_GLASS_PANE,title,"Impossible : "+target);
        }
        void progressionRow(){
            int i=progression.index(),w=Progression.WAVES,t=progression.tier();
            move(10,t>1,Material.RED_STAINED_GLASS_PANE,"« Tier précédent",t>1?"T"+(t-1)+" V1":"déjà au tier 1");
            move(11,i>0,Material.ORANGE_STAINED_GLASS_PANE,"‹ Vague précédente",i>0?Progression.label(i-1):"première vague");
            button(13,progression.boss()?Material.WITHER_SKELETON_SKULL:Material.TARGET,progression.label(),
                "Places de lutins pour 1 / 2 / 4 joueurs : "+decimal(waveBudget(1))+" / "+decimal(waveBudget(2))
                    +" / "+decimal(waveBudget(4))+(progression.boss()?" + le boss":"")+" • PV ×"+decimal(hpFactor(t))+" • dégâts ×"+decimal(damageFactor(t)),
                "Places en même temps : "+cap(1)+" / "+cap(2)+" / "+cap(4)+", les autres arrivent en renfort",
                "Record : "+Progression.label(progression.record())+" • on ne dépasse jamais le record",
                "Réglable pendant le répit, pas pendant un combat");
            boolean next=i<progression.record();
            move(15,next,Material.LIME_STAINED_GLASS_PANE,"Vague suivante ›",next?Progression.label(i+1):"pas encore atteinte");
            boolean nextTier=t*w<=progression.record();
            move(16,nextTier,Material.GREEN_STAINED_GLASS_PANE,"Tier suivant »",nextTier?"T"+(t+1)+" V1":"tier pas encore atteint");
        }
        void role(int slot,Material icon,Role r){
            double f=hpFactor(progression.tier()),fd=damageFactor(progression.tier());
            int from=Progression.from(r.id);
            String when=r==Role.CHEF?"Boss des tiers 1 à 4":r==Role.PERENOEL?"Boss final du tier 5":"Apparaît à partir du tier "+from;
            button(slot,icon,r.label+(r.boss()?" (boss)":""),when,
                "PV : "+decimal(baseHp(r))+" de base → "+decimal(baseHp(r)*f)+" en T"+progression.tier(),
                "Dégâts : "+decimal(baseDamage(r))+" de base → "+decimal(baseDamage(r)*fd)+" en T"+progression.tier()
                    +(r==Role.GLACE?" (fiole : ×2)":r==Role.ARTIFICIER?" (explosion)":""),
                "Attaque toutes les "+decimal(attackTicks(r)/20.0)+" s • vitesse "+decimal(r.speed)
                    +(r.boss()?" • adapté au nombre de joueurs":""),
                "PV et dégâts : à régler depuis la page d'administration");
        }
        void render(Player viewer){
            status();
            if(viewer.getGameMode()==GameMode.CREATIVE)button(47,Material.ARMOR_STAND,"Aperçu des lutins",
                "Fait apparaître les dix lutins devant toi","Clic droit : active un lutin et passe en survie",
                "Un combat de test à la fois, sans statistiques","Disponibles 10 min, visible en créatif seulement");
            else inv.setItem(47,null);
            button(48,Material.RECOVERY_COMPASS,"Terminer / reset du test","Retire tes lutins et projectiles de test","Retour en créatif ; relance ensuite le test si nécessaire");
            progressionRow();
            controls(22,Material.CLOCK,"Répit • "+clock.rest+" s","15 à 900 s entre deux vagues",15);
            controls(31,Material.IRON_SWORD,"Combat • "+clock.duration+" s max","30 à 300 s avant le rappel des lutins",15);
            ROLE_SLOTS.forEach((slot,r)->role(slot,r.icon,r));
            if(clock.stopped)button(45,Material.EMERALD_BLOCK,"Relancer les vagues","Reprend à "+progression.label(),
                "Commence par un répit de "+clock.rest+" s");
            else button(45,Material.REDSTONE_BLOCK,"Arrêter les vagues","Rappelle tous les lutins de la vague",
                "La vague en cours n'est pas comptée et sera rejouée");
            if(clock.stopped)button(46,Material.GRAY_STAINED_GLASS_PANE,"Suspendre","Indisponible : les vagues sont arrêtées");
            else if(paused())button(46,Material.LIME_DYE,"Reprendre","Le décompte et les lutins repartent là où ils étaient");
            else button(46,Material.PACKED_ICE,"Suspendre","Fige le décompte et les lutins sur place",
                "Les lutins restent présents mais ne bougent plus");
            button(50,Material.LEATHER_CHESTPLATE,wearingTestArmor(viewer)?"Retirer l'armure de test":"Équiper l'armure de test","Bloque tous les dégâts pendant un test","Affiche les dégâts que les coups auraient infligés");
            button(49,Material.GOAT_HORN,"Lancer maintenant","Lance "+progression.label(),"Disponible pendant le répit");
            button(53,Material.BARRIER,"Fermer","Réglages enregistrés automatiquement");
        }
    }
    private void openAdmin(CommandSender sender){
        if(!(sender instanceof Player p)){
            if(!sender.hasPermission("lutins.admin"))return;
            sender.sendMessage(phase()+" | "+progression.label()+" | Record "+Progression.label(progression.record())
                +" | Répit "+clock.rest+" s | Combat "+clock.duration+" s");
            return;
        }
        if(!admin(p)){help(p);return;}
        var menu=new AdminMenu();menu.render(p);p.openInventory(menu.inv);
    }
    @EventHandler public void drag(org.bukkit.event.inventory.InventoryDragEvent e){
        if(e.getView().getTopInventory().getHolder() instanceof AdminMenu)e.setCancelled(true);
    }
    @EventHandler public void click(org.bukkit.event.inventory.InventoryClickEvent e){
        if(!(e.getView().getTopInventory().getHolder() instanceof AdminMenu menu))return;
        e.setCancelled(true);
        if(!(e.getWhoClicked() instanceof Player p) || !admin(p))return;
        if(!e.isLeftClick() && !e.isRightClick())return;
        int slot=e.getRawSlot();
        if(slot<0 || slot>=menu.inv.getSize())return;
        boolean save=true;
        switch(slot){
            case 53 -> {
                Bukkit.getScheduler().runTask(this,()->{if(p.getOpenInventory().getTopInventory()==menu.inv)p.closeInventory();});
                return;
            }
            case 45 -> {
                if(clock.stopped){
                    clock.stopped=false;clock.enabled=true;
                    announce("Les vagues reprennent : "+progression.label()+" dans "+clock.rest+" s.");
                }else{
                    if(clock.active())report("arrêtée depuis le menu avec "+members.size()+" survivant(s)");
                    clock.enabled=false;clock.stopped=true;
                    retreat();
                    announce("Vagues arrêtées. Les lutins se retirent.");
                }
            }
            case 46 -> {
                if(clock.stopped)return;
                clock.enabled=!clock.enabled;
                freeze(!clock.enabled);
                announce(clock.enabled?"Les vagues reprennent.":"Vagues en pause. Les lutins sont figés.");
            }
            case 47 -> {
                if(p.getGameMode()!=GameMode.CREATIVE)return;
                int shown=preview(p);
                p.sendMessage(Component.text(shown+" lutin(s) en rang pendant 10 min. Clic droit sur un lutin pour le combattre.",GOLD));
                Bukkit.getScheduler().runTask(this,()->{if(p.getOpenInventory().getTopInventory()==menu.inv)p.closeInventory();});
                return;
            }
            case 48 -> {
                Bukkit.getScheduler().runTask(this,()->{
                    if(p.getOpenInventory().getTopInventory()==menu.inv)p.closeInventory();
                    resetPreview(p);
                });
                return;
            }
            case 50 -> {
                toggleTestArmor(p);
                menu.render(p);
                return;
            }
            case 49 -> {
                if(!clock.enabled || clock.active()){p.sendMessage("Attends le répit, reprends ou relance les vagues.");return;}
                startWave(p);
                save=false;
            }
            case 10,11,15,16 -> {
                if(clock.active()){p.sendMessage("Attends la fin de la vague pour changer de vague.");return;}
                int i=progression.index(),w=Progression.WAVES;
                boolean ok=switch(slot){
                    case 10 -> progression.selectTier(progression.tier()-1);
                    case 11 -> progression.select(i-1);
                    case 15 -> progression.select(i+1);
                    default -> progression.selectTier(progression.tier()+1);
                };
                if(!ok){p.sendMessage("Impossible : on ne dépasse jamais le record ("+Progression.label(progression.record())+").");return;}
                saveProgression();
                announce("Prochaine vague : "+progression.label());
                save=false;
            }
            case 36,37,38,39,40,41,42,43,44,51 -> {
                // PV et dégâts des lutins : réglés depuis la page d'administration, plus depuis ce menu.
                return;
            }
            default -> {
                if(!e.isLeftClick())return;
                int row=slot/9,delta=slot%9-4;
                if(row<2 || row>3 || delta==0 || Math.abs(delta)>2)return;
                int step=(Math.abs(delta)==2 || e.isShiftClick())?15:1;
                int change=Integer.signum(delta)*step;
                if(row==2)clock.rest=Math.clamp(clock.rest+change,15,900);
                if(row==3)clock.duration=Math.clamp(clock.duration+change,30,300);
            }
        }
        if(save)persist();
        for(var viewer:Bukkit.getOnlinePlayers())
            if(viewer.getOpenInventory().getTopInventory().getHolder() instanceof AdminMenu opened)opened.render(viewer);
        p.playSound(p.getLocation(),Sound.UI_BUTTON_CLICK,.6f,1.2f);
    }
}
