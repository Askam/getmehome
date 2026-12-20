package getmehome.needaname.fr;
import java.util.*;
import java.time.Instant;

public class TransitTest {
    static String response(String expected,String status){
        return "{'Siri':{'ServiceDelivery':{'StopMonitoringDelivery':[{'MonitoredStopVisit':[{" +
            "'RecordedAtTime':'2026-12-20T23:40:00.000Z','MonitoredVehicleJourney':{" +
            "'LineRef':{'value':'STIF:Line::C01379:'},'DestinationName':[{'value':'Pont de Sèvres'}]," +
            "'MonitoredCall':{'DepartureStatus':'"+status+"','AimedDepartureTime':'2026-12-21T00:43:51+01:00'," +
            "'ExpectedDepartureTime':'"+expected+"'}}}]}]}}}";
    }
    public static void main(String[] args)throws Exception{
        Network n=NetworkTest.open("20261220");
        long now=Instant.parse("2026-12-20T23:40:00Z").toEpochMilli();
        Map<String,Object> m=n.report("IDFM:71311","IDFM:70586",84600,5,10);
        assert m.get("safe").equals("00:28");
        assert m.get("alarmAt").equals(Instant.parse("2026-12-20T23:28:00Z").toEpochMilli());
        m.put("fromId","IDFM:71311");
        Map<String,List<Transit.Visit>> data=new HashMap<>();
        String late=response("2026-12-20T23:51:51Z","delayed");
        data.put("IDFM:71311",Transit.parse(late,now));
        Transit.apply(m,data,now);
        assert m.get("matched").equals(1):m;
        assert m.get("risk").toString().contains("Correspondance"):m;
        assert m.get("board").toString().contains("+8 min");
        assert Transit.parse(late,now+121000).isEmpty();
        assert Transit.parse(late.replace("'LineRef'","'Monitored':false,'LineRef'"),now).isEmpty();
        data.put("IDFM:71311",Transit.parse(response("","cancelled"),now));
        Transit.apply(m,data,now);
        assert m.get("risk").toString().contains("supprimé");
        data.put("IDFM:71311",Transit.parse(late.replace("00:43:51","00:38:00"),now));
        Transit.apply(m,data,now);
        assert m.get("matched").equals(0);
        data.put("IDFM:71311",Transit.parse(late.replace("Pont de Sèvres","Autre direction"),now));
        Transit.apply(m,data,now);
        assert m.get("matched").equals(0);
        assert "RER A".equals(Network.LINES.get("C01742")) && "T3a".equals(Network.LINES.get("C01391"));
        System.out.println("OK RER and tram line codes, delay, transfer, missing, stale, cancellation, direction, time, reminder across midnight");
    }
}
