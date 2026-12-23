package noel;

import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import static net.kyori.adventure.text.format.NamedTextColor.*;

/**
 * Belongings of the players during the village event: put aside, then given back. Nothing may vanish or double.
 *
 * Two files hold a player: ours, and the one of the game, which may be older after a crash. So a label is stored
 * with the player, in the same write as the inventory: E:id = emptied for the event, R:id = given back.
 * Giving back REPLACES the inventory, so doing it twice changes nothing, and our file is only filed away once
 * R:id has been read again from the player file. See the list of cases in the tests.
 */
final class VillageAffaires implements Listener {
    private static final String EMPTIED="E:",GIVEN="R:";
    private final JavaPlugin plugin;
    final VillageCoffre files;
    private final NamespacedKey label,leftoverLabel,mark;
    /** Players in the event right now: their belongings stay aside. */
    private final Predicate<Player> busy;
    /** Second source if a file gets damaged during the event. */
    private final Map<UUID,byte[]> memory=new HashMap<>();
    private final Set<String> warned=new HashSet<>();
    /** Backups whose owner already went back to where the bell found them: once is enough. */
    private final Set<String> moved=new HashSet<>();
    /** A player is joining or respawning: moving waits for the next tick. */
    private boolean arriving;
    private int seconds;

    VillageAffaires(JavaPlugin plugin,Predicate<Player> busy){
        this.plugin=plugin;this.busy=busy;
        files=new VillageCoffre(plugin.getDataFolder().toPath().resolve("village").resolve("affaires"));
        label=new NamespacedKey(plugin,"village_affaires");
        leftoverLabel=new NamespacedKey(plugin,"village_reste");
        mark=new NamespacedKey(plugin,"village_materiel");
    }

    // ---- Event equipment ---------------------------------------------------------------------
    ItemStack mark(ItemStack stack,String tag){
        var meta=stack.getItemMeta();
        meta.getPersistentDataContainer().set(mark,PersistentDataType.STRING,tag);
        stack.setItemMeta(meta);
        return stack;
    }
    /** Tag of an item of the event, null for anything else. */
    String tag(ItemStack stack){
        return stack==null || stack.isEmpty()?null:stack.getPersistentDataContainer().get(mark,PersistentDataType.STRING);
    }
    boolean marked(ItemStack stack){return tag(stack)!=null;}
    /** Removes the equipment of the event, everywhere on this player. */
    void clean(Player p){
        for(var inventory:List.of(p.getInventory(),p.getEnderChest()))
            for(int i=0;i<inventory.getSize();i++)if(marked(inventory.getItem(i)))inventory.setItem(i,null);
        if(marked(p.getItemOnCursor()))p.setItemOnCursor(null);
        var view=p.getOpenInventory();
        for(int slot:loose(view))if(marked(view.getItem(slot)))view.setItem(slot,null);
    }

    // ---- Picture of a player -----------------------------------------------------------------
    /** Slots of the open window whose items belong to the player: crafting grid, anvil... never the result. */
    private static List<Integer> loose(InventoryView view){
        var top=view.getTopInventory();
        if(!(top instanceof CraftingInventory || top instanceof AnvilInventory || top instanceof EnchantingInventory
            || top instanceof GrindstoneInventory || top instanceof SmithingInventory || top instanceof LoomInventory
            || top instanceof CartographyInventory || top instanceof StonecutterInventory || top instanceof MerchantInventory
            || top instanceof BeaconInventory) || top.getType()==InventoryType.CRAFTER)return List.of();
        var slots=new ArrayList<Integer>();
        for(int i=0;i<top.getSize();i++)if(view.getSlotType(i)!=InventoryType.SlotType.RESULT)slots.add(i);
        return slots;
    }
    private static final class Photo {
        final Map<Integer,ItemStack> slots=new TreeMap<>();
        /** Cursor and crafting grid: they have no slot of their own to go back to. */
        final List<ItemStack> loose=new ArrayList<>();
        String world="";
        double x,y,z;
        float yaw,pitch,progress,saturation,exhaustion;
        GameMode mode;
        double health,absorption;
        int food,level,total,held,fire;
        List<PotionEffect> effects=List.of();

