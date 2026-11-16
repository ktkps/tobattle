return {
 api_version=4,
 requires={programs={'tobattle_catalog:spell_cost_halving'}},
 run=function(c)
  return api.perform('provide_modifiers',{program='tobattle_catalog:spell_cost_halving',duration={kind='turn_end'}},function(effect)
   if effect.status~='applied' then return api.finish() end
   return api.perform('subscribe',{key='payment',event='card_paid',handler='payment',condition='own_spell',card_bound=false,while_modifier=effect.modifier},function(payment) return api.finish() end)
  end)
 end,
 conditions={own_spell=function(c) return c.event.card and c.event.card.controller==c.actor and c.event.card.type=='spell' end},
 handlers={payment=function(c)
  local amount=c.event.values.paid
  if amount<=0 then return api.finish() end
  local health
  for _,card in ipairs(c.objects) do if refs.same(card.ref,c.hero) then health=card.health end end
  return api.perform('change_card',{target=c.hero,property='maximum_health',operation='add',value=-amount},function(maximum)
   return api.perform('change_health_group',{changes={{target=c.hero,operation='set',value=health-amount}}},function(changed) return api.finish() end)
  end)
 end}
}
