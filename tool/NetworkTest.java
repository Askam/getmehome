package getmehome.needaname.fr;

import java.io.*;
import java.util.*;
import java.time.Instant;

public class NetworkTest {
    static Network open(String day)throws IOException {
        return new Network(new FileInputStream("android/app/src/main/assets/network.bin"),day);
    }
    public static void main(String[] args)throws Exception{
        long midnight=Instant.parse("2026-12-20T23:35:12Z").toEpochMilli();
        assert Network.service(midnight).equals("20261220");
        assert Network.now(midnight)==88512;
        assert Network.service(midnight+4*3600000).equals("20261221");
        Network n=open("20261220");
        assert n.valid && n.list().size()>1800 : n.list().size();
        Network.Station start=n.nearest(48.8677,2.364);
        Network.Station home=n.nearest(48.8185,2.3196);
        assert start.name.equals("République");
        assert home.name.equals("Mairie de Montrouge");
        assert n.last(start,start)==null;
        Map<String,Object> r=n.report(start.id,home.id,84600,5,5);
        assert r.get("safe").equals("00:33"):r;
        assert r.get("minutes").equals(63);
        assert ((List<?>)r.get("legs")).size()==2;
        assert n.report(start.id,home.id,89000,5,5).get("missed").equals(true);
        assert !open("20270201").valid;
        int cursor=(int)r.get("cursor");
        Map<String,Object> next=n.journey(start.id,home.id,84600,5,0,"next",cursor);
        assert (int)next.get("cursor")>=84900;
        Map<String,Object> later=n.journey(start.id,home.id,84600,5,(int)next.get("cursor"),"following",cursor);
        assert (int)later.get("cursor")>(int)next.get("cursor");
        Map<String,Object> earlier=n.journey(start.id,home.id,84600,5,(int)later.get("cursor"),"previous",cursor);
        assert (int)earlier.get("cursor")<(int)later.get("cursor");
        assert n.journey(start.id,start.id,84600,5,0,"next",cursor)==null;
        assert n.journey(start.id,home.id,84600,5,0,"previous",cursor)==null;
        int count=0;
        for(String day:new String[]{"20261220","20261224","20261225","20261231","20270101","20270116"}){
            Network net=open(day);
            assert net.valid && net.trips.size()>1000;
            List<Network.Station> stations=new ArrayList<>();
            for(Network.Station s:net.stations.values())if(!s.nightBusOnly())stations.add(s);
            Random gen=new Random(31);
            for(int i=0;i<30;i++){
                Network.Station a=stations.get(gen.nextInt(stations.size())),b=stations.get(gen.nextInt(stations.size()));
                Network.Leg leg=net.last(a,b);
                if(leg==null)continue;
                assert net.stop[leg.from]==a;
                for(;leg!=null;leg=leg.next){
                    assert leg.arr>=leg.dep;
                    if(leg.next==null)assert net.stop[leg.to]==b;
                    else{
                        boolean linked=false;
                        for(int j:net.near[leg.to])linked|=j==leg.next.from;
                        assert linked;
                        assert !leg.trip.night;
                        assert leg.arr+net.change(leg.to,leg.next.from)<=leg.next.dep;
                    }
                }
                count++;
            }
        }
        assert count>150;
        // RER after the metro, through Opéra and Auber, two distinct stations.
        Network.Station sgl=null,montrouge=home;
        for(Network.Station s:n.stations.values())if(s.name.equals("Saint-Germain-en-Laye"))sgl=s;
        Map<String,Object> rer=n.report(start.id,sgl.id,84600,5,5);
        assert rer.toString().contains("RER A"):rer;
        assert !rer.containsKey("night");
        // At 02:00 the last train is gone: Noctilien, ending with a short walk.
        Map<String,Object> night=n.report(n.station("IDFM:71311").id,montrouge.id,93600,5,5);
        assert night.get("missed").equals(true);
        List<?> legs=(List<?>)night.get("night");
        assert legs!=null && !legs.isEmpty():night;
        for(Object l:legs)assert ((Map<?,?>)l).get("line").toString().startsWith("N"):legs;
        Map<String,Object> bus=n.journey("IDFM:71311",home.id,93600,5,0,"next",(int)night.get("cursor"));
        assert bus.get("nightService").equals(true);
        assert bus.get("leave").equals(night.get("nightLeave"));
        Map<String,Object> pinned=n.journey("IDFM:71311",home.id,93660,5,(int)bus.get("cursor"),"selected",(int)night.get("cursor"));
        assert pinned.get("cursor").equals(bus.get("cursor"));
        System.out.println("OK: "+count+" itineraries, 6 days, expiry, midnight, nearest, safety margin.");
    }
}
