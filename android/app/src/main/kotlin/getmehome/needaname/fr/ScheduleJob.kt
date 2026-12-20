package getmehome.needaname.fr

import android.app.job.*
import android.content.*
import android.net.ConnectivityManager
import android.os.Handler
import android.os.Looper
import java.io.*
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

class ScheduleJob : JobService() {
    companion object {
        private const val JOB=13702
        private const val INTERVAL=3600000L

        fun plan(c:Context) {
            val scheduler=c.getSystemService(JobScheduler::class.java)
            val p=Store.prefs(c)
            if(!p.getBoolean("auto",true)){
                scheduler.cancel(JOB)
                return
            }
            if(scheduler.getPendingJob(JOB)==null){
                scheduler.schedule(JobInfo.Builder(JOB,ComponentName(c,ScheduleJob::class.java))
                    .setPeriodic(INTERVAL).setPersisted(true)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).build())
            }
            if(!c.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered &&
                System.currentTimeMillis()-p.getLong("attempt",0)>INTERVAL){
                Store.updater.execute { automatic(c) }
            }
        }

        private fun automatic(c:Context):Boolean {
            val prefs=Store.prefs(c)
            if(!prefs.getBoolean("auto",true))return true
            prefs.edit().putLong("attempt",System.currentTimeMillis()).apply()
            return try{
                download(c)
                Store.worker.execute{
                    runCatching { MetroWidget().render(c,Store.report(c,checking=false,background=true)) }
                }
                true
            } catch(_:Exception){
                prefs.edit().putBoolean("syncIssue",true).apply()
                false
            }
        }
        private fun read(path:String,limit:Long,out:OutputStream){
            val conn=URL(Traffic.BASE+path).openConnection() as HttpsURLConnection
            conn.connectTimeout=8000
            conn.readTimeout=25000
            conn.useCaches=false
            conn.instanceFollowRedirects=false
            conn.setRequestProperty("Accept-Encoding","identity")
            try{
                check(conn.responseCode==200)
                conn.inputStream.use { input->
                    val buf=ByteArray(65536)
                    var size=0L
                    while(true){
                        val count=input.read(buf)
                        if(count<0)break
                        size+=count
                        check(size<=limit)
                        out.write(buf,0,count)
                    }
                }
            }finally{conn.disconnect()}
        }
        fun download(c:Context){
            val info=ByteArrayOutputStream()
            read("v2/feed",4096,info)
            val json=JSONObject(info.toString("UTF-8"))
            val stamp=json.getLong("stamp")
            val length=json.getLong("bytes")
            val now=System.currentTimeMillis()
            val old=Store.network(c)
            check(stamp in old.stamp..(now+300000L) && length in 1024L..32000000L)
            if(stamp>old.stamp){
                val tmp=File(c.filesDir,"network.tmp")
                try{
                    val digest=MessageDigest.getInstance("SHA-256")
                    java.security.DigestOutputStream(tmp.outputStream(),digest).use { read("v2/network.gz",length,it) }
                    val actual=digest.digest().joinToString(""){"%02x".format(it)}
                    check(tmp.length()==length && actual==json.getString("sha256"))
                    val updated=Network(tmp.inputStream(),Network.service(now))
                    check(updated.valid && updated.stamp==stamp)
                    check(tmp.renameTo(File(c.filesDir,"network.gz")))
                    Store.data=updated
                }finally{tmp.delete()}
            }else check(old.valid)
            Store.prefs(c).edit().putBoolean("syncIssue",false).putLong("attempt",now).apply()
        }
    }

    override fun onStartJob(params:JobParameters):Boolean{
        Store.updater.execute {
            automatic(applicationContext)
            Handler(Looper.getMainLooper()).post {jobFinished(params,false)}
        }
        return true
    }
    override fun onStopJob(params:JobParameters)=false
}
