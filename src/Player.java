package cn.chen.radio;
import android.app.*;
import android.content.*;
import android.os.*;
import android.media.*;
import android.media.session.*;
import android.speech.tts.*;
import java.util.*;
import java.io.File;
import org.json.*;

public class Player extends Service {
 final Handler handler=new Handler(Looper.getMainLooper());
 final ArrayList<String> lines=new ArrayList<>();
 TextToSpeech voice;
 MediaPlayer player;
 JSONObject story;
 boolean sample,initializing;
 PowerManager.WakeLock lock;
 AudioFocusRequest focus;
 AudioAttributes attr=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
 MediaSession media;
 Ringtone tone;
 void mediaState(){
  media.setPlaybackState(new PlaybackState.Builder()
   .setActions(PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY|PlaybackState.ACTION_SKIP_TO_NEXT|PlaybackState.ACTION_STOP)
   .setState(paused?PlaybackState.STATE_PAUSED:PlaybackState.STATE_PLAYING,PlaybackState.PLAYBACK_POSITION_UNKNOWN,paused?0f:1f).build());
 }
 void transport(String action){onStartCommand(new Intent().setAction(action),0,0);}
 int pos,seq,session;
 boolean paused,ready;
 public IBinder onBind(Intent i){return null;}
 PendingIntent cmd(String a){return PendingIntent.getService(this,0,new Intent(this,Player.class).setAction(a),PendingIntent.FLAG_IMMUTABLE);}
 void notice(String s){
  mediaState();
  Notification.Builder b=new Notification.Builder(this,"listen").setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
   .setContentTitle("晨听  ·  "+s).setContentText(pos<lines.size()?lines.get(pos):"早上好").setOngoing(true)
   .setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,Main.class),PendingIntent.FLAG_IMMUTABLE))
   .addAction(0,paused?"继续":"暂停",cmd("pause")).addAction(0,"下一条",cmd("next")).addAction(0,"停止",cmd("stop"));
  startForeground(7,b.build());
 }
 public void onCreate(){
  getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("listen","晨间播放",NotificationManager.IMPORTANCE_LOW));
  media=new MediaSession(this,"晨听");
  media.setPlaybackToLocal(attr);
  media.setCallback(new MediaSession.Callback(){
   public void onPlay(){if(paused)transport("pause");}
   public void onPause(){if(!paused)transport("pause");}
   public void onSkipToNext(){transport("next");}
   public void onStop(){stopSelf();}
  });
  lock=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"chen:radio");
  focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attr).setOnAudioFocusChangeListener(v->{if(v==AudioManager.AUDIOFOCUS_LOSS)stopSelf();}).build();
 }
 public int onStartCommand(Intent i,int flags,int id){
  String a=i.getAction();
  if("stop".equals(a)){stopSelf();return START_NOT_STICKY;}
  if("pause".equals(a)||"next".equals(a)){
   if(lines.isEmpty()||tone!=null){stopSelf();return START_NOT_STICKY;}
   seq++;releasePlayer();if(voice!=null)voice.stop();
   if(a.equals("next")){pos++;paused=false;}else paused=!paused;
   if(paused)notice("已暂停");else speak();
   return START_NOT_STICKY;
  }
  clear();pos=0;paused=false;lines.clear();media.setActive(true);notice("准备中");
  lock.acquire(1800000);handler.postDelayed(this::stopSelf,1800000);
  getSystemService(AudioManager.class).requestAudioFocus(focus);
  sample="sample".equals(a);
  if(sample){
   lines.add("豆包主播试听");speak();return START_NOT_STICKY;
  }
  String d=i.getStringExtra("date");if(d==null)d=Alarm.day();
  final String day=d;
  final int sid=session;
  new Thread(()->{
   JSONObject j=Alarm.cached(this,day);
   if(!a.equals("test")&&(j==null||!j.optBoolean("complete")||!j.has("voice"))){Alarm.fetch(this,day);j=Alarm.cached(this,day);}
   final JSONObject news=j;
   handler.post(()->{if(session==sid)begin(news,a.equals("test"),day,sid);});
  }).start();
  return START_NOT_STICKY;
 }
 void begin(JSONObject news,boolean test,String day,int sid){
  story=test?null:news;
  lines.add("早上好！这里是晨听。祝你今天心情愉快。");
  if(test)lines.add("这是一段试听。每天的播报时间是北京时间"+Alarm.time(this)+"。");
  else if(news==null)lines.add("暂时没有收到该期新闻，请稍后检查连接。");
  else try{
   JSONArray items=news.getJSONArray("items");
   lines.add(day+"，"+news.getString("mode")+"，共"+items.length()+"条。");
   String last="";
   for(int n=0;n<items.length();n++){
    JSONObject x=items.getJSONObject(n);
    String k=x.getString("category");
    lines.add((k.equals(last)?"":k+"。")+x.getString("title")+"。"+x.optString("summary"));
    last=k;
   }
  }catch(Exception ignored){lines.add("新闻内容异常，稍后再试。");}
  if(!Alarm.unlocked(this)){fallback();return;}
  speak();
 }
 void initLocal(){
  if(initializing)return;
  initializing=true;
  final int sid=session;
  handler.postDelayed(()->{if(!ready&&session==sid&&initializing)fallback();},9000);
  voice=new TextToSpeech(this,status->handler.post(()->{
   if(session!=sid||tone!=null)return;
   if(status!=TextToSpeech.SUCCESS||voice.setLanguage(Locale.SIMPLIFIED_CHINESE)<0){fallback();return;}
   Voice chosen=null;
   Set<Voice> voices=voice.getVoices();
   if(voices==null){fallback();return;}
   for(Voice v:voices)if(v.getLocale().getLanguage().equals("zh")&&!v.isNetworkConnectionRequired()){
    chosen=v;if(v.getLocale().getCountry().equals("CN"))break;
   }
   if(chosen==null||voice.setVoice(chosen)!=0){fallback();return;}
   voice.setAudioAttributes(attr);
   voice.setOnUtteranceProgressListener(new UtteranceProgressListener(){
    public void onStart(String id){}
    public void onDone(String id){handler.post(()->{if(id.equals(""+seq)){pos++;speak();}});}
    public void onError(String id){handler.post(()->{if(id.equals(""+seq))fallback();});}
   });
   ready=true;initializing=false;local();
  }));
 }
 void releasePlayer(){
  if(player!=null){player.release();player=null;}
 }
 void cloudFailed(int ticket){
  if(ticket!=seq)return;
  releasePlayer();
  if(sample){android.widget.Toast.makeText(this,"音频无法播放，请重新试听",android.widget.Toast.LENGTH_SHORT).show();stopSelf();return;}
  local();
 }
 void speak(){
  if(paused)return;
  if(pos>=lines.size()){stopSelf();return;}
  File f=sample?new File(getCacheDir(),"preview.mp3"):Clips.path(this,story,pos);
  if(f!=null&&f.isFile()){
   final int ticket=++seq;
   try{
    notice((!sample&&story!=null&&"3".equals(story.optString("voice"))?"ZipVoice":"豆包主播")+" · "+(pos+1)+" / "+lines.size());
    player=new MediaPlayer();player.setAudioAttributes(attr);player.setDataSource(f.getAbsolutePath());
    player.setOnPreparedListener(mp->{if(ticket==seq)mp.start();});
    player.setOnCompletionListener(mp->{if(ticket==seq){seq++;releasePlayer();pos++;speak();}});
    player.setOnErrorListener((mp,what,extra)->{handler.post(()->cloudFailed(ticket));return true;});
    player.prepareAsync();
    handler.postDelayed(()->{if(ticket==seq)cloudFailed(ticket);},120000);
   }catch(Exception e){cloudFailed(ticket);}
   return;
  }
  if(sample){stopSelf();return;}
  local();
 }
 void local(){
  if(paused)return;
  if(!ready){initLocal();return;}
  if(pos>=lines.size()){stopSelf();return;}
  notice("本地语音 · "+(pos+1)+" / "+lines.size());
  int ticket=++seq;
  Bundle params=new Bundle();params.putInt(TextToSpeech.Engine.KEY_PARAM_STREAM,AudioManager.STREAM_MUSIC);
  if(voice.speak(lines.get(pos),TextToSpeech.QUEUE_FLUSH,params,""+ticket)<0)fallback();
  handler.postDelayed(()->{if(seq==ticket)fallback();},120000);
 }
 void fallback(){
  initializing=false;ready=false;seq++;if(voice!=null)voice.stop();
  notice("请安装离线中文语音");
  tone=RingtoneManager.getRingtone(this,RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM));
  if(tone!=null){tone.setAudioAttributes(attr);tone.play();}
  handler.postDelayed(this::stopSelf,10000);
 }
 void clear(){
  releasePlayer();story=null;initializing=false;session++;seq++;ready=false;handler.removeCallbacksAndMessages(null);
  if(voice!=null){voice.shutdown();voice=null;}
  if(tone!=null){tone.stop();tone=null;}
  if(lock.isHeld())lock.release();
 }
 public void onDestroy(){clear();media.setActive(false);media.release();getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);super.onDestroy();}
}
