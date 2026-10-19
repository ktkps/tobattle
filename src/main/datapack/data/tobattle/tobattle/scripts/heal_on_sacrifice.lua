return function(context)
    if context.event.controller ~= context.actor then
        return api.finish()
    end
    return api.perform("heal", { target = context.hero, amount = 1 }, function(result)
        return api.finish(result)
    end)
end
