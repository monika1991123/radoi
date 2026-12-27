package cn.chen.radio;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

public final class ApkProvider extends ContentProvider {
 public boolean onCreate(){return true;}
 static Uri uri(Release r){return Uri.parse("content://cn.chen.radio.install/"+r.hash+".apk");}
 private File file(Uri u){
  String name=u.getLastPathSegment();
  if(name==null||!name.matches("[0-9a-f]{64}\\.apk")||!("/"+name).equals(u.getPath()))throw new SecurityException();
  return new File(new File(getContext().getCacheDir(),"install"),name);
 }
 public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{
  if(!"r".equals(mode))throw new FileNotFoundException();
  return ParcelFileDescriptor.open(file(u),ParcelFileDescriptor.MODE_READ_ONLY);
 }
 public String getType(Uri u){return "application/vnd.android.package-archive";}
 public Cursor query(Uri u,String[] fields,String s,String[] args,String order){
  File f=file(u);
  if(fields==null)fields=new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
  MatrixCursor result=new MatrixCursor(fields);
  MatrixCursor.RowBuilder row=result.newRow();
  for(String field:fields){
   if(OpenableColumns.DISPLAY_NAME.equals(field))row.add("MorningRadio.apk");
   else if(OpenableColumns.SIZE.equals(field))row.add(f.length());
   else row.add(null);
  }
  return result;
 }
 public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
 public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
 public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
}
