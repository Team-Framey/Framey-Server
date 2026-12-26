-- 첫 요청에서 시작하는 고정 구간. 차단된 요청도 집계하되 만료 시각은 연장안함.
local count = redis.call('INCR', KEYS[1])
local ttl = redis.call('PTTL', KEYS[1])
if ttl == -1 then
    redis.call('PEXPIRE', KEYS[1], ARGV[2])
    ttl = redis.call('PTTL', KEYS[1])
end
if ttl < 0 then
    return -1
end
if count <= tonumber(ARGV[1]) then
    return 0
end
return math.max(1, math.ceil(ttl / 1000))
