return function(context)
    if context.event.controller ~= context.actor or context.event.card.type ~= "spell"
            or context.event.values.status ~= "applied" then return api.finish() end
    local selected = false
    for _, target in ipairs(context.event.values.targets) do
        if refs.same(target, context.source) then selected = true end
    end
    if not selected then return api.finish() end
    return api.perform("invoke_effect", { source = context.event.card.ref, hook = "play", targets = context.event.values.targets }, function(repeated)
        return api.finish()
    end)
end
