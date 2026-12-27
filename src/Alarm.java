package cn.chen.radio;
import android.app.*;
import android.content.*;
import android.os.*;
import java.time.*;
import java.io.*;
import java.net.*;
import org.json.*;

public class Alarm extends BroadcastReceiver {
 static final ZoneId BJ=ZoneId.of("Asia/Shanghai");
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("radio",0);}
 static SharedPreferences clockPrefs(Context c){return c.createDeviceProtectedStorageContext().getSharedPreferences("alarm",0);}
 static boolean unlocked(Context c){return c.getSystemService(UserManager.class).isUserUnlocked();}
 static String day(){return LocalDate.now(BJ).minusDays(1).toString();}
 static String time(Context c){return clockPrefs(c).getString("time","07:05");}
 static PendingIntent event(Context c,String name){
  return PendingIntent.getBroadcast(c,0,new Intent(c,Alarm.class).setAction(name),PendingIntent.FLAG_IMMUTABLE);
 }
 static boolean exact(Context c){return Build.VERSION.SDK_INT<31||c.getSystemService(AlarmManager.class).canScheduleExactAlarms();}
 static void schedule(Context c){
  AlarmManager a=c.getSystemService(AlarmManager.class);
  PendingIntent play=event(c,"play"),prep=event(c,"prep");
  a.cancel(play); a.cancel(prep);
  if(!clockPrefs(c).getBoolean("on",false)||!exact(c))return;
  ZonedDateTime now=ZonedDateTime.now(BJ), next=now.with(LocalTime.parse(time(c)));
  if(!next.isAfter(now))next=next.plusDays(1);
  long at=next.toInstant().toEpochMilli();
  PendingIntent show=PendingIntent.getActivity(c,0,new Intent(c,Main.class),PendingIntent.FLAG_IMMUTABLE);
  try{
   a.setAlarmClock(new AlarmManager.AlarmClockInfo(at,show),play);
   long pre=at-900000;
   if(pre>System.currentTimeMillis())a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,pre,prep);
   else if(cached(c,day())==null)new Thread(()->fetch(c,day())).start();
  }catch(SecurityException ignored){}
 }
 static JSONObject cached(Context c,String d){
  if(!unlocked(c))return null;
  try{return new JSONObject(prefs(c).getString(d,""));}catch(Exception e){return null;}
 }
 static boolean fetch(Context c,String d){
  java.util.concurrent.FutureTask<Boolean> job=new java.util.concurrent.FutureTask<>(()->download(c,d));
  new Thread(job).start();
  try{return job.get(7,java.util.concurrent.TimeUnit.SECONDS);}
  catch(Exception e){job.cancel(true);return false;}
 }
 static boolean download(Context c,String d){return download(c,d,true);}
 static boolean download(Context c,String d,boolean scheduleClips){
  if(!unlocked(c))return false;
  SharedPreferences p=prefs(c);
  String config=p.getString("ssh","");
  try{
    String s=config.isEmpty()?legacy(p,d):Device.identity().read(config,22,d);
    JSONObject j=new JSONObject(s);
    if(Thread.currentThread().isInterrupted()||!config.equals(p.getString("ssh",""))||!d.equals(j.getString("date"))||j.getJSONArray("items").length()==0)return false;
    SharedPreferences.Editor ed=p.edit();
    for(String k:p.getAll().keySet())if(k.matches("20..-..-..")&&k.compareTo(LocalDate.now(BJ).minusDays(31).toString())<0)ed.remove(k);
    JSONObject prior=cached(c,d);
    if(prior!=null&&prior.optBoolean("complete")&&!j.optBoolean("complete"))return false;
    boolean saved=ed.putString(d,s).commit();
    if(saved&&scheduleClips&&day().equals(d)&&j.optString("voice").matches("[123]"))Clips.queue(c);
    return saved;
  }catch(Exception|LinkageError e){return false;}
 }
 static String legacy(SharedPreferences p,String d)throws Exception{
  String base=p.getString("base",""),token=p.getString("token","");
  if(token.isEmpty()||!(base.startsWith("https://")||base.equals("http://127.0.0.1:18705")))throw new IOException();
  HttpURLConnection h=(HttpURLConnection)new URL(base+"/"+d).openConnection();
  try{
   h.setInstanceFollowRedirects(false);h.setConnectTimeout(3000);h.setReadTimeout(3500);
   h.setRequestProperty("Authorization","Bearer "+token);
   try(InputStream in=h.getInputStream()){
    ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;
    while((n=in.read(buf))!=-1){b.write(buf,0,n);if(b.size()>400000)throw new IOException();}
    return b.toString("UTF-8");
   }
  }finally{h.disconnect();}
 }
 public void onReceive(Context c,Intent i){
  String action=i.getAction();
  if("prep".equals(action)){
   PendingResult pending=goAsync();
   new Thread(()->{try{fetch(c,day());}finally{pending.finish();}}).start();return;
  }
  schedule(c);
  if(Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)||Intent.ACTION_BOOT_COMPLETED.equals(action))Updates.schedule(c);
  if("play".equals(action)&&clockPrefs(c).getBoolean("on",false))c.startForegroundService(new Intent(c,Player.class).setAction("play"));
 }
}
