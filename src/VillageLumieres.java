package noel;

import java.util.*;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.plugin.Plugin;

/**
 * Lights of the village: a list of places with two block states, off and on, switched a few at a time.
 * Lines of village/lumieres.yml, list "lumieres": "x y z | step | state off | state on". Steps light up one
 * after the other during the countdown. A block that is neither of its two states is left alone.
 */
final class VillageLumieres {
    record Light(int x,int y,int z,int step,String off,String on){
        static Light parse(String line){
            var part=line.split("\\|");
            if(part.length!=4)throw new IllegalArgumentException("quatre parties attendues : "+line);
            var at=part[0].trim().split("\\s+");
            if(at.length!=3)throw new IllegalArgumentException("x y z attendus : "+line);
            return new Light(Integer.parseInt(at[0]),Integer.parseInt(at[1]),Integer.parseInt(at[2]),
                Integer.parseInt(part[1].trim()),part[2].trim(),part[3].trim());
        }
    }
    /** Tick at which each light is due: steps share the duration, all at once when it is 0. */
    static List<Map.Entry<Integer,Light>> schedule(List<Light> lights,int duration){
        var steps=new TreeSet<Integer>();
        for(var l:lights)steps.add(l.step());
        var rank=new HashMap<Integer,Integer>();
        for(int s:steps)rank.put(s,rank.size());
        return lights.stream().sorted(Comparator.comparingInt(Light::step))
            .map(l->Map.entry(duration*(rank.get(l.step())+1)/Math.max(1,steps.size()),l)).toList();
    }

    private final Plugin plugin;
    private final World world;
    private final Consumer<String> log;
    private List<Light> lights=List.of();
    private final Deque<Map.Entry<Integer,Light>> queue=new ArrayDeque<>();
    private final Map<String,BlockData> states=new HashMap<>();
    /** Chunks asked for by this class, and those that do not exist. */
    private final Set<List<Integer>> asked=new HashSet<>(),missing=new HashSet<>();
    private boolean on;
    private int clock;

    VillageLumieres(Plugin plugin,World world,Consumer<String> log){this.plugin=plugin;this.world=world;this.log=log;}
    int size(){return lights.size();}
    int waiting(){return queue.size();}
    void load(List<String> lines){
        var list=new ArrayList<Light>();
        for(var line:lines){
            try{
                var l=Light.parse(line);
                states.computeIfAbsent(l.off(),Bukkit::createBlockData);states.computeIfAbsent(l.on(),Bukkit::createBlockData);
                list.add(l);
            }catch(RuntimeException e){log.accept("Lumière ignorée : "+e.getMessage());}
        }
        lights=List.copyOf(list);
    }
    /** Starts again from the whole list, so a change of mind halfway leaves nothing behind. */
    void turn(boolean on,int duration){
        this.on=on;clock=0;queue.clear();
        queue.addAll(schedule(lights,duration));
    }
    void tick(int perTick){
        if(queue.isEmpty())return;
        clock++;
        for(int n=Math.min(perTick,queue.size());n>0 && !queue.isEmpty() && queue.peek().getKey()<=clock;n--){
            var next=queue.poll();
            var l=next.getValue();
            var chunk=List.of(l.x()>>4,l.z()>>4);
            if(missing.contains(chunk))continue;
            if(!world.isChunkLoaded(chunk.get(0),chunk.get(1))){
                // Asked once, without freezing the server; the light waits at the end of the queue.
                if(asked.add(chunk))world.getChunkAtAsync(chunk.get(0),chunk.get(1),false).thenAccept(c->{
                    if(c==null)missing.add(chunk);
                    else world.addPluginChunkTicket(chunk.get(0),chunk.get(1),plugin);
                });
                queue.addLast(Map.entry(0,l));
                continue;
            }
            var block=world.getBlockAt(l.x(),l.y(),l.z());
            var now=block.getBlockData();
            BlockData off=states.get(l.off()),lit=states.get(l.on()),wanted=on?lit:off;
            if(!now.equals(wanted) && (now.equals(off)||now.equals(lit)))block.setBlockData(wanted,false);
        }
        if(queue.isEmpty()){
            for(var c:asked)world.removePluginChunkTicket(c.get(0),c.get(1),plugin);
            asked.clear();
        }
    }
}
