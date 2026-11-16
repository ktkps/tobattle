return {api_version=4,run=function(c)
 local duration={kind='boundary',participant=c.actor_ref,edge='turn_start',count=1}
 return api.perform('modify_card',{target=c.hero,property='target_priority',operation='add',value=1,duration=duration},function()
  return api.perform('modify_card',{target=c.hero,property='armor',operation='add',value=5,duration=duration},function() return api.finish() end)
 end)
end}
