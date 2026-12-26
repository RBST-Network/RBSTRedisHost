package net.redishost.velocity;

import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;
import java.util.concurrent.ThreadLocalRandom;

/** Stage effects under the datastore monitor. Journal the selected winner, never reroll during replay. */
final class PotTransaction {
    static final String RECORD = "RBST_POT_COMMIT_V1";
    private final Function<String,RedisValue> read;
    private final long ms = System.currentTimeMillis();
    final List<String> journal = new ArrayList<>(List.of(RECORD));

    PotTransaction(Function<String,RedisValue> read) { this.read = read; }

    private static void require(boolean ok) {
        if (!ok) throw new IllegalArgumentException("invalid coinflip transaction");
    }
    private static BigDecimal decimal(String s) {
        require(s.length() <= 350);
        BigDecimal n = new BigDecimal(s);
        require(n.signum() >= 0 && Math.abs((long)n.scale()) <= 350 && n.precision() <= 350);
        return n;
    }
    private static String fmt(BigDecimal n) { return n.stripTrailingZeros().toPlainString(); }
    private Map<String,String> hash(String key) {
        RedisValue v = read.apply(key);
        if (v == null) return Map.of();
        require(v instanceof RedisValue.HashVal);
        return ((RedisValue.HashVal)v).map;
    }
    private Set<String> members(String key) {
        RedisValue v = read.apply(key);
        if (v == null) return Set.of();
        require(v instanceof RedisValue.SetVal);
        return ((RedisValue.SetVal)v).set;
    }
    private void put(String key, String... pairs) {
        for(int i=0;i<pairs.length;i+=2) op("H",key,pairs[i],pairs[i+1]);
    }
    private void op(String type,String key,String field,String value) {
        Collections.addAll(journal,type,key,field,value);
    }
    private void expire(String key,long offset) { op("T",key,"",Long.toString(ms+offset)); }
    private void credit(String base,String uuid,String id,String kind,String amount,String reason,String ts) {
        String key=base+"payout:"+uuid+":"+id, index=base+"payout-index:"+uuid;
        require(read.apply(key)==null);
        members(index);
        put(key,"player",uuid,"type",kind,"amount",amount,"reason",reason,"created-at",ts,"state","PENDING");
        op("S",index,id,"");
        expire(key,604800000L);
        expire(index,604800000L);
    }

    RedisReply settle(List<String> k,List<String> a) {
        require(k.size()==8 && a.size()==12 && k.get(4).endsWith(":coinflip:pot"));
        String p=k.get(4).substring(0,k.get(4).length()-":coinflip:pot".length());
        String base=p+":coinflip:", creator=a.get(0), joiner=a.get(1), request=a.get(2), kind=a.get(3);
        String winner=a.get(5), loser=winner.equals(creator)?joiner:creator, ts=a.get(6), id=a.get(8);
        require(p.matches("[A-Za-z0-9_-]+(?::[A-Za-z0-9_-]+)*") && ClanScripts.uuid(creator)
                && ClanScripts.uuid(joiner) && !creator.equals(joiner) && (winner.equals(creator)||winner.equals(joiner))
                && Set.of("Money","Gold").contains(kind) && ts.matches("[0-9]{1,16}")
                && id.matches("settle:[A-Za-z0-9_.:-]{1,89}") && a.get(7).length()<=96);
        require(k.equals(List.of(base+"game:"+creator,base+"open",base+"payout:"+winner+":"+id,
                base+"payout-index:"+winner,base+"pot",p+":player:"+winner,p+":player:"+loser,base+"game-lock:"+creator)));
        Map<String,String> game=hash(k.get(0));
        if (!(read.apply(k.get(7)) instanceof RedisValue.StringVal lock)
                || !Arrays.equals(lock.value,a.get(11).getBytes(java.nio.charset.StandardCharsets.ISO_8859_1))
                || !"JOINING".equals(game.get("state")) || !"LOCAL_V1".equals(game.get("economy-mode"))
                || !creator.equals(game.get("creator")) || !joiner.equals(game.get("joiner"))
                || !request.equals(game.get("join-request-id")) || !kind.equals(game.get("type"))
                || !a.get(4).equals(game.get("amount")) || read.apply(k.get(2))!=null) return RedisReply.bulk("CHANGED");
        BigDecimal gross=decimal(a.get(4)).multiply(BigDecimal.TWO);
        BigDecimal tax=kind.equals("Money")?gross.movePointLeft(1):BigDecimal.ZERO;
        require(gross.signum()>0 && gross.subtract(tax).compareTo(decimal(a.get(9)))==0 && tax.compareTo(decimal(a.get(10)))==0);
        if(tax.signum()>0) put(k.get(4),"funds",fmt(decimal(hash(k.get(4)).getOrDefault("funds","0")).add(tax)));
        put(k.get(0),"state","SETTLED","winner",winner,"settled-at",ts,"settled-server",a.get(7),
                "settle-request-id",request,"tax",a.get(10),"net",a.get(9));
        expire(k.get(0),3600000);
        hash(k.get(1));
        op("R",k.get(1),creator,"");
        credit(base,winner,id,kind,a.get(9),"settlement",ts);
        for(int i=5;i<=6;i++){
            String field=i==5?"coinflip-wins":"coinflip-losses";
            put(k.get(i),field,fmt(decimal(hash(k.get(i)).getOrDefault(field,"0")).add(BigDecimal.ONE)),
                    "ts.coinflip-wins",ts,"ts.coinflip-losses",ts,"updated-at",ts);
        }
        return RedisReply.bulk("SUCCESS");
    }

