return {
 api_version=4,
 run=function(c)
  if not c.target then return api.finish() end
  return api.perform("change_card",{target=c.target,property="attack",operation="add",value=2},function(a)
   return api.perform("change_card",{target=c.target,property="maximum_health",operation="add",value=2},function(h)
    return api.perform("subscribe",{key="expire",event="turn_step",handler="expire",condition="own_start",once=true,card_bound=false,
     parameters={["catalog:target"]=c.target}},function(s) return api.finish() end)
   end)
  end)
 end,
 conditions={own_start=function(c) return c.event.values.participant==c.actor and c.event.values.step=="refill" and c.event.values.edge=="before" end},
 handlers={expire=function(c) return api.perform("destroy",{target=c.data["catalog:target"]},function(d) return api.finish() end) end}
}
