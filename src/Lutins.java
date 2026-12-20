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
import net.kyori.adventure.text.Component;
import static net.kyori.adventure.text.format.NamedTextColor.*;

public final class Lutins extends JavaPlugin implements Listener {
    enum Role {
        COUREUR("Coureur","coureur","coureur",Zombie.class,Material.RED_WOOL,.79,14,.345,3),
        TRAQUEUR("Traqueur","traqueur","traqueur",Zombie.class,Material.LIME_WOOL,.93,22,.265,4),
        COLOSSE("Colosse","colosse","colosse",Zombie.class,Material.PURPLE_WOOL,1.11,44,.215,7),
        // Ranged elves are skeletons: their bow AI keeps its distance. The bow is replaced by gifts or potions.
        GLACE("Lutin de glace","glace","glace",Skeleton.class,Material.LIGHT_BLUE_WOOL,.93,18,.25,2),
        ARTIFICIER("Artificier","artificier","artificier",Skeleton.class,Material.YELLOW_WOOL,.85,16,.25,4),
        VOLEUR("Voleur","voleur","voleur",Zombie.class,Material.BLACK_WOOL,.8,12,.33,2),
        DEMOLISSEUR("Démolisseur","demolisseur","demolisseur",Zombie.class,Material.ORANGE_WOOL,1.1,40,.22,6),
        // Vanilla snow golem look: the game cannot dress it without a client mod.
        BONHOMME("Bonhomme de neige","bonhomme",null,Snowman.class,Material.SNOW_BLOCK,1.3,30,.25,3),
        // Bosses: the Chef for tiers 1 to 4, the corrupted Santa for the final tier.
        CHEF("Chef des lutins","chef","colosse",Zombie.class,Material.WITHER_SKELETON_SKULL,1.5,120,.23,8),
        PERENOEL("Père Noël corrompu","perenoel","perenoel",Zombie.class,Material.CAKE,1.6,300,.24,12);
        static final List<Role> REGULAR=List.of(COUREUR,TRAQUEUR,COLOSSE,GLACE,ARTIFICIER,VOLEUR,DEMOLISSEUR,BONHOMME);
        /** The three original elves keep their row in the HUD. */
        static final List<Role> HUD=List.of(COUREUR,TRAQUEUR,COLOSSE);
        final String label,id,model;
        final Class<? extends Mob> type;
        final Material icon;
        final double scale,hp,speed,damage;
        Role(String label,String id,String model,Class<? extends Mob> type,Material icon,double scale,double hp,double speed,double damage){
            this.label=label;this.id=id;this.model=model;this.type=type;this.icon=icon;
            this.scale=scale;this.hp=hp;this.speed=speed;this.damage=damage;
        }
        boolean boss(){return this==CHEF || this==PERENOEL;}
        static Role of(String id){
            for(var r:values())if(r.id.equals(id))return r;
            return null;
        }
    }
    // Base health and damage, editable in /lutins-admin, before the tier multiplier.
    private double baseHp(Role r){return getConfig().getDouble("lutins."+r.id+".pv",r.hp);}
    private double baseDamage(Role r){return getConfig().getDouble("lutins."+r.id+".degats",r.damage);}
    private static String decimal(double v){
        return new java.text.DecimalFormat("0.##",java.text.DecimalFormatSymbols.getInstance(Locale.FRANCE)).format(v);
    }
    private NamespacedKey key;
    private World world;
    private File file;
    private YamlConfiguration stats;
    private boolean dirty;
    private HttpServer http;
    private String url;
    private byte[] hash;
    private final UUID packId=UUID.fromString("33c37ca5-e132-4c64-b180-46108b795444");

