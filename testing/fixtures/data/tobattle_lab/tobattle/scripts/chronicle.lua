return {
    api_version = 2,
    state = {activations = {type = "integer", default = 0}},
    run = function(c)
        if c.trigger == "PLAY" then
            return api.perform("modify_card", {target = c.source, property = "maximum_health", operation = "add", value = 2,
                duration = {kind = "boundary", participant = c.actor_ref, edge = "turn_start", count = 2}}, function(grown) return api.finish() end)
        end
        if c.event.values.participant ~= c.actor or c.event.values.step ~= "refill" or c.event.values.edge ~= "before" then return api.finish() end
        return api.perform("read_state", {}, function(state)
            local count = state.values.activations + 1
            return api.perform("write_state", {revision = state.revision, set = {activations = count}}, function(written)
                return api.perform("change_card", {target = c.source, property = "attack", operation = "add", value = count}, function(grown) return api.finish() end)
            end)
        end)
    end
}
