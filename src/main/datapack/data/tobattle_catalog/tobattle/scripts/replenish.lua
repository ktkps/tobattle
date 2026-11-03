return {api_version=2,run=function(c) return api.finish() end,
 conditions={dealt_damage=function(c)
  return c.event.source and refs.same(c.event.source,c.source) and c.event.actor==c.actor and c.event.values.amount and c.event.values.amount>0
 end},
 handlers={replenish=function(c)
  local amount=c.event.values.amount
  if not amount or amount<=0 then return api.finish() end
  return api.perform("heal",{target=c.hero,amount=amount},function(result) return api.finish() end)
 end}}