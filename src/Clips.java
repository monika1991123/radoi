package cn.chen.radio;
import android.app.job.*;
import android.content.*;
import java.io.*;
import org.json.*;

public class Clips extends JobService {
 static final int JOB=1501;
 volatile boolean stopped;
 static File path(Context c,JSONObject news,int i){
  if(news==null)return null;
  String id=news.optString("revision"),v=news.optString("voice");
  if(!id.matches("[0-9a-f]{20}")||!v.matches("[123]"))return null;
  return new File(c.getCacheDir(),"clip-"+id+"-"+v+"-"+i+".mp3");
 }
 static String info(Context c,JSONObject j){
  if(path(c,j,0)==null)return "本地语音";
  int total=j.optJSONArray("items").length()+2,n=0;
  for(int i=0;i<total;i++)if(path(c,j,i).isFile())n++;
  return ("3".equals(j.optString("voice"))?"ZipVoice":"豆包"+("1".equals(j.optString("voice"))?"女声":"男声"))+" · 已缓存 "+n+"/"+total+" 段"+(n<total?"，缺段用本地语音":"");
 }
 static void queue(Context c){
  JobScheduler js=c.getSystemService(JobScheduler.class);
  if(js.getPendingJob(JOB)==null)js.schedule(new JobInfo.Builder(JOB,new ComponentName(c,Clips.class))
    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setBackoffCriteria(30000,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build());
 }
 static void write(File file,byte[] data)throws IOException{
  File temp=File.createTempFile("clip-",".part",file.getParentFile());
  try{
   try(FileOutputStream out=new FileOutputStream(temp)){out.write(data);}
   if(!temp.renameTo(file))throw new IOException();
  }finally{temp.delete();}
 }
 public boolean onStartJob(JobParameters params){
  stopped=false;
  new Thread(()->{
   try{
    for(int attempt=0;attempt<7&&!stopped;attempt++){
     if(attempt>0)Thread.sleep(30000);
     if(stopped)break;
     try{if(sync())break;}catch(Exception|LinkageError e){}
    }
   }catch(InterruptedException e){Thread.currentThread().interrupt();}
   finally{if(!stopped)jobFinished(params,false);}
  }).start();
  return true;
 }
 boolean sync()throws Exception{
  String day=Alarm.day();
  if(!Alarm.download(this,day,false))return false;
  JSONObject j=Alarm.cached(this,day);
  if(path(this,j,0)==null)return true;
  String host=Alarm.prefs(this).getString("ssh","");
  Link link=Device.identity();
  JSONArray ready=j.optJSONArray("segments");
  int total=j.getJSONArray("items").length()+2;
  if(ready==null)return false;
  for(int n=0;n<ready.length()&&!stopped;n++){
   int i=ready.getInt(n);
   File target=path(this,j,i);
   if(target.isFile())continue;
   byte[] data=link.audio(host,22,j.getString("revision"),j.getString("voice"),i);
   write(target,data);
  }
  File[] files=getCacheDir().listFiles();
  if(files!=null)for(File f:files)if(f.getName().startsWith("clip-")&&System.currentTimeMillis()-f.lastModified()>259200000L)f.delete();
  return ready.length()==total;
 }
 public boolean onStopJob(JobParameters params){stopped=true;return true;}
}
