return {api_version=2,continuous_zones={'play_area'},run=function(c)
 local effects={}
 for _,card in ipairs(c.objects) do if card.type=='hero' and card.controller==c.actor and card.zone=='play_area' then
  effects[#effects+1]={key='extra_attack',target=card.ref,property='attack_count',operation='add',value=1}
 end end
 return effects
end}
