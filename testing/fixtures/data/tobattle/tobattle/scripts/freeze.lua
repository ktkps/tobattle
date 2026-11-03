return function(context)
    if not context.target then return api.finish() end
    return api.perform("modify_card", { target = context.target, property = "attack_allowed", operation = "deny", value = true,
            duration = { kind = "boundary", edge = "turn_start", participant = context.actor_ref, count = 1 } }, function(result)
        return api.finish()
    end)
end
