return {
    state = { turns = { type = "integer", default = 2 } },
    run = function(context)
        if not context.target then return api.finish() end
        local health = 0
        for _, card in ipairs(context.objects) do
            if refs.same(card.ref, context.target) then health = card.health end
        end
        if health <= 0 then return api.finish() end
        return api.perform("create_card", { definition = "tobattle:linked_soul", zone = "play_area" }, function(created)
            if created.status ~= "applied" then return api.finish() end
            local soul = created.card
            return api.perform("change_card", { target = soul, property = "maximum_health", operation = "set", value = math.max(1, math.floor(health / 2)) }, function(sized)
                return api.perform("subscribe", { target = soul, key = "mirror", scope = "soul", event = "damage_resolved", handler = "mirror",
                        condition = "soul_hit", lifetime = "source", last_known = true,
                        parameters = { ["tobattle:linked_target"] = context.target } }, function(linked)
                    return api.perform("subscribe", { target = soul, key = "age", scope = "soul", event = "turn_step", handler = "age",
                            condition = "own_start", lifetime = "source" }, function(aging)
                        return api.finish()
                    end)
                end)
            end)
        end)
    end,
    conditions = {
        soul_hit = function(context)
            if not context.event.card or not refs.same(context.event.card.ref, context.source) or context.event.values.amount <= 0 then return false end
            local path = context.event.values.data["tobattle:soul_path"] or {}
            for _, source in ipairs(path) do if refs.same(source, context.source) then return false end end
            return true
        end,
        own_start = function(context)
            return context.event.values.participant == context.actor and context.event.values.step == "refill" and context.event.values.edge == "before"
        end
    },
    handlers = {
        mirror = function(context)
            local path = {}
            for _, source in ipairs(context.event.values.data["tobattle:soul_path"] or {}) do path[#path + 1] = source end
            path[#path + 1] = context.source
            return api.perform("damage", { targets = { { target = context.data["tobattle:linked_target"], amount = context.event.values.amount } },
                    data = { ["tobattle:soul_path"] = path } }, function(hit)
                return api.finish()
            end)
        end,
        age = function(context)
            return api.perform("read_state", {}, function(state)
                local remaining = state.values.turns - 1
                return api.perform("write_state", { revision = state.revision, set = { turns = remaining } }, function(written)
                    if remaining > 0 then return api.finish() end
                    return api.perform("end_scope", { scope = "soul" }, function(ended)
                        return api.perform("destroy", { target = context.source }, function(destroyed) return api.finish() end)
                    end)
                end)
            end)
        end
    }
}
