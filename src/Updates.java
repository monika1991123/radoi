package cn.chen.radio;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import java.io.*;
import java.security.MessageDigest;

public class Updates extends JobService {
 static final int JOB=1305;
 static void schedule(Context c){
  if(!Alarm.unlocked(c)||Alarm.prefs(c).getString("ssh","").isEmpty())return;
  JobScheduler js=c.getSystemService(JobScheduler.class);
  if(js.getPendingJob(JOB)==null)js.schedule(new JobInfo.Builder(JOB,new ComponentName(c,Updates.class))
    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(6*3600000L).setPersisted(true).build());
 }
 public boolean onStartJob(JobParameters job){
  new Thread(()->{
   boolean retry=false;
   try{check(this);}catch(Exception|LinkageError e){retry=true;}
   jobFinished(job,retry);
  }).start();
  return true;
 }
 public boolean onStopJob(JobParameters job){return true;}
 static long code(PackageInfo info){return Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode;}
 static PackageInfo installed(Context c)throws Exception{
  return c.getPackageManager().getPackageInfo(c.getPackageName(),0);
 }
 static synchronized Release check(Context c)throws Exception{
  SharedPreferences p=Alarm.prefs(c);
  String config=p.getString("ssh","");
  if(config.isEmpty())throw new IOException();
  Release r=new Release(Device.identity().release(config,22));
  if(!config.equals(p.getString("ssh","")))throw new IOException();
  NotificationManager nm=c.getSystemService(NotificationManager.class);
  if(r.code<=code(installed(c))){nm.cancel(JOB);return null;}
  nm.createNotificationChannel(new NotificationChannel("releases","版本更新",NotificationManager.IMPORTANCE_DEFAULT));
  if(nm.areNotificationsEnabled()&&nm.getNotificationChannel("releases").getImportance()!=0&&p.getInt("notified",0)<r.code){
   Intent open=new Intent(c,Main.class).setAction("cn.chen.radio.UPDATE").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
   PendingIntent pi=PendingIntent.getActivity(c,JOB,open,PendingIntent.FLAG_IMMUTABLE);
   try{
    nm.notify(JOB,new Notification.Builder(c,"releases").setSmallIcon(android.R.drawable.stat_sys_download_done)
     .setContentTitle("晨听 "+r.name+" 可更新").setContentText("点击打开晨听，选择下载更新").setContentIntent(pi).setAutoCancel(true).build());
    p.edit().putInt("notified",r.code).apply();
   }catch(SecurityException ignored){}
  }
  return r;
 }
 static void validate(Context c,Release r,File apk)throws Exception{
  r.verify(apk);
  PackageInfo info=c.getPackageManager().getPackageArchiveInfo(apk.getPath(),
    Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES);
  if(info==null)throw new IOException();
  Signature[] signers=Build.VERSION.SDK_INT>=28?info.signingInfo.getApkContentsSigners():info.signatures;
  if(signers==null||signers.length!=1)throw new IOException();
  String fingerprint=Release.hex(MessageDigest.getInstance("SHA-256").digest(signers[0].toByteArray()));
  r.check(code(installed(c)),info.packageName,code(info),info.versionName,fingerprint);
 }
 static synchronized void prepare(Context c,Release r)throws Exception{
  String config=Alarm.prefs(c).getString("ssh","");
  if(config.isEmpty()||r.code<=code(installed(c)))throw new IOException();
  File dir=new File(c.getCacheDir(),"install");
  if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException();
  File apk=new File(dir,r.hash+".apk");
  if(apk.exists()){
   try{validate(c,r,apk);return;}catch(Exception e){apk.delete();}
  }
  File tmp=File.createTempFile("fetch-",".apk",dir);
  try{
   Device.identity().download(config,22,r,tmp);
   validate(c,r,tmp);
   if(!config.equals(Alarm.prefs(c).getString("ssh",""))||!tmp.renameTo(apk))throw new IOException();
   File[] old=dir.listFiles();
   if(old!=null)for(File f:old)if(!f.equals(apk))f.delete();
  }finally{tmp.delete();}
 }
}
