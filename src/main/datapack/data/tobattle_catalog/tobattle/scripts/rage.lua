return {api_version=4,run=function(c)
 return api.perform('modify_card',{target=c.hero,property='minimum_health',operation='set',value=1,duration={kind='turn_end'}},function(protected)
  local function attack(index)
   if index>2 then return api.finish() end
   return api.perform('query_cards',{access='rules',zones={'play_area'}},function(query)
    local enemies={}
    for _,card in ipairs(query.cards) do
     if card.controller~=c.actor and card.health and card.health>0 and (card.type=='hero' or card.type=='creature' or card.type=='structure') then enemies[#enemies+1]=card.ref end
    end
    return api.perform('random',{choices=enemies},function(chosen)
     if not chosen.selected[1] then return api.finish() end
     return api.perform('attack',{attacker=c.hero,target=chosen.selected[1]},function(result) return attack(index+1) end)
    end)
   end)
  end
  return attack(1)
 end)
end}
