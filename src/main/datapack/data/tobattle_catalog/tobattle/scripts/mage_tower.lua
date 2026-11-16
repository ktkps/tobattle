return {api_version=4,run=function(c)
 if c.active_player~=c.actor then return api.finish() end
 local spells={};for _,card in ipairs(c.objects) do if card.type=="spell" and card.zone=="hand" and card.controller==c.actor then spells[#spells+1]=card.ref end end
 return api.perform("random",{choices=spells,count=c.data["catalog:amount"]},function(choice)
  local function discount(i)
   if not choice.selected[i] then return api.finish() end
   return api.perform("change_card",{target=choice.selected[i],property="cost",operation="add",value=-c.data["catalog:discount"]},function() return discount(i+1) end)
  end
  return discount(1)
 end)
end}
