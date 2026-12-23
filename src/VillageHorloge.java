package noel;

/** Phases of the village event, in ticks: day, countdown (night falls), waves, dawn. */
final class VillageHorloge {
    enum Phase { JOUR, COMPTE, VAGUES, AUBE }
    private Phase phase=Phase.JOUR;
    private int done,length;

    Phase phase(){return phase;}
    /** Between the bell and the end of the waves. */
    boolean running(){return phase==Phase.COMPTE || phase==Phase.VAGUES;}
    int remainingSeconds(){return phase==Phase.COMPTE?(length-done+19)/20:0;}
    int done(){return done;}
    int length(){return length;}
    double progress(){return length==0?1:Math.clamp(done/(double)length,0,1);}

    /** The bell. Only the first click counts. */
    boolean ring(int seconds){
        if(phase!=Phase.JOUR)return false;
        phase=Phase.COMPTE;done=0;length=Math.max(1,seconds)*20;
        return true;
    }
    /** End of the event, whatever the phase. False if there is no event. */
    boolean finish(int seconds){
        if(!running())return false;
        phase=Phase.AUBE;done=0;length=Math.max(1,seconds)*20;
        return true;
    }
    /** One tick. True when the phase has just changed: waves start, or day is back. */
    boolean tick(){
        if(phase!=Phase.COMPTE && phase!=Phase.AUBE)return false;
        if(++done<length)return false;
        phase=phase==Phase.COMPTE?Phase.VAGUES:Phase.JOUR;
        done=0;length=0;
        return true;
    }
    /** Hour of the world between two hours. Time only moves forward. */
    static long hour(long from,long to,double progress){
        long way=Math.floorMod(to-from,24000L);
        return Math.floorMod(from+Math.round(way*Math.clamp(progress,0,1)),24000L);
    }
    /** Shortest gap between two hours. */
    static long gap(long a,long b){
        long d=Math.floorMod(a-b,24000L);
        return Math.min(d,24000-d);
    }
}
