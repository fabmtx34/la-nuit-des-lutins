package noel;

import java.util.List;
import static noel.VillageHorloge.Phase.*;
import static noel.VillageAbri.State.LIBRE;
import static noel.VillageAbri.State.PROTEGE;
import static noel.VillageAbri.State.SORTIR;
import static noel.VillageEquipement.Arme.*;

/** Course of the village event, time in the workshop, equipment, lights: the parts without the game. */
public class VillageTest {
    public static void main(String[] args){
        boolean on=false;
        assert on=true;
        if(!on)throw new IllegalStateException("lancer avec -ea");
        course();shelter();equipment();lights();
        System.out.println("OK: bell, night, workshop, equipment, lights");
    }
    private static void course(){
        var c=new VillageHorloge();
        for(int i=0;i<100;i++)assert !c.tick() && c.phase()==JOUR;
        assert !c.finish(10) && !c.running();
        assert c.ring(45) && !c.ring(45) && c.phase()==COMPTE && c.remainingSeconds()==45;
        for(int i=1;i<900;i++){assert !c.tick();assert !c.ring(45);}
        assert c.remainingSeconds()==1;
        assert c.tick() && c.phase()==VAGUES && !c.ring(45);
        for(int i=0;i<5000;i++)assert !c.tick();
        assert c.finish(10) && !c.finish(10) && c.phase()==AUBE && !c.ring(45);
        for(int i=1;i<200;i++)assert !c.tick();
        assert c.tick() && c.phase()==JOUR && c.ring(5);
        // Stopped during the countdown.
        assert c.finish(1) && c.phase()==AUBE;
        // Time moves forward only: noon to midnight, midnight to noon across the day change.
        assert VillageHorloge.hour(6000,18000,0)==6000 && VillageHorloge.hour(6000,18000,.5)==12000 && VillageHorloge.hour(6000,18000,1)==18000;
        assert VillageHorloge.hour(18000,6000,.5)==0 && VillageHorloge.hour(18000,6000,1)==6000;
        assert VillageHorloge.gap(23990,10)==20 && VillageHorloge.gap(6000,18000)==12000;
    }
    private static void shelter(){
        // Same box whatever the order of the corners, negative coordinates included.
        var z=VillageAbri.Zone.of(-86,81,-354,-95,70,-368);
        assert z.equals(VillageAbri.Zone.of(-95,70,-368,-86,81,-354));
        assert z.contains(-90.5,71,-361) && z.contains(-85.01,71,-361) && !z.contains(-85,71,-361) && z.contains(-95,70,-368) && !z.contains(-95.01,71,-361);
        assert !z.contains(-84,71,-361) && z.contains(-84,71,-361,2);
        assert z.out(-86,-361,2)[0]==-83 && z.out(-94.5,-361,2)[0]==-97 && z.out(-90,-367.5,2)[1]==-370;
        for(double x=-94.9;x<-85;x+=.7)for(double y=-367.9;y<-353;y+=.7){double[] o=z.out(x,y,1);assert !z.contains(o[0],71,o[1]);}
        var a=new VillageAbri();
        assert a.advance(false,true,5,5,15)==LIBRE && a.advance(true,false,5,5,15)==LIBRE;
        for(int i=1;i<20;i++)assert a.advance(true,true,5,5,15)==PROTEGE;
        assert a.advance(true,true,5,5,15)==VillageAbri.State.COMPTE && a.remainingSeconds(5,15)==15;
        for(int i=21;i<80;i++)assert a.advance(true,true,5,5,15)==VillageAbri.State.COMPTE;
        assert a.advance(true,true,5,5,15)==SORTIR;
        // Going out and in again gives nothing back, and no second protection.
        assert a.firstExit() && !a.firstExit();
        assert a.advance(true,false,5,5,15)==LIBRE && a.advance(true,true,5,5,15)==SORTIR;
        a.reset();
        assert a.advance(true,true,5,5,15)==PROTEGE && a.firstExit();
        var none=new VillageAbri();
        assert none.advance(true,true,5,0,0)==SORTIR;
    }
    private static void equipment(){
        for(int t=1;t<=5;t++){
            for(var style:VillageEquipement.Style.values())assert VillageEquipement.armor(t,style).size()==4;
            assert MASSE.allowed(t,4)==(t>=4) && MASSE.allowed(t,5)==(t==5) && EPEE.allowed(t,4);
        }
        String[][] worn={{"LEATHER","COPPER","IRON","DIAMOND","DIAMOND"},{"COPPER","IRON","DIAMOND","NETHERITE","NETHERITE"},{"LEATHER","LEATHER","COPPER","CHAINMAIL","CHAINMAIL"}};
        for(var style:VillageEquipement.Style.values())for(int t=1;t<=5;t++)assert VillageEquipement.armor(t,style).get(1).equals(worn[style.ordinal()][t-1]+"_CHESTPLATE"):style+" "+t;
        assert EPEE.item(1).equals("STONE_SWORD") && LANCE.item(2).equals("COPPER_SPEAR") && HACHE.item(4).equals("DIAMOND_AXE") && ARC.item(5).equals("BOW") && MASSE.item(4).equals("MACE");
        var c=VillageEquipement.Choix.base(List.of("epee","bouclier","inconnu"),2,1);
        assert c.shield && c.style==VillageEquipement.Style.NORMAL && c.melee.equals(List.of(EPEE)) && c.ranged.isEmpty();
        assert c.kit(1,4).size()==6 && !c.kit(1,4).containsKey("fleches");
        c.take(HACHE);c.take(EPEE);
        assert c.melee.equals(List.of(HACHE,EPEE));
        c.take(EPEE);
        assert c.count(EPEE)==2 && c.giveBack(EPEE) && c.count(EPEE)==1 && !c.giveBack(LANCE);
        c.take(ARC);c.take(ARBALETE);
        assert c.ranged.equals(List.of(ARBALETE)) && c.kit(1,4).get("fleches").equals("ARROW");
        // The mace is dropped from the kit if the tier goes back.
        c.take(MASSE);
        assert c.kit(4,4).containsValue("MACE") && !c.kit(3,4).containsValue("MACE");
        // Each tag of a kit has its own slot.
        var slots=new java.util.HashSet<Integer>();
        for(var tag:c.kit(5,4).keySet())assert slots.add(VillageEquipement.slot(tag)):tag;
        c.change(VillageEquipement.Style.TANK);
        assert c.melee.equals(List.of(MASSE)) && c.ranged.isEmpty() && c.shield && c.max(ARC)==0 && !c.giveBack(MASSE);
        c.take(ARC);c.take(LANCE);
        assert c.melee.equals(List.of(LANCE)) && c.ranged.isEmpty() && c.kit(1,4).get("bouclier").equals("SHIELD") && c.slot("bouclier")==40;
        c.change(VillageEquipement.Style.AMBIDEXTRE);
        assert c.melee.equals(List.of(LANCE,LANCE)) && !c.kit(1,4).containsKey("bouclier") && c.slot("melee1")==40 && c.slot("melee0")==0;
        c.take(HACHE);
        assert c.melee.equals(List.of(LANCE,HACHE));
        c.change(VillageEquipement.Style.NORMAL);
        assert c.slot("melee1")==1 && c.shield && VillageEquipement.Choix.base(List.of("hache","ambidextre"),2,1).melee.equals(List.of(HACHE,HACHE));
    }
    private static final String TABLE="""
        {"version":2,"pieces":[
         {"nom":"a","eteint":"minecraft:tripwire[attached=false,disarmed=true,north=true,powered=false]","allume":"minecraft:tripwire[attached=false,disarmed=true,north=true,powered=true]"},
         {"nom":"b","categorie":"boule","eteint":"minecraft:tripwire[attached=true,disarmed=true,north=true,powered=false]","allume":"minecraft:tripwire[attached=true,disarmed=true,north=true,powered=true]",
          "autres_etats":{"eteint":["minecraft:tripwire[attached=true,disarmed=true,north=false,powered=false]"],"allume":["minecraft:tripwire[attached=true,disarmed=true,north=false,powered=true]"]}}]}""";
    private static void lights(){
        var t=VillageLumieres.read(new java.io.StringReader(TABLE));
        // Any order of the properties, both states of the pair, the other rotation.
        assert t.lit("tripwire[powered=false,north=true,disarmed=true,attached=false]").endsWith("north=true,powered=true]");
        assert t.unlit("minecraft:tripwire[attached=false,disarmed=true,north=true,powered=true]").endsWith("north=true,powered=false]");
        assert t.lit("minecraft:tripwire[attached=true,disarmed=true,north=false,powered=false]").contains("north=false,powered=true");
        // A real string is never a light.
        assert t.lit("minecraft:tripwire[attached=false,disarmed=false,north=true,powered=false]")==null && t.unlit("minecraft:stone")==null;
        boolean refused=false;
        try{VillageLumieres.read(new java.io.StringReader("{\"pieces\":[{\"eteint\":\"a\",\"allume\":\"b\"},{\"eteint\":\"a\",\"allume\":\"c\"}]}"));}catch(RuntimeException e){refused=true;}
        assert refused;
        // Only balls light the place around, on or off, whatever their rotation.
        assert t.glows("tripwire[attached=true,disarmed=true,north=true,powered=false]") && t.glows("tripwire[attached=true,disarmed=true,north=false,powered=true]");
        assert !t.glows("tripwire[attached=false,disarmed=true,north=true,powered=true]") && !t.glows("minecraft:stone");
        var glows=new java.util.ArrayList<List<Integer>>();
        for(int x=0;x<12;x++)if(VillageLumieres.glow(x,5,0,glows,p->p.get(2)!=0) instanceof List<Integer> at)glows.add(at);
        assert glows.equals(List.of(List.of(0,5,1),List.of(4,5,1),List.of(8,5,1))):glows;
        assert VillageLumieres.glow(0,5,0,List.of(),p->p.get(1)==4).equals(List.of(0,4,0)) && VillageLumieres.glow(0,5,0,List.of(),p->false)==null;
        assert VillageLumieres.due(0,2,900)==450 && VillageLumieres.due(1,2,900)==900 && VillageLumieres.due(3,9,0)==0;
    }
}
