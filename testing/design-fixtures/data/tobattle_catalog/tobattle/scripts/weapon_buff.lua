return {api_version=4,run=function(c)
 local function done() return api.finish() end
 local equipped=nil
 for _,card in ipairs(c.objects) do if card.type=="hero" and refs.same(card.ref,c.hero) then equipped=card.equipped_item end end
 for _,card in ipairs(c.objects) do
  if card.type=="item" and card.zone=="play_area" and card.controller==c.actor and card.durability>0 and equipped and refs.same(card.ref,equipped) then
   return api.perform("change_card",{target=card.ref,property="attack",operation="add",value=c.data["catalog:attack"] or 1},function(a)
    if not c.data["catalog:durability"] then return done() end
    return api.perform("change_card",{target=card.ref,property="durability",operation="add",value=c.data["catalog:durability"]},done)
   end)
  end
 end
 return done()
end}
