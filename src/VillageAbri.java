package noel;

/**
 * Time a player spends in the workshop during a wave: a short protection, a countdown, then out.
 * Leaving and coming back does not give time back; only a death or a new wave does.
 */
final class VillageAbri {
    enum State { LIBRE, PROTEGE, COMPTE, SORTIR }
    /** A box of blocks, corners included. */
    record Zone(int x1,int y1,int z1,int x2,int y2,int z2){
        static Zone of(double ax,double ay,double az,double bx,double by,double bz){
            return new Zone((int)Math.floor(Math.min(ax,bx)),(int)Math.floor(Math.min(ay,by)),(int)Math.floor(Math.min(az,bz)),
                (int)Math.floor(Math.max(ax,bx)),(int)Math.floor(Math.max(ay,by)),(int)Math.floor(Math.max(az,bz)));
        }
        boolean contains(double x,double y,double z){return contains(x,y,z,0);}
        boolean contains(double x,double y,double z,double margin){
            return x>=x1-margin && x<x2+1+margin && y>=y1-margin && y<y2+1+margin && z>=z1-margin && z<z2+1+margin;
        }
        /** Nearest place out of the walls, at this distance from them: {x, z}. */
        double[] out(double x,double z,double distance){
            double west=x-x1,east=x2+1-x,north=z-z1,south=z2+1-z;
            double least=Math.min(Math.min(west,east),Math.min(north,south));
            if(least==west)return new double[]{x1-distance,z};
            if(least==east)return new double[]{x2+1+distance,z};
            if(least==north)return new double[]{x,z1-distance};
            return new double[]{x,z2+1+distance};
        }
    }
    private int used;
    private boolean expelled;

    void reset(){used=0;expelled=false;}
    /** True once: only the first exit of a wave or of a life gives a protection outside. */
    boolean firstExit(){boolean first=!expelled;expelled=true;return first;}
    /** Protection and delay in seconds, ticks since the last call. */
    State advance(boolean wave,boolean inside,int ticks,int protection,int delay){
        if(!wave || !inside)return State.LIBRE;
        used+=ticks;
        if(used>=(protection+delay)*20)return State.SORTIR;
        return used<protection*20?State.PROTEGE:State.COMPTE;
    }
    int remainingSeconds(int protection,int delay){return Math.max(0,((protection+delay)*20-used+19)/20);}
}