        static Photo of(Player p){
            var photo=new Photo();
            var inventory=p.getInventory();
            for(int i=0;i<inventory.getSize();i++)keep(inventory.getItem(i)).ifPresent(put(photo.slots,i));
            var view=p.getOpenInventory();
            for(int slot:VillageAffaires.loose(view))keep(view.getItem(slot)).ifPresent(photo.loose::add);
            keep(p.getItemOnCursor()).ifPresent(photo.loose::add);
            var at=p.getLocation();
            photo.world=p.getWorld().getName();
            photo.x=at.getX();photo.y=at.getY();photo.z=at.getZ();photo.yaw=at.getYaw();photo.pitch=at.getPitch();
            photo.mode=p.getGameMode();photo.health=p.getHealth();photo.absorption=p.getAbsorptionAmount();
            photo.food=p.getFoodLevel();photo.saturation=p.getSaturation();photo.exhaustion=p.getExhaustion();
            photo.level=p.getLevel();photo.progress=p.getExp();photo.total=p.getTotalExperience();
            photo.held=inventory.getHeldItemSlot();photo.fire=p.getFireTicks();
            photo.effects=List.copyOf(p.getActivePotionEffects());
            return photo;
        }
        private static java.util.function.Consumer<ItemStack> put(Map<Integer,ItemStack> map,int slot){return s->map.put(slot,s);}
        private static Optional<ItemStack> keep(ItemStack s){return s==null || s.isEmpty()?Optional.empty():Optional.of(s.clone());}
        private static String text(ItemStack s){return Base64.getEncoder().encodeToString(s.serializeAsBytes());}

        byte[] bytes(Player owner){
            var y=new YamlConfiguration();
            y.set("joueur",owner.getUniqueId().toString());y.set("nom",owner.getName());y.set("instant",java.time.Instant.now().toString());
            y.set("position.monde",world);y.set("position.x",x);y.set("position.y",this.y);y.set("position.z",z);
            y.set("position.yaw",(double)yaw);y.set("position.pitch",(double)pitch);
            y.set("mode",mode.name());y.set("vie",health);y.set("absorption",absorption);y.set("feu",fire);
            y.set("faim.niveau",food);y.set("faim.saturation",(double)saturation);y.set("faim.epuisement",(double)exhaustion);
            y.set("experience.niveau",level);y.set("experience.progres",(double)progress);y.set("experience.total",total);
            y.set("main",held);
            y.set("effets",effects);
            // Readable list first, for a repair by hand; the exact items follow.
            var seen=new ArrayList<String>();
            slots.forEach((i,s)->seen.add(i+" : "+s.getAmount()+" "+s.getType()));
            loose.forEach(s->seen.add("curseur ou grille : "+s.getAmount()+" "+s.getType()));
            y.set("resume",seen);
            slots.forEach((i,s)->y.set("cases."+i,text(s)));
            y.set("hors-cases",loose.stream().map(Photo::text).toList());
            return y.saveToString().getBytes(StandardCharsets.UTF_8);
        }
        static Photo read(byte[] body) throws IOException {
            var y=new YamlConfiguration();
            try{y.loadFromString(new String(body,StandardCharsets.UTF_8));}
            catch(org.bukkit.configuration.InvalidConfigurationException e){throw new IOException(e);}
            var photo=new Photo();
            photo.world=y.getString("position.monde","");
            photo.x=y.getDouble("position.x");photo.y=y.getDouble("position.y");photo.z=y.getDouble("position.z");
            photo.yaw=(float)y.getDouble("position.yaw");photo.pitch=(float)y.getDouble("position.pitch");
            photo.mode=GameMode.valueOf(y.getString("mode","SURVIVAL"));photo.health=y.getDouble("vie",20);
            photo.absorption=y.getDouble("absorption");photo.fire=y.getInt("feu");
            photo.food=y.getInt("faim.niveau",20);photo.saturation=(float)y.getDouble("faim.saturation");photo.exhaustion=(float)y.getDouble("faim.epuisement");
            photo.level=y.getInt("experience.niveau");photo.progress=(float)y.getDouble("experience.progres");photo.total=y.getInt("experience.total");
            photo.held=y.getInt("main");
            var effects=new ArrayList<PotionEffect>();
            for(var o:y.getList("effets",List.of()))if(o instanceof PotionEffect e)effects.add(e);
            photo.effects=List.copyOf(effects);
            var cases=y.getConfigurationSection("cases");
            if(cases!=null)for(var k:cases.getKeys(false))photo.slots.put(Integer.parseInt(k),item(cases.getString(k)));
            for(var s:y.getStringList("hors-cases"))photo.loose.add(item(s));
            return photo;
        }
        private static ItemStack item(String text) throws IOException {
            try{
                var s=ItemStack.deserializeBytes(Base64.getDecoder().decode(text));
                if(s.isEmpty())throw new IOException("objet vide");
                return s;
            }catch(RuntimeException e){throw new IOException("objet illisible",e);}
        }
        /** First difference with another picture, or null. */
        String difference(Photo o){
            if(!slots.equals(o.slots))return "inventaire";
            if(!loose.equals(o.loose))return "curseur ou grille";
            if(level!=o.level || total!=o.total || progress!=o.progress)return "expérience";
            if(health!=o.health || absorption!=o.absorption || food!=o.food || saturation!=o.saturation)return "vie ou faim";
            if(mode!=o.mode || held!=o.held)return "mode de jeu";
            if(!new HashSet<>(effects).equals(new HashSet<>(o.effects)))return "effets";
            if(!world.equals(o.world) || x!=o.x || y!=o.y || z!=o.z)return "position";
            return null;
        }
    }

