package noel;

import com.google.gson.*;
import java.io.Reader;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.plugin.Plugin;

/**
 * Lights of the village. Nobody keeps a list: they are found by reading the area, then followed as administrators
 * place or remove them. They are switched a few at a time, the nearest to the bell first, never with physics.
 * They are tripwire states of the pack, which the game changes by itself when a neighbour changes or when
 * something walks through: every light is put back in its state at once.
 */
final class VillageLumieres {
    /** Which blocks are lights. States as BlockData.getAsString(). Null when the block is not one of them. */
    interface Table {
        String lit(String state);
        String unlit(String state);
        /** Types of blocks the lights are made of. */
        default Set<Material> kinds(){return Set.of(Material.TRIPWIRE);}
        /** This light has just been switched on for the night: soft light around it, if it gives some. */
        default void glow(Block light){}
        /** Day again: removes all that soft light. */
        default void dark(World where){}
    }
    static final Table NONE=new Table(){
        @Override public String lit(String state){return null;}
        @Override public String unlit(String state){return null;}
    };
    /** Same block whatever the order of its properties. */
    static String key(String state){
        String s=state.startsWith("minecraft:")?state.substring(10):state;
        int at=s.indexOf('[');
        if(at<0)return s;
        var part=s.substring(at+1,s.length()-1).split(",");
        Arrays.sort(part);
        return s.substring(0,at)+"["+String.join(",",part)+"]";
    }
    /** Table written in JSON: "pieces", each with "eteint", "allume" and maybe "autres_etats" (lists of both). */
    static Table read(Reader json){
        var lit=new HashMap<String,String>();
        var unlit=new HashMap<String,String>();
        for(var e:JsonParser.parseReader(json).getAsJsonObject().getAsJsonArray("pieces")){
            var piece=e.getAsJsonObject();
            var off=new ArrayList<String>(List.of(piece.get("eteint").getAsString()));
            var on=new ArrayList<String>(List.of(piece.get("allume").getAsString()));
            if(piece.get("autres_etats") instanceof JsonObject more){
                more.getAsJsonArray("eteint").forEach(s->off.add(s.getAsString()));
                more.getAsJsonArray("allume").forEach(s->on.add(s.getAsString()));
            }
            if(off.size()!=on.size())throw new JsonParseException("états sans paire : "+piece.get("nom"));
            for(int i=0;i<off.size();i++)for(var state:List.of(off.get(i),on.get(i))){
                if(lit.put(key(state),on.get(i))!=null || unlit.put(key(state),off.get(i))!=null)throw new JsonParseException("état en double : "+state);
            }
        }
        return new Table(){
            @Override public String lit(String state){return lit.get(key(state));}
            @Override public String unlit(String state){return unlit.get(key(state));}
        };
    }
    /** Tick at which a light is due: they share the duration, all at once when it is 0. */
    static int due(int rank,int count,int duration){return (int)((long)duration*(rank+1)/Math.max(1,count));}

    private static final class Light {
        final int x,y,z;
        final BlockData off,lit;
        boolean on;
        Light(int x,int y,int z,BlockData off,BlockData lit,boolean on){this.x=x;this.y=y;this.z=z;this.off=off;this.lit=lit;this.on=on;}
        BlockData state(){return on?lit:off;}
    }
    private final Plugin plugin;
    private final World world;
    private final Table table;
    /** During the event nobody may touch the lights, administrators included. */
    private final BooleanSupplier strict;
    private final Consumer<String> log;
    private VillageAbri.Zone zone;
    private Location centre;
    private final Map<Long,Light> lights=new LinkedHashMap<>();
    private final Map<String,BlockData> states=new HashMap<>();
    private final Deque<Map.Entry<Integer,Light>> queue=new ArrayDeque<>();
    private final Set<Long> doubtful=new LinkedHashSet<>();
    private Iterator<Light> round=Collections.emptyIterator();
    /** Chunks asked for by this class, and those that do not exist. */
    private final Set<List<Integer>> asked=new HashSet<>(),missing=new HashSet<>();
    private boolean on,scanning;
    private int clock,scan;

