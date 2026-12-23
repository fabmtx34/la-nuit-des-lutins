package noel;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.function.Consumer;

/**
 * Files holding the belongings of the players during the village event. No Bukkit here.
 * A file goes through folders: attente (owed to the player), then rendues (given back, kept for a while).
 * restes: what did not fit in the inventory, still owed. remplacees: what a restore replaced, never deleted.
 * A file is written aside, forced to the disk, read again, then moved in one step to its final name.
 */
final class VillageCoffre {
    static final String HEADER="LUTINS-VILLAGE-1";
    /** Called at each step. Tests use it to stop everything at a chosen moment; the game never sets it. */
    static volatile Consumer<String> probe=step->{};
    private final Path pending,returned,leftovers,replaced;

    VillageCoffre(Path folder){
        pending=folder.resolve("attente");returned=folder.resolve("rendues");
        leftovers=folder.resolve("restes");replaced=folder.resolve("remplacees");
    }

    /** Belongings owed to this player, oldest first. More than one should never happen. */
    List<Path> pending(UUID player) throws IOException {return list(pending,player);}
    List<Path> leftovers(UUID player) throws IOException {return list(leftovers,player);}
    boolean anyOwed() throws IOException {return !list(pending,null).isEmpty() || !list(leftovers,null).isEmpty();}
    /** A copy already given back, or null. */
    Path returned(UUID player,String id){
        var file=returned.resolve(name(player,id));
        return Files.isRegularFile(file)?file:null;
    }
    static String id(Path file){
        String name=file.getFileName().toString();
        return name.substring(37,name.length()-".sauvegarde".length());
    }

    /** Puts belongings aside. Refuses if some are still owed: an owed file is never overwritten. */
    Path store(UUID player,String id,byte[] body) throws IOException {
        if(!pending(player).isEmpty())throw new FileAlreadyExistsException("une sauvegarde attend déjà d'être rendue");
        return write(pending,player,id,body);
    }
    Path storeLeftover(UUID player,String id,byte[] body) throws IOException {return write(leftovers,player,id,body);}
    boolean hasLeftover(UUID player,String id){return Files.exists(leftovers.resolve(name(player,id)));}
    /** A leftover given back is owed again. */
    void reopenLeftover(Path file) throws IOException {
        Files.createDirectories(leftovers);
        Files.move(file,leftovers.resolve(file.getFileName()),StandardCopyOption.ATOMIC_MOVE);
    }
    Path storeReplaced(UUID player,String id,byte[] body) throws IOException {return write(replaced,player,id,body);}

    /** Marks a file as given back. */
    Path classify(Path file) throws IOException {
        Files.createDirectories(returned);
        var target=Files.move(file,returned.resolve(file.getFileName()),StandardCopyOption.ATOMIC_MOVE);
        sync(returned);sync(file.getParent());
        return target;
    }
    /** Forgets a file whose player never lost anything. */
    void cancel(Path file) throws IOException {Files.deleteIfExists(file);}

    /** Content of a file, checked against its fingerprint. */
    byte[] read(Path file) throws IOException {
        byte[] all=Files.readAllBytes(file);
        int head=HEADER.length()+1+64+1;
        if(all.length<head || !new String(all,0,HEADER.length()+1,StandardCharsets.US_ASCII).equals(HEADER+"\n"))
            throw new IOException("sauvegarde illisible : "+file.getFileName());
        byte[] body=Arrays.copyOfRange(all,head,all.length);
        if(!new String(all,HEADER.length()+1,65,StandardCharsets.US_ASCII).equals(hash(body)+"\n"))
            throw new IOException("sauvegarde abîmée : "+file.getFileName());
        return body;
    }

    /** Deletes the copies given back more than this many days ago. Files still owed are never touched. */
    int purge(int days,long now) throws IOException {
        int n=0;
        for(var file:list(returned,null))if(now-Files.getLastModifiedTime(file).toMillis()>days*86_400_000L){Files.delete(file);n++;}
        return n;
    }

    private Path write(Path folder,UUID player,String id,byte[] body) throws IOException {
        Files.createDirectories(folder);
        var target=folder.resolve(name(player,id));
        if(Files.exists(target))throw new FileAlreadyExistsException(target.getFileName().toString());
        var temporary=folder.resolve(name(player,id)+".tmp");
        var out=new ByteArrayOutputStream();
        out.write((HEADER+"\n"+hash(body)+"\n").getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        probe.accept("avant-ecriture");
        try{
            try(var channel=FileChannel.open(temporary,StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.WRITE)){
                var buffer=ByteBuffer.wrap(out.toByteArray());
                while(buffer.hasRemaining())channel.write(buffer);
                channel.force(true);
            }
            probe.accept("temporaire-ecrit");
            if(!Arrays.equals(read(temporary),body))throw new IOException("relecture différente");
            Files.move(temporary,target,StandardCopyOption.ATOMIC_MOVE);
        }catch(IOException|RuntimeException e){
            try{Files.deleteIfExists(temporary);}catch(IOException ignored){}
            throw e;
        }
        try{
            sync(folder);
            probe.accept("fichier-en-place");
            if(!Arrays.equals(read(target),body))throw new IOException("relecture différente");
        }catch(IOException|RuntimeException e){
            Files.deleteIfExists(target);
            throw e;
        }
        return target;
    }
    private static String name(UUID player,String id){
        if(!id.matches("[0-9A-Za-z-]+"))throw new IllegalArgumentException(id);
        return player+"_"+id+".sauvegarde";
    }
    private static List<Path> list(Path folder,UUID player) throws IOException {
        if(!Files.isDirectory(folder))return List.of();
        try(var files=Files.list(folder)){
            return files.filter(f->f.getFileName().toString().matches("[0-9a-f-]{36}_[0-9A-Za-z-]+[.]sauvegarde"))
                .filter(f->player==null || f.getFileName().toString().startsWith(player+"_")).sorted().toList();
        }catch(java.io.UncheckedIOException e){throw e.getCause();}
    }
    /** Forces a rename to the disk where folders can be opened (not on Windows, whose journal covers it). */
    private static void sync(Path folder){
        try(var channel=FileChannel.open(folder,StandardOpenOption.READ)){channel.force(true);}catch(IOException ignored){}
    }
    static String hash(byte[] body){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
}
