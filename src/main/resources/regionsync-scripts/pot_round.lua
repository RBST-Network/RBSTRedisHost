local pot, entries, names = unpack(KEYS)
local action, uuid, name, prefix = unpack(ARGV)
local function get(field) return redis.call('HGET',pot,field) or '0' end
local now = tonumber(redis.call('TIME')[1])
local due = tonumber(get('due'))
local close = tonumber(get('close'))
if due == 0 then
  due = now + 5400
  redis.call('HSET',pot,'due',due)
end
if close > 0 and now >= close then
  local winner = redis.call('SRANDMEMBER',entries)
  local prize = get('prize')
  local label = '-'
  if winner then
    label = redis.call('HGET',names,winner) or winner
    local id = 'pot:' .. close
    local key = prefix .. ':coinflip:payout:' .. winner .. ':' .. id
    local index = prefix .. ':coinflip:payout-index:' .. winner
    redis.call('SCARD',index)
    if redis.call('EXISTS',key) ~= 0 then return redis.error_reply('duplicate prize') end
    redis.call('HSET',key,'player',winner,'type','Money','amount',prize,'reason','pot',
               'created-at',now .. '000','state','PENDING')
    redis.call('SADD',index,id)
    redis.call('EXPIRE',index,604800)
    redis.call('EXPIRE',key,604800)
  else
    redis.call('HINCRBYFLOAT',pot,'funds',get('reserved'))
  end
  redis.call('HSET',pot,'last',now,'label',label,'paid',prize,'close',0,'reserved',0)
  redis.call('DEL',entries,names)
  close = 0
end
local funds = get('funds')
local prize = tonumber(funds) >= 10000000 and funds or '10000000'
if close == 0 and now >= due then
  close = now + 60
  due = now + 5400
  redis.call('HSET',pot,'close',close,'due',due,'reserved',funds,'funds',0,'prize',prize)
end
local status = 'CLOSED'
if close > 0 then
  prize = get('prize')
  status = 'OPEN'
  if action == 'enter' then
    if redis.call('SADD',entries,uuid) == 1 then
      redis.call('HSET',names,uuid,name)
      status = 'ENTERED'
    else status = 'DUPLICATE' end
  end
end
return {status,prize,tostring(now),tostring(due),tostring(close),get('last'),get('label'),get('paid')}
