package com.aditya.sendapptotv.remote;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.*;
import java.security.*;
import javax.crypto.*;

/** KeyStore-backed AES encryption at rest, without using opaque RSA keys in TLS. */
final class AndroidIdentity {
    static synchronized TlsLink.Identity load(Context context)throws Exception{
        final String alias="wifitv_remote_credential_wrap_v3";
        AtomicFile file=new AtomicFile(new File(context.getNoBackupFilesDir(),"tv-remote-identity-v3.bin"));
        byte[] stored;
        try{stored=file.readFully();}catch(FileNotFoundException e){stored=null;}
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
        if(!store.containsAlias(alias)){
            if(stored!=null)throw new GeneralSecurityException("Saved remote identity cannot be decrypted");
            KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            generator.generateKey();store.load(null);
        }
        SecretKey key=(SecretKey)store.getKey(alias,null);
        if(key==null)throw new GeneralSecurityException("Remote identity protection key is unavailable");
        if(stored!=null)return ClientIdentity.open(stored,key);
        TlsLink.Identity id=ClientIdentity.generate();
        byte[] encrypted=ClientIdentity.seal(id,key);
        FileOutputStream out=file.startWrite();
        try{out.write(encrypted);file.finishWrite(out);}
        catch(Exception e){file.failWrite(out);throw e;}
        return id;
    }
}
