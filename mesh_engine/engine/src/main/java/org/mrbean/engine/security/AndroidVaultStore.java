package org.mrbean.engine.security;

import android.content.Context;
import android.util.AtomicFile;
import java.io.*;

/** Encrypted provisioning is atomic and explicitly excluded from backup/restoration. */
public final class AndroidVaultStore implements RescuerVault.Store {
    private final AtomicFile file;
    public AndroidVaultStore(Context context) { file=new AtomicFile(new File(context.getNoBackupFilesDir(),"mrbean-lab-rescuer.vault")); }
    public byte[] read() throws IOException { if(!file.getBaseFile().exists()) return null; if(file.getBaseFile().length()>16384) throw new IOException("VAULT_TOO_LARGE"); return file.readFully(); }
    public void write(byte[] bytes) throws IOException {
        FileOutputStream output=null;
        try { output=file.startWrite(); output.write(bytes); file.finishWrite(output); }
        catch(IOException failure) { if(output!=null) file.failWrite(output); throw failure; }
    }
    public void remove() throws IOException { file.delete(); if(file.getBaseFile().exists()) throw new IOException("VAULT_DELETE_FAILED"); }
}
