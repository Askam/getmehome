package fr.retours.dernier_metro

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.widget.RemoteViews
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import org.json.JSONArray

class MainActivity : FlutterActivity() {
    override fun configureFlutterEngine(engine: FlutterEngine) {
        super.configureFlutterEngine(engine)
        MethodChannel(engine.dartExecutor.binaryMessenger,"fr.retours/demo").setMethodCallHandler { call,result ->
            if (call.method=="save") {
                getSharedPreferences("demo",0).edit().putString("frames",call.arguments as String).putInt("cursor",0).apply()
                MetroWidget().render(this)
                result.success(null)
            } else result.notImplemented()
        }
    }
}

class MetroWidget : AppWidgetProvider() {
    override fun onUpdate(c:Context, manager:AppWidgetManager, ids:IntArray) = render(c)
    override fun onReceive(c:Context, i:Intent) {
        if(i.action=="fr.retours.STEP" || i.action=="fr.retours.MODE"){
            val pref=c.getSharedPreferences("demo",0)
            if(i.action=="fr.retours.STEP") pref.edit().putInt("cursor",pref.getInt("cursor",0)+1).apply()
            else pref.edit().putBoolean("near",!pref.getBoolean("near",false)).apply()
            render(c)
        } else super.onReceive(c,i)
    }
    fun render(c:Context) {
        val pref=c.getSharedPreferences("demo",0)
        val frames=JSONArray(pref.getString("frames","[]") ?: "[]")
        val views=RemoteViews(c.packageName,R.layout.metro)
        val near=pref.getBoolean("near",false)
        if(frames.length()>0){
            val row=frames.getJSONObject(pref.getInt("cursor",0)%frames.length())
            fun s(key:String)=row.getString(key)
            views.setTextViewText(R.id.header,"DÉMO  "+s("time")+"   ·   "+s(if(near)"station" else "home"))
            views.setTextViewText(R.id.headline,s(if(near)"next" else "title"))
            views.setTextViewText(R.id.detail,s(if(near)"last" else "route"))
            views.setTextViewText(R.id.mode,if(near)"Retour" else "À proximité")
        }
        fun tap(action:String)=PendingIntent.getBroadcast(c,0,Intent(c,MetroWidget::class.java).setAction(action),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        views.setOnClickPendingIntent(R.id.step,tap("fr.retours.STEP"))
        views.setOnClickPendingIntent(R.id.mode,tap("fr.retours.MODE"))
        views.setOnClickPendingIntent(R.id.headline,PendingIntent.getActivity(c,0,Intent(c,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE))
        AppWidgetManager.getInstance(c).updateAppWidget(ComponentName(c,MetroWidget::class.java),views)
    }
}
