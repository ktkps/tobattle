return {
    api_version=4,
    run = function(c)
        return api.perform("end_scope", {scope = "secret"}, function(ended)
            return api.perform("change_card", {target = c.source, property = "cleanup_allowed", operation = "set", value = false}, function(kept)
                return api.perform("change_card", {target = c.source, property = "tobattle:armed", operation = "set", value = true}, function(armed)
                    return api.perform("subscribe", {key = "armed", scope = "secret", event = "card_played", handler = "fire", condition = "enemy_creature"},
                        function(registered) return api.finish() end)
                end)
            end)
        end)
    end,
    conditions = {enemy_creature = function(c) return c.event.actor ~= c.actor and c.event.card.type == "creature" end},
    handlers = {fire = function(c)
        return api.perform("end_scope", {scope = "secret"}, function(ended)
            return api.perform("reveal_card", {target = c.source}, function(revealed)
                return api.perform("change_card", {target = c.source, property = "tobattle:armed", operation = "set", value = false}, function(disarmed)
                    return api.perform("damage", {targets = {{target = c.event.card.ref, amount = c.data["catalog:amount"]}}, data = {["catalog:school"] = "magical", ["tobattle:visual"] = {kind = "projectile", color = 10279679}}}, function(hit)
                        return api.perform("change_card", {target = c.source, property = "cleanup_allowed", operation = "set", value = true}, function(cleanup) return api.finish() end)
                    end)
                end)
            end)
        end)
    end}
}
