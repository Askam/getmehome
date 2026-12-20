package getmehome.needaname.fr;

import java.io.*;
import java.util.*;
import org.json.*;

// SIMULATED disruptions only: every feed below is written by this test, on the
// real network file, to check how official messages are placed on a journey.
public class DisruptionsTest {
    static final long MIN=60000L;
    static String code(String label){
        for(Map.Entry<String,String> e:Network.LINES.entrySet())if(e.getValue().equals(label))return e.getKey();
        throw new AssertionError(label);
    }
    static JSONObject item(String id,String severity,String cause,String summary,long from,long to,JSONObject... impacts){
        return new JSONObject().put("id",id).put("severity",severity).put("cause",cause)
            .put("title","SIMULÉ "+id).put("summary",summary).put("text","Message simulé.")
            .put("updatedAt",from).put("periods",new JSONArray().put(new JSONArray().put(from).put(to)))
            .put("impacts",new JSONArray(Arrays.asList(impacts))).put("sections",new JSONArray());
    }
    static JSONObject line(String code){return new JSONObject().put("line",code);}
    static JSONObject stations(String code,String... ids){return line(code).put("stations",new JSONArray(Arrays.asList(ids)));}
    static JSONObject section(JSONObject item,String code,String from,String to){
        item.getJSONArray("sections").put(new JSONObject().put("line",code).put("from",from).put("to",to));
        return item;
    }
    static String feed(String status,long fetched,JSONObject... items){
        return new JSONObject().put("version",1).put("status",status).put("fetchedAt",fetched)
            .put("disruptions",new JSONArray(Arrays.asList(items))).toString();
    }
    @SuppressWarnings("unchecked")
    static List<Map<String,Object>> run(Network n,Map<String,Object> route,String json,long now,List<Network.Block> out)throws Exception{
        Map<String,Object> copy=new HashMap<>(route);
        List<Network.Block> b=Disruptions.parse(json).apply(n,copy,now);
        if(out!=null)out.addAll(b);
        route.putAll(copy);
        return (List<Map<String,Object>>)copy.get("disruptions");
    }
    @SuppressWarnings("unchecked")
    public static void main(String[] args)throws Exception{
        Network n=new Network(new FileInputStream("android/app/src/main/assets/network.bin"),"20261220");
        Network.Station start=n.nearest(48.8677,2.364),home=n.nearest(48.8185,2.3196);
        Map<String,Object> r=n.report(start.id,home.id,84600,5,5);
        List<Map<String,Object>> legs=(List<Map<String,Object>>)r.get("legs");
        assert legs.size()==2:legs;
        // a: the leg with the most stops (M4 from Strasbourg - Saint-Denis), b: the other one.
        int longest=(Integer)legs.get(1).get("alight")-(Integer)legs.get(1).get("board")
            >(Integer)legs.get(0).get("alight")-(Integer)legs.get(0).get("board")?1:0;
        Map<String,Object> a=legs.get(longest),b=legs.get(1-longest);
        String la=(String)a.get("line"),lb=(String)b.get("line"),ca=code(la),cb=code(lb);
        List<String> path=(List<String>)a.get("path");
        int i=(Integer)a.get("board"),j=(Integer)a.get("alight");
        assert path.get(i).equals(a.get("origin"))&&path.get(j).equals(a.get("end"));
        assert j-i>=2:"need an intermediate stop";
        long s=(Long)legs.get(0).get("startAt"),e=(Long)legs.get(1).get("endAt"),now=s-60*MIN;
        String other=la.equals("RER A")||lb.equals("RER A")?"C01743":"C01742";

        // Another line: nothing.
        assert run(n,r,feed("ok",now,item("x1","blocking","incident","Trafic interrompu",s-MIN,e+MIN,line(other))),now,null).isEmpty();
        assert r.get("blocked").equals(false)&&r.get("incident").equals("");

        // Whole line, blocking, during the ride: blocked, with a detour avoiding it.
        List<Network.Block> blocks=new ArrayList<>();
        List<Map<String,Object>> d=run(n,r,feed("ok",now,item("x2","blocking","incident","Trafic interrompu",s-30*MIN,e+30*MIN,line(ca))),now,blocks);
        assert d.size()==1&&d.get(0).get("level").equals("blocked"):d;
        assert r.get("blocked").equals(true)&&((String)r.get("incident")).startsWith("Interruption "+la):r.get("incident");
        assert blocks.size()==1;
        Map<String,Object> alt=n.avoid(start.id,home.id,84600,5,blocks);
        assert alt!=null:"no detour";
        for(Map<String,Object> leg:(List<Map<String,Object>>)alt.get("legs")){
            long t=(Long)leg.get("startAt");
            assert !leg.get("line").equals(la)||t>e+30*MIN||(Long)leg.get("endAt")<s-30*MIN:alt;
        }
        // The plain search is unchanged afterwards.
        assert n.report(start.id,home.id,84600,5,5).get("safe").equals(r.get("safe"));

        // Planned works tomorrow, or finished an hour ago: nothing.
        assert run(n,r,feed("ok",now,item("x3","blocking","works","Trafic interrompu",s+20*3600000L,s+22*3600000L,line(ca))),now,null).isEmpty();
        assert run(n,r,feed("ok",now,item("x4","blocking","works","Trafic interrompu",s-3*3600000L,s-60*MIN,line(ca))),now,null).isEmpty();
        // An incident announced to end five minutes before the departure: still a warning.
        d=run(n,r,feed("ok",now,item("x5","blocking","incident","Trafic interrompu",s-3*3600000L,s-5*MIN,line(ca))),now,null);
        assert d.size()==1&&d.get(0).get("level").equals("warning"):d;

        // Sections: in the direction of travel, opposite direction, beyond the ride.
        String o=path.get(i),t=path.get(j);
        d=run(n,r,feed("ok",now,section(item("x6","blocking","works","Trafic interrompu",s-MIN,e,line(ca)),ca,o,t)),now,null);
        assert d.size()==1&&d.get(0).get("level").equals("blocked"):d;
        assert run(n,r,feed("ok",now,section(item("x7","blocking","works","Trafic interrompu",s-MIN,e,line(ca)),ca,t,o)),now,null).isEmpty();
        if(j+2<path.size()){
            assert run(n,r,feed("ok",now,section(item("x8","blocking","works","Trafic interrompu",s-MIN,e,line(ca)),ca,path.get(j+1),path.get(path.size()-1))),now,null).isEmpty();
        }

        // A stop not served: passing through it is fine, boarding there is not.
        assert run(n,r,feed("ok",now,item("x9","blocking","works","Arrêt(s) non desservi(s)",s-MIN,e,stations(ca,path.get(i+1)))),now,null).isEmpty();
        d=run(n,r,feed("ok",now,item("x10","blocking","works","Arrêt(s) non desservi(s)",s-MIN,e,stations(ca,o))),now,null);
        assert d.get(0).get("level").equals("blocked");
        // An interruption at an intermediate stop blocks the ride.
        d=run(n,r,feed("ok",now,item("x11","blocking","incident","Trafic interrompu",s-MIN,e,stations(ca,path.get(i+1)))),now,null);
        assert d.get(0).get("level").equals("blocked");

        // Across midnight: the ride is on 21/12 although the service day is 20/12.
        long midnight=Network.epoch("20261220",86400);
        assert s>midnight:"expected a ride after midnight";
        d=run(n,r,feed("ok",now,item("x12","disrupted","works","Trafic perturbé",midnight,midnight+2*3600000L,line(ca))),now,null);
        assert d.get(0).get("level").equals("warning");

        // No end date published, and line-wide information only.
        d=run(n,r,feed("ok",now,item("x13","blocking","works","Trafic interrompu",s-MIN,now+3*365*86400000L,line(ca))),now,null);
        assert d.get(0).get("until").equals("sans date de fin"):d;
        d=run(n,r,feed("ok",now,item("x14","information","information","",s-MIN,e,line(cb))),now,null);
        assert d.get(0).get("level").equals("info")&&r.get("incident").equals("");

        // A two-week service adaptation on the whole line: information, not a warning.
        d=run(n,r,feed("ok",now,item("x18","disrupted","incident","Trafic perturbé",s-5*86400000L,s+9*86400000L,line(ca))),now,null);
        assert d.get(0).get("level").equals("info")&&r.get("incident").equals(""):d;

        // A disruption with a stop we could not place, off this ride: a warning, no block.
        blocks.clear();
        JSONObject partial=stations(ca,"999999999").put("partial",true);
        d=run(n,r,feed("ok",now,item("x15","blocking","works","Trafic interrompu",s-MIN,e,partial)),now,blocks);
        assert d.get(0).get("level").equals("warning")&&blocks.isEmpty();

        // Duplicates in the feed, and one disruption on both legs: listed once.
        JSONObject both=item("x16","disrupted","incident","Trafic perturbé",s-MIN,e,line(ca),line(cb));
        d=run(n,r,feed("ok",now,both,both),now,null);
        assert d.size()==1&&d.get(0).get("lines").equals(legs.get(0).get("line")+" · "+legs.get(1).get("line")):d;

        // Old data is shown as such and never used for a detour. No data is not "normal".
        blocks.clear();
        d=run(n,r,feed("stale",now-40*MIN,item("x17","blocking","incident","Trafic interrompu",s-MIN,e,line(ca))),now,blocks);
        assert d.size()==1&&blocks.isEmpty()&&((String)r.get("trafficInfo")).contains("périmée");
        Map<String,Object> copy=new HashMap<>(r);
        Disruptions.parse("{\"version\":1,\"status\":\"unavailable\",\"reason\":\"quota\",\"disruptions\":[]}").apply(n,copy,now);
        assert copy.get("trafficInfo").equals("Info trafic indisponible · quota atteint")&&copy.get("trafficStatus").equals("unavailable");
        assert Disruptions.parse("{\"version\":2}").status.equals("unavailable");
        System.out.println("Disruptions OK: "+la+" then "+lb+", detour "+((List<Map<String,Object>>)alt.get("legs")).stream().map(x->x.get("line")+" "+x.get("dep")).toList());
    }
}
