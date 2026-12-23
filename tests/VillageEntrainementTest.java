package noel;
public class VillageEntrainementTest {
    public static void main(String[] args){
        var s=new VillageEntrainement.Score("Tank");
        assert s.empty();
        s.dealt(5,100);s.taken(4,140);s.dealt(5,200);
        assert !s.empty() && s.seconds()==5 && s.dealtRate()==2 && s.takenRate()==.8;
        assert s.summary(3).equals("Tank, tier 3 : 2,0 dégâts faits par seconde, 0,8 reçus, jamais mort (5 s)"):s.summary(3);
        s.knockout();
        assert s.summary(3).contains("mort 1 fois");
        System.out.println("OK: mesures de l'entraînement");
    }
}
