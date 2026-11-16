return {api_version=4,run=function(c)
    if c.actor~=c.active_player then return api.finish() end
    return api.perform("heal",{target=c.hero,amount=c.data["catalog:amount"]},function() return api.finish() end)
end}