    // ---- Putting aside -----------------------------------------------------------------------
    /** Empties the player once everything is safe on the disk. False: the player keeps everything. */
    boolean store(Player p){
        if(p.isDead() || !p.isOnline())return false;
        UUID who=p.getUniqueId();
        String id=Long.toString(System.currentTimeMillis(),36)+"-"+UUID.randomUUID().toString().substring(0,8);
        byte[] body;
        try{
            clean(p);
            // A chest or another menu keeps its own items. A crafting table is read as it is, then emptied.
            if(loose(p.getOpenInventory()).isEmpty())p.closeInventory();
            var photo=Photo.of(p);
            body=photo.bytes(p);
            String gap=photo.difference(Photo.read(files.read(files.store(who,id,body))));
            if(gap!=null)throw new IOException("relecture différente : "+gap);
            VillageCoffre.probe.accept("relu");
        }catch(Exception e){
            plugin.getLogger().log(java.util.logging.Level.SEVERE,"Affaires de "+p.getName()+" non sauvegardées, rien n'est retiré",e);
            forget(p,id);
            return false;
        }
        memory.put(who,body);
        try{
            empty(p);
            p.setTotalExperience(0);p.setLevel(0);p.setExp(0);
            for(var effect:p.getActivePotionEffects())p.removePotionEffect(effect.getType());
            p.setAbsorptionAmount(0);p.setFireTicks(0);
            VillageCoffre.probe.accept("vide");
            data(p,label,EMPTIED+id);
            p.saveData();
            VillageCoffre.probe.accept("vide-enregistre");
            return true;
        }catch(RuntimeException e){
            plugin.getLogger().log(java.util.logging.Level.SEVERE,"Mise de côté interrompue pour "+p.getName()+", tout est rendu",e);
            giveBack(p,false);
            return false;
        }
    }
    /** The player lost nothing: this file must never be applied later. */
    private void forget(Player p,String id){
        try{
            for(var file:files.pending(p.getUniqueId()))if(VillageCoffre.id(file).equals(id))files.cancel(file);
        }catch(IOException e){
            // The file cannot be deleted: the label says it was already given back.
            data(p,label,GIVEN+id);
            plugin.getLogger().warning("Sauvegarde inutile impossible à effacer pour "+p.getName()+" : "+e.getMessage());
        }
    }
    private void empty(Player p){
        var view=p.getOpenInventory();
        for(int slot:loose(view))view.setItem(slot,null);
        p.setItemOnCursor(null);
        p.closeInventory();
        p.setItemOnCursor(null);
        p.getInventory().clear();
        for(int i=0;i<p.getInventory().getSize();i++)p.getInventory().setItem(i,null);
    }

