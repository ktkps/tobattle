return {
    api_version = 2,
    state = { shield = { type = "integer", default = 0 } },
    run = function(context)
        return api.perform("read_state", {}, function(state)
            return api.perform("write_state", { revision = state.revision, set = { shield = state.values.shield + context.data["catalog:amount"] } }, function(written)
                return api.perform("subscribe", { key = "shield", event = "action_incoming", handler = "absorb", card_bound = false }, function(subscription)
                    if context.data["catalog:draw"] then
                        return api.perform("draw", {count = 1}, function(draw) return api.finish() end)
                    end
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
            return { amount = context.intent.amount - used, absorbed = used, reserve = { set = { shield = context.state.shield - used } } }
        end
    }
}
