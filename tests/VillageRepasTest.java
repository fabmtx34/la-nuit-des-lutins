package noel;
public class VillageRepasTest {
    public static void main(String[] args){
        for(var f:VillageRepas.Food.values()){
            int ticks=(int)(f.seconds*20),sum=0;
            for(int t=1;t<=ticks;t++){
                sum+=VillageRepas.bite(f.hearts,ticks,t);
                if(t%20==0)assert sum==t/10:f+" : un cœur par seconde, "+sum+" à "+t;
            }
            assert sum==f.hearts*2;
        }
        assert VillageRepas.Food.of(org.bukkit.Material.CAKE)==VillageRepas.Food.GATEAU && VillageRepas.Food.of(org.bukkit.Material.STONE)==null;
        assert !VillageRepas.wrecked(24,100,.25) && VillageRepas.wrecked(25,100,.25);
        assert !VillageRepas.wrecked(0,0,.25) && !VillageRepas.wrecked(50,100,0);
        assert VillageRepas.lines("Pain chaud",VillageRepas.Food.BOULANGERIE,3,3,"Reste 6").equals(java.util.List.of("Pain chaud","+3 ❤","rester appuyé 3s","Reste 6"));
        assert VillageRepas.lines("Boisson chaude",VillageRepas.Food.BOISSONS,1.5,1.5,"Reste 6").equals(java.util.List.of("Boisson chaude","+1,5 ❤ et dégèle","appuyé 1,5s","Reste 6"));
        System.out.println("OK: parts et étal perdu");
    }
}
