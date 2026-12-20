package getmehome.needaname.fr;

import java.io.*;
import java.util.*;
import java.time.Instant;

public class NetworkTest {
    static Network open(String day)throws IOException {
        return new Network(new FileInputStream("android/app/src/main/assets/metro.gz"),day);
    }
    public static void main(String[] args)throws Exception{
        long midnight=Instant.parse("2026-12-20T23:35:12Z").toEpochMilli();
        assert Network.service(midnight).equals("20261220");
        assert Network.now(midnight)==88512;
        assert Network.service(midnight+4*3600000).equals("20261221");
        Network n=open("20261220");
        assert n.valid && n.list().size()==321;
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
        int count=0;
        for(String day:new String[]{"20261220","20261224","20261225","20261231","20270101","20270116"}){
            Network net=open(day);
            assert net.valid && net.trips.size()>1000;
            List<Network.Station> stations=new ArrayList<>(net.stations.values());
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
                        assert net.stop[leg.to]==net.stop[leg.next.from];
                        int transfer=net.transfer.getOrDefault(leg.to*net.stop.length+leg.next.from,leg.to==leg.next.from?60:300);
                        assert leg.arr+transfer<=leg.next.dep;
                    }
                }
                count++;
            }
        }
        assert count>150;
        System.out.println("OK: "+count+" itineraries, 6 days, expiry, midnight, nearest, safety margin.");
    }
}
