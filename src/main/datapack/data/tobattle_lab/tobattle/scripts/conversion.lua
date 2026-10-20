return {
    api_version = 1,
    state = {fired = {type = "boolean", default = false}},
    run = function(c)
        return api.perform("end_scope", {scope = "conversion"}, function(ended)
            return api.perform("read_state", {}, function(state)
                return api.perform("write_state", {revision = state.revision, set = {fired = false}}, function(reset)
                    return api.perform("change_card", {target = c.source, property = "cleanup_allowed", operation = "set", value = false}, function(kept)
                        return api.perform("subscribe", {key = "replace", scope = "conversion", event = "action_replace", handler = "replace"}, function(replace)
                            return api.perform("subscribe", {key = "reveal", scope = "conversion", event = "action_resolved", handler = "reveal", condition = "fired"},
                                function(reveal) return api.finish() end)
                        end)
                    end)
                end)
            end)
        end)
    end,
    conditions = {fired = function(c)
        return c.state.fired and c.event.card and refs.same(c.event.card.ref, c.hero)
            and c.event.values.original_kind == "heal" and c.event.values.kind == "damage"
    end},
    handlers = {
        replace = function(c)
            if c.state.fired or c.intent.kind ~= "heal" or not refs.same(c.intent.target, c.hero) then return {applies = false} end
            return {kind = "damage", reserve = {set = {fired = true}}}
        end,
        reveal = function(c)
            return api.perform("end_scope", {scope = "conversion"}, function(ended)
                return api.perform("reveal_card", {target = c.source}, function(revealed)
                    return api.perform("change_card", {target = c.source, property = "cleanup_allowed", operation = "set", value = true}, function(cleanup) return api.finish() end)
                end)
            end)
        end
    }
}
