return {
    api_version = 4,
    state = {turns = {type = "integer", default = 0}},
    run = function(c)
        if c.actor ~= c.active_player then return api.finish() end
        return api.perform("read_state", {}, function(state)
            local turns = state.values.turns + 1
            return api.perform("write_state", {revision = state.revision, set = {turns = turns}}, function(written)
                if turns % c.data["catalog:period"] ~= 0 then return api.finish() end
                return api.perform("draw", {count = c.data["catalog:amount"]}, function(result) return api.finish() end)
            end)
        end)
    end
}
