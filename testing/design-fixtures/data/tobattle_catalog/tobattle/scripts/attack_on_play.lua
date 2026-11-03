return {api_version=2,run=function(c)
 return api.perform("attack",{attacker=c.hero},function(result) return api.finish() end)
end}
