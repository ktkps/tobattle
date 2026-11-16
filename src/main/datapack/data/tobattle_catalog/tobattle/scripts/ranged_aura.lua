return {api_version=4,continuous_zones={"play_area"},run=function(c)
 local effects={}
 for _,card in ipairs(c.objects) do if card.controller==c.actor and card.zone=="play_area" then
  local ranged,weapon=false,false
  for _,tag in ipairs(card.tags) do if tag=="tobattle:weapon" then weapon=true end end
  if card.type=="item" and card.durability>0 and weapon or card.type=="creature" and card.health>0 then
   for _,tag in ipairs(card.tags) do if tag=="tobattle:ranged" then ranged=true end end
  end
  if ranged then effects[#effects+1]={key="ranged_attack",target=card.ref,property="attack",operation="add",value=c.data["catalog:amount"]} end
 end end
 return effects
end}
