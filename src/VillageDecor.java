package noel;

import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.function.*;
import java.util.logging.Level;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.hanging.*;
import org.bukkit.event.player.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BlockVector;
import org.bukkit.util.BoundingBox;

/**
 * The village as a set: players change nothing, elves only break wooden doors and the stalls, and everything
 * comes back after the event. What a block was is on the disk before it breaks (VillageCarnet).
 */
final class VillageDecor implements Listener {
    private static final BlockFace[] AROUND={BlockFace.UP,BlockFace.DOWN,BlockFace.NORTH,BlockFace.SOUTH,BlockFace.EAST,BlockFace.WEST};
    /** Where to stand again when a block comes back on somebody: around, then higher. */
    private static final int REACH=4;
    private final JavaPlugin plugin;
    private final World world;
    private final Path file;
    /** Workshop, bell, gifts, lights: never broken. */
    private final Predicate<Block> kept;
    private final Predicate<Material> fragile;
    private final Predicate<Player> admin;
    private final BooleanSupplier running;
    private final NamespacedKey deco;
    private VillageCarnet book;
    private List<VillageAbri.Zone> stalls=List.of();
    /** Nothing may fall on the ground while a block goes or comes back. */
    private boolean silent;

    VillageDecor(JavaPlugin plugin,World world,Predicate<Block> kept,Predicate<Material> fragile,Predicate<Player> admin,BooleanSupplier running){
        this.plugin=plugin;this.world=world;this.kept=kept;this.fragile=fragile;this.admin=admin;this.running=running;
        file=file(plugin);
        deco=new NamespacedKey(plugin,"deco");
    }
    private static Path file(JavaPlugin plugin){return plugin.getDataFolder().toPath().resolve("village").resolve("casse.txt");}
    /** A crash left broken blocks: to repair even if the event has been switched off since. */
    static boolean pending(JavaPlugin plugin){return java.nio.file.Files.exists(file(plugin));}
    void stalls(List<VillageAbri.Zone> stalls){this.stalls=List.copyOf(stalls);}
    /** Number of the stall this block belongs to, or -1. */
    int stall(Block b){
        for(int i=0;i<stalls.size();i++)if(stalls.get(i).contains(b.getX(),b.getY(),b.getZ()))return i;
        return -1;
    }
    /** Too much of this stall is broken, among what the elves can break there. */
    boolean wrecked(int stall,double share){
        if(broken()==0)return false;
        var z=stalls.get(stall);
        int gone=0,whole=0;
        for(var e:book.entries()){
            if(!z.contains(e.x(),e.y(),e.z()) || !world.getBlockAt(e.x(),e.y(),e.z()).getType().isAir())continue;
            var was=Bukkit.createBlockData(e.data()).getMaterial();
            if(door(was) || fragile.test(was))gone++;
        }
        if(gone==0)return false;
        for(int x=(int)z.x1();x<=z.x2();x++)for(int y=(int)z.y1();y<=z.y2();y++)for(int c=(int)z.z1();c<=z.z2();c++)
            if(breakable(world.getBlockAt(x,y,c)))whole++;
        return VillageRepas.wrecked(gone,gone+whole,share);
    }
    int broken(){return book==null?0:book.entries().size();}

