package noel;
public class VillageFicheTest {
    public static void main(String[] args){
        var c=new VillageFiche.Chiffres(5,3,30,20,20,8,4,12);
        for(var s:VillageEquipement.Style.values()){
            var t=VillageFiche.texte(s,c);
            assert !t.goal().isEmpty() && !t.gives().isEmpty() && !t.costs().isEmpty() && !t.keys().isEmpty() && t.gives().toString().contains("netherite"):s;
        }
        var tank=VillageFiche.texte(VillageEquipement.Style.TANK,c).toString();
        assert tank.contains("Protection III") && tank.contains("30 %") && tank.contains("8 blocs") && tank.contains("12 s");
        System.out.println("OK: fiches des rôles");
    }
}
