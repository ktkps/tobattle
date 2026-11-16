return {api_version=4,state={bonus={type="integer",default=1}},run=function(c) return api.finish() end,handlers={action_outgoing=function(c)
 if c.intent.kind~="heal" or not refs.same(c.intent.actor,c.actor_ref) then return {applies=false} end
 return {amount=c.intent.amount+c.state.bonus}
end,attack_finished=function(c)
 if c.event.actor~=c.actor or not c.event.card or not refs.same(c.event.card.ref,c.hero) then return api.finish() end
 return api.perform("read_state",{},function(state) return api.perform("write_state",{revision=state.revision,set={bonus=state.values.bonus+1}},function(written) return api.finish() end) end)
end}}
