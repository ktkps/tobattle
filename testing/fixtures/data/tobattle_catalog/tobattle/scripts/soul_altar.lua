return {api_version=4,run=function(c) return api.finish() end,conditions={creature_died=function(c) return c.event.card and c.event.card.type=="creature" and c.event.controller~=c.actor end},handlers={creature_died=function(c)
 local dead=c.event.card
 if not dead or not dead.ref then return api.finish() end
 return api.perform("copy_card",{target=dead.ref,zone="hand",participant=c.actor_ref},function(copy)
  if copy.status=="applied" or not dead.definition then return api.finish() end
  return api.perform("create_card",{definition=dead.definition,zone="hand",participant=c.actor_ref},function(created) return api.finish() end)
 end)
end}}
