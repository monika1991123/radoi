package cn.chen.radio;
import android.widget.*;
import android.content.*;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;

final class UpdatePanel {
 final Main a;
 final Button check,download;
 final TextView status;
 Release release;
 boolean busy,waiting,active;
 String current="";
 UpdatePanel(Main main){
  a=main;
  try{current="晨听 "+Updates.installed(a).versionName+"   ·   ";}catch(Exception ignored){}
  status=a.label(a.page,current+"私有更新",14);
  LinearLayout row=a.box(a.page,true);
  check=a.btn(row,"检查更新",()->check(true));
  download=a.btn(row,"下载更新",this::start);
  download.setVisibility(View.GONE);
 }
 void busy(boolean flag){
  busy=flag;check.setEnabled(!flag);download.setEnabled(!flag);
 }
 void resume(){
  active=true;
  Updates.schedule(a);
  if(waiting){
   waiting=false;
   if(a.getPackageManager().canRequestPackageInstalls())start();
   else status.setText("未允许安装。点击下载更新可重试。");
  }else check(false);
 }
 void check(boolean manual){
  if(busy)return;
  if(a.p.getString("ssh","").isEmpty()){
   status.setText(current+"请先完成 SSH 配对");return;
  }
  Updates.schedule(a);
  busy(true);status.setText(current+"正在检查…");
  new Thread(()->{
   try{
    Release r=Updates.check(a);
    a.runOnUiThread(()->{
     if(a.isDestroyed())return;
     release=r;busy(false);
     download.setVisibility(r==null?View.GONE:View.VISIBLE);
     status.setText(current+(r==null?"已是最新版本":"可更新到 "+r.name+"（"+((r.size+1023)/1024)+" KB）"));
     if(manual&&r==null)a.msg("已是最新版本");
    });
   }catch(Exception|LinkageError e){failure("检查失败，请检查网络或配对后重试");}
  }).start();
 }
 void failure(String msg){
  a.runOnUiThread(()->{if(!a.isDestroyed()){busy(false);status.setText(current+msg);}});
 }
 void start(){
  if(busy||release==null)return;
  if(!a.getPackageManager().canRequestPackageInstalls()){
   waiting=true;
   status.setText("请允许晨听安装应用，返回后继续。");
   try{a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())));}
   catch(Exception e){waiting=false;failure("请在系统设置中允许晨听安装未知应用，再点下载更新。");}
   return;
  }
  final Release r=release;
  busy(true);status.setText("正在下载并校验 "+r.name+"…");
  new Thread(()->{
   try{
    Updates.prepare(a,r);
    a.runOnUiThread(()->{
     if(a.isDestroyed())return;
     busy(false);
     if(!active){status.setText("校验通过，点下载更新继续安装");return;}
     status.setText("请在系统界面确认安装，取消后可重试。");
     try{
      a.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(ApkProvider.uri(r),"application/vnd.android.package-archive")
       .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
     }catch(Exception e){failure("无法打开系统安装器，请检查安装权限后重试。");}
    });
   }catch(Exception|LinkageError e){failure("下载或安全校验失败，已停止安装。请重新检查更新。");}
  }).start();
 }
}
