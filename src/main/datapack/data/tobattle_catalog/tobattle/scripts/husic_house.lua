return {api_version=2,run=function(c) return api.finish() end,handlers={action_incoming=function(c)
 if c.intent.kind~="damage" or c.intent.data.origin~="retaliation" or not refs.same(c.intent.target,c.hero) or c.intent.amount<=0 then return {applies=false} end
 return {amount=math.max(1,c.intent.amount-1)}
end}}
