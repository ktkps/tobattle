return {
 api_version=4,
 state={bonus={type="integer",default=0},left={type="boolean",default=false},last_intent={type="reference",optional=true}},
 run=function(c) return api.finish() end,
 conditions={
  entry=function(c) return c.event.card and refs.same(c.event.card.ref,c.source) end,
  upgrade=function(c) return not c.state.left and c.event.actor==c.actor and c.event.card and c.event.card.type=="structure" and c.event.card.definition=="tobattle_catalog:friends_house" end,
  left=function(c) return c.event.card and refs.same(c.event.card.ref,c.source) and c.event.from=="play_area" and c.event.to=="void" end
 },
 handlers={
  entry=function(c)
   return api.perform("read_state",{},function(s)
    return api.perform("write_state",{revision=s.revision,set={bonus=s.values.bonus+1}},function(w)
     return api.perform("change_resource",{resource="creature_limit",operation="add",value=1},function(r) return api.finish() end)
    end)
   end)
  end,
  copy=function(c)
   return api.perform("read_state",{},function(s)
    local intent=c.event.values.intent
    if s.values.last_intent and refs.same(s.values.last_intent,intent) then return api.finish() end
    local amount=c.event.card.level or 1
    return api.perform("write_state",{revision=s.revision,set={bonus=s.values.bonus+amount,last_intent=intent}},function(w)
     return api.perform("change_resource",{resource="creature_limit",operation="add",value=amount},function(r) return api.finish() end)
    end)
   end)
  end,
  left=function(c)
   return api.perform("read_state",{},function(s)
    if s.values.left then return api.finish() end
    return api.perform("write_state",{revision=s.revision,set={left=true}},function(w) return api.finish() end)
   end)
  end,
  expire=function(c)
   return api.perform("read_state",{},function(s)
    local amount=s.values.bonus
    if amount<=0 then return api.finish() end
    return api.perform("write_state",{revision=s.revision,set={bonus=0}},function(w)
     return api.perform("change_resource",{resource="creature_limit",operation="add",value=-amount},function(r) return api.finish() end)
    end)
   end)
  end
 }
}
