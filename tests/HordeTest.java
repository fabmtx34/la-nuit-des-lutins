package noel;

import java.util.Locale;

/** Checks the horde rules against the tables of simulations/RAPPORT.md, then prints every wave. */
public class HordeTest {
    private static int size(int tier,int wave){
        var p=new Progression(Progression.LAST,Progression.LAST);
        p.select((tier-1)*Progression.WAVES+wave-1);
        return p.size();
    }
    public static void main(String[] args){
        // Report table: group of wave 5 for 1 / 2 / 4 players.
        int[][] wave5={{1,2,3},{2,4,6},{3,6,10},{4,8,13},{6,10,16}};
        // Report table: boss and escort for 1 / 2 / 4 players.
        int[][] bossWave={{2,2,3},{2,3,4},{3,4,6},{3,5,7},{4,6,9}};
        int[] teams={1,2,4};
        for(int t=1;t<=5;t++)for(int i=0;i<3;i++){
            int n=teams[i];
            assert Horde.total(size(t,5),n)==wave5[t-1][i]:"T"+t+" V5 "+n+"j = "+Horde.total(size(t,5),n);
            assert Horde.total(size(t,6),n)+1==bossWave[t-1][i]:"T"+t+" boss "+n+"j = "+(Horde.total(size(t,6),n)+1);
        }
        assert Horde.cap(1)==2 && Horde.cap(2)==3 && Horde.cap(4)==6;

        // Boss factors of the report.
        assert same(Horde.boss(1,1),.30,.65) && same(Horde.boss(2,2),.50,.75) && same(Horde.boss(4,4),.85,.90);
        assert same(Horde.boss(3,1),.24,.50) && same(Horde.boss(3,2),.45,.65) && same(Horde.boss(3,4),.85,.90);
        assert same(Horde.boss(5,1),.16,.40) && same(Horde.boss(5,2),.32,.55) && same(Horde.boss(5,4),.60,.73);
        // Interpolated and extrapolated team sizes stay between their neighbours and never above 100 %.
        assert Horde.boss(1,3)[0]>Horde.boss(1,2)[0] && Horde.boss(1,3)[0]<Horde.boss(1,4)[0];
        assert Horde.boss(5,12)[0]<=1 && Horde.boss(5,12)[1]<=1 && Horde.share(20)==1;

        // Reinforcements: never above the cap, only when half of it is free, three seconds apart.
        assert !Horde.reinforce(2,5,3,10,0);
        assert Horde.reinforce(1,5,3,10,0) && !Horde.reinforce(1,5,3,10,8);
        assert !Horde.reinforce(0,0,3,10,0);
        assert Horde.reinforce(3,4,6,3,0) && !Horde.reinforce(4,4,6,3,0);

        // Every planned elf eventually comes: replay a wave where players kill one elf per second.
        for(int n=1;n<=6;n++)for(int t=1;t<=5;t++)for(int w=1;w<=6;w++){
            int pending=Horde.total(size(t,w),n)+(w==6?1:0),cap=Horde.cap(n);
            int living=Math.min(cap,pending),spawned=living,most=living,last=0;
            pending-=living;
            for(int s=1;s<600 && (living>0 || pending>0);s++){
                if(living>0)living--;
                if(Horde.reinforce(living,pending,cap,s,last)){
                    int add=Math.min(pending,cap-living);
                    living+=add;pending-=add;spawned+=add;last=s;
                }
                most=Math.max(most,living);
            }
            assert pending==0 && living==0 && most<=cap:"T"+t+" V"+w+" "+n+"j";
            assert spawned==Horde.total(size(t,w),n)+(w==6?1:0);
        }

        // Table for the journal: total elves (simultaneous cap) for each wave and team size.
        var out=new StringBuilder("| Vague | 1 joueur | 2 joueurs | 3 joueurs | 4 joueurs | 6 joueurs |\n|---|---:|---:|---:|---:|---:|\n");
        for(int t=1;t<=5;t++)for(int w=1;w<=6;w++){
            out.append("| T").append(t).append(" V").append(w).append(w==6?" (boss)":"");
            for(int n:new int[]{1,2,3,4,6})
                out.append(" | ").append(Horde.total(size(t,w),n)+(w==6?1:0)).append(" (").append(Horde.cap(n)).append(')');
            out.append(" |\n");
        }
        if(args.length>0)System.out.print(out);
        if(args.length>0)for(int t=1;t<=5;t++)for(int n:new int[]{1,2,3,4,6}){
            var f=Horde.boss(t,n);
            System.out.println(String.format(Locale.ROOT,"T%d %dj boss PV x%.3f degats x%.3f",t,n,f[0],f[1]));
        }
        System.out.println("OK: hordes, groupes successifs, plafond, boss");
    }
    private static boolean same(double[] f,double hp,double damage){
        return Math.abs(f[0]-hp)<1e-9 && Math.abs(f[1]-damage)<1e-9;
    }
}
