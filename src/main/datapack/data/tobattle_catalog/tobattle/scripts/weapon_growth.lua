return {api_version=4,run=function(c)
 if not c.event.card or not refs.same(c.event.card.ref,c.hero) or (c.event.values.received or 0)<=0 then return api.finish() end
 return api.perform('change_card',{target=c.source,property='attack',operation='add',value=1},function(changed) return api.finish() end)
end}