    // ---- Giving back -------------------------------------------------------------------------
    boolean owed(Player p){
        try{return !files.pending(p.getUniqueId()).isEmpty();}
        catch(IOException e){plugin.getLogger().warning("Sauvegardes illisibles : "+e);return true;}
    }
    /** Gives everything back. True when nothing is owed any more (what did not fit is kept apart). */
    boolean giveBack(Player p,boolean travel){
        if(p.isDead())return false;
        UUID who=p.getUniqueId();
        String state=p.getPersistentDataContainer().getOrDefault(label,PersistentDataType.STRING,"");
        boolean replacing=false;
        try{
            var owed=files.pending(who);
            if(owed.size()>1){
                warn(p,"Plusieurs sauvegardes attendent pour "+p.getName()+" : rien n'est touché, à régler à la main dans village/affaires/attente.");
                return false;
            }
            Path file;
            boolean filed=false;
            if(owed.isEmpty()){
                // Emptied, yet nothing is owed: the player file went back in time after a power cut.
                file=state.startsWith(EMPTIED)?files.returned(who,state.substring(2)):null;
                if(file==null){
                    if(state.startsWith(EMPTIED)){
                        warn(p,"Sauvegarde introuvable pour "+p.getName()+" ("+state+") : le matériel de l'event est laissé, rien n'est touché.");
                        return false;
                    }
                    clean(p);
                    return true;
                }
                filed=true;
            }else file=owed.getFirst();
            String id=VillageCoffre.id(file);
            if(state.equals(GIVEN+id)){
                // Given back, not filed yet (error or power cut in between): only the way back may be missing.
                if(travel && !moved.contains(id))
                    try{travel(p,Photo.read(files.read(file)),id);}catch(IOException e){moved.add(id);}
                return file(p,file,id,filed);
            }
            VillageCoffre.probe.accept("avant-restitution");
            Photo photo;
            try{photo=Photo.read(files.read(file));}
            catch(IOException e){
                if(!memory.containsKey(who))throw e;
                plugin.getLogger().warning("Fichier abîmé pour "+p.getName()+", copie en mémoire utilisée : "+e.getMessage());
                photo=Photo.read(memory.get(who));
            }
            // Items without a mark. During the event they are gifts of an administrator: kept.
            // Before it (the server crashed too early to save the player) they are the ones of the picture.
            boolean emptied=state.equals(EMPTIED+id);
            var now=Photo.of(p);
            now.slots.values().removeIf(this::marked);now.loose.removeIf(this::marked);
            var extra=new ArrayList<ItemStack>();
            if(emptied){extra.addAll(now.slots.values());extra.addAll(now.loose);}
            else if(!now.slots.isEmpty() || !now.loose.isEmpty())
                files.storeReplaced(who,id+"-"+Long.toString(System.currentTimeMillis(),36),now.bytes(p));
            var free=new ArrayList<Integer>();
            for(int i=0;i<36;i++)if(!photo.slots.containsKey(i))free.add(i);
            var target=new TreeMap<>(photo.slots);
            for(var stack:photo.loose){
                if(free.isEmpty())extra.add(stack);else target.put(free.removeFirst(),stack);
            }
            // Already handed over, but the player file went back in time: owed again.
            if(files.returned(who,id+"-reste") instanceof Path old
                && !(id+"-reste").equals(p.getPersistentDataContainer().get(leftoverLabel,PersistentDataType.STRING)))files.reopenLeftover(old);
            if(!extra.isEmpty() && !files.hasLeftover(who,id+"-reste") && files.returned(who,id+"-reste")==null){
                var rest=new Photo();rest.mode=photo.mode;rest.loose.addAll(extra);
                files.storeLeftover(who,id+"-reste",rest.bytes(p));
            }
            VillageCoffre.probe.accept("reste-ecrit");
            replacing=true;
            empty(p);
            apply(p,photo,target);
            for(int i=0;i<p.getInventory().getSize();i++){
                var stack=p.getInventory().getItem(i);
                if(!Objects.equals(stack==null || stack.isEmpty()?null:stack,target.get(i)))throw new IOException("case "+i+" différente après restitution");
            }
            VillageCoffre.probe.accept("rendu");
            data(p,label,GIVEN+id);
            replacing=false;
            if(travel)travel(p,photo,id);
            boolean done=file(p,file,id,filed);
            p.sendMessage(Component.text("Tes affaires t'ont été rendues.",GREEN));
            if(!extra.isEmpty())p.sendMessage(Component.text("Il manquait de la place : "+extra.size()+" lot(s) d'objets te seront remis dès que ton inventaire aura de la place.",YELLOW));
            return done;
        }catch(Exception e){
            // Half given back: empty again, or the next try would take these items for new ones.
            if(replacing)empty(p);
            if(warned.add(who+"/"+e.getMessage()))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Affaires de "+p.getName()+" pas encore rendues, la sauvegarde est gardée",e);
            return false;
        }
    }
    private void apply(Player p,Photo photo,Map<Integer,ItemStack> target){
        target.forEach((i,s)->p.getInventory().setItem(i,s.clone()));
        p.getInventory().setHeldItemSlot(Math.clamp(photo.held,0,8));
        p.setGameMode(photo.mode);
        for(var effect:p.getActivePotionEffects())p.removePotionEffect(effect.getType());
        for(var effect:photo.effects)p.addPotionEffect(effect);
        p.setTotalExperience(photo.total);p.setLevel(photo.level);p.setExp(Math.clamp(photo.progress,0f,1f));
        p.setFoodLevel(photo.food);p.setSaturation(photo.saturation);p.setExhaustion(photo.exhaustion);
        p.setHealth(Math.clamp(photo.health,.5,p.getAttribute(Attribute.MAX_HEALTH).getValue()));
        try{p.setAbsorptionAmount(photo.absorption);}catch(IllegalArgumentException ignored){}
        p.setFireTicks(photo.fire);p.setFallDistance(0);
    }
    /** Files the backup away, only once the player file holds the label. */
    private boolean file(Player p,Path file,String id,boolean filed) throws IOException {
        p.saveData();
        if(!onDisk(p,GIVEN+id)){
            warn(p,"Le fichier du joueur "+p.getName()+" n'est pas encore à jour sur le disque : sauvegarde gardée, nouvel essai plus tard.");
            return false;
        }
        VillageCoffre.probe.accept("joueur-enregistre");
        if(!filed)files.classify(file);
        VillageCoffre.probe.accept("classe");
        memory.remove(p.getUniqueId());
        plugin.getLogger().info("Affaires rendues à "+p.getName()+" ("+id+")");
        return true;
    }
    private void travel(Player p,Photo photo,String id){
        moved.add(id);
        Runnable move=()->{
            if(p.isOnline() && !p.isDead() && !busy.test(p) && p.getWorld().getName().equals(photo.world))
                p.teleport(new Location(p.getWorld(),photo.x,photo.y,photo.z,photo.yaw,photo.pitch));
        };
        // At once, so the place is saved with the belongings. A player joining or respawning cannot be moved yet.
        if(arriving)Bukkit.getScheduler().runTask(plugin,move);else move.run();
    }
    /** What did not fit: given in one go as soon as there is room. */
    private void giveLeftovers(Player p,boolean remind){
        UUID who=p.getUniqueId();
        try{
            for(var file:files.leftovers(who)){
                String id=VillageCoffre.id(file);
                if(!id.equals(p.getPersistentDataContainer().get(leftoverLabel,PersistentDataType.STRING))){
                    var items=Photo.read(files.read(file)).loose;
                    var inventory=p.getInventory();
                    var free=new ArrayList<Integer>();
                    for(int i=0;i<36;i++)if(inventory.getItem(i)==null || inventory.getItem(i).isEmpty())free.add(i);
                    if(free.size()<items.size()){
                        if(remind)p.sendMessage(Component.text("Libère "+items.size()+" case(s) de ton inventaire pour récupérer le reste de tes affaires.",YELLOW));
                        return;
                    }
                    for(int i=0;i<items.size();i++)inventory.setItem(free.get(i),items.get(i));
                    data(p,leftoverLabel,id);
                    VillageCoffre.probe.accept("reste-donne");
                    p.sendMessage(Component.text("Le reste de tes affaires est dans ton inventaire.",GREEN));
                }
                p.saveData();
                if(!onDisk(p,id))return;
                VillageCoffre.probe.accept("reste-enregistre");
                files.classify(file);
            }
        }catch(Exception e){
            if(warned.add(who+"/"+e.getMessage()))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Reste de "+p.getName()+" pas encore rendu",e);
        }
    }

