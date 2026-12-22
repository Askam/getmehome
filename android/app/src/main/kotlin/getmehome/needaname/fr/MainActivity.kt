package getmehome.needaname.fr

import android.Manifest.permission.*
import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.content.pm.PackageManager
import android.location.*
import android.os.*
import android.widget.RemoteViews
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import java.io.*
import java.util.concurrent.Executors
import kotlin.math.*

internal object Store {
    val checker=Executors.newSingleThreadExecutor()
    val worker = Executors.newSingleThreadExecutor()
    val updater = Executors.newSingleThreadExecutor()
    @Volatile var data:Network? = null
    fun prefs(c:Context)=c.getSharedPreferences("metro-v2",Context.MODE_PRIVATE)
    fun network(c:Context):Network {
        val day=Network.service(System.currentTimeMillis())
        data?.let { if(it.day==day) return it }
        // 1.4: network.gz (metro, RER, Transilien, tram, Noctilien) replaces metro.gz.
        // The bundled copy is network.bin: the build would gunzip a .gz asset and drop its extension.
        File(c.filesDir,"metro.gz").delete()
        val cache=File(c.filesDir,"network.gz")
        val n=try { Network(cache.inputStream(),day) }
            catch(_:Exception){ Network(c.assets.open("network.bin"),day) }
        data=n
        return n
    }
    fun update(c:Context){ ScheduleJob.download(c) }
    fun report(c:Context,location:Location?=null,all:Boolean=false,enable:Boolean?=null,checking:Boolean=false,force:Boolean=false,background:Boolean=false):MutableMap<String,Any> {
        val n=network(c)
        val p=prefs(c)
        if(location!=null){
            val nearest=n.nearest(location.latitude,location.longitude)
            val meters=nearest.distance(location.latitude,location.longitude).roundToInt()
            require(meters<=5000)
            p.edit().putString("from",nearest.id).putInt("distance",meters)
                .putInt("accuracy",location.accuracy.roundToInt()).putLong("located",location.time)
                .putInt("walk",ceil(meters/60.0).toInt()+3).apply()
        }
        val walk=p.getInt("walk",5)
        val margin=p.getInt("margin",10)
        val from=p.getString("from","")!!
        val home=p.getString("home","")!!
        val result=n.report(from,home,Network.now(System.currentTimeMillis()),walk,margin)
        result["fromId"]=from
        result["homeId"]=home
        result["favorites"]=p.all.filterKeys { it.startsWith("favorite:") }
            .mapKeys { it.key.removePrefix("favorite:") }
        result["walk"]=walk
        result["margin"]=margin
        result["distance"]=p.getInt("distance",-1)
        result["accuracy"]=p.getInt("accuracy",0)
        result["located"]=Network.date(p.getLong("located",0),"dd/MM HH:mm")
        result["stale"]=System.currentTimeMillis()-n.stamp>24*3600000L
        result["auto"]=p.getBoolean("auto",true)
        result["widgetGps"]=p.getBoolean("widgetGps",false)
        result["syncIssue"]=p.getBoolean("syncIssue",false)
        if(all)result["stations"]=n.list()
        result["dataset"]=n.stamp
        if(!checking)Reminder.sync(c,result,enable,force)
        if(!background)try{Traffic.refresh(c,result)}catch(_:Exception){result["traffic"]="Direct indisponible"}
        // Official disruptions: in the foreground, or in the background when a reminder is set.
        val news=disruptions(c,background)
        if(news!=null)runCatching { incidents(c,n,result,news,detour=true) }
        if(!checking)Reminder.warn(c,result)
        if(!checking)Reminder.incident(c,result)
        // The widget shows the next departure by default, also after a background refresh.
        if(!checking && p.getBoolean("near",true)){
            journey(c,result,"next",0,background)?.let { result["widgetJourney"]=it }
        }
        return result
    }
    fun disruptions(c:Context,background:Boolean):Disruptions?{
        val p=prefs(c)
        if(!p.getBoolean("online",false)||(background&&!p.contains("scheduled")))return null
        return Traffic.news(c)
    }
    // Places the disruptions on the route, and on the night way home if any.
    // detour: look for another way when the route is really blocked.
    fun incidents(c:Context,n:Network,m:MutableMap<String,Any>,news:Disruptions,detour:Boolean){
        val now=System.currentTimeMillis()
        val blocks=news.apply(n,m,now)
        (m["night"] as? List<*>)?.let { night->
            val route=mutableMapOf<String,Any>("legs" to night)
            news.apply(n,route,now)
            m["nightDisruptions"]=route["disruptions"]!!
        }
        if(!detour||m["blocked"]!=true)return
        if(blocks.isEmpty()){m["detour"]="Info trafic trop ancienne pour chercher un autre trajet.";return}
        val alt=n.avoid(m["fromId"] as String,m["homeId"] as String,Network.now(now),m["walk"] as Int,blocks)
        if(alt==null)m["detour"]="Aucune alternative fiable trouvée avec les horaires prévus."
        else m["alternative"]=alt
    }
    fun journey(c:Context,m:Map<String,Any>,action:String,cursor:Int,background:Boolean=false):MutableMap<String,Any>? {
        val n=network(c)
        val route=n.journey(m["fromId"] as String,m["homeId"] as String,
            Network.now(System.currentTimeMillis()),m["walk"] as Int,cursor,action,m["cursor"] as? Int ?: -1)
            ?:return null
        if(!background && route["nightService"]!=true)runCatching { Traffic.refresh(c,route) }
        route["homeId"]=m["homeId"]!!;route["walk"]=m["walk"]!!
        disruptions(c,background)?.let { news-> runCatching { incidents(c,n,route,news,detour=false) } }
        return route
    }
}

