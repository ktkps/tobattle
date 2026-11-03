return function(context)
    local hits = {}
    for _, target in ipairs(context.targets) do
        hits[#hits + 1] = { target = target, amount = 3 }
    end
    return api.perform("damage", { targets = hits }, function(result)
        return api.finish()
    end)
end
