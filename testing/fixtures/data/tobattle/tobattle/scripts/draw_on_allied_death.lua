return function(context)
    if context.event.controller ~= context.actor or refs.same(context.source, context.event.card.ref) then
        return api.finish()
    end
    return api.perform("draw", { count = 1 }, function(result)
        return api.finish(result)
    end)
end