class MainActivity: FlutterActivity(), LocationListener {
    private var permissionResult:MethodChannel.Result?=null
    private var waiting:MethodChannel.Result?=null
    private val handler=Handler(Looper.getMainLooper())
    private val timeout=Runnable{finishLocation(null)}
    private val gps get()=getSystemService(Context.LOCATION_SERVICE) as LocationManager
    override fun configureFlutterEngine(engine:FlutterEngine){
        super.configureFlutterEngine(engine)
        val app=applicationContext
        val pref=Store.prefs(app)
        if(!pref.contains("favoritesMigrated")){
            val edit=pref.edit().putBoolean("favoritesMigrated",true)
            pref.getString("home","")?.takeIf{it.isNotBlank()}?.let{edit.putString("favorite:Maison",it)}
            edit.apply()
        }
        if(pref.contains("protectedKey")){
            pref.edit().remove("protectedKey").apply()
            runCatching { java.security.KeyStore.getInstance("AndroidKeyStore").apply {load(null);deleteEntry("metro.prim")} }
        }
        ScheduleJob.plan(app)
        MethodChannel(engine.dartExecutor.binaryMessenger,"fr.retours/metro").setMethodCallHandler { call,result ->
            val c=applicationContext
            when(call.method){
                "online"->{
                    Store.prefs(c).edit().putBoolean("online",call.argument<Boolean>("enabled")==true).apply()
                    Traffic.clear()
                    send(result,force=true)
                }
                "widgetGps"->{
                    // send() redraws the widget, so its ↻ button follows the new choice at once.
                    Store.prefs(c).edit().putBoolean("widgetGps",call.argument<Boolean>("enabled")==true).apply()
                    send(result)
                }
                "auto"->{
                    Store.prefs(c).edit().putBoolean("auto",call.argument<Boolean>("enabled")==true).apply()
                    ScheduleJob.plan(c);send(result)
                }
                "link"->{
                    val url=when(call.argument<String>("id")){
                        "gtfs"->"https://prim.iledefrance-mobilites.fr/fr/jeux-de-donnees/offre-horaires-tc-gtfs-idfm"
                        "prim"->"https://prim.iledefrance-mobilites.fr/fr/apis/idfm-ivtr-requete_unitaire"
                        "license"->"https://cloud.fabmob.io/s/eYWWJBdM3fQiFNm"
                        "terms"->Traffic.BASE+"terms"
                        "privacy"->Traffic.BASE+"privacy"
                        else->Traffic.BASE+"sources"
                    }
                    try{startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)));result.success(null)}
                    catch(_:Exception){result.error("browser","Navigateur indisponible",null)}
                }
                "alarm"->{
                    if(call.argument<Boolean>("enabled")!=true)send(result,enable=false)
                    else if(Build.VERSION.SDK_INT>=33&&!granted(POST_NOTIFICATIONS)){
                        permissionResult=result
                        requestPermissions(arrayOf(POST_NOTIFICATIONS),46)
                    }else enableAlarm(result)
                }
                "locate"->{
                    if(waiting!=null)result.error("busy","Localisation en cours",null)
                    else {
                        waiting=result
                        if(granted(ACCESS_COARSE_LOCATION)||granted(ACCESS_FINE_LOCATION))startLocation()
                        else requestPermissions(arrayOf(ACCESS_FINE_LOCATION,ACCESS_COARSE_LOCATION),45)
                    }
                }
                "update"->Store.updater.execute {
                    try { Store.update(c);send(result,true) }
                    catch(_:Exception){Store.prefs(c).edit().putBoolean("syncIssue",true).apply();handler.post { result.error("download","Mise à jour impossible. Les précédents horaires sont conservés.",null) }}
                }
                "init","report","save"->{
                    if(call.method=="save"){
                        val e=Store.prefs(c).edit()
                        call.argument<String>("from")?.let{e.putString("from",it).remove("located").remove("accuracy").putInt("distance",-1).putInt("walk",5)}
                        call.argument<String>("home")?.let{e.putString("home",it)}
                        call.argument<Int>("walk")?.let{e.putInt("walk",it.coerceIn(0,120))}
                        call.argument<Int>("margin")?.let{e.putInt("margin",it.coerceIn(0,30))}
                        call.argument<String>("favorite")?.trim()?.takeIf{it.isNotEmpty()}?.let { name ->
                            val id=call.argument<String>("stationId").orEmpty()
                            if(id.isEmpty())e.remove("favorite:$name") else e.putString("favorite:$name",id)
                        }
                        e.apply()
                    }
                    send(result,call.method=="init",action=call.argument<String>("action"),cursor=call.argument<Int>("cursor")?:0)
                }
                else->result.notImplemented()
            }
        }
    }
    private fun enableAlarm(r:MethodChannel.Result){
        val uri=android.net.Uri.parse("package:$packageName")
        if(!Reminder.notifications(this)){
            runCatching {startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,uri))}
            r.error("permission","Autorise les notifications puis réactive le rappel.",null)
        }else if(!Reminder.exact(this)){
            runCatching {startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,uri))}
            r.error("exact","Autorise « Alarmes et rappels », puis réactive le rappel ici.",null)
        }else send(r,enable=true)
    }
    private fun send(r:MethodChannel.Result,all:Boolean=false,loc:Location?=null,enable:Boolean?=null,force:Boolean=false,action:String?=null,cursor:Int=0){
        val c=applicationContext
        Store.worker.execute {
            try {
                val m=Store.report(c,loc,all,enable,force=force)
                if(action!=null){
                    val route=if(action=="next"&&m.containsKey("widgetJourney"))m["widgetJourney"]
                        else Store.journey(c,m,action,cursor)
                    if(route!=null)m["journey"]=route
                }
                handler.post{ r.success(m) }
                runCatching { MetroWidget().render(c,m) }
            }catch(_:Exception){
                handler.post{r.error("data",if(loc!=null)"Aucune station à moins de 5 km. Choisis ton départ." else "Lecture des horaires impossible.",null)}
            }
        }
    }
    private fun granted(s:String)=checkSelfPermission(s)==PackageManager.PERMISSION_GRANTED
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray){
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==45)startLocation()
        if(code==46){
            val r=permissionResult?:return
            permissionResult=null
            if(granted(POST_NOTIFICATIONS))enableAlarm(r)
            else r.error("permission","Notifications désactivées. Aucun rappel programmé.",null)
        }
    }
    private fun startLocation(){
        var requested=false
        for(provider in listOf("fused","network","gps")){
            try {
                if(!gps.isProviderEnabled(provider))continue
                if(provider=="gps" && !granted(ACCESS_FINE_LOCATION))continue
                gps.requestLocationUpdates(provider,1000L,0f,this,Looper.getMainLooper())
                requested=true
            } catch(_:Exception){}
        }
        if(requested)handler.postDelayed(timeout,20000) else finishLocation(null)
    }
    override fun onLocationChanged(l:Location){
        if(l.hasAccuracy() && l.accuracy<=2500 && SystemClock.elapsedRealtimeNanos()-l.elapsedRealtimeNanos<=90000000000L)finishLocation(l)
    }
    override fun onProviderEnabled(s:String){}
    override fun onProviderDisabled(s:String){}
    @Deprecated("Compatibility")
    override fun onStatusChanged(s:String,i:Int,b:Bundle?){}
    private fun finishLocation(l:Location?){
        val r=waiting?:return
        waiting=null
        handler.removeCallbacks(timeout)
        runCatching{gps.removeUpdates(this)}
        if(l!=null)send(r,false,l)
        else r.error("gps","Position indisponible. Autorise la localisation ou choisis une station.",null)
    }
    override fun onStop(){finishLocation(null);super.onStop()}
}

