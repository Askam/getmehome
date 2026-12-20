package getmehome.needaname.fr;

import java.util.*;
import org.json.*;

// Official IDFM disruptions (relay route v1/traffic) placed on one journey.
// A line disruption is only "possibly relevant"; a journey is blocked only when
// a blocking disruption covers a stop or a section it actually uses, in its
// direction, during its time. No data, or old data, never means normal service.
public final class Disruptions {
    static final long GRACE=15*60000L,LASTING=72*3600000L;
    static final class Impact {
        String line;
        Set<String> stations;
        boolean partial;
    }
    static final class Item {
        String id,severity,cause,title,summary,text;
        long updated;
        long[][] periods;
        List<Impact> impacts=new ArrayList<>();
        List<String[]> sections=new ArrayList<>();
        boolean skipOnly(){
            String s=(summary+" "+title).toLowerCase(Locale.ROOT);
            return s.contains("non desservi")&&!s.contains("interromp");
        }
    }
    public final String status,reason;
    public final long fetched,sourceUpdated;
    final List<Item> items=new ArrayList<>();
    private Disruptions(String status,String reason,long fetched,long sourceUpdated){
        this.status=status;this.reason=reason;this.fetched=fetched;this.sourceUpdated=sourceUpdated;
    }
    public static Disruptions unavailable(String reason){return new Disruptions("unavailable",reason,0,0);}
    public static Disruptions parse(String json)throws JSONException{
        JSONObject o=new JSONObject(json);
        if(o.optInt("version")!=1)return unavailable("version");
        String status=o.optString("status","unavailable");
        if(!status.equals("ok")&&!status.equals("stale"))status="unavailable";
        Disruptions d=new Disruptions(status,o.optString("reason",""),o.optLong("fetchedAt",0),o.optLong("sourceUpdatedAt",0));
        if(status.equals("unavailable"))return d;
        JSONArray list=o.getJSONArray("disruptions");
        Set<String> seen=new HashSet<>();
        for(int i=0;i<list.length();i++){
            JSONObject x=list.getJSONObject(i);
            Item it=new Item();
            it.id=x.getString("id");
            if(!seen.add(it.id))continue;
            it.severity=x.optString("severity","information");
            it.cause=x.optString("cause","information");
            it.title=x.optString("title","");
            it.summary=x.optString("summary","");
            it.text=x.optString("text","");
            it.updated=x.optLong("updatedAt",0);
            JSONArray p=x.getJSONArray("periods");
            it.periods=new long[p.length()][];
            for(int k=0;k<p.length();k++)it.periods[k]=new long[]{p.getJSONArray(k).getLong(0),p.getJSONArray(k).getLong(1)};
            JSONArray im=x.getJSONArray("impacts");
            for(int k=0;k<im.length();k++){
                JSONObject y=im.getJSONObject(k);
                String label=Network.LINES.get(y.getString("line"));
                if(label==null)continue;
                Impact m=new Impact();m.line=label;m.partial=y.optBoolean("partial");
                JSONArray st=y.optJSONArray("stations");
                if(st!=null){m.stations=new HashSet<>();for(int s=0;s<st.length();s++)m.stations.add(st.getString(s));}
                it.impacts.add(m);
            }
            JSONArray se=x.optJSONArray("sections");
            for(int k=0;se!=null&&k<se.length();k++){
                JSONObject y=se.getJSONObject(k);
                String label=Network.LINES.get(y.getString("line"));
                if(label!=null)it.sections.add(new String[]{label,y.getString("from"),y.getString("to")});
            }
            if(!it.impacts.isEmpty())d.items.add(it);
        }
        return d;
    }

