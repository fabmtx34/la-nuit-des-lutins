package noel;

/** Combat calculations without the game: hands, armour, parry, attack charge, damage and threat gained. */
final class CombatRules {
    private CombatRules(){}

    /** What the off hand holds: a shield (tank), a melee weapon (two weapons), anything else (normal game). */
    enum Hand { SHIELD, WEAPON, OTHER }

    /** Material name of the off hand item, "AIR" or null when empty. */
    static Hand hand(String material){
        if(material==null)return Hand.OTHER;
        if(material.equals("SHIELD"))return Hand.SHIELD;
        // "_AXE" does not match the pickaxes.
        if(material.endsWith("_SWORD") || material.endsWith("_AXE") || material.endsWith("_SPEAR") || material.equals("MACE"))return Hand.WEAPON;
        return Hand.OTHER;
    }

    /** Iron, diamond and netherite armour forbid the second weapon. */
    static boolean heavy(String material){
        if(material==null)return false;
        boolean piece=material.endsWith("_HELMET") || material.endsWith("_CHESTPLATE")
            || material.endsWith("_LEGGINGS") || material.endsWith("_BOOTS");
        return piece && (material.startsWith("IRON_") || material.startsWith("DIAMOND_") || material.startsWith("NETHERITE_"));
    }

    /** Value of a list indexed by tier (1 to 5); the last value beyond the list. */
    static double tier(double[] list,int tier){
        return list.length==0?0:list[Math.clamp(tier-1,0,list.length-1)];
    }

    /** True when the source is in front of the player: angle of less than 90° with the horizontal look. */
    static boolean inFront(double lookX,double lookZ,double toSourceX,double toSourceZ){
        return lookX*toSourceX+lookZ*toSourceZ>0;
    }

    /** Whether an automatic parry happens; roll is uniform in [0,1). */
    static boolean parries(double chance,double roll){return roll<chance;}

    /** Ticks between two full attacks for an attack speed (attacks per second). */
    static double cooldownTicks(double attackSpeed){return 20/Math.max(.1,attackSpeed);}

    /** Charge of the hand, 0 to 1, after this many ticks, as the game computes it. */
    static double charge(long ticksSinceSwing,double cooldownTicks){
        return Math.clamp((ticksSinceSwing+.5)/cooldownTicks,0,1);
    }

    /** Vanilla rule: damage × (0.2 + 0.8 × charge²). */
    static double chargeFactor(double charge){return .2+.8*charge*charge;}

    /** Damage of a blow of the off hand. */
    static double offhandDamage(double fullDamage,double share,double charge){
        return Math.max(0,fullDamage*share*chargeFactor(charge));
    }

    /** Threat for damage really dealt: capped at the health of the target, multiplied with an active shield. */
    static double threat(double damage,double targetHealth,boolean shield,double shieldFactor){
        double real=Math.clamp(damage,0,Math.max(0,targetHealth));
        return shield?real*shieldFactor:real;
    }

    /** Whether the bonuses of the off hand are active: the same kind held since at least delayTicks. */
    static boolean ready(long now,long since,long delayTicks){return now-since>=delayTicks;}

    /** Ticks left before the bonuses, 0 when active. */
    static long remaining(long now,long since,long delayTicks){return Math.max(0,delayTicks-(now-since));}
    /** Wear shown on the shield while the taunt recharges, in twenty steps. 0: ready. Never the last point: it must not look broken. */
    static int gauge(long rest,long cooldown,int max){
        if(rest<=0 || cooldown<=0)return 0;
        return Math.min(max-1,(int)(max*Math.min(20,(20*rest+cooldown-1)/cooldown)/20));
    }
}
