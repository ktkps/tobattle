return {api_version=2,run=function(c) return api.finish() end,handlers={attack_finished=function(c)
 if c.event.actor~=c.actor or not c.event.card or not refs.same(c.event.card.ref,c.hero) or c.event.values.skipped or not c.event.values.target then return api.finish() end
 local hit=0;for _,card in ipairs(c.objects) do if card.type=="weapon" and refs.same(card.ref,c.source) then hit=card.attack end end
 local amount=math.floor(hit/2);if amount<1 then return api.finish() end
 local actions={};for _,card in ipairs(c.objects) do if (card.type=="creature" or card.type=="hero") and card.zone=="play_area" and card.health>0 and card.controller~=c.actor and not refs.same(card.ref,c.event.values.target) then actions[#actions+1]={target=card.ref,kind="damage",amount=amount,data={["catalog:school"]="physical"}} end end
 if #actions==0 then return api.finish() end
 return api.perform("health_group",{actions=actions},function(result) return api.finish() end)
end}}
