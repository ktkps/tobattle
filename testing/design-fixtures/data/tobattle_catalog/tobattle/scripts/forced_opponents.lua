return {
 api_version=2,
 state={shield={type="integer",default=0}},
 run=function(c)
  return api.perform("modify_card",{target=c.hero,property="target_priority",operation="add",value=1,
   duration={kind="boundary",participant=c.actor_ref,edge="turn_start",count=1}},function(provoke)
   return api.perform("read_state",{},function(s)
    return api.perform("write_state",{revision=s.revision,set={shield=s.values.shield+2}},function(w)
     return api.perform("subscribe",{key="shield",event="action_incoming",handler="absorb",card_bound=false},function(r) return api.finish() end)
    end)
   end)
  end)
 end,
 handlers={absorb=function(c)
  if c.intent.kind~="damage" or not refs.same(c.intent.target,c.hero) or c.state.shield<=0 then return {applies=false} end
  local used=math.min(c.state.shield,c.intent.amount)
  return {amount=c.intent.amount-used,reserve={set={shield=c.state.shield-used}}}
 end}
}
