package org.mrbean.engine;
import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Append-only metadata CSV for evaluation (sync sessions, roles, probes, delivery). Never private payloads.
 * Bounded: a file over 2 MiB rotates once to *.1.csv. Files live in app-specific external storage for adb pull. */
public final class MetricsLog {
    public static final long LIMIT=2*1024*1024;
    private final File folder;
    public MetricsLog(Context context) { File base=context.getExternalFilesDir(null); folder=base==null?null:new File(base,"metrics"); }
    public synchronized void append(String name,String header,String row) {
        if(folder==null||!name.matches("[a-z0-9-]{1,32}")) return;
        try {
            if(!folder.isDirectory()&&!folder.mkdirs()) return;
            File file=new File(folder,name+".csv");
            if(file.length()>LIMIT) { File old=new File(folder,name+".1.csv"); if(old.exists()&&!old.delete()) return; if(!file.renameTo(old)) return; }
            boolean fresh=!file.exists()||file.length()==0;
            try(OutputStream out=new FileOutputStream(file,true)) { if(fresh) out.write(("wall_ms,elapsed_ms,"+header+"\n").getBytes(StandardCharsets.UTF_8)); out.write((System.currentTimeMillis()+","+android.os.SystemClock.elapsedRealtime()+","+row+"\n").getBytes(StandardCharsets.UTF_8)); }
        } catch(IOException|RuntimeException ignored) { /* Metrics are best effort and never block collection. */ }
    }
    public String location() { return folder==null?"METRICS_STORAGE_UNAVAILABLE":folder.getAbsolutePath(); }
}
