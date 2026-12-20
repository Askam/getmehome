package getmehome.needaname.fr;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.text.SimpleDateFormat;

public final class Network {
    public static final TimeZone PARIS=TimeZone.getTimeZone("Europe/Paris");
    public static String date(long t,String pattern){
        SimpleDateFormat f=new SimpleDateFormat(pattern,Locale.FRANCE);
        f.setTimeZone(PARIS);return f.format(new Date(t));
    }
    public static int now(long t){
        Calendar c=Calendar.getInstance(PARIS);c.setTimeInMillis(t);
        int h=c.get(Calendar.HOUR_OF_DAY);
        return (h<4?h+24:h)*3600+c.get(Calendar.MINUTE)*60+c.get(Calendar.SECOND);
    }
    public static String service(long t){
        Calendar c=Calendar.getInstance(PARIS);c.setTimeInMillis(t);
        if(c.get(Calendar.HOUR_OF_DAY)<4)c.add(Calendar.DATE,-1);
        return date(c.getTimeInMillis(),"yyyyMMdd");
    }
    public static long epoch(String day,int seconds){
        Calendar c=Calendar.getInstance(PARIS);
        c.clear();
        c.set(Integer.parseInt(day.substring(0,4)),Integer.parseInt(day.substring(4,6))-1,
            Integer.parseInt(day.substring(6,8)),seconds/3600,seconds/60%60,seconds%60);
        return c.getTimeInMillis();
    }
    static String hm(int t){return String.format(Locale.FRANCE,"%02d:%02d",(t/3600)%24,t/60%60);}
    public static class Station {
        public final String id,name;
        double lat,lon;
        List<Integer> platforms=new ArrayList<>();
        Set<String> lines=new TreeSet<>();
        Station(String i,String n){id=i;name=n;}
        public double distance(double y,double x){
            double a=lat/platforms.size(),b=lon/platforms.size();
            return Math.hypot(y-a,(x-b)*Math.cos(Math.toRadians(a)))*111195;
        }
    }
    public final Map<String,Station> stations=new LinkedHashMap<>();
    public final long stamp;
    public final String day,until;
    public final boolean valid;
    final Station[] stop;
    final Map<Integer,Integer> transfer=new HashMap<>();
    final List<Trip> trips=new ArrayList<>();
    static class Trip {
        String line,dir;
        int[] p;
        Trip(String l,String d,int n){line=l;dir=d;p=new int[n*3];}
    }
    public Network(InputStream stream,String day)throws IOException{
        this.day=day;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(stream,65536),65536))){
            Feed.check(in.readUTF().equals("IDFM-2"));
            stamp=in.readLong();stop=new Station[in.readInt()];
            for(int i=0;i<stop.length;i++){
                String id=in.readUTF(),name=in.readUTF();
                Station s=stations.computeIfAbsent(id,k->new Station(k,name));
                s.lat+=in.readDouble();s.lon+=in.readDouble();s.platforms.add(i);stop[i]=s;
            }
            for(int i;(i=in.readInt())>=0;)transfer.put(i*stop.length+in.readInt(),in.readInt());
            Set<String> active=new HashSet<>();
            TreeSet<String> dates=new TreeSet<>();
            for(int n=in.readInt();n>0;n--){
                String id=in.readUTF();
                for(int j=in.readInt();j>0;j--){
                    String d=in.readUTF();dates.add(d);
                    if(day.equals(d))active.add(id);
                }
            }
            until=dates.last();valid=dates.contains(day);
            for(int n=in.readInt();n>0;n--){
                boolean runs=active.contains(in.readUTF());
                String line=in.readUTF(),dir=in.readUTF();
                Trip t=new Trip(line,dir,in.readInt());
                for(int j=0;j<t.p.length;j+=3){
                    t.p[j]=in.readInt();t.p[j+1]=in.readInt();t.p[j+2]=in.readInt();
                    stop[t.p[j]/4].lines.add(line);
                }
                if(runs)trips.add(t);
            }
            Feed.check(in.read()==-1 && stations.size()>280);
        }
    }
    public List<Map<String,Object>> list(){
        List<Map<String,Object>> result=new ArrayList<>();
        for(Station s:stations.values())result.add(map("id",s.id,"name",s.name,"lines",s.lines.toString().replace(", "," · ").replace("[","").replace("]","")));
        result.sort((a,b)->a.get("name").toString().compareToIgnoreCase(b.get("name").toString()));
        return result;
    }
    public Station nearest(double y,double x){
        Station best=null;
        for(Station s:stations.values())if(best==null||s.distance(y,x)<best.distance(y,x))best=s;
        return best;
    }
    public static Map<String,Object> map(Object... kv){
        Map<String,Object> m=new HashMap<>();
        for(int i=0;i<kv.length;i+=2)m.put((String)kv[i],kv[i+1]);
        return m;
    }
    static class Leg {
        int from,to,dep,arr;
        Trip trip;
        Leg next;
        Leg(Trip t,int i,int j,Leg l){
            trip=t;from=t.p[i]/4;to=t.p[j]/4;dep=t.p[i+2];arr=t.p[j+1];next=l;
        }
    }
    // Backward timetable search. Each round permits one more train.
    Leg last(Station origin,Station home){
        if(origin==home||origin==null||home==null)return null;
        Leg[] best=new Leg[stop.length];
        int[] cutoff=new int[stop.length];
        for(int round=0;round<6;round++){
            Leg[] onward=new Leg[stop.length];
            for(int i=0;i<stop.length;i++){
                cutoff[i]=stop[i]==home?Integer.MAX_VALUE:-1;
                for(int j:stop[i].platforms){
                    if(best[j]==null)continue;
                    int seconds=transfer.getOrDefault(i*stop.length+j,i==j?60:300);
                    int limit=best[j].dep-Math.max(30,seconds);
                    if(limit>cutoff[i]){cutoff[i]=limit;onward[i]=best[j];}
                }
            }
            boolean changed=false;
            for(Trip t:trips){
                int[] p=t.p;
                int exit=-1;
                for(int j=p.length-3;j>=0;j-=3){
                    int id=p[j]/4;
                    if(exit>=0&&(p[j]&1)==0&&(best[id]==null||best[id].dep<p[j+2])){
                        best[id]=new Leg(t,j,exit,onward[p[exit]/4]);changed=true;
                    }
                    if((p[j]&2)==0&&p[j+1]<=cutoff[id]&&(exit<0||stop[id]==home))exit=j;
                }
            }
            if(!changed)break;
        }
        Leg l=null;
        for(int i:origin.platforms)if(best[i]!=null&&(l==null||best[i].dep>l.dep))l=best[i];
        return l;
    }
    public Map<String,Object> report(String from,String dest,int now,int walk,int margin){
        Station o=stations.get(from),h=stations.get(dest);
        List<Map<String,Object>> departures=new ArrayList<>(),legs=new ArrayList<>();
        Map<String,Object> result=map("day",day,"until",until,"valid",valid,"source",date(stamp,"dd/MM/yyyy HH:mm"),
            "now",hm(now),"departures",departures,"legs",legs,"station",o==null?"":o.name,"home",h==null?"":h.name);
        if(!valid||o==null)return result;
        Map<String,List<Integer>> times=new TreeMap<>();
        for(Trip t:trips){
            for(int j=0;j<t.p.length-3;j+=3){
                int id=t.p[j]/4;
                if(stop[id]==o&&(t.p[j]&1)==0){
                    String key="M"+t.line+" · "+(t.dir.isEmpty()?stop[t.p[t.p.length-3]/4].name:t.dir);
                    times.computeIfAbsent(key,k->new ArrayList<>()).add(t.p[j+2]);
                }
            }
        }
        for(String k:times.keySet()){
            List<Integer> a=times.get(k);Collections.sort(a);
            String next="";
            int n=0;
            for(int t:a)if(t>=now&&n++<2)next+=(next.isEmpty()?"":"  ·  ")+hm(t);
            departures.add(map("dir",k,"next",next.isEmpty()?"Service terminé":next,"last",hm(a.get(a.size()-1))));
        }
        Leg first=last(o,h);
        if(first!=null){
            int leave=first.dep-60*walk,safe=leave-60*margin;
            result.put("alarmAt",epoch(day,safe-safe%60));
            result.put("limitAt",epoch(day,leave));
            result.put("safe",hm(safe));result.put("leave",hm(leave));
            result.put("minutes",Math.floorDiv(safe-now,60));result.put("missed",now>leave);
            for(Leg l=first;l!=null;l=l.next){
                legs.add(map("from",stop[l.from].name,"to",stop[l.to].name,"line","M"+l.trip.line,
                    "origin",stop[l.from].id,"end",stop[l.to].id,
                    "startAt",epoch(day,l.dep),"endAt",epoch(day,l.arr),
                    "transfer",l.next==null?0:Math.max(30,transfer.getOrDefault(l.to*stop.length+l.next.from,l.to==l.next.from?60:300)),
                    "dir",l.trip.dir,"dep",hm(l.dep),"arr",hm(l.arr)));
            }
        }
        return result;
    }
}
