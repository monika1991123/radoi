package cn.chen.radio;
import java.io.*;
import java.security.MessageDigest;
import java.util.Locale;

final class Release {
 static final String APP="cn.chen.radio";
 static final String CERT="d55e6b2bca2fb62ac575d444bd898afcf0d5189322c7bd5001de3ed7479f260b";
 final int code,size;
 final String name,hash;
 Release(String meta)throws IOException{
  if(!meta.trim().matches("[1-9][0-9]{0,8} [0-9][0-9.]{0,24} [1-9][0-9]{0,7} [a-f0-9]{64}"))throw new IOException();
  String[] p=meta.trim().split(" ");
  code=Integer.parseInt(p[0]);name=p[1];size=Integer.parseInt(p[2]);hash=p[3];
  if(size>16*1024*1024)throw new IOException();
 }
 static String hex(byte[] digest){
  StringBuilder s=new StringBuilder();
  for(byte b:digest)s.append(String.format(Locale.US,"%02x",b));
  return s.toString();
 }
 void verify(File apk)throws Exception{
  if(apk.length()!=size)throw new IOException();
  MessageDigest digest=MessageDigest.getInstance("SHA-256");
  try(InputStream in=new FileInputStream(apk)){
   byte[] buf=new byte[16384];int n;
   while((n=in.read(buf))!=-1)digest.update(buf,0,n);
  }
  if(!hash.equals(hex(digest.digest())))throw new IOException();
 }
 void check(long installed,String pkg,long actual,String version,String cert)throws IOException{
  if(code<=installed||code!=actual||!name.equals(version)||!APP.equals(pkg)||!CERT.equals(cert))throw new IOException();
 }
}
