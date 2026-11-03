return {
    run = function(context)
        return api.perform("end_scope", { scope = "secret" }, function(ended)
            return api.perform("change_card", { target = context.source, property = "cleanup_allowed", operation = "set", value = false }, function(kept)
                return api.perform("change_card", { target = context.source, property = "tobattle:armed", operation = "set", value = true }, function(armed)
                    return api.perform("subscribe", { key = "armed", scope = "secret", event = "card_played", handler = "counter",
                            condition = "enemy_spell" }, function(subscription)
                        return api.finish()
                    end)
                end)
            end)
        end)
    end,
    conditions = {
        enemy_spell = function(context)
            return context.event.actor ~= context.actor and context.event.card.type == "spell"
                    and context.event.values.intent ~= nil
        end
    },
    handlers = {
        counter = function(context)
            return api.perform("stop_action", { target = context.event.values.intent }, function(stopped)
                if stopped.status ~= "applied" then return api.finish() end
                return api.perform("end_scope", { scope = "secret" }, function(ended)
                    return api.perform("change_card", { target = context.source, property = "tobattle:armed", operation = "set", value = false }, function(disarmed)
                        return api.perform("reveal_card", { target = context.source }, function(revealed)
                            return api.perform("destroy", { target = context.event.card.ref }, function(destroyed)
                                return api.perform("change_card", { target = context.source, property = "cleanup_allowed", operation = "set", value = true }, function(cleanup)
                                    return api.finish()
                                end)
                            end)
                        end)
                    end)
                end)
            end)
        end
    }
}
