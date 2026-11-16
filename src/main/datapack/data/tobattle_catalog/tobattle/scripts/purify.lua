return {api_version=4,run=function(c)
    if not c.target then return api.finish() end
    return api.perform("configure_effects",{target=c.target,enabled=false,clear_modifiers=true,clear_behaviors=true,modifiers_allowed=false},function() return api.finish() end)
end}
