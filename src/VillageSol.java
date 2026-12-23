package noel;

import java.util.*;

/**
 * Ground of the village: every place that can be reached on foot from a starting point, one block up or down at a time.
 * A roof is not part of it, since nobody walks up there. No Bukkit here.
 */
final class VillageSol {
    /** Whether an elf can stand with its feet in this block. */
    interface Place {boolean stands(int x,int y,int z);}
    private final Set<Long> cells=new HashSet<>();

    static VillageSol from(int x,int y,int z,int x1,int z1,int x2,int z2,Place place){
        var ground=new VillageSol();
        var queue=new ArrayDeque<int[]>();
        for(int dy:new int[]{0,-1,1,-2,2})if(place.stands(x,y+dy,z)){
            ground.cells.add(key(x,y+dy,z));queue.add(new int[]{x,y+dy,z});break;
        }
        int[][] sides={{1,0},{-1,0},{0,1},{0,-1}};
        while(!queue.isEmpty()){
            var at=queue.poll();
            for(var side:sides){
                int nx=at[0]+side[0],nz=at[2]+side[1];
                if(nx<x1 || nx>x2 || nz<z1 || nz>z2)continue;
                for(int dy=-1;dy<=1;dy++){
                    int ny=at[1]+dy;
                    if(!ground.cells.contains(key(nx,ny,nz)) && place.stands(nx,ny,nz)){
                        ground.cells.add(key(nx,ny,nz));queue.add(new int[]{nx,ny,nz});
                    }
                }
            }
        }
        return ground;
    }
    int size(){return cells.size();}
    boolean has(int x,int y,int z){return cells.contains(key(x,y,z));}
    private static long key(int x,int y,int z){return (x&0x3FFFFFFL)<<38 | (z&0x3FFFFFFL)<<12 | (y&0xFFFL);}
}
