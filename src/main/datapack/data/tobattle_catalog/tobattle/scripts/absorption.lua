return {api_version=4,run=function(c)
 return api.perform('change_card',{target=c.hero,property='armor',operation='add',value=c.data['catalog:amount']},function()
  if c.data['catalog:draw'] then return api.perform('draw',{count=1},function() return api.finish() end) end
  return api.finish()
 end)
end}
