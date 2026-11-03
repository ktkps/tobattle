return {api_version=2,run=function(c)
 if not c.target then return api.finish() end
 local attack,health=0,0
 for _,card in ipairs(c.objects) do if refs.same(card.ref,c.target) then attack=card.attack;health=card.health end end
 if health<=0 then return api.finish() end
 return api.perform("destroy",{target=c.target},function(dead)
  if dead.status~="applied" then return api.finish() end
  return api.perform("change_card",{target=c.source,property="attack",operation="add",value=attack},function(a)
   return api.perform("change_card",{target=c.source,property="maximum_health",operation="add",value=health},function(h) return api.finish() end)
  end)
 end)
end}
