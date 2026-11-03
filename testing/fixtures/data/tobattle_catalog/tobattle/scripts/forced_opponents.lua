return {
    api_version = 2,
    run = function(c)
        return api.perform("query_cards", {participant = c.opponent_ref, access = "rules"}, function(query)
            local pool = {}
            for _, card in ipairs(query.cards) do
                if (card.type == "creature" or card.type == "hero") and card.health > 0 then pool[#pool + 1] = card.ref end
            end
            return api.perform("random", {choices = pool, count = math.min(2, #pool)}, function(random)
                local function attack(index)
                    if not random.selected[index] then return api.finish() end
                    return api.perform("attack", {attacker = random.selected[index], target = c.hero}, function(result)
                        if result.status ~= "applied" then return attack(index + 1) end
                        return api.perform("change_resource", {resource = "token", token = "tobattle:resolve", operation = "add", value = 4},
                            function(gained) return attack(index + 1) end)
                    end)
                end
                return attack(1)
            end)
        end)
    end
}
