return {api_version=4,run=function(c)
 return api.perform('query_cards',{access='rules'},function(query)
  local targets={}
  for _,card in ipairs(query.cards) do
   local eligible=c.data['catalog:area']=='creatures' and card.type=='creature'
   if c.data['catalog:area']=='wounded_enemies' then eligible=card.controller~=c.actor and (card.type=='creature' or card.type=='hero' or card.type=='structure') and card.health<card.maximum_health end
   if eligible and card.health>0 then targets[#targets+1]={target=card.ref,amount=c.data['catalog:amount']} end
  end
  return api.perform('damage',{targets=targets,data={['catalog:school']='magical',['tobattle:visual']={kind='wave',color=10279679}}},function(hit) return api.finish() end)
 end)
end}
