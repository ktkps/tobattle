return function(context)
    if context.actor ~= context.active_player then return api.finish() end
    return api.perform("change_resource", {
        resource = "token", token = "tobattle:supplies", operation = "add", value = 1
    }, function(result) return api.finish(result) end)
end
