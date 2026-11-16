return {
 api_version=4,
 run=function(c)
  if not c.target then return api.finish() end
  local health=0
  for _,card in ipairs(c.objects) do if refs.same(card.ref,c.target) then health=math.floor(card.health/2) end end
  return api.perform("create_card",{definition="tobattle_catalog:linked_soul",participant=c.opponent_ref,zone="play_area"},function(created)
   if created.status~="applied" then return api.finish() end
   local soul=created.card
   return api.perform("copy_appearance",{target=soul,original=c.target,name_prefix="Душа "},function(appearance)
    local listeners={
     {key="mirror",event="damage_resolved",handler="mirror",condition="soul_hit",last_known=true},
     {key="expire",event="turn_step",handler="expire",condition="caster_start"},
     {key="original_left",event="zone_changed",handler="expire",condition="original_left"}
    }
    local function subscribe(index)
     local entry=listeners[index]
     if not entry then
      return api.perform("change_card",{target=soul,property="maximum_health",operation="set",value=health},function(sized) return api.finish() end)
     end
     entry.target=soul;entry.lifetime="source"
     entry.parameters={["catalog:original"]=c.target,["catalog:caster"]=c.actor,["catalog:created_turn"]=c.turn}
     return api.perform("subscribe",entry,function(s) return subscribe(index+1) end)
    end
    return subscribe(1)
   end)
  end)
 end,
 conditions={
  soul_hit=function(c)
   if not c.event.card or not refs.same(c.event.card.ref,c.source) or c.event.values.amount<=0 then return false end
   for _,source in ipairs(c.event.values.data["tobattle:soul_path"] or {}) do if refs.same(source,c.source) then return false end end
   return true
  end,
  original_left=function(c) return c.event.card and refs.same(c.event.card.ref,c.data["catalog:original"]) and c.event.from=="play_area" and c.event.to~="play_area" end,
  caster_start=function(c) return c.event.values.participant==c.data["catalog:caster"] and c.turn>c.data["catalog:created_turn"] and c.event.values.step=="refill" and c.event.values.edge=="before" end
 },
 handlers={
  mirror=function(c)
   local path={}
   for _,source in ipairs(c.event.values.data["tobattle:soul_path"] or {}) do path[#path+1]=source end
   path[#path+1]=c.source
   return api.perform("damage",{targets={{target=c.data["catalog:original"],amount=c.event.values.amount}},data={["tobattle:soul_path"]=path}},function(d) return api.finish() end)
  end,
  expire=function(c)
   return api.perform("change_health_group",{changes={{target=c.source,operation="set",value=0}}},function(h) return api.finish() end)
  end
 }
}
