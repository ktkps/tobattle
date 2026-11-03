return {api_version=2,state={active={type="boolean",default=false}},run=function(c) return api.finish() end,conditions={attack_started=function(c)
 return c.event.actor==c.actor and c.event.card and refs.same(c.event.card.ref,c.hero) and not c.state.active
end},handlers={attack_started=function(c)
 return api.perform("read_state",{},function(state)
  return api.perform("write_state",{revision=state.revision,set={active=true}},function(written)
   return api.perform("attack",{attacker=c.hero},function(result)
    return api.perform("read_state",{},function(after) return api.perform("write_state",{revision=after.revision,set={active=false}},function(reset) return api.finish() end) end)
   end)
  end)
 end)
end}}
