local game, games, payout, pending, pot, wins, losses, lock = unpack(KEYS)
local creator, joiner, request, kind, stake, winner, stamp, server, id, net, tax, token = unpack(ARGV)
local function get(field) return redis.call('HGET',game,field) end
if redis.call('GET',lock) ~= token or get('state') ~= 'JOINING'
  or get('creator') ~= creator or get('joiner') ~= joiner or get('join-request-id') ~= request
  or get('type') ~= kind or get('amount') ~= stake or get('economy-mode') ~= 'LOCAL_V1'
  or redis.call('EXISTS',payout) ~= 0 then return 'CHANGED' end
-- Validate collection types before moving funds. Lua runtime errors do not roll back writes.
redis.call('SCARD',pending)
redis.call('HLEN',games)
redis.call('HLEN',wins)
redis.call('HLEN',losses)
if kind == 'Money' then redis.call('HINCRBYFLOAT',pot,'funds',tax) end
redis.call('HSET',game,'state','SETTLED','winner',winner,'settled-at',stamp,
           'settled-server',server,'settle-request-id',request,'tax',tax,'net',net)
redis.call('EXPIRE',game,3600)
redis.call('HDEL',games,creator)
redis.call('HSET',payout,'player',winner,'type',kind,'amount',net,
           'reason','settlement','created-at',stamp,'state','PENDING')
redis.call('SADD',pending,id)
redis.call('EXPIRE',pending,604800)
redis.call('EXPIRE',payout,604800)
redis.pcall('HINCRBYFLOAT',wins,'coinflip-wins',1)
redis.pcall('HINCRBYFLOAT',losses,'coinflip-losses',1)
for _,key in ipairs({wins,losses}) do
  redis.call('HSET',key,'ts.coinflip-wins',stamp,'ts.coinflip-losses',stamp,'updated-at',stamp)
end
return 'SUCCESS'
