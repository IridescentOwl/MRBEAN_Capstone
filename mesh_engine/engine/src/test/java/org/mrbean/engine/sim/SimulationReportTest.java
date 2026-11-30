package org.mrbean.engine.sim;
import org.junit.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

/** Evaluation runner (docs/evaluation/methodology.md). Skipped unless -Pmrbean.sim.out=FOLDER is given.
 * Writes RAW per-run data only; tables, confidence intervals and tests are computed by scripts/evaluation-stats.py
 * from these files so that every published number is reproducible from the raw CSV. All outputs are SIMULATION. */
public final class SimulationReportTest {
    static final int MAIN_SEEDS=10,SENSITIVITY_SEEDS=5,CLUSTER_SEEDS=10;
    /** One experiment cell. Config is fully specified here; defaults are MeshSimulator.Config (baseline). */
    static final class Run {
        final String group,variant,factor,level; final long seed; final MeshSimulator.Config cfg; Map<String,Object> data; List<Map<String,Object>> strategies; double seconds;
        Run(String group,String variant,String factor,String level,long seed,MeshSimulator.Config cfg) { this.group=group; this.variant=variant; this.factor=factor; this.level=level; this.seed=seed; this.cfg=cfg; }
    }
    static MeshSimulator.Config base(long seed) { MeshSimulator.Config c=new MeshSimulator.Config(); c.seed=seed; return c; }
    @Test public void generateEvaluationData() throws Exception {
        String folder=System.getProperty("mrbean.sim.out",""); Assume.assumeFalse("set -Pmrbean.sim.out to generate the evaluation data",folder.isEmpty());
        Path out=Paths.get(folder); Files.createDirectories(out); Path progress=out.resolve("simulation-progress.log"); Files.deleteIfExists(progress);
        List<Run> runs=new ArrayList<>();
        for(long seed=1;seed<=MAIN_SEEDS;seed++) {
            MeshSimulator.Config c;
            runs.add(new Run("main","MESH_HYBRID","baseline","baseline",seed,base(seed)));
            c=base(seed); c.hybrid=false; runs.add(new Run("main","MESH_CHECKLIST","sync","checklist_only",seed,c));
            c=base(seed); c.relay=false; runs.add(new Run("main","DIRECT_ONLY","relay","direct_only",seed,c));
            c=base(seed); c.storeCap=64; runs.add(new Run("main","MESH_CAP64","store_cap","64",seed,c));
            c=base(seed); c.storeCap=15; runs.add(new Run("main","MESH_CAP15","store_cap","15",seed,c));
            c=base(seed); c.wifi=false; runs.add(new Run("main","MESH_BLE_ONLY","wifi","off",seed,c));
            c=base(seed); c.rescuerStops=5; runs.add(new Run("main","MESH_ALL_SHELTERS","rescuer_stops","5",seed,c));
            c=base(seed); c.rescuerStops=5; c.relay=false; runs.add(new Run("main","DIRECT_ONLY_ALL_SHELTERS","rescuer_stops","5",seed,c));
        }
        // One-factor-at-a-time sensitivity: each level runs the mesh and the direct-only baseline on the same seeds.
        Object[][] factors={{"ble_bytes_per_second",new double[]{2500,10000}},{"ble_range_m",new double[]{25,60}},{"wifi_range_m",new double[]{50,120}},{"mover_fraction",new double[]{0.0,0.1,0.4}},{"survivors",new double[]{15,60}}};
        for(Object[] f:factors) for(double level:(double[])f[1]) for(long seed=1;seed<=SENSITIVITY_SEEDS;seed++) for(boolean relay:new boolean[]{true,false}) {
            MeshSimulator.Config c=base(seed); c.relay=relay; String factor=(String)f[0];
            switch(factor) { case "ble_bytes_per_second": c.bleBytesPerSecond=level; break; case "ble_range_m": c.bleRange=level; break; case "wifi_range_m": c.wifiRange=level; break; case "mover_fraction": c.moverFraction=level; break; case "survivors": c.survivors=(int)level; break; default: throw new IllegalStateException(); }
            runs.add(new Run("sensitivity",relay?"MESH_HYBRID":"DIRECT_ONLY",factor,trim(level),seed,c));
        }
        for(String scenario:new String[]{"STATIC","JOIN","LEAVE","PARTITION"}) for(long seed=1;seed<=CLUSTER_SEEDS;seed++) {
            MeshSimulator.Config c=base(seed); c.scenario=scenario; c.data=false; c.durationMin=30; c.survivors=12; runs.add(new Run("cluster",scenario,"scenario",scenario,seed,c));
        }
        int threads=Math.max(1,Math.min(Integer.getInteger("mrbean.sim.threads",6),Runtime.getRuntime().availableProcessors()-1));
        long started=System.currentTimeMillis(); ExecutorService pool=Executors.newFixedThreadPool(threads); List<Future<Run>> futures=new ArrayList<>();
        for(Run run:runs) futures.add(pool.submit(()->{ long t=System.nanoTime(); MeshSimulator sim=new MeshSimulator(run.cfg); sim.run(); if(run.cfg.data) run.data=sim.dataResults(); run.strategies=sim.strategyResults(); run.seconds=(System.nanoTime()-t)/1e9;
            synchronized(SimulationReportTest.class) { Files.write(progress,(new Date()+" "+run.group+" "+run.variant+" "+run.factor+"="+run.level+" seed="+run.seed+" "+String.format(Locale.ROOT,"%.1f s",run.seconds)+"\n").getBytes(StandardCharsets.UTF_8),StandardOpenOption.CREATE,StandardOpenOption.APPEND); }
            return run; }));
        for(Future<Run> f:futures) f.get(); pool.shutdown();
        long finished=System.currentTimeMillis();
        StringBuilder flood=new StringBuilder(),strategy=new StringBuilder();
        for(Run run:runs) {
            Map<String,Object> meta=meta(run);
            if(run.data!=null) { Map<String,Object> row=new LinkedHashMap<>(meta); row.putAll(run.data); append(flood,row); }
            if(run.cfg.scenario.equals("FLOOD")&&!run.variant.equals("MESH_HYBRID")) continue; // strategies: baseline flood runs + scripted scenarios
            if(run.group.equals("sensitivity")) continue;
            for(Map<String,Object> s:run.strategies) { Map<String,Object> row=new LinkedHashMap<>(); row.put("scenario",run.cfg.scenario); row.put("seed",run.seed); row.putAll(s); append(strategy,row); }
        }
        Files.write(out.resolve("raw-flood-runs.csv"),flood.toString().getBytes(StandardCharsets.UTF_8));
        Files.write(out.resolve("raw-strategy-runs.csv"),strategy.toString().getBytes(StandardCharsets.UTF_8));
        Files.write(out.resolve("run-manifest.json"),manifest(runs,threads,started,finished).getBytes(StandardCharsets.UTF_8));
    }
    static String trim(double v) { return v==Math.rint(v)?Long.toString((long)v):Double.toString(v); }
    static Map<String,Object> meta(Run run) {
        MeshSimulator.Config c=run.cfg; Map<String,Object> m=new LinkedHashMap<>();
        m.put("group",run.group); m.put("variant",run.variant); m.put("factor",run.factor); m.put("level",run.level); m.put("seed",run.seed);
        m.put("cfg_survivors",c.survivors); m.put("cfg_duration_min",c.durationMin); m.put("cfg_area_m",c.area); m.put("cfg_shelters",c.shelters); m.put("cfg_mover_fraction",c.moverFraction);
        m.put("cfg_ble_range_m",c.bleRange); m.put("cfg_wifi",c.wifi); m.put("cfg_wifi_range_m",c.wifiRange); m.put("cfg_ble_bytes_per_second",c.bleBytesPerSecond); m.put("cfg_wifi_bytes_per_second",c.wifiBytesPerSecond);
        m.put("cfg_ble_setup_ms",c.bleSetupMs); m.put("cfg_wifi_setup_ms",c.wifiSetupMs); m.put("cfg_framing_bytes",c.framingBytes); m.put("cfg_store_cap",c.storeCap); m.put("cfg_hybrid",c.hybrid); m.put("cfg_relay",c.relay);
        m.put("cfg_rescuer_stops",c.rescuerStops); m.put("cfg_rescuer_arrival_min",c.rescuerArrivalMin); m.put("cfg_sos_count",c.sosCount); m.put("runtime_s",String.format(Locale.ROOT,"%.1f",run.seconds));
        return m;
    }
    static void append(StringBuilder csv,Map<String,Object> row) {
        if(csv.length()==0) csv.append(String.join(",",row.keySet())).append('\n');
        StringBuilder line=new StringBuilder(); for(Object v:row.values()) { if(line.length()>0) line.append(','); line.append(v instanceof Double?(((Double)v).isNaN()?"NaN":String.format(Locale.ROOT,"%.6f",(Double)v)):String.valueOf(v)); }
        csv.append(line).append('\n');
    }
    /** Provenance: environment, exact sources (SHA-256 of every engine and simulator source file), git commit, seeds, timing. */
    static String manifest(List<Run> runs,int threads,long started,long finished) throws Exception {
        Path engine=Paths.get("").toAbsolutePath(); Path root=engine.getParent(); StringBuilder files=new StringBuilder(); MessageDigest all=MessageDigest.getInstance("SHA-256");
        List<Path> sources=new ArrayList<>(); for(String dir:new String[]{"src/main/java","src/test/java/org/mrbean/engine/sim"}) try(java.util.stream.Stream<Path> walk=Files.walk(engine.resolve(dir))) { walk.filter(p->p.toString().endsWith(".java")).forEach(sources::add); }
        Collections.sort(sources);
        for(Path p:sources) { byte[] bytes=Files.readAllBytes(p); String rel=root.relativize(p).toString().replace('\\','/'); all.update(rel.getBytes(StandardCharsets.UTF_8)); all.update(bytes); files.append(files.length()==0?"":",\n").append("    \"").append(rel).append("\": \"").append(hex(MessageDigest.getInstance("SHA-256").digest(bytes))).append('"'); }
        String head="unknown"; try { String ref=new String(Files.readAllBytes(root.resolve(".git/HEAD")),StandardCharsets.UTF_8).trim(); head=ref.startsWith("ref: ")?new String(Files.readAllBytes(root.resolve(".git").resolve(ref.substring(5))),StandardCharsets.UTF_8).trim():ref; } catch(IOException ignored) { }
        Map<String,Integer> counts=new TreeMap<>(); for(Run r:runs) counts.merge(r.group,1,Integer::sum);
        return "{\n  \"generator\": \"engine/src/test/java/org/mrbean/engine/sim/SimulationReportTest.java\",\n  \"nature\": \"SIMULATION - model assumptions, not field measurements\",\n"
            +"  \"started\": \""+new Date(started)+"\",\n  \"finished\": \""+new Date(finished)+"\",\n  \"wall_seconds\": "+(finished-started)/1000+",\n  \"threads\": "+threads+",\n"
            +"  \"runs\": "+runs.size()+",\n  \"runs_by_group\": \""+counts+"\",\n  \"seeds\": {\"main\": \"1.."+MAIN_SEEDS+"\", \"sensitivity\": \"1.."+SENSITIVITY_SEEDS+"\", \"cluster\": \"1.."+CLUSTER_SEEDS+"\"},\n"
            +"  \"java\": \""+System.getProperty("java.version")+" "+System.getProperty("java.vendor")+"\",\n  \"os\": \""+System.getProperty("os.name")+" "+System.getProperty("os.version")+" "+System.getProperty("os.arch")+"\",\n  \"processors\": "+Runtime.getRuntime().availableProcessors()+",\n"
            +"  \"git_head\": \""+head+"\",\n  \"git_note\": \"Working tree may contain uncommitted changes; the per-file SHA-256 list below identifies the exact sources.\",\n"
            +"  \"routine_record_bytes\": "+MeshSimulator.routineBytes+",\n  \"sos_record_bytes\": "+MeshSimulator.sosBytes+",\n"
            +"  \"sources_combined_sha256\": \""+hex(all.digest())+"\",\n  \"source_sha256\": {\n"+files+"\n  }\n}\n";
    }
    static String hex(byte[] b) { StringBuilder s=new StringBuilder(); for(byte x:b) s.append(String.format(Locale.ROOT,"%02x",x&255)); return s.toString(); }
}
