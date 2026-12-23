package noel;

import java.util.*;

/** Equipment of the workshop: materials by tier and personal choice. Names of vanilla items, no Bukkit here. */
final class VillageEquipement {
    static final String[] WEAPON={"STONE","COPPER","IRON","DIAMOND","NETHERITE"};
    static final String[] ARMOR={"LEATHER","COPPER","IRON","DIAMOND","NETHERITE"};
    static final String[] MATERIAL={"pierre","cuivre","fer","diamant","netherite"};
    /** Way of fighting, chosen in the workshop. It decides the armour and what the off hand does. */
    enum Style {
        NORMAL("Normal"),TANK("Tank"),AMBIDEXTRE("Ambidextre");
        final String label;
        Style(String label){this.label=label;}
    }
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
    /** Normal: the tier, up to diamond. Tank: one level more, the only one in netherite. Two weapons: one level less, up to chainmail. */
    static String armorMaterial(int tier,Style style){
        int normal=Math.min(index(tier),3);
        return switch(style){
            case NORMAL -> ARMOR[normal];
            case TANK -> ARMOR[Math.min(index(tier)+1,4)];
            case AMBIDEXTRE -> normal-1>=2?"CHAINMAIL":ARMOR[Math.max(0,normal-1)];
        };
    }
    /** Head, chest, legs, feet. */
    static List<String> armor(int tier,Style style){
        String m=armorMaterial(tier,style);
        return List.of(m+"_HELMET",m+"_CHESTPLATE",m+"_LEGGINGS",m+"_BOOTS");
    }
    static String armorName(int tier,Style style){
        return switch(armorMaterial(tier,style)){
            case "LEATHER" -> "cuir";case "COPPER" -> "cuivre";case "IRON" -> "fer";case "CHAINMAIL" -> "mailles";case "DIAMOND" -> "diamant";default -> "netherite";
        };
    }

    /** What a player asked for. The tier only decides the material. */
    static final class Choix {
        Style style=Style.NORMAL;
        /** Normal style only: the tank always has one. */
        boolean shield;
        private int meleeMax,rangedMax;
        final List<Arme> melee=new ArrayList<>(),ranged=new ArrayList<>();

        /** From the "base" list of config.yml: weapons, "bouclier", then maybe a style. Unknown words are ignored. */
        static Choix base(List<String> words,int meleeMax,int rangedMax){
            var c=new Choix();
            c.meleeMax=meleeMax;c.rangedMax=rangedMax;
            var style=Style.NORMAL;
            for(var word:words){
                if(word.equalsIgnoreCase("bouclier"))c.shield=true;
                else if(Arme.of(word) instanceof Arme a)c.take(a);
                else for(var one:Style.values())if(one.name().equalsIgnoreCase(word))style=one;
            }
            if(style!=Style.NORMAL)c.change(style);
            return c;
        }
        /** How many weapons of this kind the style allows. */
        int max(Arme a){
            return switch(style){
                case NORMAL -> a.melee?meleeMax:rangedMax;
                case TANK -> a.melee?1:0;
                case AMBIDEXTRE -> a.melee?2:0;
            };
        }
        /** Another style: the last weapons taken stay as far as it allows them, and its hands are never empty. */
        void change(Style wanted){
            if(style==wanted)return;
            style=wanted;
            shield=wanted!=Style.AMBIDEXTRE;
            if(wanted!=Style.NORMAL){
                ranged.clear();
                if(melee.isEmpty())melee.add(Arme.EPEE);
                if(wanted==Style.AMBIDEXTRE && melee.size()==1)melee.add(melee.getFirst());
            }
            while(melee.size()>max(Arme.EPEE))melee.removeFirst();
        }
        /** Usual slot of a tag: the second weapon goes to the off hand when it strikes. */
        int slot(String tag){return style==Style.AMBIDEXTRE && tag.equals("melee1")?40:VillageEquipement.slot(tag);}
        /** Takes a weapon. Past the limit, the oldest one of the same kind goes back. */
        void take(Arme a){
            var list=a.melee?melee:ranged;
            int max=max(a);
            if(max<=0)return;
            list.add(a);
            while(list.size()>max)list.removeFirst();
        }
        boolean giveBack(Arme a){return style==Style.NORMAL && (a.melee?melee:ranged).remove(a);}
        int count(Arme a){return Collections.frequency(a.melee?melee:ranged,a);}
        /** Item name of each tag. The tag tells which place an item holds in the kit. */
        Map<String,String> kit(int tier,int maceTier){
            var kit=new LinkedHashMap<String,String>();
            var armor=armor(tier,style);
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
