return function(context)
    if context.event.controller ~= context.actor or context.event.values.status ~= "applied" then return api.finish() end
    return api.perform("change_card", { target = context.source, property = "attack", operation = "add", value = 1 }, function(result)
        return api.finish()
    end)
end
