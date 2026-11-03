return {api_version=2,run=function(c)
 local modifiers={}
 for _,card in ipairs(c.objects) do
  if card.controller==c.actor and card.type=='spell' and card.zone=='hand' then
   modifiers[#modifiers+1]={key='spell_cost',target=card.ref,property='cost',operation='divide_ceiling',value=2}
  end
 end
 return modifiers
end}
