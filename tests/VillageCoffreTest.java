package noel;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.util.UUID;

/** Files of the players' belongings: never lost, never overwritten, never half written. */
public class VillageCoffreTest {
    private static final class Crash extends Error {}
    private interface Action {void run() throws Exception;}
    private static boolean fails(Action a) throws Exception {
        try{a.run();return false;}catch(IOException|RuntimeException e){return true;}
    }
    private static byte[] text(String s){return s.getBytes(StandardCharsets.UTF_8);}
    public static void main(String[] args) throws Exception {
        boolean on=false;
        assert on=true;
        if(!on)throw new IllegalStateException("lancer avec -ea");
        var folder=Files.createTempDirectory("coffre");
        var files=new VillageCoffre(folder);
        UUID a=UUID.randomUUID(),b=UUID.randomUUID();
        assert files.pending(a).isEmpty() && !files.anyOwed();
        var file=files.store(a,"id-1",text("épée"));
        assert new String(files.read(file),StandardCharsets.UTF_8).equals("épée");
        assert VillageCoffre.id(file).equals("id-1") && files.anyOwed();
        // Still owed: a second one is refused, the first one is intact. Another player is not concerned.
        assert fails(()->files.store(a,"id-2",text("rien")));
        assert files.pending(a).size()==1 && new String(files.read(file),StandardCharsets.UTF_8).equals("épée");
        files.store(b,"id-1",text("arc"));
        assert files.pending(b).size()==1;
        // Given back: filed, kept, and a new one is possible.
        files.classify(file);
        assert files.pending(a).isEmpty() && files.returned(a,"id-1")!=null && files.returned(b,"id-1")==null;
        var second=files.store(a,"id-2",text("deux"));
        // Damaged file: detected, whatever the byte.
        byte[] good=Files.readAllBytes(second);
        for(int i=0;i<good.length;i++){
            byte[] bad=good.clone();bad[i]^=1;
            Files.write(second,bad);
            assert fails(()->files.read(second)):"octet "+i;
        }
        for(int n=0;n<good.length;n++){
            Files.write(second,java.util.Arrays.copyOf(good,n));
            assert fails(()->files.read(second)):"coupé à "+n;
        }
        Files.write(second,good);
        files.cancel(second);
        // Failure at each step: nothing is owed, nothing remains.
        for(var step:new String[]{"avant-ecriture","temporaire-ecrit","fichier-en-place"}){
            VillageCoffre.probe=s->{if(s.equals(step))throw new IllegalStateException("panne "+s);};
            assert fails(()->files.store(a,"id-3",text("trois"))):step;
            assert files.pending(a).isEmpty():step;
        }
        // Crash at each step: the file is either absent or complete.
        for(var step:new String[]{"avant-ecriture","temporaire-ecrit","fichier-en-place"}){
            VillageCoffre.probe=s->{if(s.equals(step))throw new Crash();};
            try{files.store(a,"id-4",text("quatre"));assert false;}catch(Crash expected){}
            VillageCoffre.probe=s->{};
            var left=new VillageCoffre(folder).pending(a);
            assert left.size()==(step.equals("fichier-en-place")?1:0):step+" "+left;
            for(var f:left){assert new String(files.read(f),StandardCharsets.UTF_8).equals("quatre");files.cancel(f);}
        }
        // A temporary file left by a crash does not prevent the next one.
        files.store(a,"id-4",text("quatre"));
        // The folder cannot be used: refused.
        var blocked=folder.resolve("bloque");
        Files.createDirectories(blocked);
        Files.writeString(blocked.resolve("attente"),"un fichier à la place du dossier");
        assert fails(()->new VillageCoffre(blocked).store(a,"id-5",text("cinq")));
        // Leftovers, and their return if the player file went back in time.
        var rest=files.storeLeftover(a,"id-1-reste",text("reste"));
        assert files.hasLeftover(a,"id-1-reste") && files.leftovers(a).size()==1;
        files.reopenLeftover(files.classify(rest));
        assert files.leftovers(a).size()==1 && files.returned(a,"id-1-reste")==null;
        // Purge: only old copies already given back.
        long now=System.currentTimeMillis();
        Files.setLastModifiedTime(files.returned(a,"id-1"),FileTime.fromMillis(now-40*86_400_000L));
        Files.setLastModifiedTime(files.pending(a).getFirst(),FileTime.fromMillis(now-400*86_400_000L));
        assert files.purge(50,now)==0;
        assert files.purge(30,now)==1 && files.returned(a,"id-1")==null && files.pending(a).size()==1;
        try(var all=Files.walk(folder)){all.sorted(java.util.Comparator.reverseOrder()).forEach(f->f.toFile().delete());}
        System.out.println("OK: atomic files, refusal, damage, failures, crashes, leftovers, purge");
    }
}
