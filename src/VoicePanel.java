package cn.chen.radio;
import android.widget.*;
import android.content.*;
import java.io.*;
import java.util.Arrays;

final class VoicePanel {
 final Main a;
 final EditText key;
 final TextView status;
 boolean busy;
 VoicePanel(Main main,LinearLayout box){
  a=main;
  a.label(box,"主播 · 本人管理设备",18);
  a.btn(box,"启用 ZipVoice（默认，离线预生成）",()->request("voice-use 3"));
  status=a.label(box,"使用火山引擎豆包语音合成 2.0 的 API Key。验证和试听各会合成一小段语音。启用后每日发稿将自动合成，可能产生费用。",14);
  key=(EditText)a.getLayoutInflater().inflate(R.layout.key_input,box,false);
  key.setHint("豆包语音 API Key（与 DeepSeek 分开）");
  key.setSingleLine();key.setSaveFromParentEnabled(false);
  key.setTransformationMethod(new android.text.method.PasswordTransformationMethod(){
   public void onTextChanged(CharSequence s,int start,int before,int count){}
  });
  key.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
  if(android.os.Build.VERSION.SDK_INT>=29)key.setImportantForContentCapture(android.view.View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
  box.addView(key);
  LinearLayout row=a.box(box,true);
  a.btn(row,"查询主播",()->request("voice-status"));
  a.btn(row,"验证并保存",()->request("voice-set"));
  for(int i=1;i<=2;i++){
   final int index=i;
   row=a.box(box,true);
   a.btn(row,i==1?"试听温柔女声":"试听磁性男声",()->request("voice-try "+index));
   a.btn(row,i==1?"启用女声":"启用男声",()->request("voice-use "+index));
  }
  a.btn(box,"仅用手机本地语音",()->request("voice-use 0"));
 }
 void request(String cmd){
  if(busy)return;
  String host=a.p.getString("ssh","");
  if(host.isEmpty()){a.erase();status.setText("请先完成配对");return;}
  byte[] bytes;
  if(cmd.equals("voice-set")){
   android.text.Editable value=key.getText();
   if(value.length()<16||value.length()>256){a.erase();status.setText(Main.describe("FORMAT"));return;}
   bytes=new byte[value.length()];
   for(int n=0;n<bytes.length;n++){
    char c=value.charAt(n);
    if(c<=32||c>126){a.erase();Arrays.fill(bytes,(byte)0);status.setText(Main.describe("FORMAT"));return;}
    bytes[n]=(byte)c;
   }
  }else bytes=null;
  a.erase();busy=true;status.setText("正在连接私有服务器…");
  new Thread(()->{
   String result;
   try{
    result=Device.identity().voice(host,22,cmd,bytes);
    if(cmd.startsWith("voice-try")&&result.length()>500){
     Clips.write(new File(a.getCacheDir(),"preview.mp3"),Link.mp3(result));result="PREVIEW";
    }
   }catch(Exception|LinkageError e){result="ERROR";}
   finally{if(bytes!=null)Arrays.fill(bytes,(byte)0);}
   final String answer=result;
   a.runOnUiThread(()->{
    busy=false;
    if(a.isDestroyed()||!host.equals(a.p.getString("ssh","")))return;
    switch(answer){
     case "SAVED":case "UNCHANGED":status.setText("豆包语音密钥验证通过，请试听并启用音色。");break;
     case "EMPTY":status.setText("尚未配置豆包语音密钥。");break;
     case "PREVIEW":status.setText("豆包合成试听");if(a.hasWindowFocus())a.play("sample");break;
     case "VOICE3":case "VOICE0":case "VOICE1":case "VOICE2":
      status.setText(answer.equals("VOICE3")?"ZipVoice 已启用，缺段使用本地语音":answer.equals("VOICE0")?"已使用本地语音":"当前主播为"+(answer.equals("VOICE1")?"温柔女声":"磁性男声")+"，刷新最新一期查看缓存进度。");
      a.date=Alarm.day();a.refresh();break;
     case "UPSTREAM":status.setText("豆包服务未完成合成，请检查开通状态、额度与网络。");break;
     default:status.setText(Main.describe(answer));
    }
   });
  }).start();
 }
}
