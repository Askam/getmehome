package getmehome.needaname.fr

import android.content.Context
import java.net.URL
import java.util.concurrent.*
import javax.net.ssl.HttpsURLConnection

internal object Traffic {
    const val BASE="https://needaname.fr/getmehome/"
    private val pool=Executors.newFixedThreadPool(3)
    private data class Snapshot(val time:Long,val visits:List<Transit.Visit>,val error:String="")
    private val cache=ConcurrentHashMap<String,Snapshot>()
    fun clear(){cache.clear();synchronized(this){newsAt=0L;newsTag="";newsBody=""}}
    // Official disruptions: one shared copy on the relay, fetched here at most every 2 minutes.
    private var newsAt=0L
    private var newsTag=""
    private var newsBody=""
    private var newsValue:Disruptions?=null
    @Synchronized fun news(c:Context):Disruptions{
        if(!Store.prefs(c).getBoolean("online",false))return Disruptions.unavailable("disabled")
        val now=System.currentTimeMillis()
        newsValue?.let{ if(now-newsAt in 0L..110000L)return it }
        val result=try{
            val conn=URL(BASE+"v1/traffic").openConnection() as HttpsURLConnection
            conn.connectTimeout=3000
            conn.readTimeout=6000
            conn.useCaches=false
            conn.instanceFollowRedirects=false
            conn.setRequestProperty("Accept","application/json")
            if(newsTag.isNotEmpty())conn.setRequestProperty("If-None-Match",newsTag)
            try{
                when(conn.responseCode){
                    200->{
                        val body=conn.inputStream.bufferedReader().use{r->
                            val b=StringBuilder();val buf=CharArray(8192)
                            while(true){val n=r.read(buf);if(n<0)break;b.append(buf,0,n);check(b.length<2000000)}
                            b.toString()
                        }
                        val parsed=Disruptions.parse(body)
                        newsBody=body;newsTag=conn.getHeaderField("ETag")?:""
                        parsed
                    }
                    304->Disruptions.parse(newsBody)
                    429->Disruptions.unavailable("quota")
                    else->Disruptions.unavailable("provider")
                }
            }finally{conn.disconnect()}
        }catch(_:Exception){Disruptions.unavailable("provider")}
        newsAt=now;newsValue=result
        return result
    }
    private fun query(id:String):Snapshot{
        val start=System.currentTimeMillis()
        return try{
            val number=id.substringAfter(":")
            require(number.matches(Regex("[0-9]{1,10}")))
            val conn=URL(BASE+"v1/stops/"+number).openConnection() as HttpsURLConnection
            conn.connectTimeout=2400
            conn.readTimeout=3800
            conn.useCaches=false
            conn.instanceFollowRedirects=false
            conn.setRequestProperty("Accept","application/json")
            try{
                when(conn.responseCode){
                    200->{
                        val body=conn.inputStream.bufferedReader().use { r->
                            val b=StringBuilder()
                            val buf=CharArray(8192)
                            while(true){
                                val n=r.read(buf)
                                if(n<0)break
                                b.append(buf,0,n)
                                check(b.length<6000000)
                            }
                            b.toString()
                        }
                        Snapshot(start,Transit.parse(body,System.currentTimeMillis()))
                    }
                    401,403,503->Snapshot(start,emptyList(),"Direct indisponible · horaires prévus")
                    429->Snapshot(start,emptyList(),"Quota PRIM atteint")
                    else->Snapshot(start,emptyList(),"PRIM indisponible")
                }
            }finally{conn.disconnect()}
        }catch(_:Exception){Snapshot(start,emptyList(),"Direct indisponible")}
    }
    fun refresh(c:Context,m:MutableMap<String,Any>){
        val enabled=Store.prefs(c).getBoolean("online",false)
        m["configured"]=enabled
        if(!enabled||m["valid"]!=true||m["station"]=="")return
        val ids=linkedSetOf(m["fromId"] as String)
        val now=System.currentTimeMillis()
        for(leg in (m["legs"] as List<*>).filterIsInstance<Map<*,*>>()){
            if((leg["startAt"] as Long)-now<5400000)ids.add(leg["origin"] as String)
        }
        val todo=ids.filter{now-(cache[it]?.time?:0L) !in 0L..59000L}
        val jobs=todo.mapIndexed{i,id->Callable{
            if(i>=3)Thread.sleep(1100)
            val snapshot=query(id)
            if(Store.prefs(c).getBoolean("online",false))cache[id]=snapshot
        }}
        if(jobs.isNotEmpty())pool.invokeAll(jobs,4800,TimeUnit.MILLISECONDS)
        val current=System.currentTimeMillis()
        val byStop=mutableMapOf<String,List<Transit.Visit>>()
        var message=""
        var stamp=0L
        for(id in ids){
            val data=cache[id]
            if(data==null||current-data.time !in 0L..90000L){message="Direct indisponible";continue}
            if(data.error.isNotEmpty()){message=data.error;continue}
            byStop[id]=data.visits
            stamp=maxOf(stamp,data.time)
        }
        Transit.apply(m,byStop,current)
        m["traffic"]=when {
            message.isNotEmpty()->message
            byStop.values.all{it.isEmpty()}->"Aucune estimation récente"
            else->"PRIM · vérifié à "+Network.date(stamp,"HH:mm:ss")
        }
    }
}