    // ---- Breaking ------------------------------------------------------------------------------
    private static boolean door(Material m){return Tag.WOODEN_DOORS.isTagged(m) || Tag.WOODEN_TRAPDOORS.isTagged(m) || Tag.FENCE_GATES.isTagged(m);}
    boolean breakable(Block b){
        var m=b.getType();
        return VillageCarnet.breakable(kept.test(b),door(m),fragile.test(m),
            stalls.stream().anyMatch(z->z.contains(b.getX(),b.getY(),b.getZ())));
    }
    /** An elf breaks this block, with whatever hangs on it. Nothing falls. False: the block holds. */
    boolean smash(Block first){
        if(!running.getAsBoolean() || !breakable(first))return false;
        var gone=new LinkedHashMap<Block,VillageCarnet.Entry>();
        var todo=new ArrayDeque<Block>(List.of(first));
        silent=true;
        try{
            while(!todo.isEmpty()){
                var b=todo.poll();
                if(gone.containsKey(b) || b.getType().isAir())continue;
                var data=b.getBlockData();
                // Only what stood before and does not any more: some decorations of the map hold without support.
                var stood=new ArrayList<Block>();
                for(var face:AROUND){
                    var n=b.getRelative(face);
                    if(!n.getType().isAir() && !n.isLiquid() && !gone.containsKey(n) && !kept.test(n) && n.getBlockData().isSupported(n))stood.add(n);
                }
                gone.put(b,entry(b));
                b.setType(Material.AIR,false);
                if(data instanceof Door d)todo.add(b.getRelative(d.getHalf()==org.bukkit.block.data.Bisected.Half.TOP?BlockFace.DOWN:BlockFace.UP));
                for(var n:stood)if(!n.getBlockData().isSupported(n))todo.add(n);
                world.spawnParticle(Particle.BLOCK,b.getLocation().add(.5,.5,.5),20,.3,.3,.3,data);
            }
            VillageCoffre.probe.accept("casse-avant-carnet");
            book().add(List.copyOf(gone.values()));
            VillageCoffre.probe.accept("casse-ecrite");
            return true;
        }catch(IOException | RuntimeException e){
            for(var entry:gone.values())put(entry);
            plugin.getLogger().log(Level.SEVERE,"Bloc du village gardé : son état n'a pas pu être écrit",e);
            return false;
        }finally{silent=false;}
    }
    /** These blocks are about to change: they will be found again as they are. False: they could not be written down. */
    boolean remember(List<Block> blocks){
        try{
            var list=new ArrayList<VillageCarnet.Entry>();
            for(var b:blocks)list.add(entry(b));
            book().add(list);
            return true;
        }catch(IOException e){plugin.getLogger().warning("Bloc du village non noté : "+e);return false;}
    }
    /** A door is about to be opened by hand: it will be found again as it was. */
    private void remember(Block b){
        var list=new ArrayList<VillageCarnet.Entry>();
        try{
            list.add(entry(b));
            if(b.getBlockData() instanceof Door d)list.add(entry(b.getRelative(d.getHalf()==org.bukkit.block.data.Bisected.Half.TOP?BlockFace.DOWN:BlockFace.UP)));
            book().add(list);
        }catch(IOException e){plugin.getLogger().warning("Porte du village non notée : "+e);}
    }
    /** Invisible light in blocks of air. Written first like a broken block: it goes away with the repair, even after a crash. */
    void shine(List<Block> blocks,int level){
        if(level<=0 || !running.getAsBoolean())return;
        try{
            var list=new ArrayList<VillageCarnet.Entry>();
            for(var b:blocks)list.add(entry(b));
            book().add(list);
            VillageCoffre.probe.accept("lueur-ecrite");
            var light=(org.bukkit.block.data.type.Light)Material.LIGHT.createBlockData();
            light.setLevel(level);
            for(var b:blocks)b.setBlockData(light,false);
        }catch(IOException e){plugin.getLogger().warning("Lumière autour des boules non posée : "+e);}
    }
    private VillageCarnet book() throws IOException {
        if(book==null)book=new VillageCarnet(file,world.getName());
        return book;
    }
    private VillageCarnet.Entry entry(Block b) throws IOException {
        String content="";
        if(b.getState(false) instanceof TileState){
            var picture=Bukkit.getStructureManager().createStructure();
            picture.fill(b.getLocation(),new BlockVector(1,1,1),false);
            var out=new ByteArrayOutputStream();
            Bukkit.getStructureManager().saveStructure(out,picture);
            content=Base64.getEncoder().encodeToString(out.toByteArray());
        }
        return new VillageCarnet.Entry(b.getX(),b.getY(),b.getZ(),b.getBlockData().getAsString(),content);
    }

