package noel;

import java.nio.file.*;
import java.util.*;

/** States of the broken blocks on the disk: first one wins, cut lines, other world, failures, rule of what may break. */
public class VillageCarnetTest {
    private static VillageCarnet.Entry e(int x,String data){return new VillageCarnet.Entry(x,70,-360,data,x%2==0?"":"QUJD");}
    public static void main(String[] args) throws Exception {
        boolean on=false;
        assert on=true;
        if(!on)throw new IllegalStateException("lancer avec -ea");
        var dir=Files.createTempDirectory("carnet");
        var file=dir.resolve("village").resolve("casse.txt");
        var a=new VillageCarnet(file,"noel");
        assert a.entries().isEmpty() && !Files.exists(file);
        a.add(List.of());
        assert !Files.exists(file):"rien de cassé : pas de fichier";
        a.add(List.of(e(1,"minecraft:oak_door[half=lower]"),e(2,"minecraft:oak_door[half=upper]")));
        a.add(List.of(e(1,"minecraft:air"),e(3,"minecraft:oak_sign[rotation=4]")));
        // Read again: the first state of each block, in order.
        var b=new VillageCarnet(file,"noel");
        assert List.copyOf(b.entries()).equals(List.of(e(1,"minecraft:oak_door[half=lower]"),e(2,"minecraft:oak_door[half=upper]"),e(3,"minecraft:oak_sign[rotation=4]")));
        assert b.damaged()==0 && b.knows(1,70,-360) && !b.knows(4,70,-360);
        // Cut at any byte: never an error, never a wrong block, and what comes next is kept.
        byte[] whole=Files.readAllBytes(file);
        var all=List.copyOf(b.entries());
        for(int n=0;n<whole.length;n++){
            Files.write(file,Arrays.copyOf(whole,n));
            var c=new VillageCarnet(file,"noel");
            var read=List.copyOf(c.entries());
            assert read.equals(all.subList(0,read.size())):n;
            c.add(List.of(e(9,"minecraft:stone")));
            var d=List.copyOf(new VillageCarnet(file,"noel").entries());
            assert d.size()==read.size()+1 && d.getLast().equals(e(9,"minecraft:stone")) && d.subList(0,read.size()).equals(read):n;
        }
        // One damaged byte loses one line at most.
        for(int n="LUTINS-CASSE-1 noel\n".length();n<whole.length;n++){
            var bad=whole.clone();bad[n]^=1;
            Files.write(file,bad);
            for(var x:new VillageCarnet(file,"noel").entries())assert all.contains(x):n;
        }
        Files.write(file,whole);
        boolean refused=false;
        try{new VillageCarnet(file,"autre");}catch(java.io.IOException x){refused=true;}
        assert refused && Files.exists(file):"carnet d'un autre monde : ni lu, ni effacé";
        b.clear();
        assert !Files.exists(file) && b.entries().isEmpty();
        // Folder that cannot be used: an error, and nothing is believed written.
        var blocked=dir.resolve("bloque");Files.writeString(blocked,"x");
        var f=new VillageCarnet(blocked.resolve("casse.txt"),"noel");
        refused=false;
        try{f.add(List.of(e(1,"minecraft:stone")));}catch(java.io.IOException x){refused=true;}
        assert refused && f.entries().isEmpty();
        // kept, door, fragile, stall
        assert VillageCarnet.breakable(false,true,true,false) && VillageCarnet.breakable(false,false,true,true);
        assert !VillageCarnet.breakable(false,false,true,false) && !VillageCarnet.breakable(false,false,false,true);
        for(int i=0;i<8;i++)assert !VillageCarnet.breakable(true,(i&1)>0,(i&2)>0,(i&4)>0);
        System.out.println("OK: broken blocks on disk, cuts, damage, other world, rule");
    }
}