    VillageLumieres(Plugin plugin,World world,Table table,BooleanSupplier strict,Consumer<String> log){
        this.plugin=plugin;this.world=world;this.table=table;this.strict=strict;this.log=log;
    }
    int size(){return lights.size();}
    boolean scanning(){return scanning;}
    private static long key(int x,int y,int z){return Block.getBlockKey(x,y,z);}
    boolean is(Block b){return b.getWorld()==world && lights.containsKey(b.getBlockKey());}
    /** Also true for a light that has not been listed yet. */
    boolean looksLike(Block b){
        return b.getWorld()==world && (lights.containsKey(b.getBlockKey()) || table.kinds().contains(b.getType()) && table.unlit(b.getBlockData().getAsString())!=null);
    }

    // ---- Finding them --------------------------------------------------------------------------
    /** Reads the whole area again, one chunk at a time and off the main thread. Lights that are gone are forgotten. */
    void find(VillageAbri.Zone zone,Location centre){
        this.zone=zone;this.centre=centre;
        int id=++scan;
        scanning=zone!=null && table!=NONE;
        if(!scanning)return;
        var chunks=new ArrayDeque<int[]>();
        for(int x=zone.x1()>>4;x<=zone.x2()>>4;x++)for(int z=zone.z1()>>4;z<=zone.z2()>>4;z++)chunks.add(new int[]{x,z});
        next(id,chunks,new HashSet<>());
    }
    private void next(int id,Deque<int[]> chunks,Set<Long> seen){
        if(id!=scan || !plugin.isEnabled())return;
        var at=chunks.poll();
        if(at==null){
            lights.values().removeIf(l->!seen.contains(key(l.x,l.y,l.z)));
            round=Collections.emptyIterator();
            scanning=false;
            log.accept(lights.size()+" lumière(s) trouvée(s) dans le village.");
            return;
        }
        world.getChunkAtAsync(at[0],at[1],false).thenAccept(chunk->{
            if(chunk==null){next(id,chunks,seen);return;}
            var picture=chunk.getChunkSnapshot(false,false,false);
            int low=Math.max(world.getMinHeight(),zone.y1()),high=Math.min(world.getMaxHeight()-1,zone.y2()),bottom=world.getMinHeight();
            Bukkit.getScheduler().runTaskAsynchronously(plugin,()->{
                var found=new ArrayList<int[]>();
                for(int y=low;y<=high;y++){
                    if(picture.isSectionEmpty((y-bottom)>>4)){y|=15;continue;}
                    for(int x=0;x<16;x++)for(int z=0;z<16;z++)
                        if(table.kinds().contains(picture.getBlockType(x,y,z)))found.add(new int[]{(at[0]<<4)+x,y,(at[1]<<4)+z});
                }
                if(!plugin.isEnabled())return;
                Bukkit.getScheduler().runTask(plugin,()->{
                    if(id!=scan)return;
                    for(var f:found){
                        if(!world.isChunkLoaded(f[0]>>4,f[2]>>4))world.getChunkAt(f[0]>>4,f[2]>>4);
                        if(adopt(world.getBlockAt(f[0],f[1],f[2])))seen.add(key(f[0],f[1],f[2]));
                    }
                    next(id,chunks,seen);
                });
            });
        });
    }
    /** Follows this block if it is a light. A real string is not in the table: left alone. */
    private boolean adopt(Block b){
        if(!zone.contains(b.getX(),b.getY(),b.getZ()))return false;
        if(lights.containsKey(b.getBlockKey()))return true;
        String now=b.getBlockData().getAsString(),off=table.unlit(now),lit=table.lit(now);
        if(off==null || lit==null)return false;
        var light=new Light(b.getX(),b.getY(),b.getZ(),states.computeIfAbsent(off,Bukkit::createBlockData),states.computeIfAbsent(lit,Bukkit::createBlockData),false);
        light.on=b.getBlockData().equals(light.lit);
        lights.put(b.getBlockKey(),light);
        // By day everything is off: a crash during a night leaves nothing lit.
        if(light.on!=on)queue.addLast(Map.entry(0,light));
        return true;
    }
    /** Someone may have placed or removed a light here: looked at on the next tick. */
    void changed(Block at){
        if(zone==null)return;
        Bukkit.getScheduler().runTask(plugin,()->{
            for(int x=-2;x<=2;x++)for(int y=-2;y<=2;y++)for(int z=-2;z<=2;z++){
                var b=at.getRelative(x,y,z);
                if(!lights.containsKey(b.getBlockKey()) && table.kinds().contains(b.getType()))adoptPlaced(b);
            }
            if(lights.get(at.getBlockKey()) instanceof Light l)check(l);
        });
    }
    /** Placed by hand: its own state is the right one until the next night. */
    private void adoptPlaced(Block b){
        boolean before=on;
        on=table.lit(b.getBlockData().getAsString()) instanceof String lit && key(lit).equals(key(b.getBlockData().getAsString()));
        try{adopt(b);}finally{on=before;}
    }

