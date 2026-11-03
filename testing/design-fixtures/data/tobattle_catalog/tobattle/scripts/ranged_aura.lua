return {api_version=2,continuous_zones={"play_area"},run=function(c)
 local effects={}
 for _,card in ipairs(c.objects) do if card.controller==c.actor and card.zone=="play_area" then
  local ranged=false
  if card.type=="weapon" and card.durability>0 or card.type=="creature" and card.health>0 then
   for _,tag in ipairs(card.tags) do if tag=="tobattle:ranged" then ranged=true end end
  end
  if ranged then effects[#effects+1]={key="ranged_attack",target=card.ref,property="attack",operation="add",value=2} end
 end end
 return effects
end}
