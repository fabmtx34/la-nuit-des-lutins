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
        COUREUR("Coureur",.79,14,.345,3), TRAQUEUR("Traqueur",.93,22,.265,4), COLOSSE("Colosse",1.11,44,.215,7);
        final String label,id;
        final double scale,hp,speed,damage;
        Role(String label,double scale,double hp,double speed,double damage){
            this.label=label;this.id=label.toLowerCase(Locale.ROOT);
            this.scale=scale;this.hp=hp;this.speed=speed;this.damage=damage;
        }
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
        try {startPack();} catch(Exception e){throw new IllegalStateException("Vérifier adresse, port et url-pack",e);}
        Bukkit.getPluginManager().registerEvents(this,this);
        long period=20L*Math.max(5,getConfig().getInt("intervalle",30));
        Bukkit.getScheduler().runTaskTimer(this,this::wave,period,period);
        Bukkit.getScheduler().runTaskTimer(this,this::display,20,20);
        Bukkit.getScheduler().runTaskTimer(this,this::saveStats,100,100);
        getLogger().info("Lutins actifs sur "+world.getName()+" | Pack "+url);
    }
    private void startPack() throws Exception {
        byte[] zip;
        try(var in=Objects.requireNonNull(getResource("lutins.zip"))){zip=in.readAllBytes();}
        hash=MessageDigest.getInstance("SHA-1").digest(zip);
        url=getConfig().getString("url-pack","").trim();
        if(url.equals("https://github.com/fabmtx34/la-nuit-des-lutins/releases/download/v1.0.0/lutins.zip"))
            url="https://github.com/fabmtx34/la-nuit-des-lutins/releases/download/v1.1.0/lutins.zip";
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
    @Override public void onDisable(){if(http!=null)http.stop(0);saveStats();}
    private void saveStats(){
        if(!dirty)return;
        try {stats.save(file);dirty=false;}catch(IOException e){getLogger().warning(e.toString());}
    }
    @EventHandler public void join(PlayerJoinEvent e){
        e.getPlayer().addResourcePack(packId,url,hash,"Accepte le pack pour voir les lutins de Noël.",true);
    }
    @EventHandler public void status(PlayerResourcePackStatusEvent e){
        if(!packId.equals(e.getID()))return;
        if(e.getStatus()==PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED)ready.add(e.getPlayer().getUniqueId());
        getLogger().info("Pack "+e.getPlayer().getName()+" : "+e.getStatus());
    }
    private Role role(Entity e){
        if(!(e instanceof Zombie))return null;
        String id=e.getPersistentDataContainer().get(key,PersistentDataType.STRING);
        if(id!=null)for(var r:Role.values())if(r.id.equals(id))return r;
        return null;
    }
    private void change(Role r,String type){
        String path=r.id+"."+type;
        stats.set(path,stats.getInt(path)+1);
        dirty=true;
    }
    private int count(Role r,String type){return stats.getInt(r.id+"."+type);}
    private Component summary(){
        int a=count(Role.COUREUR,"apparus"),b=count(Role.TRAQUEUR,"apparus"),c=count(Role.COLOSSE,"apparus");
        return Component.text("Lutins apparus : "+(a+b+c),GOLD)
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
    private static String row(String name,String appeared,String alive){
        return String.format(Locale.ROOT,"%-8s %7s %6s",name,appeared,alive);
    }
    private Component panel(int width,int height){
        int up=Math.clamp((height-240)/10,0,8)*10+166;
        int x=width/2-96;
        int total=0,living=0;
        String[] lines={row("LUTIN","APPARUS","EN VIE"),"","","",""};
        var colors=List.of(WHITE,RED,GREEN,LIGHT_PURPLE,GOLD);
        for(var r:Role.values()){
            int n=count(r,"apparus"),alive=n-count(r,"morts")-count(r,"disparus");
            lines[r.ordinal()+1]=row(r.label.toUpperCase(Locale.ROOT),number(n),number(alive));
            total+=n;living+=alive;
        }
        lines[4]=row("TOTAL",number(total),number(living));
        var result=Component.text();
        result.append(shift(x));
        for(int i=0;i<lines.length;i++){
            if(i>0)result.append(shift(-88));
            result.append(Component.text(lines[i],colors.get(i))
                .font(net.kyori.adventure.key.Key.key("noel:h"+(up-10*i))));
        }
        return result.append(shift(-x-88)).build();
    }
    private void display(){
        var panels=new HashMap<Integer,Component>();
        for(var p:world.getPlayers()){
            if(!ready.contains(p.getUniqueId()))continue;
            var data=p.getPersistentDataContainer();
            int w=data.getOrDefault(hudWidth,PersistentDataType.INTEGER,426);
            int h=data.getOrDefault(hudHeight,PersistentDataType.INTEGER,240);
            if(w>0)p.sendActionBar(panels.computeIfAbsent(w*10000+h,k->panel(w,h)));
        }
    }
    private void configureHud(Player p,String[] args){
        var data=p.getPersistentDataContainer();
        if(args.length==2 && args[1].equalsIgnoreCase("off")){
            data.set(hudWidth,PersistentDataType.INTEGER,0);
            p.sendActionBar(Component.empty());return;
        }
        int w=426,h=240;
        if(args.length==3 || args.length==4){
            try{
                int scale=args.length==4?Integer.parseInt(args[3]):1;
                if(scale<1 || scale>32)throw new NumberFormatException();
                w=Math.ceilDiv(Integer.parseInt(args[1]),scale);
                h=Math.ceilDiv(Integer.parseInt(args[2]),scale);
                if(w<320 || w>8192 || h<240 || h>8192)throw new NumberFormatException();
            }catch(NumberFormatException e){p.sendMessage("Exemple : /lutins hud 1920 1080 4");return;}
        }else if(args.length!=1){p.sendMessage("/lutins hud [largeur hauteur échelle] ou /lutins hud off");return;}
        data.set(hudWidth,PersistentDataType.INTEGER,w);
        data.set(hudHeight,PersistentDataType.INTEGER,h);
        p.sendMessage("Tableau des lutins : "+w+" × "+h+" (réinitialiser avec /lutins hud).");
    }
    @Override public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args){
        if(args.length>0 && args[0].equalsIgnoreCase("hud") && sender instanceof Player p){configureHud(p,args);return true;}
        if(args.length>0 && args[0].equalsIgnoreCase("test") && sender.hasPermission("lutins.test")){
            if(world.getDifficulty()==Difficulty.PEACEFUL){sender.sendMessage("Le mode paisible bloque les lutins.");return true;}
            if(sender instanceof Player p && p.getWorld()==world){
                for(var r:Role.values())spawnNear(p,r,null);
            } else if(!(sender instanceof Player) && args.length==4){
                Location pos;
                try { pos=new Location(world,Integer.parseInt(args[1]),Integer.parseInt(args[2]),Integer.parseInt(args[3])); }
                catch(NumberFormatException e){sender.sendMessage("Coordonnées entières requises");return true;}
                for(var r:Role.values())spawn(pos.add(2,0,0),r,null);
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
        if(role(e.getDamager())==Role.TRAQUEUR && e.getEntity() instanceof Player p && e.getFinalDamage()>0)
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,40,0));
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.MONITOR)
    public void death(EntityDeathEvent e){
        var r=role(e.getEntity());
        if(r!=null)change(r,"morts");
    }
    @EventHandler public void removed(EntityRemoveEvent e){
        var r=role(e.getEntity());
        if(r!=null && e.getCause()!=EntityRemoveEvent.Cause.UNLOAD && e.getCause()!=EntityRemoveEvent.Cause.DEATH)
            change(r,"disparus");
    }
    private void dress(Zombie z,Role r){
        z.getPersistentDataContainer().set(key,PersistentDataType.STRING,r.id);
        z.setAdult();z.setShouldBurnInDay(false);z.setCanPickupItems(false);z.setRemoveWhenFarAway(true);
        z.customName(Component.text("Lutin "+r.id));
        z.getAttribute(Attribute.SCALE).setBaseValue(r.scale);
        z.getAttribute(Attribute.MAX_HEALTH).setBaseValue(r.hp);z.setHealth(r.hp);
        z.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(r.speed);
        z.getAttribute(Attribute.ATTACK_DAMAGE).setBaseValue(r.damage);
        z.getAttribute(Attribute.FOLLOW_RANGE).setBaseValue(48);
        if(r==Role.COLOSSE)z.getAttribute(Attribute.ATTACK_KNOCKBACK).setBaseValue(2);
        var model=NamespacedKey.fromString("noel:"+r.id);
        var eq=z.getEquipment();eq.clear();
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
    }
    private boolean spawn(Location pos,Role r,Player target){
        var z=world.spawn(pos,Zombie.class,CreatureSpawnEvent.SpawnReason.CUSTOM,false,m->dress(m,r));
        if(!z.isValid())return false;
        change(r,"apparus");
        if(target!=null)z.setTarget(target);
        return true;
    }
    private Location spawnNear(Player p,Role role,Location leader){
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
            for(int j=1;j<=(role==Role.COLOSSE?3:2);j++){
                var block=ground.getRelative(0,j,0);
                if(!block.isPassable()||block.isLiquid())ok=false;
            }
            if(ok && world.getNearbyEntitiesByType(Zombie.class,pos,0.9).isEmpty() && spawn(pos,role,p))return pos;
        }
        return null;
    }
    private void wave(){
        if(world.getDifficulty()==Difficulty.PEACEFUL || !Boolean.TRUE.equals(world.getGameRuleValue(GameRules.SPAWN_MOBS)))return;
        int budget=32;
        for(var p:world.getPlayers()){
            if(p.isDead() || (p.getGameMode()!=GameMode.SURVIVAL && p.getGameMode()!=GameMode.ADVENTURE))continue;
            int room=getConfig().getInt("limite",12)-world.getNearbyEntitiesByType(Zombie.class,p.getLocation(),64,z->role(z)!=null).size();
            int size=Math.min(32,Math.min(room,getConfig().getInt("groupe",3)));
            Location leader=null;
            for(int i=0;i<size && budget>0;i++){
                int roll=ThreadLocalRandom.current().nextInt(10);
                var pos=spawnNear(p,roll==0?Role.COLOSSE:roll<4?Role.COUREUR:Role.TRAQUEUR,leader);
                if(pos!=null){
                    budget--;
                    if(leader==null){
                        leader=pos;
                        p.playSound(p.getLocation(),Sound.BLOCK_BELL_USE,.6f,1.5f);
                    }
                }
            }
        }
    }
}
