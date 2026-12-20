package getmehome.needaname.fr

import android.app.*
import android.content.*
import android.os.Build

class Reminder:BroadcastReceiver() {
    companion object {
        const val CHANNEL="departures"
        private const val FIRE="getmehome.needaname.fr.DEPART"
        private const val CHECK="getmehome.needaname.fr.CHECK"
        private const val AHEAD=20*60000L
        fun notifications(c:Context):Boolean{
            val mgr=c.getSystemService(NotificationManager::class.java)
            if(Build.VERSION.SDK_INT>=26){
                mgr.createNotificationChannel(NotificationChannel(CHANNEL,"Dernier métro",NotificationManager.IMPORTANCE_HIGH))
                if(mgr.getNotificationChannel(CHANNEL).importance==NotificationManager.IMPORTANCE_NONE)return false
            }
            return mgr.areNotificationsEnabled()
        }
        fun exact(c:Context)=Build.VERSION.SDK_INT<31||c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        private fun intent(c:Context,action:String,at:Long)=PendingIntent.getBroadcast(c,0,
            Intent(c,Reminder::class.java).setAction(action).putExtra("at",at),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        private fun cancel(c:Context){
            val a=c.getSystemService(AlarmManager::class.java)
            for(action in listOf(FIRE,CHECK))a.cancel(intent(c,action,0))
            Store.prefs(c).edit().remove("alarmDay").remove("scheduled").remove("warned").remove("incidents").apply()
        }
        fun show(c:Context,id:Int,title:String,body:String){
            if(!notifications(c))return
            val open=PendingIntent.getActivity(c,1,Intent(c,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
            @Suppress("DEPRECATION")
            val b=if(Build.VERSION.SDK_INT>=26)Notification.Builder(c,CHANNEL) else Notification.Builder(c)
            c.getSystemService(NotificationManager::class.java).notify(id,b.setContentTitle(title).setContentText(body)
                .setStyle(Notification.BigTextStyle().bigText(body)).setSmallIcon(R.drawable.ic_alarm)
                .setContentIntent(open).setVisibility(Notification.VISIBILITY_PRIVATE)
                .setCategory(Notification.CATEGORY_REMINDER).setAutoCancel(true).build())
        }
        private fun arm(c:Context,at:Long){
            val a=c.getSystemService(AlarmManager::class.java)
            a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,intent(c,FIRE,at))
            a.cancel(intent(c,CHECK,at))
            if(at-AHEAD>System.currentTimeMillis()&&Store.prefs(c).getBoolean("online",false))
                a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at-AHEAD,intent(c,CHECK,at))
        }
        @Synchronized fun sync(c:Context,m:MutableMap<String,Any>,enable:Boolean?=null,force:Boolean=false){
            val p=Store.prefs(c)
            val day=m["day"] as String
            val at=m["alarmAt"] as? Long
            val wanted=enable?:(p.getString("alarmDay",null)==day)
            val allowed=notifications(c)&&exact(c)
            m["alarmAllowed"]=allowed
            m["enabled"]=false
            val previous=p.getLong("scheduled",0)
            if(!wanted||!allowed||at==null){
                if(previous!=0L){
                    cancel(c)
                    if(wanted&&enable==null)m["alarmError"]="Alerte annulée. Vérifie le trajet et les autorisations."
                }
                return
            }
            val first=(m["legs"] as List<*>).first() as Map<*,*>
            val info="${m["station"]} · ${first["line"]} à ${first["dep"]} vers ${m["home"]}. Marche ${m["walk"]} min, marge ${m["margin"]} min. Vérifie le trafic."
            val now=System.currentTimeMillis()
            if(at<=now){
                cancel(c)
                if(m["missed"]!=true)show(c,101,"Dernier métro · Pars maintenant",info)
                m["alarmError"]="L’heure de rappel est déjà passée."
                return
            }
            try{
                if(previous!=at||force||enable==true)arm(c,at)
                p.edit().putString("alarmDay",day).putString("info",info).putLong("scheduled",at).apply()
                m["enabled"]=true
            }catch(_:SecurityException){
                cancel(c);m["alarmError"]="Accès aux alarmes exactes refusé."
            }
        }
        fun warn(c:Context,m:Map<String,Any>){
            val p=Store.prefs(c)
            val risk=m["risk"] as? String?:return
            if(risk.isEmpty()||!p.contains("scheduled")||risk==p.getString("warned",null))return
            show(c,102,risk,"Prends un départ plus tôt si possible et vérifie ton trajet. Le rappel initial reste programmé.")
            p.edit().putString("warned",risk).apply()
        }
        // Official disruption on the last way home: once per destination, incident and impact level.
        fun incident(c:Context,m:Map<String,Any>){
            val p=Store.prefs(c)
            if(!p.contains("scheduled")||m["trafficStatus"]!="ok")return
            val list=(m["disruptions"] as? List<*>)?.filterIsInstance<Map<*,*>>()
                ?.filter{it["level"]=="blocked"||it["level"]=="warning"}.orEmpty()
            if(list.isEmpty())return
            val seen=p.getStringSet("incidents",emptySet())!!
            val keys=list.map{"${m["homeId"]}|${it["id"]}|${it["level"]}"}
            val fresh=list.filterIndexed{i,_->keys[i] !in seen}
            if(fresh.isEmpty())return
            val top=fresh.first()
            val blocked=top["level"]=="blocked"
            val what=(top["summary"] as? String).takeUnless{it.isNullOrEmpty()}?:top["title"]
            val alt=(m["alternative"] as? Map<*,*>)?.let { a->
                val legs=(a["legs"] as List<*>).filterIsInstance<Map<*,*>>()
                "Autre trajet : "+legs.joinToString(" › "){it["line"].toString()}+", départ ${legs.first()["dep"]}, à pied avant ${a["leave"]}."
            }?:(m["detour"] as? String)?:""
            val until=(top["until"] as? String)?.let{" Fin annoncée : $it."}?:""
            show(c,104,(if(blocked)"Dernier retour compromis · " else "Perturbation · ")+top["lines"],
                "$what.$until $alt Source IDFM, mise à jour ${top["updated"]}. Le rappel initial reste programmé.".replace("..","."))
            p.edit().putStringSet("incidents",seen+keys).apply()
        }
    }
    override fun onReceive(c:Context,i:Intent){
        val p=Store.prefs(c)
        val at=p.getLong("scheduled",0)
        if(at==0L)return
        if(i.action==FIRE||i.action==CHECK){
            if(i.getLongExtra("at",0)!=at)return
        }
        if(i.action==FIRE||at<=System.currentTimeMillis()){
            if(System.currentTimeMillis()-at<3600000)
                show(c,101,"Dernier métro · C’est l’heure de partir",p.getString("info","Vérifie ton trajet.")!!)
            cancel(c)
        }else if(i.action==CHECK){
            val pending=goAsync()
            Store.checker.execute{
                try{
                    val m=Store.report(c,checking=true)
                    if(p.getLong("scheduled",0)==at){
                        warn(c,m)
                        incident(c,m)
                        if((m["risk"] as? String).isNullOrEmpty()&&(m["matched"]?:0)!=(m["legs"] as List<*>).size)
                            show(c,103,"Dernier métro · Trajet à vérifier","Direct incomplet. Vérifie les correspondances ou pars en avance. Rappel prévu à "+Network.date(at,"HH:mm")+".")
                    }
                }finally{pending.finish()}
            }
        }else if(exact(c)&&notifications(c))runCatching{arm(c,at)}
    }
}
