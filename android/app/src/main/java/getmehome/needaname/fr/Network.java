package getmehome.needaname.fr;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.text.SimpleDateFormat;

public final class Network {
    public static final TimeZone PARIS=TimeZone.getTimeZone("Europe/Paris");
    // SIRI LineRef code to display label. Metro by default, completed by IDFM-3 files.
    public static final Map<String,String> LINES=new java.util.concurrent.ConcurrentHashMap<>();
    static {
        for(int i=1;i<=14;i++)LINES.put("C0"+(1370+i),"M"+i);
        LINES.put("C01386","M3B");LINES.put("C01387","M7B");
    }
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
    static String following(String day){
        SimpleDateFormat f=new SimpleDateFormat("yyyyMMdd",Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        try{return f.format(new Date(f.parse(day).getTime()+86400000L));}
        catch(java.text.ParseException e){return "";}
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
        boolean nightBusOnly(){
            for(String l:lines)if(!l.matches("N[0-9]+"))return false;
            return !lines.isEmpty();
        }
        public double distance(double y,double x){
            double a=lat/platforms.size(),b=lon/platforms.size();
            return Math.hypot(y-a,(x-b)*Math.cos(Math.toRadians(a)))*111195;
        }
    }
    public final Map<String,Station> stations=new LinkedHashMap<>();
    // Identifiers of stations merged into another one (same name, under 400 m).
    public final Map<String,Station> aliases=new HashMap<>();
    public final long stamp;
    public final String day,until;
    public final boolean valid;
    final Station[] stop;
    final Map<Integer,Integer> transfer=new HashMap<>();
    // Platforms reachable from each platform: same station, GTFS transfers to
    // other stations (Châtelet and Châtelet - Les Halles), and stations under 250 m,
    // or 500 m to reach a Noctilien stop, at a slow 1 m/s plus two minutes.
    int[][] near;
    final List<Trip> trips=new ArrayList<>();
    static class Trip {
        String line,dir;
        boolean night;
        int[] p;
        Trip(String l,String d,int n){line=l;dir=d;p=new int[n*3];night=l.matches("N[0-9]+");}
    }
    public Network(InputStream stream,String day)throws IOException{
        this.day=day;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(stream,65536),65536))){
            String format=in.readUTF();
            Feed.check(format.equals("IDFM-2")||format.equals("IDFM-3"));
            boolean legacy=format.equals("IDFM-2");
            stamp=in.readLong();
            if(!legacy)for(int n=in.readInt();n>0;n--)LINES.put(in.readUTF(),in.readUTF());
            stop=new Station[in.readInt()];
            for(int i=0;i<stop.length;i++){
                String id=in.readUTF(),name=in.readUTF();
                Station s=stations.computeIfAbsent(id,k->new Station(k,name));
                s.lat+=in.readDouble();s.lon+=in.readDouble();s.platforms.add(i);stop[i]=s;
            }
            for(int i;(i=in.readInt())>=0;)transfer.put(i*stop.length+in.readInt(),in.readInt());
            Set<String> active=new HashSet<>(),early=new HashSet<>();
            String tomorrow=following(day);
            TreeSet<String> dates=new TreeSet<>();
            for(int n=in.readInt();n>0;n--){
                String id=in.readUTF();
                for(int j=in.readInt();j>0;j--){
                    String d=in.readUTF();dates.add(d);
                    if(day.equals(d))active.add(id);
                    if(tomorrow.equals(d))early.add(id);
                }
            }
            until=dates.last();valid=dates.contains(day);
            for(int n=in.readInt();n>0;n--){
                String service=in.readUTF();
                boolean runs=active.contains(service),next=early.contains(service);
                String line=in.readUTF(),dir=in.readUTF();
                if(legacy)line="M"+line;
                Trip t=new Trip(line,dir,in.readInt());
                for(int j=0;j<t.p.length;j+=3){
                    t.p[j]=in.readInt();t.p[j+1]=in.readInt();t.p[j+2]=in.readInt();
                    stop[t.p[j]/4].lines.add(line);
                }
                if(runs)trips.add(t);
                // Some operators file a Noctilien run at 02:40 under the next day
                // instead of 26:40 under this one: shift it into tonight.
                if(next&&t.night&&t.p[2]<6*3600){
                    Trip late=new Trip(t.line,t.dir,t.p.length/3);
                    for(int j=0;j<t.p.length;j+=3){
                        late.p[j]=t.p[j];late.p[j+1]=t.p[j+1]+86400;late.p[j+2]=t.p[j+2]+86400;
                    }
                    trips.add(late);
                }
            }
            Feed.check(in.read()==-1);
        }
        merge();
        link();
        Feed.check(stations.size()>280);
    }
    static double[] centre(Station s){return new double[]{s.lat/s.platforms.size(),s.lon/s.platforms.size()};}
    // A Noctilien stop often carries the same name as the metro station next to
    // it but another identifier. Merge them, keeping the rail identifier.
    private void merge(){
        List<Station> all=new ArrayList<>(stations.values());
        all.sort(Comparator.comparing(Station::nightBusOnly));
        Map<String,List<Station>> byName=new HashMap<>();
        for(Station s:all){
            List<Station> same=byName.computeIfAbsent(s.name,k->new ArrayList<>());
            double[] c=centre(s);
            Station target=null;
            for(Station t:same)if(t.distance(c[0],c[1])<=400){target=t;break;}
            if(target==null){same.add(s);continue;}
            for(int p:s.platforms)stop[p]=target;
            target.platforms.addAll(s.platforms);
            target.lat+=s.lat;target.lon+=s.lon;
            target.lines.addAll(s.lines);
            stations.remove(s.id);
            aliases.put(s.id,target);
        }
    }
    private void link(){
        int n=stop.length;
        List<Set<Integer>> links=new ArrayList<>();
        for(int i=0;i<n;i++)links.add(new LinkedHashSet<>(stop[i].platforms));
        for(Map.Entry<Integer,Integer> e:transfer.entrySet())
            if(e.getValue()<999999)links.get(e.getKey()/n).add(e.getKey()%n);
        List<Station> all=new ArrayList<>(stations.values());
        List<double[]> centres=new ArrayList<>();
        for(Station s:all)centres.add(centre(s));
        for(int a=0;a<all.size();a++)for(int b=a+1;b<all.size();b++){
            double[] y=centres.get(a),z=centres.get(b);
            if(Math.abs(y[0]-z[0])>0.005||Math.abs(y[1]-z[1])>0.008)continue;
            double d=all.get(a).distance(z[0],z[1]);
            if(d>(all.get(a).nightBusOnly()||all.get(b).nightBusOnly()?500:250))continue;
            int seconds=120+(int)d;
            for(int i:all.get(a).platforms)for(int j:all.get(b).platforms){
                if(transfer.putIfAbsent(i*n+j,seconds)==null)links.get(i).add(j);
                if(transfer.putIfAbsent(j*n+i,seconds)==null)links.get(j).add(i);
            }
        }
        near=new int[n][];
        for(int i=0;i<n;i++){
            near[i]=new int[links.get(i).size()];
            int k=0;
            for(int j:links.get(i))near[i][k++]=j;
        }
    }
    public Station station(String id){
        Station s=stations.get(id);
        return s!=null?s:aliases.get(id);
    }
    public List<Map<String,Object>> list(){
        List<Map<String,Object>> result=new ArrayList<>();
        for(Station s:stations.values())result.add(map("id",s.id,"name",s.name,"lines",s.lines.toString().replace(", "," · ").replace("[","").replace("]","")));
        result.sort((a,b)->a.get("name").toString().compareToIgnoreCase(b.get("name").toString()));
        return result;
    }
    // A night bus stop is chosen only when no metro, train or tram station exists.
    public Station nearest(double y,double x){
        Station best=null;
        for(Station s:stations.values()){
            if(best==null||(best.nightBusOnly()&&!s.nightBusOnly())
                ||(best.nightBusOnly()==s.nightBusOnly()&&s.distance(y,x)<best.distance(y,x)))best=s;
        }
        return best;
    }
    public static Map<String,Object> map(Object... kv){
        Map<String,Object> m=new HashMap<>();
        for(int i=0;i<kv.length;i+=2)m.put((String)kv[i],kv[i+1]);
        return m;
    }
    static class Leg {
        int from,to,dep,arr,i,j;
        Trip trip;
        Leg next,prev;
        Leg(Trip t,int i,int j,Leg l){
            trip=t;from=t.p[i]/4;to=t.p[j]/4;dep=t.p[i+2];arr=t.p[j+1];next=l;this.i=i;this.j=j;
        }
    }
    // Official disruption confirmed on part of a line, for the detour search only.
    // stations==null: the whole line. cut: trains cannot run through these stations.
    public static final class Block {
        final String line;
        final Set<Station> stations;
        final boolean cut;
        final long[][] periods;
        Block(String line,Set<Station> stations,boolean cut,long[][] periods){
            this.line=line;this.stations=stations;this.cut=cut;this.periods=periods;
        }
    }
    private List<Block> blocks=Collections.emptyList();
    private long base;
    // 0: usable, 1: no boarding or alighting, 2: no running through.
    private int state(Trip t,int j){
        long at=base+1000L*t.p[j+2];
        int s=0;
        for(Block b:blocks){
            if(!b.line.equals(t.line)||(b.stations!=null&&!b.stations.contains(stop[t.p[j]/4])))continue;
            for(long[] p:b.periods)if(at>=p[0]&&at<=p[1]){s=Math.max(s,b.stations==null||b.cut?2:1);break;}
        }
        return s;
    }
    int change(int from,int to){
        return Math.max(30,transfer.getOrDefault(from*stop.length+to,from==to?60:300));
    }
    // Backward timetable search. Each round permits one more train. Night buses
    // run all night long, so the last departure only counts metro, train and tram.
    Leg last(Station origin,Station home){
        if(origin==home||origin==null||home==null)return null;
        Leg[] best=new Leg[stop.length];
        int[] cutoff=new int[stop.length];
        for(int round=0;round<6;round++){
            Leg[] onward=new Leg[stop.length];
            for(int i=0;i<stop.length;i++){
                cutoff[i]=stop[i]==home?Integer.MAX_VALUE:-1;
                for(int j:near[i]){
                    if(best[j]==null)continue;
                    int seconds=transfer.getOrDefault(i*stop.length+j,i==j?60:300);
                    int limit=best[j].dep-Math.max(30,seconds);
                    if(limit>cutoff[i]){cutoff[i]=limit;onward[i]=best[j];}
                }
            }
            boolean changed=false,any=!blocks.isEmpty();
            for(Trip t:trips){
                if(t.night)continue;
                int[] p=t.p;
                int exit=-1;
                for(int j=p.length-3;j>=0;j-=3){
                    int id=p[j]/4;
                    int s=any?state(t,j):0;
                    if(s==2){exit=-1;continue;}
                    if(s==1)continue;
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
    // Forward search: earliest arrival home when leaving the origin at "start",
    // Noctilien included. Used once the last metro, train or tram is gone.
    Leg next(Station origin,Station home,int start){
        return next(origin,home,start,start,Integer.MAX_VALUE,true);
    }
    // Only the first boarding is constrained. Transfers may occur after the window.
    Leg next(Station origin,Station home,int start,int minDeparture,int beforeDeparture,boolean night){

        if(origin==home||origin==null||home==null)return null;
        int n=stop.length,never=Integer.MAX_VALUE;
        int[] arrival=new int[n];
        Leg[] via=new Leg[n];
        Arrays.fill(arrival,never);
        for(int round=0;round<6;round++){
            int[] ready=new int[n];
            Leg[] before=new Leg[n];
            Arrays.fill(ready,never);
            for(int i:origin.platforms){
                ready[i]=Math.min(ready[i],start);
                if(night)for(int j:near[i])if(stop[j]!=origin)ready[j]=Math.min(ready[j],start+change(i,j));
            }
            for(int i=0;i<n;i++){
                if(via[i]==null)continue;
                for(int j:near[i]){
                    int t=arrival[i]+change(i,j);
                    if(t<ready[j]){ready[j]=t;before[j]=via[i];}
                }
            }
            int[] reached=arrival.clone();
            Leg[] reachedVia=via.clone();
            boolean changed=false,any=!blocks.isEmpty();
            for(Trip t:trips){
                int[] p=t.p;
                if(!night && t.night)continue;
                int board=-1;
                for(int j=0;j<p.length;j+=3){
                    int id=p[j]/4;
                    int s=any?state(t,j):0;
                    if(s==2){board=-1;continue;}
                    if(s==1)continue;
                    if(board>=0&&(p[j]&2)==0&&p[j+1]<reached[id]){
                        Leg l=new Leg(t,board,j,null);l.prev=before[p[board]/4];
                        reached[id]=p[j+1];reachedVia[id]=l;changed=true;
                    }
                    if(board<0&&(p[j]&1)==0&&ready[id]!=never&&p[j+2]>=ready[id]
                        &&(before[id]!=null||(p[j+2]>=minDeparture&&p[j+2]<beforeDeparture)))board=j;
                }
            }
            arrival=reached;via=reachedVia;
            if(!changed)break;
        }
        // Arrive at the home station, or at a stop a short walk away.
        Leg best=null;
        int when=never;
        for(int i=0;i<n;i++){
            if(via[i]==null)continue;
            int t=never;
            if(stop[i]==home)t=arrival[i];
            else if(night)for(int j:near[i])if(stop[j]==home)t=Math.min(t,arrival[i]+change(i,j));
            if(t<when){when=t;best=via[i];}
        }
        Leg chain=null;
        for(Leg l=best;l!=null;l=l.prev){
            Leg copy=new Leg(l.trip,l.i,l.j,chain);
            copy.from=l.from;copy.to=l.to;copy.dep=l.dep;copy.arr=l.arr;
            chain=copy;
        }
        return chain;
    }
    // Search backwards only on an explicit previous request. With a fixed upper
    // bound, feasibility is monotone as the earliest allowed departure advances.
    Leg previous(Station o,Station h,int before,boolean night){
        int lo=0,hi=before;
        Leg answer=null;
        while(lo<hi){
            int mid=(lo+hi)>>>1;
            Leg found=next(o,h,0,mid,before,night);
            if(found==null)hi=mid;
            else { answer=found;lo=found.dep+1; }
        }
        return answer;
    }
    public synchronized Map<String,Object> journey(String from,String dest,int now,int walk,int cursor,String action,int last){
        Station o=station(from),h=station(dest);
        if(!valid||o==null||h==null||o==h)return null;
        int ready=now+60*walk;
        boolean back="previous".equals(action);
        int start="next".equals(action)?ready:cursor+("following".equals(action)?1:0);
        boolean night=(back?cursor-1:start)>last;
        Leg first;
        if(back){
            first=previous(o,h,cursor,night);
        }else{
            int end="selected".equals(action)?start+1:Integer.MAX_VALUE;
            first=next(o,h,"next".equals(action)?ready:0,start,end,night);
        }
        if(first==null)return null;
        int leave=leaveAt(first,o,walk);
        return map("legs",describe(first),"cursor",first.dep,"leave",hm(leave),
            "missed",now>leave,"nightService",night,"station",o.name,"fromId",from,"valid",true);
    }
    int leaveAt(Leg first,Station origin,int walk){
        int access=0;
        if(stop[first.from]!=origin){
            access=Integer.MAX_VALUE;
            for(int i:origin.platforms)for(int j:near[i])if(j==first.from)access=Math.min(access,change(i,j));
            if(access==Integer.MAX_VALUE)throw new IllegalStateException("Missing walking connection");
        }
        return first.dep-60*walk-access;
    }
    List<Map<String,Object>> describe(Leg first){
        List<Map<String,Object>> legs=new ArrayList<>();
        for(Leg l=first;l!=null;l=l.next){
            // The stations of the whole run, to place official disruptions on it.
            List<String> path=new ArrayList<>();
            for(int k=0;k<l.trip.p.length;k+=3)path.add(stop[l.trip.p[k]/4].id);
            legs.add(map("from",stop[l.from].name,"to",stop[l.to].name,"line",l.trip.line,
                "origin",stop[l.from].id,"end",stop[l.to].id,"path",path,"board",l.i/3,"alight",l.j/3,
                "startAt",epoch(day,l.dep),"endAt",epoch(day,l.arr),
                "transfer",l.next==null?0:change(l.to,l.next.from),
                "dir",l.trip.dir,"dep",hm(l.dep),"arr",hm(l.arr)));
        }
        return legs;
    }
    public synchronized Map<String,Object> report(String from,String dest,int now,int walk,int margin){
        Station o=station(from),h=station(dest);
        List<Map<String,Object>> legs=new ArrayList<>();
        Map<String,Object> result=map("day",day,"until",until,"valid",valid,"source",date(stamp,"dd/MM/yyyy HH:mm"),
            "now",hm(now),"legs",legs,"station",o==null?"":o.name,"home",h==null?"":h.name);
        if(!valid||o==null)return result;
        Leg first=last(o,h);
        if(first!=null){
            result.put("cursor",first.dep);
            int leave=first.dep-60*walk,safe=leave-60*margin;
            result.put("alarmAt",epoch(day,safe-safe%60));
            result.put("limitAt",epoch(day,leave));
            result.put("safe",hm(safe));result.put("leave",hm(leave));
            result.put("minutes",Math.floorDiv(safe-now,60));result.put("missed",now>leave);
            legs.addAll(describe(first));
        }
        // After the last metro, train or tram: the next way home, Noctilien included.
        if(h!=null&&o!=h&&(first==null||now>first.dep-60*walk)){
            Leg night=next(o,h,now+60*walk);
            if(night!=null){
                result.put("night",describe(night));
                result.put("nightLeave",hm(leaveAt(night,o,walk)));
                Leg end=night;while(end.next!=null)end=end.next;
                result.put("nightArrive",hm(end.arr));
            }
        }
        return result;
    }
    // Detour around confirmed blocking disruptions, only during their periods.
    // Latest departure first; once it is gone, the earliest arrival, Noctilien included.
    public synchronized Map<String,Object> avoid(String from,String dest,int now,int walk,List<Block> avoided){
        Station o=station(from),h=station(dest);
        if(!valid||o==null||h==null||o==h||avoided.isEmpty())return null;
        blocks=avoided;
        base=epoch(day,12*3600)-12*3600*1000L;
        try{
            Leg first=last(o,h);
            boolean night=false;
            if(first==null||now+60*walk>first.dep){
                first=next(o,h,now+60*walk);
                night=true;
            }
            if(first==null)return null;
            Leg end=first;while(end.next!=null)end=end.next;
            return map("legs",describe(first),"leave",hm(leaveAt(first,o,walk)),
                "arrive",hm(end.arr),"nightService",night);
        }finally{blocks=Collections.emptyList();}
    }
}
