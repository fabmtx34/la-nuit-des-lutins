package noel;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;

/**
 * What the village looked like before anything was broken, one line per block, forced to the disk before the
 * block disappears. The first state of a block is the good one. The file only goes away once the village is repaired
 * and the world saved, so a crash at any moment leaves enough to repair.
 */
final class VillageCarnet {
    /** content: extra data of the block (sign, chest...), in base 64, or empty. */
    record Entry(int x,int y,int z,String data,String content){}
    private static final String HEADER="LUTINS-CASSE-1 ";
    private final Path file;
    private final String world;
    private final Map<List<Integer>,Entry> entries=new LinkedHashMap<>();
    private int damaged;

    /** Reads what a previous run left. A line cut by a crash is ignored: its block was not broken yet. */
    VillageCarnet(Path file,String world) throws IOException {
        this.file=file;this.world=world;
        if(!Files.exists(file))return;
        var lines=new String(Files.readAllBytes(file),StandardCharsets.UTF_8).split("\n",-1);
        // A crash while creating the file: nothing was broken yet.
        if(lines.length<2)return;
        if(!lines[0].equals(HEADER+world))throw new IOException("carnet d'un autre monde : "+lines[0]);
        for(int i=1;i<lines.length;i++){
            if(lines[i].isEmpty())continue;
            var entry=parse(lines[i]);
            if(entry==null)damaged++;else entries.putIfAbsent(List.of(entry.x(),entry.y(),entry.z()),entry);
        }
    }
    Collection<Entry> entries(){return Collections.unmodifiableCollection(entries.values());}
    int damaged(){return damaged;}
    boolean knows(int x,int y,int z){return entries.containsKey(List.of(x,y,z));}
    /** On the disk when it returns. On failure nothing is kept, and the caller puts the blocks back. */
    void add(List<Entry> list) throws IOException {
        var fresh=list.stream().filter(e->!knows(e.x(),e.y(),e.z())).toList();
        if(fresh.isEmpty())return;
        Files.createDirectories(file.getParent());
        try(var out=FileChannel.open(file,StandardOpenOption.CREATE,StandardOpenOption.WRITE)){
            long before=out.size();
            // Nothing readable yet: start the file again, header first.
            if(entries.isEmpty())before=0;
            var text=new StringBuilder();
            if(before==0)text.append(HEADER).append(world).append('\n');
            // A line cut by a crash may end the file.
            else text.append('\n');
            for(var e:fresh)text.append(line(e)).append('\n');
            try{
                out.truncate(before);out.position(before);
                var bytes=ByteBuffer.wrap(text.toString().getBytes(StandardCharsets.UTF_8));
                while(bytes.hasRemaining())out.write(bytes);
                out.force(true);
            }catch(IOException e){
                try{out.truncate(before);}catch(IOException ignored){}
                throw e;
            }
        }
        for(var e:fresh)entries.put(List.of(e.x(),e.y(),e.z()),e);
    }
    /** The village is repaired and saved. */
    void clear() throws IOException {
        Files.deleteIfExists(file);
        entries.clear();damaged=0;
    }

    static String line(Entry e){
        String body=e.x()+" "+e.y()+" "+e.z()+"\t"+e.data()+"\t"+e.content();
        return sum(body)+"\t"+body;
    }
    /** Null if the line is not whole. */
    static Entry parse(String line){
        var part=line.split("\t",-1);
        if(part.length!=4 || !sum(line.substring(part[0].length()+1)).equals(part[0]))return null;
        var at=part[1].split(" ");
        return new Entry(Integer.parseInt(at[0]),Integer.parseInt(at[1]),Integer.parseInt(at[2]),part[2],part[3]);
    }
    private static String sum(String text){
        var crc=new CRC32();
        crc.update(text.getBytes(StandardCharsets.UTF_8));
        return Long.toHexString(crc.getValue());
    }
    /** What an elf may break in the village: wooden doors everywhere, fragile blocks in the stalls, nothing protected. */
    static boolean breakable(boolean kept,boolean door,boolean fragile,boolean stall){return !kept && (door || fragile && stall);}
}