    static final int NONE=0,INFO=1,WARNING=2,BLOCKED=3;
    static final String[] LEVEL={"","info","warning","blocked"};
    static String id(Network n,String station){
        Network.Station s=n.station(station);
        return s==null?station:s.id;
    }
    // Index range of a section on this run, in its direction, or null.
    static int[] span(Network n,List<String> path,String from,String to){
        int a=path.indexOf(id(n,from)),b=path.lastIndexOf(id(n,to));
        if(a<0||b<0)return a<0&&b<0?null:new int[]{-1,-1};
        return a<=b?new int[]{a,b}:null;
    }
    // Level of one disruption on one leg, and the stations it removes for the detour.
    static int level(Network n,Item it,Map<String,Object> leg,Set<String> cut){
        long start=(Long)leg.get("startAt"),end=(Long)leg.get("endAt");
        boolean during=false,late=false,lasting=false;
        for(long[] p:it.periods){
            if(p[0]<=end&&p[1]>=start){during=true;lasting|=p[1]-p[0]>LASTING;}
            else if(it.cause.equals("incident")&&p[0]<=end&&p[1]+GRACE>=start)late=true;
        }
        if(!during&&!late)return NONE;
        @SuppressWarnings("unchecked") List<String> path=(List<String>)leg.get("path");
        int i=(Integer)leg.get("board"),j=(Integer)leg.get("alight");
        boolean skip=it.skipOnly();
        int best=NONE;
        for(Impact m:it.impacts){
            if(!m.line.equals(leg.get("line")))continue;
            boolean hit=false,unsure=false;
            Set<String> where=new HashSet<>();
            List<String[]> sections=new ArrayList<>();
            for(String[] s:it.sections)if(s[0].equals(m.line))sections.add(s);
            if(m.stations==null&&!sections.isEmpty()){
                for(String[] s:sections){
                    int[] r=span(n,path,s[1],s[2]);
                    if(r==null)continue;                       // other direction or branch
                    if(r[0]<0){unsure=true;continue;}           // one end off this run
                    boolean touches=skip?(i>=r[0]&&i<=r[1])||(j>=r[0]&&j<=r[1])
                        :Math.max(r[0],i)<Math.min(r[1],j);
                    if(touches){hit=true;for(int k=r[0];k<=r[1];k++)where.add(path.get(k));}
                }
            }else if(m.stations==null){
                hit=true;where=null;
            }else{
                Set<String> mine=new HashSet<>();
                for(String s:m.stations)mine.add(id(n,s));
                for(int k=i;k<=j;k++){
                    if(!mine.contains(path.get(k)))continue;
                    if(!skip||k==i||k==j)hit=true;
                }
                where.addAll(mine);
                if(!hit&&m.partial)unsure=true;
            }
            int l=NONE;
            if(hit)l=it.severity.equals("blocking")?BLOCKED:it.severity.equals("disrupted")?WARNING:INFO;
            else if(unsure)l=it.severity.equals("information")?INFO:WARNING;
            if(late&&!during)l=Math.min(l,WARNING);
            // Weeks-long service adaptation on a whole line: usually already in the
            // planned timetable. Shown, but not as a warning on this journey.
            if(lasting&&l==WARNING&&m.stations==null&&sections.isEmpty())l=INFO;
            if(l==BLOCKED&&cut!=null){
                if(where==null)cut.add("*");else cut.addAll(where);
            }
            best=Math.max(best,l);
        }
        return best;
    }
    static String until(long end,long now){
        if(end-now>2L*365*86400000L)return "sans date de fin";
        if(end-now<20*3600000L)return Network.date(end,"HH:mm");
        return Network.date(end,"dd/MM HH:mm");
    }
    public String describe(long now){
        switch(status){
            case "ok":return "Info trafic IDFM · "+Network.date(fetched,"HH:mm");
            case "stale":return "Info trafic du "+Network.date(fetched,"dd/MM HH:mm")+" · peut-être périmée";
            default:return reason.equals("quota")?"Info trafic indisponible · quota atteint":"Info trafic indisponible";
        }
    }
    // Writes "disruptions", "blocked", "incident" and "trafficInfo" into the route,
    // and returns the stretches to avoid for a detour (fresh data only).
    @SuppressWarnings("unchecked")
    public List<Network.Block> apply(Network n,Map<String,Object> route,long now){
        List<Map<String,Object>> legs=(List<Map<String,Object>>)route.get("legs");
        route.put("trafficInfo",describe(now));
        route.put("trafficStatus",status);
        List<Map<String,Object>> found=new ArrayList<>();
        List<Network.Block> blocks=new ArrayList<>();
        boolean blocked=false;
        if(legs==null)legs=Collections.emptyList();
        for(Item it:items){
            int best=NONE;
            Set<String> lines=new LinkedHashSet<>();
            for(Map<String,Object> leg:legs){
                if(leg.get("path")==null)continue;
                Set<String> cut=new HashSet<>();
                int l=level(n,it,leg,cut);
                if(l==NONE)continue;
                lines.add((String)leg.get("line"));
                best=Math.max(best,l);
                if(l==BLOCKED&&status.equals("ok")){
                    Set<Network.Station> stations=null;
                    if(!cut.contains("*")){
                        stations=new HashSet<>();
                        for(String s:cut){Network.Station x=n.station(s);if(x!=null)stations.add(x);}
                    }
                    blocks.add(new Network.Block((String)leg.get("line"),stations,!it.skipOnly(),it.periods));
                }
            }
            if(best==NONE)continue;
            blocked|=best==BLOCKED;
            // End of the current or next period, as published: never an estimate of ours.
            long end=0;
            for(long[] p:it.periods)if(p[1]>=now){end=p[1];break;}
            Map<String,Object> m=Network.map("id",it.id,"level",LEVEL[best],"lines",String.join(" · ",lines),
                "title",it.title,"summary",it.summary,"text",it.text,"cause",it.cause,
                "updated",it.updated==0?"":Network.date(it.updated,"dd/MM HH:mm"));
            if(end!=0)m.put("until",until(end,now));
            found.add(m);
        }
        found.sort((a,b)->Arrays.asList(LEVEL).indexOf(b.get("level"))-Arrays.asList(LEVEL).indexOf(a.get("level")));
        route.put("disruptions",found);
        route.put("blocked",blocked);
        Map<String,Object> top=found.isEmpty()?null:found.get(0);
        route.put("incident",top==null||top.get("level").equals("info")?""
            :(top.get("level").equals("blocked")?"Interruption ":"Perturbation ")+top.get("lines")+" · "
                +(((String)top.get("summary")).isEmpty()?top.get("title"):top.get("summary")));
        return blocks;
    }
}
