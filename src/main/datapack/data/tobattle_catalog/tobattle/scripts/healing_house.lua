return {api_version=4,run=function(c)
 if c.active_player~=c.actor then return api.finish() end
 local actions={};for _,card in ipairs(c.objects) do if card.type=="creature" and card.controller==c.actor and card.zone=="play_area" and card.health>0 then actions[#actions+1]={target=card.ref,kind="heal",amount=c.data["catalog:amount"]} end end
 return api.perform("health_group",{actions=actions},function(done) return api.finish() end)
end}
