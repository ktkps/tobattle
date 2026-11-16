return {api_version=4,state={serial={type='integer',default=0}},
 run=function(c)
  return api.perform('query_cards',{access='rules'},function(query)
   local changes={}
   for _,card in ipairs(query.cards) do
    if card.health and card.health>0 and (card.type=='hero' or card.type=='creature' or card.type=='structure') then
     changes[#changes+1]={target=card.ref,operation='set',value=math.ceil(card.health/2)}
    end
   end
   return api.perform('change_health_group',{changes=changes},function(changed)
    local restoration={}
    for _,result in ipairs(changed.results) do if result.amount<0 then restoration[#restoration+1]={target=result.target,amount=-result.amount} end end
    return api.perform('read_state',{},function(state)
     local serial=state.values.serial+1
     return api.perform('write_state',{revision=state.revision,set={serial=serial}},function(written)
      return api.perform('subscribe',{key='restore/'..serial,event='turn_step',handler='restore',condition='own_end',once=true,card_bound=false,parameters={['catalog:restoration']=restoration}},function(sub) return api.finish() end)
     end)
    end)
   end)
  end)
 end,
 conditions={own_end=function(c) return c.event.values.participant==c.actor and c.event.values.step=='end_effects' and c.event.values.edge=='after' end},
 handlers={restore=function(c)
  return api.perform('query_cards',{access='rules'},function(query)
   local changes={}
   for _,restore in ipairs(c.data['catalog:restoration']) do
    for _,card in ipairs(query.cards) do if refs.same(card.ref,restore.target) and card.health>0 then changes[#changes+1]={target=card.ref,operation='add',value=restore.amount} end end
   end
   return api.perform('change_health_group',{changes=changes},function(changed) return api.finish() end)
  end)
 end}}

