package noel;
import static noel.WaveClock.Event.*;
public class ClockTest {
    public static void main(String[] args){
        var c=new WaveClock(3,120,90,true);
        for(int i=0;i<200;i++)assert c.second(false,false)==NONE;
        for(int i=0;i<119;i++)assert c.second(true,false)==NONE;
        assert c.second(true,false)==START;
        c.begin();
        c.rest=15;
        for(int i=0;i<89;i++)assert c.second(true,true)==NONE;
        assert c.second(true,true)==RETREAT;
        for(int i=0;i<14;i++)assert c.second(true,false)==NONE;
        assert c.second(true,false)==START;
        c.begin();
        assert c.second(true,false)==END;
        assert c.remaining()==15;
        c.enabled=false;
        for(int i=0;i<80;i++)assert c.second(true,false)==NONE;
        c.enabled=true;
        c.rest=120;
        for(int i=0;i<20;i++)assert c.second(true,false)==NONE;
        c.rest=15;
        assert c.second(true,false)==START;
        assert new WaveClock(150,0,500,true).size==32;
        var timer=new WaveClock(3,120,90,true);
        assert timer.countdown(true,false).equals("PROCHAINE VAGUE   02:00");
        assert timer.countdown(false,false).equals("ATTENTE SURVIE    02:00");
        for(int i=0;i<119;i++){
            assert timer.second(true,false)==NONE;
            assert timer.countdown(true,false).length()==23;
            assert timer.countdown(true,true).length()<=8;
        }
        assert timer.countdown(true,false).endsWith("00:01");
        assert timer.second(true,false)==START;
        timer.begin();
        assert timer.countdown(true,false).equals("RETRAIT DANS      01:30");
        assert timer.second(true,false)==END;
        assert timer.countdown(true,false).endsWith("02:00");
        timer.enabled=false;
        assert timer.countdown(true,false).length()==23;
        assert timer.countdown(true,false).trim().equals("VAGUES EN PAUSE");
        var village=new WaveClock(3,120,90,true);
        village.limit=300;
        village.begin();
        for(int i=0;i<299;i++)assert village.second(true,true)==NONE;
        assert village.countdown(true,false).equals("DEFENDEZ LE VILLAGE    ") && village.countdown(true,true).length()<=8;
        assert village.second(true,true)==RETREAT && village.remaining()==120;
        System.out.println("OK: cooldown, combat, retreat, empty, pause, live settings");
    }
}