    // ---- Keeping them --------------------------------------------------------------------------
    /** A block has changed: the lights around it may have followed. */
    void doubt(Block b){
        if(lights.isEmpty())return;
        int x=b.getX(),y=b.getY(),z=b.getZ();
        for(long k:new long[]{key(x,y,z),key(x+1,y,z),key(x-1,y,z),key(x,y,z+1),key(x,y,z-1),key(x,y+1,z),key(x,y-1,z)})
            if(lights.containsKey(k))doubtful.add(k);
    }
    private void check(Light l){
        if(lights.get(key(l.x,l.y,l.z))!=l || !world.isChunkLoaded(l.x>>4,l.z>>4))return;
        var b=world.getBlockAt(l.x,l.y,l.z);
        if(b.getBlockData().equals(l.state()))return;
        if(!strict.getAsBoolean()){
            // Removed by an administrator, or switched with the commands of the lights.
            if(!table.kinds().contains(b.getType())){lights.remove(b.getBlockKey());round=Collections.emptyIterator();return;}
            if(b.getBlockData().equals(l.on?l.off:l.lit)){l.on=!l.on;return;}
        }
        b.setBlockData(l.state(),false);
    }
    /** All of them, now. Returns how many had to be put back. */
    int checkAll(){
        int wrong=0;
        for(var l:List.copyOf(lights.values()))
            if(world.isChunkLoaded(l.x>>4,l.z>>4) && !world.getBlockAt(l.x,l.y,l.z).getBlockData().equals(l.state())){wrong++;check(l);}
        return wrong;
    }

    // ---- Switching -----------------------------------------------------------------------------
    /** Starts again from the whole list, so a change of mind halfway leaves nothing behind. */
    /** Removes the soft light, at the start and at the stop of the server. */
    void dark(){table.dark(world);}
    void turn(boolean on,int duration){
        this.on=on;clock=0;queue.clear();
        if(!on)table.dark(world);
        var list=new ArrayList<>(lights.values());
        if(centre!=null)list.sort(Comparator.comparingDouble(l->Math.hypot(l.x-centre.getX(),l.z-centre.getZ())));
        for(int i=0;i<list.size();i++)queue.add(Map.entry(due(i,list.size(),duration),list.get(i)));
    }
    void tick(int perTick){
        for(long k:doubtful)if(lights.get(k) instanceof Light l)check(l);
        doubtful.clear();
        // Everything is read again once a second, a slice at a time.
        for(int n=(lights.size()+19)/20;n>0;n--){
            if(!round.hasNext()){round=List.copyOf(lights.values()).iterator();if(!round.hasNext())break;}
            check(round.next());
        }
        if(queue.isEmpty())return;
        clock++;
        for(int n=Math.min(perTick,queue.size());n>0 && !queue.isEmpty() && queue.peek().getKey()<=clock;n--){
            var l=queue.poll().getValue();
            var chunk=List.of(l.x>>4,l.z>>4);
            if(l.on==on && !on || missing.contains(chunk) || lights.get(key(l.x,l.y,l.z))!=l)continue;
            if(!world.isChunkLoaded(chunk.get(0),chunk.get(1))){
                // Asked once, without freezing the server; the light waits at the end of the queue.
                if(asked.add(chunk))world.getChunkAtAsync(chunk.get(0),chunk.get(1),false).thenAccept(c->{
                    if(c==null)missing.add(chunk);
                    else world.addPluginChunkTicket(chunk.get(0),chunk.get(1),plugin);
                });
                queue.addLast(Map.entry(0,l));
                continue;
            }
            check(l);
            // Forgotten by the check: removed meanwhile.
            if(lights.get(key(l.x,l.y,l.z))!=l)continue;
            l.on=on;
            var b=world.getBlockAt(l.x,l.y,l.z);
            if(!b.getBlockData().equals(l.state()))b.setBlockData(l.state(),false);
            if(on)table.glow(b);
        }
        if(queue.isEmpty()){
            for(var c:asked)world.removePluginChunkTicket(c.get(0),c.get(1),plugin);
            asked.clear();
        }
    }
}
