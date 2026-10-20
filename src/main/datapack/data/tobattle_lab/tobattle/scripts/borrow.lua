return {
    api_version = 1,
    run = function(c)
        if not c.target then return api.finish() end
        return api.perform("change_controller", {target = c.target, participant = c.actor_ref}, function(controlled)
            if controlled.status ~= "applied" then return api.finish() end
            return api.perform("modify_card", {target = c.target, property = "attack", operation = "add", value = 2,
                duration = {kind = "boundary", edge = "turn_start", participant = c.actor_ref, count = 1}}, function(granted)
                return api.perform("copy_card", {target = c.target, zone = "hand"}, function(copy) return api.finish() end)
            end)
        end)
    end
}
