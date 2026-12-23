package noel;

public final class VillageSolTest {
    public static void main(String[] args){
        // Flat ground at 64, a house (x 5 to 9, z 5 to 9) whose stepped roof starts three blocks above, a staircase to a terrace.
        VillageSol.Place place=(x,y,z)->{
            if(x>=5 && x<=9 && z>=5 && z<=9)return y==67+Math.min(x-5,9-x);
            if(z==-5 && x>=0 && x<=6)return y==64+x;
            if(z<-5)return y==70;
            return y==64;
        };
        var ground=VillageSol.from(0,65,0,-20,-20,20,20,place);
        assert ground.has(0,64,0) && ground.has(-20,64,20);
        for(int x=5;x<=9;x++)for(int z=5;z<=9;z++)for(int y=60;y<75;y++)assert !ground.has(x,y,z):"roof "+x+" "+y+" "+z;
        assert ground.has(6,70,-5) && ground.has(-3,70,-9):"terrace reached by the stairs";
        assert !ground.has(21,64,0):"outside the zone";
        assert VillageSol.from(0,90,0,-5,-5,5,5,place).size()==0:"nowhere to stand";
        System.out.println("VillageSol OK");
    }
}
