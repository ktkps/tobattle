return {api_version=4,run=function(c)
 return api.perform('modify_resource',{resource='creature_limit',value=c.data['catalog:amount'],recipient='controller',per_level=true,
  duration={kind='source',source_zones={'play_area'}}},function(r) return api.finish() end)
end,conditions={self=function(c) return c.event.card and refs.same(c.event.card.ref,c.source) end}}
