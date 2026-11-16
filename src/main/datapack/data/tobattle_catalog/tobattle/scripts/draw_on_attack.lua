return {api_version=4,run=function(c)
    if not c.event.card or not refs.same(c.event.card.ref,c.source) or c.event.values.skipped then return api.finish() end
    return api.perform("draw",{count=c.data["catalog:amount"]},function() return api.finish() end)
end}
