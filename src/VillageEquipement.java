package noel;

import java.util.*;

/** Equipment of the workshop: materials by tier and personal choice. Names of vanilla items, no Bukkit here. */
final class VillageEquipement {
    static final String[] WEAPON={"STONE","COPPER","IRON","DIAMOND","NETHERITE"};
    static final String[] ARMOR={"LEATHER","COPPER","IRON","DIAMOND","NETHERITE"};
    static final String[] MATERIAL={"cuir et pierre","cuivre","fer","diamant","netherite"};
    static final String LIGHT="CHAINMAIL";
    /** First tier with a choice between heavy and light armour. */
    static final int LIGHT_FROM=3;
    enum Arme {
        EPEE("Épée","_SWORD",true),HACHE("Hache","_AXE",true),LANCE("Lance","_SPEAR",true),MASSE("Masse","MACE",true),
        ARC("Arc","BOW",false),ARBALETE("Arbalète","CROSSBOW",false);
        final String label,item;
        final boolean melee;
        Arme(String label,String item,boolean melee){this.label=label;this.item=item;this.melee=melee;}
        String item(int tier){return item.startsWith("_")?WEAPON[index(tier)]+item:item;}
        boolean allowed(int tier,int maceTier){return this!=MASSE || tier>=maceTier;}
        static Arme of(String id){
            for(var a:values())if(a.name().equalsIgnoreCase(id))return a;
            return null;
        }
    }
    static int index(int tier){return Math.clamp(tier,1,WEAPON.length)-1;}
    /** Head, chest, legs, feet. */
    static List<String> armor(int tier,boolean light){
        String m=light && tier>=LIGHT_FROM?LIGHT:ARMOR[index(tier)];
        return List.of(m+"_HELMET",m+"_CHESTPLATE",m+"_LEGGINGS",m+"_BOOTS");
    }

    /** What a player asked for. The tier only decides the material. */
    static final class Choix {
        boolean light,shield;
        final List<Arme> melee=new ArrayList<>(),ranged=new ArrayList<>();

        /** From the "base" list of config.yml: weapons, "bouclier", "legere". Unknown words are ignored. */
        static Choix base(List<String> words,int meleeMax,int rangedMax){
            var c=new Choix();
            for(var word:words){
                if(word.equalsIgnoreCase("bouclier"))c.shield=true;
                else if(word.equalsIgnoreCase("legere"))c.light=true;
                else if(Arme.of(word) instanceof Arme a)c.take(a,a.melee?meleeMax:rangedMax);
            }
            return c;
        }
        /** Takes a weapon. Past the limit, the oldest one of the same kind goes back. */
        void take(Arme a,int max){
            var list=a.melee?melee:ranged;
            if(max<=0)return;
            list.add(a);
            while(list.size()>max)list.removeFirst();
        }
        boolean giveBack(Arme a){return (a.melee?melee:ranged).remove(a);}
        int count(Arme a){return Collections.frequency(a.melee?melee:ranged,a);}
        /** Item name of each tag. The tag tells which place an item holds in the kit. */
        Map<String,String> kit(int tier,int maceTier){
            var kit=new LinkedHashMap<String,String>();
            var armor=armor(tier,light);
            kit.put("casque",armor.get(0));kit.put("plastron",armor.get(1));kit.put("jambieres",armor.get(2));kit.put("bottes",armor.get(3));
            int n=0;
            for(var a:melee)if(a.allowed(tier,maceTier))kit.put("melee"+n++,a.item(tier));
            n=0;
            for(var a:ranged)kit.put("distance"+n++,a.item(tier));
            if(!ranged.isEmpty())kit.put("fleches","ARROW");
            if(shield)kit.put("bouclier","SHIELD");
            return kit;
        }
    }
    /** Usual inventory slot of a tag. */
    static int slot(String tag){
        return switch(tag){
            case "casque" -> 39;
            case "plastron" -> 38;
            case "jambieres" -> 37;
            case "bottes" -> 36;
            case "bouclier" -> 40;
            case "fleches" -> 8;
            default -> tag.startsWith("melee")?Math.min(3,tag.charAt(5)-'0'):4+Math.min(3,tag.charAt(8)-'0');
        };
    }
}
