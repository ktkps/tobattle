return {api_version=4,requires={definitions={'tobattle_catalog:blood_golem'}},run=function(c)
 return api.perform('query_cards',{access='rules'},function(query)
  local victims,stats={},{}
  for _,card in ipairs(query.cards) do if card.type=='creature' and card.health>0 then victims[#victims+1]=card.ref;stats[#stats+1]=card end end
  return api.perform('destroy_group',{targets=victims,departure='default'},function(dead)
   local attack,health=0,0
   for i,result in ipairs(dead.results) do if result.status=='applied' then attack=attack+stats[i].attack;health=health+stats[i].health end end
   return api.perform('create_card',{definition='tobattle_catalog:blood_golem',zone='play_area',initial={attack=attack,maximum_health=health}},function(created) return api.finish() end)
  end)
 end)
end}
