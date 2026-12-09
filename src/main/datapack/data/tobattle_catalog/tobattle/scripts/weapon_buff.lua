return {api_version=4,run=function(c)
 local target
 if c.data["catalog:recipient"]=="selected" then
  target=c.target
 elseif c.data["catalog:recipient"]=="equipped" then
  for _,card in ipairs(c.objects) do
   if card.type=="hero" and refs.same(card.ref,c.hero) then target=card.equipped_item end
  end
 else error("Unknown weapon buff recipient") end
 if not target then return api.finish() end
 return api.perform("change_card",{target=target,property="attack",operation="add",value=c.data["catalog:attack"]},function()
  if not c.data["catalog:durability"] then return api.finish() end
  return api.perform("change_card",{target=target,property="durability",operation="add",value=c.data["catalog:durability"]},function() return api.finish() end)
 end)
end}