    @Override public void onEnable(){
        saveDefaultConfig();
        hudWidth=new NamespacedKey(this,"hud_width");
        hudHeight=new NamespacedKey(this,"hud_height");
        String name=getConfig().getString("monde","");
        world=name.isBlank()?Bukkit.getWorlds().getFirst():Bukkit.getWorld(name);
        if(world==null) throw new IllegalStateException("Monde absent : "+name);
        key=new NamespacedKey(this,"role");
        file=new File(getDataFolder(),"statistiques-"+world.getUID()+".yml");
        stats=YamlConfiguration.loadConfiguration(file);
        progression=new Progression(stats.getInt("progression.vague"),stats.getInt("progression.record"));
        try {startPack();} catch(Exception e){throw new IllegalStateException("Vérifier adresse, port et url-pack",e);}
        Bukkit.getPluginManager().registerEvents(this,this);
        waveKey=new NamespacedKey(this,"wave");
        damageKey=new NamespacedKey(this,"degats");
        giftKey=new NamespacedKey(this,"cadeau");
        clock=new WaveClock(getConfig().getInt("groupe",3),getConfig().getInt("intervalle",120),
            getConfig().getInt("duree-max",90),getConfig().getBoolean("vagues-actives",true));
        clock.stopped=!clock.enabled && getConfig().getBoolean("vagues-arretees",false);
        Bukkit.getScheduler().runTask(this,()->world.getEntitiesByClass(Mob.class).forEach(this::checkLoaded));
        Bukkit.getScheduler().runTaskTimer(this,this::advance,20,20);
        Bukkit.getScheduler().runTaskTimer(this,this::behaviours,20,20);
        Bukkit.getScheduler().runTaskTimer(this,this::display,20,20);
        Bukkit.getScheduler().runTaskTimer(this,this::saveStats,100,100);
        getLogger().info("Lutins actifs sur "+world.getName()+" | Pack "+url+" | "+progression.label()
            +" | Record "+Progression.label(progression.record()));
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
        for(var p:Bukkit.getOnlinePlayers())if(p.getOpenInventory().getTopInventory().getHolder() instanceof AdminMenu)p.closeInventory();
        if(http!=null)http.stop(0);
        if(bossBar!=null)bossBar.removeAll();
        saveStats();
    }
    private void saveStats(){
        if(!dirty)return;
        try {stats.save(file);dirty=false;}catch(IOException e){getLogger().warning(e.toString());}
    }
    @EventHandler public void join(PlayerJoinEvent e){
        Player p=e.getPlayer();
        // Other PCs cannot reach the loopback address: they get the same pack from the GitHub release
        // of this version. Both files are identical, so the embedded pack hash is valid for both.
        String from=remote(p)?"https://github.com/fabmtx34/la-nuit-des-lutins/releases/download/v"
            +getPluginMeta().getVersion()+"/lutins.zip":url;
        p.addResourcePack(packId,from,hash,"Accepte le pack pour voir les lutins de Noël.",true);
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
    private Role role(Entity e){
        if(!(e instanceof Mob))return null;
        String id=e.getPersistentDataContainer().get(key,PersistentDataType.STRING);
        return id==null?null:Role.of(id);
    }
    private void change(Role r,String type){
        String path=r.id+"."+type;
        stats.set(path,stats.getInt(path)+1);
        dirty=true;
    }
    private int count(Role r,String type){return stats.getInt(r.id+"."+type);}
    private Component summary(){
        int a=count(Role.COUREUR,"apparus"),b=count(Role.TRAQUEUR,"apparus"),c=count(Role.COLOSSE,"apparus");
        int all=0;
        for(var r:Role.values())all+=count(r,"apparus");
        return Component.text("Lutins apparus : "+all,GOLD)
            .append(Component.text("   Coureurs "+a,RED)).append(Component.text("   Traqueurs "+b,GREEN))
            .append(Component.text("   Colosses "+c,LIGHT_PURPLE));
    }
    private final Set<UUID> ready=new HashSet<>();
    private NamespacedKey hudWidth, hudHeight;
    @EventHandler public void quit(PlayerQuitEvent e){ready.remove(e.getPlayer().getUniqueId());}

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
            case VOLEUR -> 0xc1bfd2;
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
        lines.add(row("TOTAL",number(living),number(killed)));colors.add(0xfff9e7);
        boolean urgent=clock.enabled && !clock.active() && targets && clock.remaining()<=10;
        lines.add(clock.countdown(targets,false));colors.add(urgent?0xff6564:0xfff9e7);
        lines.add(String.format(Locale.ROOT,"%-17s%6s","T"+progression.tier()+" VAGUE "+progression.wave()+"/"+Progression.WAVES,
            progression.boss()?"BOSS":""));
        colors.add(progression.boss()?0xff6564:0xffc14b);
        // One font per line, 10 pixels apart: noel:h166 is the top line, noel:h46 the 13th.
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
    private void configureHud(Player p,String[] args){
        var data=p.getPersistentDataContainer();
        if(args.length==2 && args[1].equalsIgnoreCase("off")){
            data.set(hudWidth,PersistentDataType.INTEGER,0);
            p.sendActionBar(Component.empty());return;
        }
        if(args.length>1){
            p.sendMessage("Position automatique. /lutins hud pour afficher ou /lutins hud off pour masquer.");return;
        }
        data.set(hudWidth,PersistentDataType.INTEGER,426);
        data.set(hudHeight,PersistentDataType.INTEGER,240);
        p.sendMessage("Tableau en haut à droite • position automatique");
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command cmd,String label,String[] args){
        var choices=new ArrayList<String>();
        if(cmd.getName().equalsIgnoreCase("lutins-admin"))return choices;
        if(args.length==1 && sender instanceof Player p){
            choices.add("hud");
            if(admin(p))choices.add("admin");
            if(tester(p))choices.add("test");
        }else if(args.length==2 && args[0].equalsIgnoreCase("hud"))choices.add("off");
        if(args.length>0)choices.removeIf(choice->!choice.startsWith(args[args.length-1].toLowerCase(Locale.ROOT)));
        return choices;
    }
    @Override public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args){
        if(cmd.getName().equalsIgnoreCase("lutins-admin") || (args.length>0 && args[0].equalsIgnoreCase("admin"))){
            openAdmin(sender);
            return true;
        }
        if(args.length>0 && args[0].equalsIgnoreCase("hud") && sender instanceof Player p){configureHud(p,args);return true;}
        if(args.length>0 && args[0].equalsIgnoreCase("test") && tester(sender)){
            if(world.getDifficulty()==Difficulty.PEACEFUL){sender.sendMessage("Le mode paisible bloque les lutins.");return true;}
            if(sender instanceof Player p && p.getWorld()==world){
                for(var r:Role.REGULAR)spawnNear(p,r,null,false);
            } else if(!(sender instanceof Player) && args.length==4){
                Location pos;
                try { pos=new Location(world,Integer.parseInt(args[1]),Integer.parseInt(args[2]),Integer.parseInt(args[3])); }
                catch(NumberFormatException e){sender.sendMessage("Coordonnées entières requises");return true;}
                for(var r:Role.REGULAR)spawn(pos.add(2,0,0),r,null,false);
            }
        }
        sender.sendMessage(summary());
        for(var r:Role.values()){
            int n=count(r,"apparus"),d=count(r,"morts"),g=count(r,"disparus");
            sender.sendMessage(r.label+" | Apparus "+n+" | En vie "+(n-d-g)+" | Morts "+d+" | Disparus "+g);
        }
        return true;
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGH)
    public void filter(CreatureSpawnEvent e){
        if(e.getEntity().getWorld()==world && e.getEntity() instanceof Enemy && role(e.getEntity())==null)e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true)
    public void convert(EntityTransformEvent e){if(role(e.getEntity())!=null)e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true,priority=EventPriority.MONITOR)
    public void hit(EntityDamageByEntityEvent e){
        // The thief takes the item in hand once, then runs away. Slowness is now the ice elf's job.
        if(role(e.getDamager())!=Role.VOLEUR || !(e.getDamager() instanceof Mob thief)
            || !(e.getEntity() instanceof Player p) || e.getFinalDamage()<=0 || thieves.containsKey(thief.getUniqueId()))return;
        var hand=p.getInventory().getItemInMainHand();
        if(hand.getType().isAir())return;
        thieves.put(thief.getUniqueId(),hand.clone());
        p.getInventory().setItemInMainHand(null);
        thief.getEquipment().setItemInMainHand(hand.clone());
        thief.getEquipment().setItemInMainHandDropChance(0f);
        thief.setTarget(null);
        thief.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,20*120,1));
        p.sendMessage(Component.text("Un lutin voleur t'a pris ",GOLD).append(hand.effectiveName())
            .append(Component.text(" ! Tue-le avant la fin de la vague pour le récupérer.",GOLD)));
        p.playSound(p.getLocation(),Sound.ENTITY_ITEM_PICKUP,1f,.6f);
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.MONITOR)
    public void death(EntityDeathEvent e){
        var r=role(e.getEntity());
        if(r==null || preview(e.getEntity()))return;
        change(r,"morts");
        if(members.remove(e.getEntity().getUniqueId())){waveKilled++;waveDead.merge(r,1,Integer::sum);}
        forget(e.getEntity(),true,e);
        if(e.getEntity().getUniqueId().equals(boss)){
            clearBoss();
            announce(r.label+" est vaincu !");
        }
    }
    @EventHandler public void removed(EntityRemoveEvent e){
        var r=role(e.getEntity());
        var cause=e.getCause();
        if(r==null || preview(e.getEntity()) || cause==EntityRemoveEvent.Cause.UNLOAD || cause==EntityRemoveEvent.Cause.DEATH)return;
        change(r,"disparus");
        forget(e.getEntity(),false,null);
        // A wave member that vanishes without dying is recorded with its cause.
        if(e.getEntity().getUniqueId().equals(boss))clearBoss();
        if(members.remove(e.getEntity().getUniqueId())){
            waveLost.merge(cause.name(),1,Integer::sum);
            getLogger().info("Vague "+waveName+" : lutin "+r.id+" retiré sans mourir ("+cause.name()+")");
        }
    }
    // Health bar shown above the head as the custom name, updated on damage and healing.
    private void healthBar(LivingEntity e,Role r,double health){
        double max=e.getAttribute(Attribute.MAX_HEALTH).getValue(),ratio=Math.clamp(health/max,0,1);
        int filled=health<=0?0:Math.max(1,(int)Math.ceil(10*ratio));
        var color=ratio>.5?GREEN:ratio>.25?YELLOW:RED;
        e.customName(Component.text(r.label+" ",r.boss()?RED:WHITE)
            .append(Component.text("■".repeat(filled),color))
            .append(Component.text("■".repeat(10-filled),DARK_GRAY))
            .append(Component.text(" "+(int)Math.ceil(Math.max(0,health)),GRAY)));
        e.setCustomNameVisible(true);
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.MONITOR)
    public void damaged(EntityDamageEvent e){
        if(e.getEntity() instanceof LivingEntity l && role(l) instanceof Role r)
            healthBar(l,r,l.getHealth()-e.getFinalDamage());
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
    @EventHandler public void playerDeath(PlayerDeathEvent e){
        if(e.getEntity().getLastDamageCause() instanceof EntityDamageByEntityEvent d && source(d.getDamager()) instanceof Role r)
            e.deathMessage(Component.text(e.getEntity().getName()+" a été tué par "+killer(r),RED));
    }
    // Elves never hurt each other: gifts, potions and snowballs only hit players and their allies.
    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGH)
    public void friendly(EntityDamageByEntityEvent e){
        if(role(e.getEntity())!=null && source(e.getDamager())!=null)e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true)
    public void splash(PotionSplashEvent e){
        if(source(e.getEntity())==null)return;
        for(var t:e.getAffectedEntities())if(role(t)!=null)e.setIntensity(t,0);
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
        if(r==Role.BONHOMME && e.getTarget()!=null && !(e.getTarget() instanceof Player))e.setCancelled(true);
        if(r==Role.VOLEUR && thieves.containsKey(e.getEntity().getUniqueId()) && e.getTarget()!=null)e.setCancelled(true);
    }

    private void attribute(LivingEntity e,Attribute a,double value){
        var instance=e.getAttribute(a);
        if(instance!=null)instance.setBaseValue(value);
    }
    private ItemStack prop(Material type,String model){
        var stack=new ItemStack(type);
        var meta=stack.getItemMeta();
        meta.setItemModel(NamespacedKey.minecraft(model));
        stack.setItemMeta(meta);
        return stack;
    }
    private void dress(Mob m,Role r){
        m.getPersistentDataContainer().set(key,PersistentDataType.STRING,r.id);
        m.setCanPickupItems(false);m.setRemoveWhenFarAway(true);
        if(m instanceof Zombie z){z.setAdult();z.setShouldBurnInDay(false);}
        if(m instanceof AbstractSkeleton sk)sk.setShouldBurnInDay(false);
        if(m instanceof Snowman snow)snow.setDerp(false);
        double factor=progression.multiplier(),hp=Math.max(1,baseHp(r)*factor),damage=Math.max(0,baseDamage(r)*factor);
        attribute(m,Attribute.SCALE,r.scale);
        attribute(m,Attribute.MAX_HEALTH,hp);m.setHealth(hp);
        healthBar(m,r,hp);
        attribute(m,Attribute.MOVEMENT_SPEED,r.speed);
        attribute(m,Attribute.ATTACK_DAMAGE,damage);
        attribute(m,Attribute.FOLLOW_RANGE,48);
        // Damage of thrown gifts, potions and snowballs.
        m.getPersistentDataContainer().set(damageKey,PersistentDataType.DOUBLE,damage);
        if(r==Role.COLOSSE || r==Role.DEMOLISSEUR)attribute(m,Attribute.ATTACK_KNOCKBACK,2);
        if(r.boss()){
            attribute(m,Attribute.ATTACK_KNOCKBACK,3);
            // No knockback resistance: the boss must recoil when hit, like the other elves.
            attribute(m,Attribute.KNOCKBACK_RESISTANCE,0);
            m.setGlowing(true);
        }
        if(r.model==null)return;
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
            case ARTIFICIER -> prop(Material.BOW,"red_shulker_box");
            case GLACE -> prop(Material.BOW,"splash_potion");
            case DEMOLISSEUR -> prop(Material.STICK,"iron_axe");
            default -> null;
        };
        if(hand!=null){eq.setItemInMainHand(hand);eq.setItemInMainHandDropChance(0f);}
    }
    private boolean spawn(Location pos,Role r,Player target,boolean auto){
        Mob z=world.spawn(pos,r.type,CreatureSpawnEvent.SpawnReason.CUSTOM,false,m->{
            dress(m,r);
            // Wave elves must not despawn when the player dies or moves away:
            // that ended waves silently. The max combat time recalls them instead.
            m.setRemoveWhenFarAway(!auto);
            m.getPersistentDataContainer().set(waveKey,PersistentDataType.STRING,auto?"auto":"manual");
        });
        if(!z.isValid())return false;
        if(auto){members.add(z.getUniqueId());memberRole.put(z.getUniqueId(),r);}
        if(auto && r.boss())boss=z.getUniqueId();
        track(z,r);
        change(r,"apparus");
        if(target!=null)z.setTarget(target);
        return true;
    }

    // ---- Special behaviours ------------------------------------------------------------------
    private NamespacedKey damageKey,giftKey;
    /** Loaded elves with a periodic behaviour: demolisher, snowman, corrupted Santa. */
    private final Map<UUID,Role> specials=new HashMap<>();
    /** Thieves and the item they took. The item drops on death and is lost if the thief retreats. */
    private final Map<UUID,ItemStack> thieves=new HashMap<>();
    private final Map<UUID,Long> lastThrow=new HashMap<>();
    private int ticks;
    private void track(Entity e,Role r){
        if(r==Role.DEMOLISSEUR || r==Role.BONHOMME || r==Role.PERENOEL)specials.put(e.getUniqueId(),r);
    }
    private void forget(Entity e,boolean died,EntityDeathEvent death){
        UUID id=e.getUniqueId();
        specials.remove(id);lastThrow.remove(id);
        var stolen=thieves.remove(id);
        if(stolen==null)return;
        if(died && death!=null)death.getDrops().add(stolen);
        else getLogger().info("Un lutin voleur est parti avec "+stolen.getType()+" x"+stolen.getAmount());
    }
    private static boolean fragile(Material m){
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
            if(fragile(block.getType()))block.breakNaturally();
        }
    }
    // Ranged elves: the skeleton decides when to shoot, the plugin replaces the arrow.
    @EventHandler(ignoreCancelled=true)
    public void shoot(EntityShootBowEvent e){
        var r=role(e.getEntity());
        if(r!=Role.GLACE && r!=Role.ARTIFICIER)return;
        e.setCancelled(true);
        if(!(e.getEntity() instanceof Mob m) || !(m.getTarget() instanceof LivingEntity target))return;
        long now=world.getGameTime();
        if(now-lastThrow.getOrDefault(m.getUniqueId(),-1000L)<(r==Role.GLACE?60:70))return;
        lastThrow.put(m.getUniqueId(),now);
        var from=m.getEyeLocation().toVector();
        var to=target.getEyeLocation().toVector().subtract(new org.bukkit.util.Vector(0,.4,0));
        var dir=to.clone().subtract(from);
        double flat=Math.hypot(dir.getX(),dir.getZ());
        dir.setY(dir.getY()+flat*.2).normalize().multiply(.75+flat*.02);
        if(r==Role.GLACE){
            var potion=m.launchProjectile(ThrownPotion.class,dir);
            var item=new ItemStack(Material.SPLASH_POTION);
            var meta=(org.bukkit.inventory.meta.PotionMeta)item.getItemMeta();
            int strong=progression.tier()>=3?1:0;
            double roll=ThreadLocalRandom.current().nextDouble();
            if(roll<.6)meta.addCustomEffect(new PotionEffect(PotionEffectType.SLOWNESS,120,strong),true);
            else if(roll<.8)meta.addCustomEffect(new PotionEffect(PotionEffectType.POISON,100,0),true);
            else meta.addCustomEffect(new PotionEffect(PotionEffectType.INSTANT_DAMAGE,1,progression.tier()>=4?1:0),true);
            meta.setColor(Color.fromRGB(0x6fc3e8));
            item.setItemMeta(meta);
            potion.setItem(item);
            world.playSound(m.getLocation(),Sound.ENTITY_WITCH_THROW,1f,1.2f);
        }else{
            var gift=m.launchProjectile(Snowball.class,dir);
            gift.setItem(new ItemStack(Material.RED_SHULKER_BOX));
            gift.getPersistentDataContainer().set(giftKey,PersistentDataType.BYTE,(byte)1);
            world.playSound(m.getLocation(),Sound.ENTITY_SNOWBALL_THROW,1f,.6f);
        }
    }
    @EventHandler public void projectileHit(ProjectileHitEvent e){
        var p=e.getEntity();
        if(!(p.getShooter() instanceof Mob shooter) || !(p instanceof Snowball))return;
        var r=role(shooter);
        double damage=shooter.getPersistentDataContainer().getOrDefault(damageKey,PersistentDataType.DOUBLE,2.0);
        if(r==Role.ARTIFICIER && p.getPersistentDataContainer().has(giftKey)){
            var at=p.getLocation();
            // Weak explosion without block damage, then only fragile blocks break.
            world.createExplosion(at,1.6f+.2f*(progression.tier()-1),false,false,shooter);
            breakFragile(at,1);
        }else if(r==Role.BONHOMME && e.getHitEntity() instanceof Player target){
            target.damage(damage,shooter);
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
                case PERENOEL -> {if(ticks%15==0 && m.getTarget()!=null)summon(m);}
                default -> {}
            }
        }
        for(var id:List.copyOf(thieves.keySet())){
            if(!(Bukkit.getEntity(id) instanceof Mob m) || !m.isAware())continue;
            m.setTarget(null);
            m.getLocation().getNearbyPlayers(32).stream()
                .min(Comparator.comparingDouble(p->p.getLocation().distanceSquared(m.getLocation())))
                .ifPresent(p->{
                    var away=m.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
                    if(away.lengthSquared()<.01)away=new org.bukkit.util.Vector(1,0,0);
                    m.getPathfinder().moveTo(m.getLocation().add(away.normalize().multiply(10)),1.3);
                });
        }
    }
    private void demolish(Mob m){
        if(!(m.getTarget() instanceof LivingEntity target))return;
        var dir=target.getLocation().toVector().subtract(m.getLocation().toVector()).setY(0);
        if(dir.lengthSquared()<2.5)return;
        var front=m.getLocation().add(dir.normalize().multiply(.9)).getBlock();
        for(int dy=0;dy<3;dy++){
            var block=front.getRelative(0,dy,0);
            if(!fragile(block.getType()))continue;
            block.breakNaturally();
            world.playSound(block.getLocation(),Sound.ENTITY_ZOMBIE_BREAK_WOODEN_DOOR,.8f,1f);
            return;
        }
    }
    // The corrupted Santa calls two Coureurs every 15 seconds. They join the wave.
    private void summon(Mob santa){
        var rng=ThreadLocalRandom.current();
        int called=0;
        for(int i=0;i<10 && called<2;i++){
            var pos=santa.getLocation().getBlock().getRelative(rng.nextInt(-3,4),0,rng.nextInt(-3,4));
            for(int dy=-1;dy<=1;dy++){
                var feet=pos.getRelative(0,dy,0);
                if(feet.isPassable() && feet.getRelative(0,1,0).isPassable() && feet.getRelative(0,-1,0).getType().isSolid()){
                    boolean auto=members.contains(santa.getUniqueId());
                    if(spawn(feet.getLocation().add(.5,0,.5),Role.COUREUR,santa.getTarget() instanceof Player p?p:null,auto)){
                        called++;
                        if(auto)waveSize++;
                    }
                    break;
                }
            }
        }
        if(called>0)world.playSound(santa.getLocation(),Sound.ENTITY_EVOKER_PREPARE_SUMMON,1f,.8f);
    }
    private Location spawnNear(Player p,Role role,Location leader,boolean auto){
        var rng=ThreadLocalRandom.current();
        for(int i=0;i<12;i++){
            double angle=rng.nextDouble()*2*Math.PI;
            int distance=rng.nextInt(24,36);
            int x=p.getLocation().getBlockX()+(int)Math.round(Math.cos(angle)*distance);
            int z=p.getLocation().getBlockZ()+(int)Math.round(Math.sin(angle)*distance);
            if(leader!=null){x=leader.getBlockX()+rng.nextInt(-4,5);z=leader.getBlockZ()+rng.nextInt(-4,5);}
            if(!world.isChunkLoaded(x>>4,z>>4))continue;
            var ground=world.getHighestBlockAt(x,z,HeightMap.MOTION_BLOCKING_NO_LEAVES);
            var pos=ground.getLocation().add(.5,1,.5);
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
    // Current wave report, written to the console when the wave ends.
    private String waveName="";
    private int wave,waveSize,waveKilled;
    private Progression progression;
    // Tier boss of the current wave, with its health bar shown to every player of the world.
    private UUID boss;
    private org.bukkit.boss.BossBar bossBar;
    private long waveStart;
    private final Map<String,Integer> waveLost=new TreeMap<>();
    private boolean eligible(Player p){
        return p.getWorld()==world && ready.contains(p.getUniqueId()) && !p.isDead()
            && (p.getGameMode()==GameMode.SURVIVAL || p.getGameMode()==GameMode.ADVENTURE);
    }
    private boolean canSpawn(){
        return world.getDifficulty()!=Difficulty.PEACEFUL && Boolean.TRUE.equals(world.getGameRuleValue(GameRules.SPAWN_MOBS));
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
        switch(clock.second(targets,!members.isEmpty())){
            case START -> startWave(null);
            case END -> {
                int lost=waveLost.values().stream().mapToInt(Integer::intValue).sum();
                // A wave counts only if the players killed elves. Vanished elves alone do not unlock anything.
                if(waveKilled>0){
                    report("réussie");
                    int tier=progression.tier();
                    progression.win();
                    saveProgression();
                    if(progression.tier()>tier)announce("Tier "+tier+" terminé ! Tier "+progression.tier()+" débloqué.");
                    announce("Vague réussie"+(lost>0?" ("+lost+" lutin(s) disparu(s) sans combat)":"")
                        +". Prochaine : "+progression.label()+" dans "+clock.rest+" s.");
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
    }
    private void clearBoss(){
        if(bossBar!=null)bossBar.removeAll();
        bossBar=null;boss=null;
    }
    private void report(String outcome){
        long seconds=(System.currentTimeMillis()-waveStart)/1000;
        getLogger().info("Vague "+waveName+" "+outcome+" après "+seconds+" s : "+waveSize+" apparu(s), "
            +waveKilled+" tué(s), disparus sans mourir "+(waveLost.isEmpty()?"aucun":waveLost));
    }
    private void retreat(){
        // Clear first so the removal events below are not counted as losses.
        var ids=List.copyOf(members);
        members.clear();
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
        if("manual".equals(e.getPersistentDataContainer().get(waveKey,PersistentDataType.STRING)))return;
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
        int size=progression.size();
        var groups=new ArrayList<Player>();
        for(var p:targets){
            if(groups.stream().noneMatch(g->g.getLocation().distanceSquared(p.getLocation())<64*64))groups.add(p);
            if(groups.size()>=size)break;
        }
        var centers=new HashMap<UUID,Location>();
        memberRole.clear();waveDead.clear();
        // The boss comes first, its escort gathers around it.
        if(progression.boss()){
            Player p=groups.getFirst();
            Location pos=spawnNear(p,Role.of(progression.bossType()),null,true);
            if(pos!=null)centers.put(p.getUniqueId(),pos);
        }
        for(int i=0;i<size;i++){
            Player p=groups.get(i%groups.size());
            Role r=Role.of(progression.pick(ThreadLocalRandom.current().nextDouble()));
            Location pos=spawnNear(p,r,centers.get(p.getUniqueId()),true);
            if(pos!=null)centers.putIfAbsent(p.getUniqueId(),pos);
        }
        if(members.isEmpty()){
            if(admin!=null)admin.sendMessage("Aucun emplacement libre. Essaie en surface sur un terrain dégagé.");
            return;
        }
        clock.begin();
        wave++;waveName=Progression.label(progression.index());
        waveSize=members.size();waveKilled=0;waveLost.clear();waveStart=System.currentTimeMillis();
        getLogger().info("Vague "+waveName+" (n° "+wave+" depuis le démarrage) : "+waveSize+" lutin(s) pour "
            +targets.size()+" joueur(s), PV et dégâts ×"+decimal(progression.multiplier())+(boss!=null?", avec boss":""));
        for(var p:targets)p.playSound(p.getLocation(),Sound.BLOCK_BELL_USE,.6f,1.5f);
        if(boss!=null){
            bossBar=Bukkit.createBossBar(Role.of(progression.bossType()).label+" • Tier "+progression.tier(),
                org.bukkit.boss.BarColor.RED,org.bukkit.boss.BarStyle.SEGMENTED_10);
            for(var p:world.getPlayers()){
                bossBar.addPlayer(p);
                p.playSound(p.getLocation(),Sound.ENTITY_RAVAGER_ROAR,.8f,.8f);
            }
        }
        announce("Début de vague "+progression.label()+" • "+members.size()+" lutin(s) en approche !"
            +(boss!=null?(progression.tier()==Progression.TIERS?" Le Père Noël corrompu arrive !":" Le Chef des lutins mène l'attaque !"):""));
    }

    /** /lutins test: operators, and the administrators listed in the configuration. */
    private boolean tester(CommandSender s){
        return s.hasPermission("lutins.test") || s instanceof Player p && admin(p);
    }
    private boolean admin(Player p){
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
    private boolean preview(Entity e){
        return "apercu".equals(e.getPersistentDataContainer().get(waveKey,PersistentDataType.STRING));
    }
    /** A free spot for an elf near a position: two passable blocks above a solid one. */
    private Location ground(Location around){
        var column=around.getBlock();
        for(int dy=3;dy>=-4;dy--){
            var feet=column.getRelative(0,dy,0);
            if(feet.isPassable() && feet.getRelative(0,1,0).isPassable() && feet.getRelative(0,-1,0).getType().isSolid())
                return feet.getLocation().add(.5,0,.5);
        }
        return null;
    }
    /**
     * Creative preview from the admin menu: the ten elves in a row in front of the player, frozen and
     * invulnerable. They are not counted in the statistics and disappear after 60 seconds.
     */
    private int preview(Player p){
        var dir=p.getLocation().getDirection().setY(0);
        if(dir.lengthSquared()<1e-4)dir=new org.bukkit.util.Vector(0,0,1);
        dir.normalize();
        var side=new org.bukkit.util.Vector(-dir.getZ(),0,dir.getX());
        var roles=Role.values();
        int shown=0;
        for(int i=0;i<roles.length;i++){
            Role r=roles[i];
            var spot=ground(p.getLocation().add(dir.clone().multiply(7)).add(side.clone().multiply((i-(roles.length-1)/2.0)*2.4)));
            if(spot==null)continue;
            spot.setDirection(p.getLocation().toVector().subtract(spot.toVector()));
            Mob m=world.spawn(spot,r.type,CreatureSpawnEvent.SpawnReason.CUSTOM,false,e->{
                dress(e,r);
                e.getPersistentDataContainer().set(waveKey,PersistentDataType.STRING,"apercu");
                e.setAware(false);e.setInvulnerable(true);e.setPersistent(false);e.setSilent(true);
            });
            if(!m.isValid())continue;
            shown++;
            Bukkit.getScheduler().runTaskLater(this,()->{if(m.isValid())m.remove();},20*60);
        }
        return shown;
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
                progression.size()+" lutin(s)"+(progression.boss()?" + le Chef":"")+" • PV et dégâts ×"+decimal(progression.multiplier()),
                "Record : "+Progression.label(progression.record())+" • on ne dépasse jamais le record",
                "Réglable pendant le répit, pas pendant un combat");
            boolean next=i<progression.record();
            move(15,next,Material.LIME_STAINED_GLASS_PANE,"Vague suivante ›",next?Progression.label(i+1):"pas encore atteinte");
            boolean nextTier=t*w<=progression.record();
            move(16,nextTier,Material.GREEN_STAINED_GLASS_PANE,"Tier suivant »",nextTier?"T"+(t+1)+" V1":"tier pas encore atteint");
        }
        void role(int slot,Material icon,Role r){
            double f=progression.multiplier();
            int step=r.boss()?10:2;
            int from=Progression.from(r.id);
            String when=r==Role.CHEF?"Boss des tiers 1 à 4":r==Role.PERENOEL?"Boss final du tier 5":"Apparaît à partir du tier "+from;
            button(slot,icon,r.label+(r.boss()?" (boss)":""),when,
                "PV : "+decimal(baseHp(r))+" de base → "+decimal(baseHp(r)*f)+" en T"+progression.tier(),
                "Dégâts : "+decimal(baseDamage(r))+" de base → "+decimal(baseDamage(r)*f)+" en T"+progression.tier(),
                "Clic gauche / droit : PV + / − "+step,
                "Maj + clic gauche / droit : dégâts + / − 1",
                "S'applique aux prochains lutins");
        }
        void render(Player viewer){
            status();
            if(viewer.getGameMode()==GameMode.CREATIVE)button(47,Material.ARMOR_STAND,"Aperçu des lutins",
                "Fait apparaître les dix lutins devant toi","Immobiles et invulnérables, ils disparaissent après 60 s",
                "Ils ne comptent pas dans les statistiques","Visible en mode créatif seulement");
            else inv.setItem(47,null);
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
        if(!admin(p)){p.sendMessage("Accès réservé aux administrateurs des vagues.");return;}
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
                p.sendMessage(Component.text(shown+" lutin(s) en aperçu devant toi pendant 60 s.",GOLD));
                Bukkit.getScheduler().runTask(this,()->{if(p.getOpenInventory().getTopInventory()==menu.inv)p.closeInventory();});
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
                Role r=ROLE_SLOTS.get(slot);
                int sign=e.isLeftClick()?1:-1;
                if(e.isShiftClick())getConfig().set("lutins."+r.id+".degats",Math.clamp(baseDamage(r)+sign,0,100));
                else getConfig().set("lutins."+r.id+".pv",Math.clamp(baseHp(r)+sign*(r.boss()?10:2),1,1000));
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
