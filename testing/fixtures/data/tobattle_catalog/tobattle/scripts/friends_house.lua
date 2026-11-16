return {api_version=4,run=function(c)
 local amount=c.event.kind=='building_upgraded' and c.event.values.added_levels or c.event.card.level
 return api.perform('change_resource',{resource='creature_limit',operation='add',value=amount},function(r) return api.finish() end)
end,conditions={self=function(c) return c.event.card and refs.same(c.event.card.ref,c.source) end}}
