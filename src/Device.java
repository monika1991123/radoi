package cn.chen.radio;
import android.security.keystore.*;
import java.security.*;

final class Device {
 static synchronized Link identity() throws Exception{
  String alias="chen-device";
  KeyStore store=KeyStore.getInstance("AndroidKeyStore");
  store.load(null);
  if(!store.containsAlias(alias)){
   KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA","AndroidKeyStore");
   generator.initialize(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN)
     .setKeySize(2048).setDigests(KeyProperties.DIGEST_SHA256)
     .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1).build());
   return new Link(generator.generateKeyPair());
  }
  return new Link(new KeyPair(store.getCertificate(alias).getPublicKey(),(PrivateKey)store.getKey(alias,null)));
 }
}
