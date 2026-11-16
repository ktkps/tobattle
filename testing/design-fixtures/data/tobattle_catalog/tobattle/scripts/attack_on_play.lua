return {api_version=4,run=function(c)
 return api.perform("attack",{attacker=c.hero},function(result) return api.finish() end)
end}
