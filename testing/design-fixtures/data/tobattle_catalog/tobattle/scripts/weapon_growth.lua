return {api_version=2,run=function(c)
 if not c.event.card or not refs.same(c.event.card.ref,c.hero) or c.event.values.before<=c.event.values.after then return api.finish() end
 local weapon=nil;for _,card in ipairs(c.objects) do if card.type=="weapon" and card.controller==c.actor and card.zone=="play_area" and card.durability>0 then weapon=card.ref end end
 if not weapon then return api.finish() end
 return api.perform("change_card",{target=weapon,property="attack",operation="add",value=1},function(changed) return api.finish() end)
end}
