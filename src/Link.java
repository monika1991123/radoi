package cn.chen.radio;
import com.jcraft.jsch.*;
import java.io.*;
import java.security.KeyPair;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import java.util.Locale;
import java.nio.charset.StandardCharsets;

// Keep the private key inside the signing provider.
final class Link implements Identity {
 private final KeyPair pair;
 Link(KeyPair pair){this.pair=pair;}
 public boolean setPassphrase(byte[] p){return false;}
 public boolean isEncrypted(){return false;}
 public String getAlgName(){return "ssh-rsa";}
 public String getName(){return "morning-radio";}
 public void clear(){}
 private static byte[] strings(byte[]... fields){
  ByteArrayOutputStream buf=new ByteArrayOutputStream();
  try{
   DataOutputStream data=new DataOutputStream(buf);
   for(byte[] f:fields){data.writeInt(f.length);data.write(f);}
   return buf.toByteArray();
  }catch(IOException impossible){throw new IllegalStateException(impossible);}
 }
 public byte[] getPublicKeyBlob(){
  RSAPublicKey pub=(RSAPublicKey)pair.getPublic();
  return strings(getAlgName().getBytes(StandardCharsets.US_ASCII),pub.getPublicExponent().toByteArray(),pub.getModulus().toByteArray());
 }
 String code(){return Base64.getEncoder().encodeToString(getPublicKeyBlob());}
 String tag() throws Exception{
  byte[] hash=MessageDigest.getInstance("SHA-256").digest(getPublicKeyBlob());
  StringBuilder tag=new StringBuilder(getName()+"-");
  for(int i=0;i<8;i++)tag.append(String.format(Locale.US,"%02x",hash[i]));
  return tag.toString();
 }
 public byte[] getSignature(byte[] data){return getSignature(data,"rsa-sha2-256");}
 public byte[] getSignature(byte[] data,String alg){
  if(!"rsa-sha2-256".equals(alg))return null;
  try{
   Signature signer=Signature.getInstance("SHA256withRSA");
   signer.initSign(pair.getPrivate());signer.update(data);
   return strings(alg.getBytes(StandardCharsets.US_ASCII),signer.sign());
  }catch(Exception e){return null;}
 }
 static String[] parse(String config){
  String[] parts=config.trim().split("\\s+");
  if(parts.length!=2||!parts[0].matches("[A-Za-z0-9][A-Za-z0-9.-]{0,252}")||Base64.getDecoder().decode(parts[1]).length!=104)throw new IllegalArgumentException();
  return parts;
 }
 String read(String config,int port,String date) throws Exception{
  return exchange(config,port,date,null);
 }
 String control(String config,int port,byte[] secret) throws Exception{
  try{return exchange(config,port,secret==null?"key-status":"key-set",secret).trim();}
  finally{if(secret!=null)java.util.Arrays.fill(secret,(byte)0);}
 }
 private String exchange(String config,int port,String command,byte[] secret) throws Exception{
  return request(config,port,command,secret,null,0);
 }
 String voice(String config,int port,String cmd,byte[] secret)throws Exception{
  if(!cmd.matches("voice-(status|set|try [12]|use [0123])")||cmd.equals("voice-set")!=(secret!=null))throw new IOException();
  try{return exchange(config,port,cmd,secret).trim();}
  finally{if(secret!=null)java.util.Arrays.fill(secret,(byte)0);}
 }
 byte[] audio(String config,int port,String revision,String voice,int index)throws Exception{
  if(!revision.matches("[0-9a-f]{20}")||!voice.matches("[123]")||index<0||index>25)throw new IOException();
  return mp3(exchange(config,port,"audio "+revision+" "+voice+" "+index,null));
 }
 static byte[] mp3(String response)throws IOException{
  byte[] b=Base64.getDecoder().decode(response);
  if(b.length<500||b.length>1100000||!((b[0]=='I'&&b[1]=='D'&&b[2]=='3')||(b[0]==-1&&(b[1]&224)==224)))throw new IOException();
  return b;
 }
 String release(String config,int port)throws Exception{
  return request(config,port,"release-info",null,null,0);
 }
 void download(String config,int port,Release r,File target)throws Exception{
  try(FileOutputStream file=new FileOutputStream(target)){
   request(config,port,"release-apk "+r.hash,null,file,r.size);
  }
  r.verify(target);
 }
 private String request(String config,int port,String command,byte[] secret,OutputStream file,int limit) throws Exception{
  String[] parts=parse(config);
  String host=parts[0];
  JSch client=new JSch();
  client.addIdentity(this,null);
  String line="radio-server ecdsa-sha2-nistp256 "+parts[1]+"\n";
  client.setKnownHosts(new ByteArrayInputStream(line.getBytes(StandardCharsets.US_ASCII)));
  Session s=client.getSession("ec2-user",host,port);
  s.setHostKeyAlias("radio-server");
  s.setConfig("StrictHostKeyChecking","yes");
  s.setConfig("PreferredAuthentications","publickey");
  s.setConfig("PubkeyAcceptedAlgorithms","rsa-sha2-256");
  s.setConfig("server_host_key","ecdsa-sha2-nistp256");
  s.setConfig("kex","ecdh-sha2-nistp256");
  for(String dir:new String[]{"c2s","s2c"}){
   s.setConfig("cipher."+dir,"aes128-ctr");
   s.setConfig("mac."+dir,"hmac-sha2-256-etm@openssh.com");
  }
  try{
   s.connect(4000);s.setTimeout(file!=null||command.startsWith("voice-")||command.startsWith("audio ")?30000:secret==null?3500:16000);
   ChannelExec ch=(ChannelExec)s.openChannel("exec");
   ch.setCommand(command);ch.setInputStream(null);
   try(InputStream in=ch.getInputStream()){
    ch.connect(3000);
    if(secret!=null){
     // The forced command must first confirm this authenticated device has write permission.
     StringBuilder hello=new StringBuilder();
     int c;
     while((c=in.read())!=-1&&c!=10){
      if(hello.length()>=12)throw new IOException();
      hello.append((char)c);
     }
     if("DENIED".contentEquals(hello))return "DENIED";
     if(c!=10||!"READY".contentEquals(hello))throw new IOException();
     try(OutputStream stdin=ch.getOutputStream()){
      stdin.write(secret);stdin.write(10);stdin.flush();
     }finally{java.util.Arrays.fill(secret,(byte)0);}
    }
    ByteArrayOutputStream out=new ByteArrayOutputStream();
    byte[] b=new byte[4096];int n;
    int total=0;
    while((n=in.read(b))!=-1){
     if(file!=null){
      total+=n;
      if(total>limit)throw new IOException();
      file.write(b,0,n);continue;
     }
     out.write(b,0,n);if(out.size()>(command.startsWith("audio ")?1500000:400000))throw new IOException();
    }
    if(file!=null){if(total!=limit)throw new IOException();return "";}
    if(out.size()==0)throw new IOException();
    return out.toString("UTF-8");
   }finally{ch.disconnect();}
  }finally{s.disconnect();}
 }
}
