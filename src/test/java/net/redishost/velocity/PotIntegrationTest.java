package net.redishost.velocity;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static net.redishost.velocity.RegionSync128IntegrationTest.*;

public final class PotIntegrationTest {
    static final String B=P+":coinflip:", POT=B+"pot";
    static List<?> round(String action,String id) {
        Object r=eval("pot_round",List.of(POT,POT+":entries",POT+":names"),action,id,".Player",P);
        if(!(r instanceof List<?> l)) throw new AssertionError(r);
        return l;
    }
    public static void main(String[] args)throws Exception{
        for(String n:List.of("pot_settle","pot_round"))
            scripts.put(n,Files.readString(Path.of("src/main/resources/regionsync-scripts/"+n+".lua")));
        Path dir=Files.createTempDirectory("rbst-pot"), copy=Files.createTempDirectory("rbst-replay");
        for(Path path:List.of(dir,copy)) Files.writeString(path.resolve("config.yml"),CONFIG);
        RedisHostConfig cfg=RedisHostConfig.load(dir);
        store=new RedisDataStore(ClanScriptIntegrationTest.LOG,cfg,dir);
        store.load();
        eq(round("view",A).get(1),"10000000");
        eq(round("enter",V).getFirst(),"CLOSED");
        String game=B+"game:"+A,lock=B+"game-lock:"+A,credit=B+"payout:"+V+":settle:req";
        cmd("SET",lock,"test");
        cmd("HSET",game,"state","JOINING","economy-mode","LOCAL_V1","creator",A,"joiner",V,
                "join-request-id","req","amount","100000000","type","Money");
        cmd("HSET",B+"open",A,"1");
        List<String> keys=List.of(game,B+"open",credit,B+"payout-index:"+V,POT,P+":player:"+V,P+":player:"+A,lock);
        String[] settle={A,V,"req","Money","100000000",V,"1000","na","settle:req","180000000","20000000","test"};
        eq(eval("pot_settle",keys,settle),"SUCCESS");
        eq(eval("pot_settle",keys,settle),"CHANGED");
        eq(cmd("HGET",credit,"amount"),"180000000");
        eq(cmd("HGET",POT,"funds"),"20000000");
        eq(cmd("HGET",B+"open",A),null);
        cmd("HSET",POT,"due","1");
        eq(round("view",A).getFirst(),"OPEN");
        eq(cmd("SCARD",POT+":entries"),0L);
        eq(round("enter",A).getFirst(),"ENTERED");
        eq(round("enter",A).getFirst(),"DUPLICATE");
        eq(round("enter",V).getFirst(),"ENTERED");
        cmd("HSET",POT,"close","2","funds","150");
        try(var pool=Executors.newFixedThreadPool(8)){
            List<Future<List<?>>> pending=new ArrayList<>();
            for(int i=0;i<32;i++)pending.add(pool.submit(()->round("tick","null")));
            for(var f:pending)eq(f.get().getFirst(),"CLOSED");
        }
        String paid=null;
        for(String id:List.of(A,V)){
            String key=B+"payout:"+id+":pot:2";
            if(cmd("HGET",key,"state")!=null){
                eq(paid,null);
                paid=key;
                eq(cmd("HGET",key,"amount"),"20000000");
                eq(cmd("SISMEMBER",B+"payout-index:"+id,"pot:2"),1L);
            }
        }
        eq(paid!=null,true);
        cmd("HSET",POT,"due","1");
        eq(round("view",V).get(1),"10000000");
        cmd("HSET",POT,"close","3");
        round("tick","null");
        eq(cmd("HGET",POT,"funds"),"150");
        cmd("HSET",POT,"due","1");
        round("enter",A);
        cmd("HSET",POT,"close","4");
        round("tick","null");
        store.flushAof();
        Files.copy(dir.resolve(cfg.aofFile),copy.resolve(cfg.aofFile));
        store.close();
        store=new RedisDataStore(ClanScriptIntegrationTest.LOG,RedisHostConfig.load(copy),copy);
        store.load();
        eq(cmd("HGET",paid,"amount"),"20000000");
        eq(cmd("HGET",B+"payout:"+A+":pot:4","amount"),"10000000");
        eq(cmd("HGET",POT,"funds"),"0");
        eq(cmd("HGET",credit,"amount"),"180000000");
        eq(cmd("SCARD",POT+":entries"),0L);
        store.close();
        System.out.println("PASS: "+checks+" coinflip pot checks including concurrent draw and AOF replay");
    }
}