    // ---- Repairing -----------------------------------------------------------------------------
    private void put(VillageCarnet.Entry e){
        var b=world.getBlockAt(e.x(),e.y(),e.z());
        var data=Bukkit.createBlockData(e.data());
        boolean before=silent;
        silent=true;
        try{
            if(!e.content().isEmpty()){
                // Placing a picture may change the neighbours: they are put back too.
                var around=new HashMap<Block,BlockData>();
                for(var face:AROUND)around.put(b.getRelative(face),b.getRelative(face).getBlockData());
                b.setType(Material.AIR,false);
                Bukkit.getStructureManager().loadStructure(new ByteArrayInputStream(Base64.getDecoder().decode(e.content())))
                    .place(b.getLocation(),false,StructureRotation.NONE,Mirror.NONE,0,1,new Random(0));
                around.forEach((n,was)->{if(!n.getBlockData().equals(was))n.setBlockData(was,false);});
            }
            if(!b.getBlockData().equals(data))b.setBlockData(data,false);
        }catch(IOException x){throw new UncheckedIOException(x);}
        finally{silent=before;}
    }
    private boolean differs(VillageCarnet.Entry e){return !world.getBlockAt(e.x(),e.y(),e.z()).getBlockData().getAsString().equals(e.data());}
    /**
     * Puts everything back, checks it, saves the world, and only then forgets. Doing it twice changes nothing.
     * Returns the number of blocks still different: 0 when the village is whole.
     */
    int repair(Location refuge){
        if(book==null && !pending(plugin))return 0;
        long start=System.nanoTime();
        try{
            var entries=List.copyOf(book().entries());
            if(book.damaged()>0)plugin.getLogger().warning(book.damaged()+" ligne(s) incomplète(s) dans le carnet du village : ces blocs n'avaient pas encore été cassés.");
            int changed=0,left=0;
            for(var e:entries){
                world.getChunkAt(e.x()>>4,e.z()>>4);
                if(differs(e))changed++;
                if(differs(e) || !e.content().isEmpty())put(e);
                VillageCoffre.probe.accept("bloc-repare");
            }
            for(var e:entries)if(differs(e)){left++;plugin.getLogger().warning("Bloc du village non réparé : "+e.x()+" "+e.y()+" "+e.z()+" "+e.data());}
            for(var e:entries)makeRoom(world.getBlockAt(e.x(),e.y(),e.z()),refuge);
            VillageCoffre.probe.accept("village-repare");
            if(left>0)return left;
            if(!entries.isEmpty())world.save(true);
            VillageCoffre.probe.accept("monde-enregistre");
            book.clear();
            if(!entries.isEmpty())plugin.getLogger().info("Village remis en état : "+changed+" bloc(s) réparé(s) sur "+entries.size()+" noté(s), 0 différence, "+(System.nanoTime()-start)/1000000+" ms");
            return 0;
        }catch(IOException | RuntimeException e){
            plugin.getLogger().log(Level.SEVERE,"Village pas entièrement remis en état : le carnet est gardé, nouvel essai au prochain démarrage",e);
            return Math.max(1,broken());
        }
    }
    /** Nobody stays inside a block that came back. */
    private void makeRoom(Block b,Location refuge){
        var boxes=b.getCollisionShape().getBoundingBoxes();
        for(var e:world.getNearbyEntities(new BoundingBox(b.getX(),b.getY(),b.getZ(),b.getX()+1,b.getY()+1.5,b.getZ()+1),x->x instanceof LivingEntity && !(x instanceof ArmorStand))){
            var body=e.getBoundingBox().expand(-.01);
            if(boxes.stream().noneMatch(x->x.clone().shift(b.getX(),b.getY(),b.getZ()).overlaps(body)))continue;
            var to=free(e.getLocation());
            if(to==null)to=refuge;
            if(to!=null){e.leaveVehicle();e.teleport(to);e.setFallDistance(0);}
        }
    }
    private Location free(Location from){
        for(int r=0;r<=REACH;r++)for(int dy=0;dy<=REACH;dy++)for(int s:new int[]{1,-1})for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++){
            if(Math.max(Math.abs(x),Math.abs(z))!=r)continue;
            var feet=from.getBlock().getRelative(x,dy*s,z);
            if(feet.getType().isAir() && feet.getRelative(0,1,0).getType().isAir() && feet.getRelative(0,-1,0).getType().isSolid()){
                var to=feet.getLocation().add(.5,0,.5);
                to.setYaw(from.getYaw());to.setPitch(from.getPitch());
                return to;
            }
        }
        return null;
    }

    // ---- Players -------------------------------------------------------------------------------
    private boolean here(Block b){return b.getWorld()==world;}
    /** Administrators build between two events, never during one. */
    private boolean builds(Player p){return !running.getAsBoolean() && admin.test(p);}
    private void deny(Player p,Block b,Cancellable e){if(p!=null && here(b) && !builds(p))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true,priority=EventPriority.LOW) public void place(BlockPlaceEvent e){deny(e.getPlayer(),e.getBlock(),e);}
    @EventHandler(ignoreCancelled=true,priority=EventPriority.LOW) public void dig(BlockBreakEvent e){deny(e.getPlayer(),e.getBlock(),e);}
    @EventHandler(ignoreCancelled=true) public void empty(PlayerBucketEmptyEvent e){deny(e.getPlayer(),e.getBlock(),e);}
    @EventHandler(ignoreCancelled=true) public void fill(PlayerBucketFillEvent e){deny(e.getPlayer(),e.getBlock(),e);}
    @EventHandler(ignoreCancelled=true) public void harvest(PlayerHarvestBlockEvent e){deny(e.getPlayer(),e.getHarvestedBlock(),e);}
    @EventHandler(ignoreCancelled=true) public void sign(SignChangeEvent e){deny(e.getPlayer(),e.getBlock(),e);}
    @EventHandler(ignoreCancelled=true) public void prime(TNTPrimeEvent e){if(here(e.getBlock()) && !(e.getPrimingEntity() instanceof Player p && builds(p)))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void grow(BlockFertilizeEvent e){deny(e.getPlayer(),e.getBlock(),e);}
    @EventHandler(ignoreCancelled=true) public void putEntity(EntityPlaceEvent e){deny(e.getPlayer(),e.getBlock(),e);}
    @EventHandler(ignoreCancelled=true) public void hang(HangingPlaceEvent e){deny(e.getPlayer(),e.getBlock(),e);}
    private static boolean opens(Material m){
        return Tag.DOORS.isTagged(m) || Tag.TRAPDOORS.isTagged(m) || Tag.FENCE_GATES.isTagged(m) || Tag.BUTTONS.isTagged(m) || m==Material.LEVER || m==Material.BELL;
    }
    /** Usable between two events, and nothing of the village changes: chests, furnaces, workbenches. */
    private static boolean works(Block b){
        return Tag.ANVIL.isTagged(b.getType()) || switch(b.getType()){
            case CRAFTING_TABLE,ENDER_CHEST,GRINDSTONE,LOOM,STONECUTTER,CARTOGRAPHY_TABLE,SMITHING_TABLE,ENCHANTING_TABLE -> true;
            default -> b.getState(false) instanceof Container;
        };
    }
    @EventHandler public void use(PlayerInteractEvent e){
        var b=e.getClickedBlock();
        if(b==null || !here(b))return;
        var m=b.getType();
        if(e.getAction()==Action.PHYSICAL){
            if(m==Material.FARMLAND || m==Material.TURTLE_EGG)e.setCancelled(true);
            return;
        }
        var p=e.getPlayer();
        if(builds(p))return;
        // Lights in the hand of an administrator: not during the event.
        if(e.getItem()!=null && e.getItem().getPersistentDataContainer().has(deco,PersistentDataType.STRING))e.setUseItemInHand(Event.Result.DENY);
        if(e.getAction()!=Action.RIGHT_CLICK_BLOCK || !m.isInteractable())return;
        if(opens(m)){
            if(running.getAsBoolean() && e.useInteractedBlock()!=Event.Result.DENY && (b.getBlockData() instanceof Openable || m==Material.LEVER))remember(b);
        }else if(running.getAsBoolean() || !works(b))e.setUseInteractedBlock(Event.Result.DENY);
    }

    // ---- Frames, stands ------------------------------------------------------------------------
    private static Entity author(Entity e){return e instanceof Projectile p && p.getShooter() instanceof Entity s?s:e;}
    private boolean mayTouch(Entity e){return author(e) instanceof Player p && builds(p);}
    private static boolean furniture(Entity e){return e instanceof Hanging || e instanceof ArmorStand;}
    @EventHandler(ignoreCancelled=true) public void hit(EntityDamageEvent e){
        if(e.getEntity().getWorld()!=world || !furniture(e.getEntity()))return;
        if(e instanceof EntityDamageByEntityEvent by?!mayTouch(by.getDamager()):e.getCause()!=EntityDamageEvent.DamageCause.KILL && e.getCause()!=EntityDamageEvent.DamageCause.VOID)e.setCancelled(true);
    }
    /** A frame whose wall is broken waits for the wall to come back. */
    @EventHandler(ignoreCancelled=true) public void unhang(HangingBreakEvent e){
        if(e.getEntity().getWorld()!=world)return;
        if(e instanceof HangingBreakByEntityEvent by?by.getRemover()==null || !mayTouch(by.getRemover()):running.getAsBoolean() || e.getCause()==HangingBreakEvent.RemoveCause.EXPLOSION)e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true) public void frame(PlayerInteractEntityEvent e){
        if(e.getRightClicked().getWorld()==world && e.getRightClicked() instanceof Hanging && !builds(e.getPlayer()))e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true) public void stand(PlayerArmorStandManipulateEvent e){
        if(e.getRightClicked().getWorld()==world && !builds(e.getPlayer()))e.setCancelled(true);
    }

    // ---- Everything else that could change the village -----------------------------------------
    /** Axes on logs, shovels on paths, mobs with blocks, falling sand. */
    @EventHandler(ignoreCancelled=true) public void change(EntityChangeBlockEvent e){
        if(!here(e.getBlock()))return;
        if(e.getEntity() instanceof Player p?!builds(p):running.getAsBoolean() || !(e.getEntity() instanceof FallingBlock))e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true) public void trample(EntityInteractEvent e){
        if(here(e.getBlock()) && (e.getBlock().getType()==Material.FARMLAND || e.getBlock().getType()==Material.TURTLE_EGG))e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true) public void trail(EntityBlockFormEvent e){if(here(e.getBlock()))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void ignite(BlockIgniteEvent e){if(here(e.getBlock()) && !(e.getPlayer()!=null && builds(e.getPlayer())))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void burn(BlockBurnEvent e){if(here(e.getBlock()))e.setCancelled(true);}
    /** Snow and ice stay as they are, whatever the weather and the torches. */
    @EventHandler(ignoreCancelled=true) public void melt(BlockFadeEvent e){if(here(e.getBlock()) && running.getAsBoolean())e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void form(BlockFormEvent e){if(here(e.getBlock()) && running.getAsBoolean())e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void flow(BlockFromToEvent e){if(here(e.getBlock()) && running.getAsBoolean())e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void decay(LeavesDecayEvent e){if(here(e.getBlock()))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void explode(EntityExplodeEvent e){if(e.getEntity().getWorld()==world)blast(e.blockList());}
    @EventHandler(ignoreCancelled=true) public void explode(BlockExplodeEvent e){if(here(e.getBlock()))blast(e.blockList());}
    private void blast(List<Block> blocks){
        for(var b:List.copyOf(blocks))smash(b);
        blocks.clear();
    }
    @EventHandler(priority=EventPriority.LOWEST) public void drops(ItemSpawnEvent e){if(silent && e.getEntity().getWorld()==world)e.setCancelled(true);}
}
