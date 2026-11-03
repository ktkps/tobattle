return {
 api_version=2,state={shield={type='integer',default=0}},
 run=function(c)
  return api.perform('modify_card',{target=c.hero,property='target_priority',operation='add',value=1,duration={kind='boundary',participant=c.actor_ref,edge='turn_start',count=1}},function(provoked)
   return api.perform('read_state',{},function(state)
    return api.perform('write_state',{revision=state.revision,set={shield=state.values.shield+5}},function(written)
     return api.perform('subscribe',{key='shield',event='action_incoming',handler='absorb',card_bound=false},function(shield)
      return api.perform('subscribe',{key='expiry',event='turn_step',handler='expire',condition='own_start',once=true,card_bound=false},function(expiry) return api.finish() end)
     end)
    end)
   end)
  end)
 end,
 conditions={own_start=function(c) return c.event.values.participant==c.actor and c.event.values.step=='start_effects' and c.event.values.edge=='before' end},
 handlers={
  absorb=function(c)
   if c.intent.kind~='damage' or not refs.same(c.intent.target,c.hero) or c.state.shield<=0 then return {applies=false} end
   local used=math.min(c.state.shield,c.intent.amount)
   return {amount=c.intent.amount-used,absorbed=used,reserve={set={shield=c.state.shield-used}}}
  end,
  expire=function(c)
   return api.perform('read_state',{},function(state)
    return api.perform('write_state',{revision=state.revision,set={shield=0}},function(written) return api.finish() end)
   end)
  end
 }
}
