package noel;

/** Clock in game seconds. Cooldown starts after combat, never during it. */
final class WaveClock {
    enum Event { NONE, START, END, RETREAT }
    int size, rest, duration;
    boolean enabled;
    /** Distinguishes a stop (elves recalled) from a pause (elves frozen) when disabled. */
    boolean stopped;
    /** Village event: long safety limit used instead of the duration, never shown to the players. 0: none. */
    int limit;
    private boolean active;
    private int elapsed;

    WaveClock(int size,int rest,int duration,boolean enabled){
        this.size=Math.clamp(size,1,32);
        this.rest=Math.clamp(rest,15,900);
        this.duration=Math.clamp(duration,30,300);
        this.enabled=enabled;
    }

    boolean active(){return active;}
    int remaining(){return Math.max(0,(active?length():rest)-elapsed);}
    private int length(){return limit>0?limit:duration;}
    String countdown(boolean hasTargets,boolean compact){
        int seconds=remaining();
        if(compact){
            if(!enabled)return stopped?"STOP":"PAUSE";
            if(active)return limit>0?"COMBAT":"RETRAIT";
            return hasTargets?"T "+seconds+" S":"ATTENTE";
        }
        if(!enabled)return String.format(java.util.Locale.ROOT,"%-23s",stopped?"VAGUES ARRETEES":"VAGUES EN PAUSE");
        if(active && limit>0)return String.format(java.util.Locale.ROOT,"%-23s","DEFENDEZ LE VILLAGE");
        String label=active?"RETRAIT DANS":hasTargets?"PROCHAINE VAGUE":"ATTENTE SURVIE";
        return String.format(java.util.Locale.ROOT,"%-18s%02d:%02d",label,seconds/60,seconds%60);
    }
    void begin(){active=true;elapsed=0;}
    void finish(){active=false;elapsed=0;}
    Event second(boolean hasTargets,boolean survivors){
        if(!enabled)return Event.NONE;
        if(active){
            if(!survivors){finish();return Event.END;}
            if(++elapsed>=length()){finish();return Event.RETREAT;}
        }else if(hasTargets && ++elapsed>=rest){
            elapsed=0;
            return Event.START;
        }
        return Event.NONE;
    }
}