    // ---- Player file of the game -------------------------------------------------------------
    private static void data(Player p,NamespacedKey key,String value){p.getPersistentDataContainer().set(key,PersistentDataType.STRING,value);}
    /** Whether this text is in the player file, read again from the disk and forced there. */
    private boolean onDisk(Player p,String text) throws IOException {
        Path file=null;
        // 26.x: <level>/players/data, with worlds in <level>/dimensions; before: <level>/playerdata.
        for(var folder=Bukkit.getWorlds().getFirst().getWorldPath().toAbsolutePath();folder!=null && file==null;folder=folder.getParent())
            for(var sub:List.of("players"+File.separator+"data","playerdata")){
                var candidate=folder.resolve(sub).resolve(p.getUniqueId()+".dat");
                if(Files.isRegularFile(candidate)){file=candidate;break;}
            }
        if(file==null)return false;
        byte[] raw;
        try(var in=new java.util.zip.GZIPInputStream(Files.newInputStream(file))){raw=in.readAllBytes();}
        // Texts are stored as they are in this format, and these ones are plain ASCII.
        if(!new String(raw,StandardCharsets.ISO_8859_1).contains(text))return false;
        try(var channel=FileChannel.open(file,StandardOpenOption.WRITE)){channel.force(true);}
        return true;
    }
    private void warn(Player p,String message){
        if(warned.add(p.getUniqueId()+message))plugin.getLogger().severe(message);
    }

