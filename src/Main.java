package cn.chen.radio;
import android.app.*;
import android.media.AudioManager;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.net.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;
import org.json.*;

public class Main extends Activity {
 LinearLayout page,articles;
 UpdatePanel updates;
 VoicePanel voices;

 SharedPreferences p;
 String date=Alarm.day();
 TextView status,issue;
 Button clock,toggle;
 int dp(int n){return (int)(n*getResources().getDisplayMetrics().density);}
 LinearLayout box(LinearLayout parent,boolean row){
  LinearLayout l=new LinearLayout(this);l.setOrientation(row?0:1);
  if(parent!=null)parent.addView(l,new LinearLayout.LayoutParams(-1,-2));return l;
 }
 TextView label(LinearLayout l,String s,int size){
  TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(0xff153939);t.setPadding(dp(5),dp(10),dp(5),dp(6));l.addView(t);return t;
 }
 Button btn(LinearLayout l,String s,Runnable r){
  Button b=new Button(this);b.setText(s);b.setTextSize(15);b.setTextColor(0xff134f48);b.setOnClickListener(v->r.run());
  l.addView(b,new LinearLayout.LayoutParams(l.getOrientation()==0?0:-1,-2,1));return b;
 }
 void msg(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 void open(Intent i){try{startActivity(i);}catch(Exception e){msg("请在系统设置中手动开启");}}
 void play(String a){
  Intent i=new Intent(this,Player.class).setAction(a).putExtra("date",date);
  if(a.equals("stop"))stopService(i);else startService(i);
 }
 void refresh(){
  final String day=date;issue.setText("正在获取 "+day);
  new Thread(()->{boolean ok=Alarm.fetch(this,day);runOnUiThread(()->{
   if(day.equals(date)){show();msg(ok?"已缓存 "+day:"连接失败，请检查配对、网络或该期是否已生成");}
  });}).start();
 }
 void show(){
  articles.removeAllViews();JSONObject j=Alarm.cached(this,date);
  issue.setText(date+"   ·   "+(j==null?"暂无缓存":j.optString("mode")));
  if(j==null)return;
  try{
   JSONArray a=j.getJSONArray("items");String last="";
   StringBuilder summary=new StringBuilder(date+" · "+j.optString("mode"));
   if(j.has("stats")){
    summary.append(" · 含标题共 "+j.getInt("han")+" 个汉字");
    for(String category:new String[]{"AI","金融","科技"}){
     JSONObject counts=j.getJSONObject("stats").getJSONObject(category);
     summary.append("\n"+category+"  正文 "+counts.getInt("body")+"/8 条 · "+counts.getInt("summaryHan")+" 个汉字");
    }
   }else summary.append(" · 旧缓存，请刷新");
   summary.append("\n"+Clips.info(this,j));
   issue.setText(summary.toString());
   for(int n=0;n<a.length();n++){
    JSONObject x=a.getJSONObject(n);String k=x.getString("category");
    if(!last.equals(k))label(articles,k,23).setTextColor(0xffab521e);last=k;
    label(articles,x.getString("title"),18).setTypeface(null,Typeface.BOLD);
    if(!x.optString("summary").isEmpty())label(articles,x.optString("summary"),16);
    JSONArray links=x.getJSONArray("links");
    for(int m=0;m<links.length();m++){
     JSONObject link=links.getJSONObject(m);Uri uri=Uri.parse(link.getString("url"));
     if("https".equals(uri.getScheme())||"http".equals(uri.getScheme())){
      TextView t=label(articles,"↗  "+link.getString("name"),14);
      t.setTextColor(0xff13706b);t.setOnClickListener(v->open(new Intent(Intent.ACTION_VIEW,uri)));
     }
    }
   }
  }catch(Exception e){msg("内容异常，请刷新");}
 }
 void update(){
  Alarm.schedule(this);
  boolean on=Alarm.clockPrefs(this).getBoolean("on",false);
  toggle.setText(on?"关闭每日播报":"开启每日播报");
  clock.setText(Alarm.time(this));status.setText(!Alarm.exact(this)?"请授权闹钟和提醒":on?"每日播报已开启 · 提前 15 分钟缓存":"每日播报已关闭");
 }
 AudioManager audio;
 SeekBar volume;
 TextView level;
 boolean sliding;
 final Runnable syncVolume=new Runnable(){
  public void run(){
   if(!sliding){
    int stream=AudioManager.STREAM_MUSIC;
    int max=audio.getStreamMaxVolume(stream),now=audio.getStreamVolume(stream);
    volume.setMax(max);
    if(Build.VERSION.SDK_INT>=28)volume.setMin(audio.getStreamMinVolume(stream));
    volume.setEnabled(!audio.isVolumeFixed());
    volume.setProgress(now);
    level.setText("媒体音量   "+now+" / "+max+(audio.isVolumeFixed()?"  ·  固定":""));
   }
   volume.postDelayed(this,200);
  }
 };
 void volumeControls(){
  setVolumeControlStream(AudioManager.STREAM_MUSIC);
  audio=getSystemService(AudioManager.class);
  level=findViewById(R.id.level);
  volume=findViewById(R.id.volume);
  // Preserve our own contrasting track and knob even on OEM themes.
  volume.setProgressTintList(null);
  volume.setProgressBackgroundTintList(null);
  volume.setThumbTintList(null);
  findViewById(R.id.play).setOnClickListener(v->play("play"));
  findViewById(R.id.pause).setOnClickListener(v->play("pause"));
  findViewById(R.id.next).setOnClickListener(v->play("next"));
  findViewById(R.id.stop).setOnClickListener(v->play("stop"));
  volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onStartTrackingTouch(SeekBar s){sliding=true;}
   public void onStopTrackingTouch(SeekBar s){sliding=false;}
   public void onProgressChanged(SeekBar s,int n,boolean user){
    if(!user)return;
    try{audio.setStreamVolume(AudioManager.STREAM_MUSIC,n,0);}
    catch(SecurityException e){msg("系统限制调音，请检查勿扰模式");}
    level.setText("媒体音量   "+audio.getStreamVolume(AudioManager.STREAM_MUSIC)+" / "+s.getMax());
   }
  });
 }
 public void onResume(){super.onResume();update();show();syncVolume.run();updates.resume();}
 EditText secret;
 TextView keyStatus;
 Button checkKey,setKey;
 void erase(){
  if(secret!=null)secret.getText().clear();
  if(voices!=null)voices.key.getText().clear();
 }
 public void onPause(){volume.removeCallbacks(syncVolume);sliding=false;updates.active=false;erase();super.onPause();}
 public void onSaveInstanceState(Bundle state){erase();super.onSaveInstanceState(state);}
 void keySettings(LinearLayout box){
  label(box,"DeepSeek · 仅本人管理设备",18);
  keyStatus=label(box,"先查询状态。只读设备需在服务器单独授权。验证成功后会启动新闻复核，可能产生 API 费用。",14);
  secret=(EditText)getLayoutInflater().inflate(getResources().getIdentifier("key_input","layout",getPackageName()),box,false);
  secret.setSingleLine();
  secret.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
  secret.setTransformationMethod(new android.text.method.PasswordTransformationMethod(){
   public void onTextChanged(CharSequence s,int start,int before,int count){}
  });
  secret.setSaveEnabled(false);secret.setSaveFromParentEnabled(false);secret.setFreezesText(false);
  secret.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
  if(Build.VERSION.SDK_INT>=29)secret.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
  secret.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
  secret.setHint("API 密钥 · 仅发送到配对的服务器");
  box.addView(secret);
  LinearLayout actions=box(box,true);
  checkKey=btn(actions,"查询状态",()->change(false));
  setKey=btn(actions,"验证并保存",()->change(true));
 }
 static String describe(String code){
  switch(code){
   case "PRESENT":return "服务器已配置密钥。余额与调用额度未检查。";
   case "EMPTY":return "服务器尚未配置密钥。";
   case "SAVED":return "已验证并保存。后台将在空闲时重新生成，稍后刷新。";
   case "UNCHANGED":return "密钥验证成功，与现有配置相同。";
   case "DENIED":return "当前设备只读。请在可信终端运行 python3 -I pair.py --owner。";
   case "INVALID":return "认证失败，请检查密钥及权限。旧配置未变。";
   case "FORMAT":return "密钥格式有误，请检查空格、换行和长度。";
   case "BUSY":return "操作繁忙或请求过多，请稍后重试。";
   case "UPSTREAM":return "暂时无法完成在线验证，旧配置未变。";
   case "MODEL":return "账户未列出所需模型，旧配置未变。";
   case "STORAGE":return "服务器无法保存，检查磁盘和文件权限。";
   default:return "无法确认结果。请检查网络和配对，稍后查询状态。";
  }
 }
 void change(boolean submit){
  String config=p.getString("ssh","");
  if(config.isEmpty()){erase();keyStatus.setText("请先完成 SSH 配对。");return;}
  byte[] value;
  if(submit){
   android.text.Editable input=secret.getText();
   if(input.length()<16||input.length()>256){erase();keyStatus.setText(describe("FORMAT"));return;}
   value=new byte[input.length()];
   for(int i=0;i<value.length;i++){
    char c=input.charAt(i);
    if(c>127||c<=32){Arrays.fill(value,(byte)0);erase();keyStatus.setText(describe("FORMAT"));return;}
    value[i]=(byte)c;
   }
  }else value=null;
  erase();secret.setEnabled(false);checkKey.setEnabled(false);setKey.setEnabled(false);
  keyStatus.setText(submit?"正在验证…":"正在查询…");
  new Thread(()->{
   String result;
   try{result=describe(Device.identity().control(config,22,value));}
   catch(Exception|LinkageError e){result=describe("");}
   finally{if(value!=null)Arrays.fill(value,(byte)0);}
   final String message=result;
   runOnUiThread(()->{
    if(isDestroyed())return;
    secret.setEnabled(true);checkKey.setEnabled(true);setKey.setEnabled(true);
    keyStatus.setText(config.equals(p.getString("ssh",""))?message:"配对已变更，请重新查询。");
   });
  }).start();
 }
 public void onCreate(Bundle saved){
  super.onCreate(saved);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);p=Alarm.prefs(this);
  setContentView(R.layout.home);
  page=findViewById(R.id.page);
  volumeControls();
  String version="";
  try{version=Updates.installed(this).versionName;}catch(Exception ignored){}
  label(page,"晨听 "+version+"    /    北京时间",19).setTypeface(null,Typeface.BOLD);
  clock=btn(page,"",()->{
   LocalTime t=LocalTime.parse(Alarm.time(this));
   new TimePickerDialog(this,(v,h,m)->{Alarm.clockPrefs(this).edit().putString("time",LocalTime.of(h,m).toString()).apply();update();},t.getHour(),t.getMinute(),true).show();
  });clock.setTextSize(44);
  status=label(page,"",15);
  LinearLayout row=box(page,true);
  toggle=btn(row,"",()->{
   boolean on=!Alarm.clockPrefs(this).getBoolean("on",false);Alarm.clockPrefs(this).edit().putBoolean("on",on).apply();
   if(on&&!Alarm.exact(this))open(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));
   if(on)new Thread(()->Alarm.fetch(this,Alarm.day())).start();update();
  });
  btn(row,"试听问早",()->play("test"));
  updates=new UpdatePanel(this);
  LinearLayout settings=box(null,false);
  btn(page,"连接与小米设置",()->{erase();settings.setVisibility(settings.getVisibility()==0?8:0);});page.addView(settings);
  label(settings,"允许通知、闹钟和提醒。小米请开启后台自启动、省电策略选无限制，锁定后台任务。安装离线中文语音，检查闹钟音量和勿扰模式。重启后先解锁一次。",15);
  row=box(settings,true);
  btn(row,"通知",()->{if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0)requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},1);else open(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));});
  btn(row,"应用设置",()->open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))));
  btn(row,"语音",()->open(new Intent("com.android.settings.TTS_SETTINGS")));
  btn(settings,"闹钟和提醒权限",()->{
   if(Build.VERSION.SDK_INT>=31)open(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));
   else msg("当前系统无需额外授权");
  });
  label(settings,"一次配对 · 按需连接",18);
  TextView tag=label(settings,"复制公钥后，在可信 SSH 终端运行 python3 -I pair.py，核对设备编号。请勿输入密码或 API 密钥。",14);
  btn(settings,"复制本机公钥",()->new Thread(()->{
   try{
    Link link=Device.identity();String id=link.tag(),code=link.code();
    runOnUiThread(()->{
     getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("晨听公钥",code));
     tag.setText("公钥已复制，请核对设备编号\n"+id);
    });
   }catch(Exception|LinkageError e){runOnUiThread(()->msg("无法使用系统密钥库，请先解锁手机"));}
  }).start());
  EditText pairing=new EditText(this);pairing.setHint("粘贴配对结果（主机和公钥）");pairing.setSingleLine();
  pairing.setText(p.getString("ssh",""));settings.addView(pairing);
  btn(settings,"保存配对并获取",()->{
   String value=pairing.getText().toString().trim();
   try{Link.parse(value);}catch(IllegalArgumentException e){msg("请粘贴脚本输出的完整一行");return;}
   p.edit().putString("ssh",value).remove("token").remove("base").apply();refresh();updates.check(false);
  });
  keySettings(settings);
  voices=new VoicePanel(this,settings);
  if(p.contains("ssh"))settings.setVisibility(8);
  label(page,"往期阅读",22);row=box(page,true);
  btn(row,"前一天",()->{date=LocalDate.parse(date).minusDays(1).toString();show();});
  btn(row,"最新",()->{date=Alarm.day();show();});
  btn(row,"后一天",()->{if(date.compareTo(Alarm.day())<0)date=LocalDate.parse(date).plusDays(1).toString();show();});
  btn(row,"刷新",this::refresh);
  issue=label(page,"",16);articles=box(page,false);
  JSONObject cached=Alarm.cached(this,date);
  if(p.contains("ssh")&&(cached==null||!cached.optBoolean("complete")||!cached.has("voice")))refresh();
 }
}
