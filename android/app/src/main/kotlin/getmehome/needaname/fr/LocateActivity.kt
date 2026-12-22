package getmehome.needaname.fr

import android.Manifest.permission.*
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.location.*
import android.os.*
import android.view.WindowManager
import android.widget.RemoteViews

// Started by the widget's ↻ button. Android only grants the "while in use" location to a
// visible activity, so this one opens a 1 px transparent window that lets touches through,
// takes one position, updates the widget and closes. No background location is needed.
class LocateActivity: Activity(), LocationListener {
    private val handler=Handler(Looper.getMainLooper())
    private val timeout=Runnable{done(null,"Position indisponible, départ précédent conservé.")}
    private val gps get()=getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var listening=false
    private var finished=false

    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        window.setLayout(1,1)
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
        if(state!=null){finish();return}
        busy()
        if(granted())start() else requestPermissions(arrayOf(ACCESS_FINE_LOCATION,ACCESS_COARSE_LOCATION),45)
    }
    private fun granted()=checkSelfPermission(ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED||
        checkSelfPermission(ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray){
        super.onRequestPermissionsResult(code,permissions,results)
        if(granted())start() else done(null,"Localisation refusée. Ouvre l’app pour choisir ton départ.")
    }
    // Shows at once that the tap was taken into account.
    private fun busy(){
        val m=AppWidgetManager.getInstance(this)
        val ids=m.getAppWidgetIds(ComponentName(this,MetroWidget::class.java))
        if(ids.isEmpty())return
        val v=RemoteViews(packageName,R.layout.metro)
        v.setTextViewText(R.id.step,"…")
        v.setTextViewText(R.id.headline,"Localisation…")
        m.partiallyUpdateAppWidget(ids,v)
    }
    private fun start(){
        // A recent position from another app answers at once.
        val recent=listOf("fused","network","gps").mapNotNull { p->
            runCatching { gps.getLastKnownLocation(p) }.getOrNull()
        }.filter { fresh(it,60) }.maxByOrNull { it.elapsedRealtimeNanos }
        if(recent!=null){done(recent,null);return}
        for(provider in listOf("fused","network","gps")){
            try {
                if(!gps.isProviderEnabled(provider))continue
                if(provider=="gps" && checkSelfPermission(ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)continue
                gps.requestLocationUpdates(provider,1000L,0f,this,Looper.getMainLooper())
                listening=true
            } catch(_:Exception){}
        }
        if(listening)handler.postDelayed(timeout,15000)
        else done(null,"Localisation désactivée, départ précédent conservé.")
    }
    private fun fresh(l:Location,seconds:Long)=l.hasAccuracy() && l.accuracy<=2500 &&
        SystemClock.elapsedRealtimeNanos()-l.elapsedRealtimeNanos<=seconds*1000000000L
    override fun onLocationChanged(l:Location){ if(fresh(l,90))done(l,null) }
    override fun onProviderEnabled(s:String){}
    override fun onProviderDisabled(s:String){}
    @Deprecated("Compatibility")
    override fun onStatusChanged(s:String,i:Int,b:Bundle?){}
    private fun stop(){
        handler.removeCallbacks(timeout)
        if(listening)runCatching{gps.removeUpdates(this)}
        listening=false
    }
    // The window stays until the widget is drawn, so the process is not dropped meanwhile.
    private fun done(l:Location?,notice:String?){
        if(finished)return
        finished=true
        stop()
        val c=applicationContext
        Store.worker.execute {
            try {
                val m=if(l==null)null else runCatching { Store.report(c,l) }.getOrNull()
                if(m!=null)MetroWidget().render(c,m)
                else MetroWidget().render(c,Store.report(c),notice?:"Aucune station à moins de 5 km, départ précédent conservé.")
            } catch(_:Exception){}
            finally { handler.post { if(!isFinishing)finish() } }
        }
    }
    // Leaving (Home, Back) ends the request: Android would no longer grant the position.
    override fun onStop(){
        super.onStop()
        if(!finished)done(null,"Localisation interrompue, départ précédent conservé.")
    }
    override fun finish(){
        super.finish()
        @Suppress("DEPRECATION") overridePendingTransition(0,0)
    }
}