    RedisReply round(List<String> k,List<String> a) {
        require(k.size()==3 && a.size()==4 && a.get(3).matches("[A-Za-z0-9_-]+(?::[A-Za-z0-9_-]+)*"));
        String base=a.get(3)+":coinflip:", pot=base+"pot", entries=pot+":entries", names=pot+":names";
        require(k.equals(List.of(pot,entries,names)) && Set.of("enter","view","tick").contains(a.get(0)));
        boolean enter=a.get(0).equals("enter");
        if(enter) require(ClanScripts.uuid(a.get(1)) && a.get(2).matches("[A-Za-z0-9_.-]{1,32}"));
        Map<String,String> state=new HashMap<>(hash(pot));
        long now=ms/1000, due=Long.parseLong(state.getOrDefault("due","0")), close=Long.parseLong(state.getOrDefault("close","0"));
        if(due==0) {
            due=now+5400;
            put(pot,"due",""+due);
        }
        BigDecimal funds=decimal(state.getOrDefault("funds","0"));
        boolean cleared=close>0 && now>=close;
        if(cleared){
            Set<String> ids=members(entries);
            String label="-", prize=state.get("prize");
            if(ids.isEmpty()){
                funds=funds.add(decimal(state.get("reserved")));
                put(pot,"funds",fmt(funds));
            } else {
                int index=ThreadLocalRandom.current().nextInt(ids.size());
                String winner=ids.stream().skip(index).findFirst().orElseThrow();
                require(ClanScripts.uuid(winner) && decimal(prize).signum()>0);
                label=hash(names).getOrDefault(winner,winner);
                credit(base,winner,"pot:"+close,"Money",prize,"pot",now+"000");
            }
            state.put("last",""+now);
            state.put("label",label);
            state.put("paid",prize);
            put(pot,"last",""+now,"label",label,"paid",prize,"close","0","reserved","0");
            op("D",entries,"","");
            op("D",names,"","");
            close=0;
        }
        String prize=close>0?state.get("prize"):fmt(funds.max(BigDecimal.valueOf(10000000)));
        if(close==0 && now>=due){
            close=now+60;
            due=now+5400;
            put(pot,"close",""+close,"due",""+due,"reserved",fmt(funds),"funds","0","prize",prize);
        }
        String status=close==0?"CLOSED":"OPEN";
        if(close>0 && enter){
            if(!cleared && members(entries).contains(a.get(1))) status="DUPLICATE";
            else {
                hash(names);
                op("S",entries,a.get(1),"");
                put(names,a.get(1),a.get(2));
                status="ENTERED";
            }
        }
        return RedisReply.array(List.of(status,prize,""+now,""+due,""+close,state.getOrDefault("last","0"),
                state.getOrDefault("label","0"),state.getOrDefault("paid","0")));
    }

    static RedisReply apply(Map<String,RedisValue> values,Map<String,Long> expiry,List<String> record) {
        require(record.size()>1 && record.size()%4==1 && record.size()<256);
        for(int i=1;i<record.size();i+=4){
            String op=record.get(i), key=record.get(i+1), field=record.get(i+2), val=record.get(i+3);
            switch(op){
                case "H" -> ((RedisValue.HashVal)values.computeIfAbsent(key,x->new RedisValue.HashVal())).map.put(field,val);
                case "S" -> ((RedisValue.SetVal)values.computeIfAbsent(key,x->new RedisValue.SetVal())).set.add(field);
                case "T" -> expiry.put(key,Long.parseLong(val));
                case "R" -> {
                    if(values.get(key) instanceof RedisValue.HashVal h){
                        h.map.remove(field);
                        if(h.map.isEmpty()){values.remove(key);expiry.remove(key);}
                    }
                }
                case "D" -> {values.remove(key);expiry.remove(key);}
                default -> throw new IllegalArgumentException("bad coinflip journal operation");
            }
        }
        return RedisReply.simple("OK");
    }
}