class MetroWidget:AppWidgetProvider(){
    override fun onReceive(c:Context,i:Intent){
        if(i.action !in listOf("getmehome.needaname.fr.REFRESH","getmehome.needaname.fr.MODE","getmehome.needaname.fr.TICK",AppWidgetManager.ACTION_APPWIDGET_UPDATE)){
            super.onReceive(c,i);return
        }
        val token=goAsync()
        Store.worker.execute {
            try {
                val prefs=Store.prefs(c)
                if(i.action=="getmehome.needaname.fr.MODE")prefs.edit().putBoolean("near",!prefs.getBoolean("near",true)).apply()
                // TICK: the shown departure has left. Recompute on the phone only, no network call.
                render(c,Store.report(c,background=i.action=="getmehome.needaname.fr.TICK"))
            } finally {token.finish()}
        }
    }
    // notice: one line shown instead of the detail, e.g. why the position was not updated.
    fun render(c:Context,m:Map<String,Any>,notice:String?=null){
        val v=RemoteViews(c.packageName,R.layout.metro)
        val near=Store.prefs(c).getBoolean("near",true)
        val route=if(near)m["widgetJourney"] as? Map<*,*> else m
        val legs=(route?.get("legs") as? List<*>)?.filterIsInstance<Map<*,*>>().orEmpty()
        val first=legs.firstOrNull()
        val now=System.currentTimeMillis()
        // The walk to the station is unknown: show train times, never a time to leave.
        val gone=first!=null && (first["startAt"] as? Long ?: 0L)<now
        val risk=route?.get("risk") as? String
        val blocked=route?.get("blocked")==true
        val incident=route?.get("incident") as? String ?: ""
        val valid=m["valid"]==true
        val nightLegs=(m["night"] as? List<*>)?.filterIsInstance<Map<*,*>>().orEmpty()
        val night=nightLegs.firstOrNull()
        val afterLast=!near && night!=null && (first==null || gone)
        val last=(m["legs"] as? List<*>)?.firstOrNull() as? Map<*,*>
        fun path(l:List<Map<*,*>>)=l.joinToString(" › "){it["line"].toString()}
        val estimate=first?.get("estimate")?.let{" · direct $it"}?:""
        val title=when {
            !risk.isNullOrEmpty()->"Trajet à risque"
            !valid->"Horaires à mettre à jour"
            blocked->"Trajet interrompu"
            m["stale"]==true->"Horaires à vérifier"
            m["station"]==""->"Choisir le départ"
            m["home"]==""->"Choisir la destination"
            m["station"]==m["home"]->"Déjà à destination"
            afterLast->"${night!!["line"]} · ${night["dep"]}"
            first==null->if(near)"Aucun départ" else "Aucun trajet trouvé"
            gone->"Dernier train passé"
            near->"${first["line"]} · ${first["dep"]}"
            else->"Dernier ${first["line"]} · ${first["dep"]}"
        }
        val detail=when {
            !risk.isNullOrEmpty()->risk
            !valid->"Ouvrir Dernier Métro"
            blocked->incident+"\n"+((route?.get("alternative") as? Map<*,*>)?.let { a->
                val l=(a["legs"] as List<*>).filterIsInstance<Map<*,*>>()
                "Autre : "+path(l)+" · "+l.first()["dep"]
            }?:route?.get("detour") as? String ?: "Source IDFM")
            afterLast->"Bus de nuit ${path(nightLegs)} → ${m["home"]} · arrivée ${m["nightArrive"]}"
            first!=null && !gone->"→ ${m["home"]} · arrivée ${legs.last()["arr"]}$estimate\n"+
                when {
                    incident.isNotEmpty()->incident
                    !near || last==null->path(legs)
                    last["startAt"]==first["startAt"]->"C’est le dernier départ"
                    else->"Dernier ${last["line"]} à ${last["dep"]}"
                }
            first!=null->"Aucun bus de nuit trouvé"
            else->"Toucher pour configurer"
        }
        // Refresh just after the shown departure leaves, while the screen is on (no wake-up).
        val shown=if(afterLast)night!!["startAt"] as? Long else first?.get("startAt") as? Long
        val tick=PendingIntent.getBroadcast(c,1,Intent(c,MetroWidget::class.java).setAction("getmehome.needaname.fr.TICK"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        c.getSystemService(android.app.AlarmManager::class.java).run {
            if(shown!=null && shown>now && shown-now<6*3600000L)set(android.app.AlarmManager.RTC,shown+30000L,tick)
            else cancel(tick)
        }
        v.setTextViewText(R.id.header,"${m["station"]}  ·  Prévu · MAJ ${Network.date(System.currentTimeMillis(),"dd/MM HH:mm")}")
        v.setTextViewText(R.id.headline,title.toString())
        v.setTextViewText(R.id.detail,notice ?: detail)
        v.setTextViewText(R.id.mode,if(near)"Dernier" else "Prochain")
        fun tap(action:String)=PendingIntent.getBroadcast(c,0,Intent(c,MetroWidget::class.java).setAction(action),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // ↻ takes a new position when the departure comes from the GPS (or is not set yet),
        // as the in-app refresh does. A station chosen by hand is kept, unless the user
        // asked the widget to always locate.
        val p=Store.prefs(c)
        val manual=!p.getBoolean("widgetGps",false) && !p.contains("located") && p.getString("from","")!=""
        v.setTextViewText(R.id.step,"↻")
        v.setOnClickPendingIntent(R.id.step,if(manual)tap("getmehome.needaname.fr.REFRESH")
            else PendingIntent.getActivity(c,2,Intent(c,LocateActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS),
                PendingIntent.FLAG_IMMUTABLE))
        v.setOnClickPendingIntent(R.id.mode,tap("getmehome.needaname.fr.MODE"))
        v.setOnClickPendingIntent(R.id.headline,PendingIntent.getActivity(c,0,Intent(c,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE))
        AppWidgetManager.getInstance(c).updateAppWidget(ComponentName(c,MetroWidget::class.java),v)
    }
}
