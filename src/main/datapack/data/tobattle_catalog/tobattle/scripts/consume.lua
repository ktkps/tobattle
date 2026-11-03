return {api_version=2,run=function(c)
 if not c.target then return api.finish() end
 return api.perform('query_cards',{access='rules'},function(query)
  local victim
  for _,card in ipairs(query.cards) do if refs.same(card.ref,c.target) then victim=card end end
  if not victim or victim.type~='creature' or victim.health<=0 or (c.data['catalog:maximum_target_health'] and victim.health>c.data['catalog:maximum_target_health']) then return api.finish() end
  local recipient=c.data['catalog:recipient']=='hero' and c.hero or c.source
  return api.perform('destroy',{target=victim.ref},function(dead)
   if dead.status~='applied' then return api.finish() end
   local function health() return api.perform('change_card',{target=recipient,property='maximum_health',operation='add',value=victim.health},function(h) return api.finish() end) end
   if c.data['catalog:recipient']=='hero' then return health() end
   return api.perform('change_card',{target=recipient,property='attack',operation='add',value=victim.attack},health)
  end)
 end)
end}
