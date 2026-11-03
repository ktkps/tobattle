return {
    state = { shield = { type = "integer", default = 0 } },
    run = function(context)
        return api.perform("read_state", {}, function(state)
            return api.perform("write_state", { revision = state.revision, set = { shield = state.values.shield + 5 } }, function(written)
                return api.perform("subscribe", { key = "shield", event = "action_incoming", handler = "absorb", card_bound = false }, function(subscription)
                    return api.finish()
                end)
            end)
        end)
    end,
    handlers = {
        absorb = function(context)
            if context.intent.kind ~= "damage" or not refs.same(context.intent.target, context.hero)
                    or context.state.shield <= 0 then return { applies = false } end
            local used = math.min(context.state.shield, context.intent.amount)
            return { amount = context.intent.amount - used, reserve = { set = { shield = context.state.shield - used } } }
        end
    }
}
