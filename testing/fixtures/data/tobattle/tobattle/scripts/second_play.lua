return {
    state = { plays = { type = "integer", default = 0 } },
    run = function(context)
        return api.perform("read_state", {}, function(state)
            local count = state.values.plays
            if context.event.kind == "turn_step" then
                if context.event.values.participant ~= context.actor or context.event.values.step ~= "refill"
                        or context.event.values.edge ~= "before" then return api.finish() end
                count = 0
            else
                if context.event.actor ~= context.actor then return api.finish() end
                count = count + 1
            end
            return api.perform("write_state", { revision = state.revision, set = { plays = count } }, function(written)
                if count ~= 2 then return api.finish() end
                return api.perform("change_card", { target = context.source, property = "attack", operation = "add", value = 1 }, function(grown)
                    return api.finish()
                end)
            end)
        end)
    end
}
