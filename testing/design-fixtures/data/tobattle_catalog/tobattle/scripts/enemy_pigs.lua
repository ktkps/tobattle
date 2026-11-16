return {api_version=4,requires={definitions={'tobattle_catalog:angry_pig'}},run=function(c)
 local function summon(index)
  if index>2 then return api.finish() end
  return api.perform('create_card',{definition='tobattle_catalog:angry_pig',participant=c.opponent_ref,zone='play_area'},function(result) return summon(index+1) end)
 end
 return summon(1)
end}
