package getmehome.needaname.fr;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.text.SimpleDateFormat;

// Offline compiler, also used on Android when the user requests a new GTFS.
public final class Feed {
    interface Row { void use(String[] r) throws IOException; }
    static String[] csv(String s) {
        if(s.indexOf('"')<0) return s.split(",",-1);
        ArrayList<String> a=new ArrayList<>();
        StringBuilder b=new StringBuilder();
        boolean q=false;
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i);
            if(c=='"'){
                if(q && i+1<s.length() && s.charAt(i+1)=='"'){ b.append(c); i++; }
                else q=!q;
            }else if(c==',' && !q){a.add(b.toString());b.setLength(0);}
            else b.append(c);
        }
        a.add(b.toString());return a.toArray(new String[0]);
    }
    static void rows(ZipFile zip,String name,Set<String> ids, Row row)throws IOException{
        ZipEntry e=zip.getEntry(name+".txt");
        if(e==null || e.getSize()>3000000000L)throw new IOException(name);
        try(BufferedReader in=new BufferedReader(new InputStreamReader(zip.getInputStream(e),"UTF-8"),131072)){
            String header=in.readLine();
            if(header==null)throw new IOException(name);
            for(String s;(s=in.readLine())!=null;){
                if(s.isEmpty()) continue;
                if(ids!=null && !ids.contains(s.substring(0,s.indexOf(','))))continue;
                row.use(csv(s));
            }
        }
    }
    static int sec(String s){
        String[] x=s.split(":");
        return Integer.parseInt(x[0])*3600+Integer.parseInt(x[1])*60+Integer.parseInt(x[2]);
    }
    static void check(boolean ok)throws IOException{if(!ok)throw new IOException("GTFS incompatible");}
    static class Train {
        String line,dir,service;
        boolean rail;
        int n;
        int[] stops=new int[128];
        Train(String l,String d,String s){line=l;dir=d;service=s;}
        void add(int seq,int id,int a,int d,int flags){
            if(n>=stops.length)stops=Arrays.copyOf(stops,n*2);
            stops[n++]=seq;stops[n++]=id*4+flags;stops[n++]=a;stops[n++]=d;
        }
    }
    // Display label of a route kept in the full network, or null. Metro only in
    // the legacy format (IDFM-2), whose readers add the M prefix themselves.
    static String label(String type,String name,boolean full){
        if(type.equals("1"))return full?"M"+name:name;
        if(!full)return null;
        if(type.equals("0")&&name.matches("T[0-9]{1,2}[ab]?"))return name;
        if(type.equals("2")&&name.matches("[A-E]"))return "RER "+name;
        if(type.equals("2")&&name.matches("[F-Z]"))return "Train "+name;
        if(type.equals("3")&&name.matches("N[0-9]{1,3}"))return name;
        return null;
    }
    public static void compile(File f,File output,long stamp)throws Exception{compile(f,output,stamp,false);}
    public static void compile(File f,File output,long stamp,boolean full)throws Exception{
        try(ZipFile z=new ZipFile(f); DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(output),65536),65536))){
            Map<String,String> lines=new HashMap<>();
            Set<String> rails=new HashSet<>();
            rows(z,"routes",null,r->{
                String l=label(r[5],r[2],full);
                if(l!=null){lines.put(r[0],l);if(r[5].equals("2"))rails.add(r[0]);}
            });
            check(lines.size()>=(full?60:16));
            Map<String,Train> trips=new LinkedHashMap<>();
            Set<String> services=new HashSet<>();
            rows(z,"trips",lines.keySet(),r->{
                services.add(r[1]);
                Train t=new Train(lines.get(r[0]),r[3],r[1]);
                t.rail=rails.contains(r[0]);
                trips.put(r[2],t);
            });
            Map<String,Set<String>> dates=new HashMap<>();
            for(String id:services)dates.put(id,new TreeSet<>());
            SimpleDateFormat fmt=new SimpleDateFormat("yyyyMMdd",Locale.US);
            fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
            rows(z,"calendar",services,r->{
                try{
                    Calendar c=Calendar.getInstance(fmt.getTimeZone()); c.setTime(fmt.parse(r[8]));
                    Date end=fmt.parse(r[9]);
                    for(int i=0;!c.getTime().after(end);i++,c.add(Calendar.DATE,1)){
                        check(i<370);
                        if(r[1+(c.get(Calendar.DAY_OF_WEEK)+5)%7].equals("1"))dates.get(r[0]).add(fmt.format(c.getTime()));
                    }
                }catch(Exception e){throw new IOException(e);}
            });
            rows(z,"calendar_dates",services,r->{
                if(r[2].equals("1"))dates.get(r[0]).add(r[1]); else dates.get(r[0]).remove(r[1]);
            });
            Map<String,Integer> ids=new LinkedHashMap<>();
            rows(z,"stop_times",trips.keySet(),r->{
                Integer id=ids.get(r[5]);
                if(id==null){id=ids.size();ids.put(r[5],id);}
                trips.get(r[0]).add(Integer.parseInt(r[6]),id,sec(r[1]),sec(r[2]),
                    (r[7].equals("1")?1:0)+(r[8].equals("1")?2:0));
            });
            check(ids.size()>500 && trips.size()>5000);
            String[][] stops=new String[ids.size()][];
            rows(z,"stops",ids.keySet(),r->stops[ids.get(r[0])]=r);
            out.writeUTF(full?"IDFM-3":"IDFM-2");out.writeLong(stamp);
            if(full){
                // SIRI LineRef code (C01742) to label, for the live departures.
                out.writeInt(lines.size());
                for(Map.Entry<String,String> e:new TreeMap<>(lines).entrySet()){
                    out.writeUTF(e.getKey().substring(e.getKey().indexOf(':')+1));out.writeUTF(e.getValue());
                }
            }
            out.writeInt(stops.length);
            for(String[] r:stops){
                check(r!=null);out.writeUTF(r[9].isEmpty()?r[0]:r[9]);
                out.writeUTF(r[2]);out.writeDouble(Double.parseDouble(r[5]));out.writeDouble(Double.parseDouble(r[4]));
            }
            rows(z,"transfers",ids.keySet(),r->{
                if(ids.containsKey(r[1])){
                    out.writeInt(ids.get(r[0]));out.writeInt(ids.get(r[1]));
                    out.writeInt(r[2].equals("3")?999999:r[3].isEmpty()?300:Integer.parseInt(r[3]));
                }
            });
            out.writeInt(-1);
            out.writeInt(dates.size());
            for(Map.Entry<String,Set<String>> e:dates.entrySet()){
                out.writeUTF(e.getKey());out.writeInt(e.getValue().size());
                for(String day:e.getValue())out.writeUTF(day);
            }
            out.writeInt(trips.size());
            for(Train t:trips.values()){
                check(t.n>=8);
                // Train headsigns are mission codes (NATO, UZAR): show the terminus.
                String dir=t.rail?stops[t.stops[t.n-3]/4][2]:t.dir;
                out.writeUTF(t.service);out.writeUTF(t.line);out.writeUTF(dir);out.writeInt(t.n/4);
                for(int i=0;i<t.n;i+=4){
                    check(i==0||t.stops[i]>t.stops[i-4]);
                    for(int k=1;k<4;k++)out.writeInt(t.stops[i+k]);
                }
            }
        }
    }
}
