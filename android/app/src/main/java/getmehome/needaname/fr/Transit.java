package getmehome.needaname.fr;

import java.text.*;
import java.util.*;
import org.json.*;

// Conservative SIRI Lite interpretation. A prediction without a scheduled
// timestamp can be displayed but must never identify the last train.
public final class Transit {
    static final Map<String,String> lines=new HashMap<>();
    static {
        for(int i=1;i<=14;i++)lines.put("C0"+(1370+i),"M"+i);
        lines.put("C01386","M3B");lines.put("C01387","M7B");
    }
    static String value(Object o){
        if(o instanceof JSONArray)return value(((JSONArray)o).opt(0));
        if(o instanceof JSONObject)return value(((JSONObject)o).opt("value"));
        return o instanceof String?(String)o:"";
    }
    static long time(Object o){
        String s=value(o).replaceAll("\\.\\d+(?=Z|[+-])","").replaceAll("Z$","+0000").replaceAll("([+-]\\d\\d):(\\d\\d)$","$1$2");
        if(!s.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}[+-]\\d{4}"))return 0;
        SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ",Locale.US);
        f.setLenient(false);
        try{return f.parse(s).getTime();}catch(Exception e){return 0;}
    }
    static String norm(String name){
        return Normalizer.normalize(name.toLowerCase(Locale.ROOT),Normalizer.Form.NFD).replaceAll("[^a-z0-9]","");
    }
    public static class Visit {
        String line,dir;
        long aimed,expected,recorded;
        boolean cancelled;
        public String description(){
            return line+" · "+dir+"   "+(cancelled?"Supprimé":Network.date(expected,"HH:mm")+delta());
        }
        public String delta(){
            if(aimed==0||expected==0)return "";
            long diff=Math.round((expected-aimed)/60000.0);
            return diff==0?"":(diff>0?"  +":"  ")+diff+" min";
        }
    }
    public static List<Visit> parse(String json,long now)throws Exception{
        List<Visit> result=new ArrayList<>();
        JSONObject sd=new JSONObject(json).getJSONObject("Siri").getJSONObject("ServiceDelivery");
        JSONArray deliveries=sd.getJSONArray("StopMonitoringDelivery");
        for(int i=0;i<deliveries.length();i++){
            JSONObject delivery=deliveries.getJSONObject(i);
            if(!delivery.optBoolean("Status",true))throw new Exception("SIRI");
            JSONArray list=delivery.optJSONArray("MonitoredStopVisit");
            for(int j=0;list!=null && j<list.length();j++){
                JSONObject stop=list.optJSONObject(j);
                if(stop==null)continue;
                long stamp=time(stop.opt("RecordedAtTime"));
                if(stamp==0)stamp=time(delivery.opt("ResponseTimestamp"));
                if(stamp==0)stamp=time(sd.opt("ResponseTimestamp"));
                if(stamp<now-120000 || stamp>now+30000)continue;
                JSONObject journey=stop.optJSONObject("MonitoredVehicleJourney");
                if(journey==null)continue;
                JSONObject call=journey.optJSONObject("MonitoredCall");
                if(call==null)continue;
                Visit v=new Visit();v.recorded=stamp;
                String ref=value(journey.opt("LineRef"));
                for(String id:lines.keySet())if(ref.contains(":"+id+":")||ref.endsWith(":"+id)||ref.equals(id))v.line=lines.get(id);
                if(v.line==null)continue;
                v.dir=value(journey.opt("DestinationName"));
                if(v.dir.isEmpty())v.dir=value(journey.opt("DirectionName"));
                String status=call.optString("DepartureStatus",call.optString("ArrivalStatus","")).toLowerCase(Locale.ROOT);
                v.cancelled=status.startsWith("cancel")||status.equals("deleted")||call.optBoolean("Cancellation",false)||journey.optBoolean("Cancellation",false);
                if(!v.cancelled && (!journey.optBoolean("Monitored",true)||status.equals("noreport")||status.equals("departed")))continue;
                v.aimed=time(call.opt("AimedDepartureTime"));
                v.expected=time(call.opt("ExpectedDepartureTime"));
                if(v.expected==0 && v.aimed==0){
                    v.aimed=time(call.opt("AimedArrivalTime"));v.expected=time(call.opt("ExpectedArrivalTime"));
                }
                if(v.cancelled?v.aimed==0:v.expected<now-15000)continue;
                result.add(v);
            }
        }
        result.sort(Comparator.comparingLong(v->v.cancelled?v.aimed:v.expected));
        return result;
    }
    static Visit match(List<Visit> visits,Map<String,Object> leg){
        Visit found=null;
        if(visits==null)return null;
        for(Visit v:visits){
            if(v.dir.isEmpty() || !v.line.equals(leg.get("line")) || !norm(v.dir).equals(norm((String)leg.get("dir"))))continue;
            if(v.aimed==0||Math.abs(v.aimed-(Long)leg.get("startAt"))>30000)continue;
            if(found!=null)return null;
            found=v;
        }
        return found;
    }
    @SuppressWarnings("unchecked")
    public static void apply(Map<String,Object> report,Map<String,List<Visit>> stops,long now){
        List<Map<String,Object>> legs=(List<Map<String,Object>>)report.get("legs");
        List<String> board=new ArrayList<>();
        List<Visit> local=stops.get(report.get("fromId"));
        if(local!=null)for(Visit v:local)if(v.recorded>=now-120000 && (v.cancelled?v.aimed:v.expected)>=now && board.size()<16)board.add(v.description());
        report.put("board",board);
        String risk="";
        int matched=0;
        for(int i=0;i<legs.size();i++){
            Map<String,Object> leg=legs.get(i);
            Visit v=match(stops.get(leg.get("origin")),leg);
            leg.remove("estimate");
            if(v==null||v.recorded<now-120000)continue;
            matched++;
            leg.put("estimate",v.cancelled?"Supprimé":Network.date(v.expected,"HH:mm")+v.delta());
            if(v.cancelled){risk="Passage supprimé sur "+leg.get("line");break;}
            if(v.expected<v.aimed)risk="Départ avancé sur "+leg.get("line");
            if(i+1<legs.size()){
                long arrival=(Long)leg.get("endAt")+Math.max(0,v.expected-v.aimed);
                long deadline=(Long)legs.get(i+1).get("startAt")-1000L*(Integer)leg.get("transfer");
                if(arrival>=deadline)risk="Correspondance menacée à "+leg.get("to");
            }
        }
        report.put("matched",matched);report.put("risk",risk);
    }
}
