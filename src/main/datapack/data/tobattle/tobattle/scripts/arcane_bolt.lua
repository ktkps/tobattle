return function(context)
    if not context.target then return api.finish() end
    return api.perform("damage", { targets = { { target = context.target, amount = 3 } } }, function(result)
        return api.finish(result)
    end)
end