    // ---- When ----------------------------------------------------------------------------------
    @EventHandler(priority=EventPriority.LOWEST)
    public void join(PlayerJoinEvent e){
        // A dead player would lose everything again on respawn: wait for it.
        if(!e.getPlayer().isDead())giveBackOnArrival(e.getPlayer());
    }
    @EventHandler(priority=EventPriority.LOWEST)
    public void respawned(com.destroystokyo.paper.event.player.PlayerPostRespawnEvent e){
        if(!busy.test(e.getPlayer()) && owed(e.getPlayer()))giveBackOnArrival(e.getPlayer());
    }
    private void giveBackOnArrival(Player p){
        arriving=true;
        try{giveBack(p,true);}finally{arriving=false;}
    }
    /** Once a second: whatever could not be given back is tried again. */
    void second(){
        if(++seconds%5!=0)return;
        for(var p:Bukkit.getOnlinePlayers()){
            if(p.isDead() || busy.test(p))continue;
            if(owed(p))giveBack(p,true);
            else giveLeftovers(p,seconds%60==0);
        }
    }
    void purge(int days){
        try{
            int n=files.purge(Math.max(1,days),System.currentTimeMillis());
            if(n>0)plugin.getLogger().info(n+" ancienne(s) copie(s) d'affaires déjà rendues effacée(s).");
        }catch(IOException e){plugin.getLogger().warning("Copies anciennes : "+e);}
    }
    /** Runs even without the event, as long as something is owed to someone. */
    boolean anyOwed(){
        try{return files.anyOwed();}catch(IOException e){plugin.getLogger().warning("Sauvegardes illisibles : "+e);return true;}
    }
}
