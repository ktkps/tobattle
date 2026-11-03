return {
    api_version = 2,
    run = function(c)
        return api.perform("end_scope", {scope = "secret"}, function(ended)
            return api.perform("change_card", {target = c.source, property = "cleanup_allowed", operation = "set", value = false}, function(kept)
                return api.perform("change_card", {target = c.source, property = "tobattle:armed", operation = "set", value = true}, function(armed)
                    return api.perform("subscribe", {key = "armed", scope = "secret", event = "creature_died", handler = "equip", condition = "enemy_kill"},
                        function(registered) return api.finish() end)
                end)
            end)
        end)
    end,
    conditions = {enemy_kill = function(c) return c.event.controller == c.actor and c.event.actor ~= c.actor end},
    handlers = {equip = function(c)
        return api.perform("end_scope", {scope = "secret"}, function(ended)
            return api.perform("reveal_card", {target = c.source}, function(revealed)
                return api.perform("change_card", {target = c.source, property = "tobattle:armed", operation = "set", value = false}, function(disarmed)
                    return api.perform("change_card", {target = c.source, property = "cleanup_allowed", operation = "set", value = true}, function(cleanup)
                        return api.perform("query_cards", {participant = c.actor_ref, zones = {"hand"}}, function(hand)
                            local pool = {}
                            for _, card in ipairs(hand.cards) do if card.type == "weapon" then pool[#pool + 1] = card.ref end end
                            return api.perform("random", {choices = pool}, function(random)
                                if not random.selected[1] then return api.finish() end
                                return api.perform("play_card", {target = random.selected[1], from = {"hand"}, payment = "normal"}, function(played) return api.finish() end)
                            end)
                        end)
                    end)
                end)
            end)
        end)
    end}
}
