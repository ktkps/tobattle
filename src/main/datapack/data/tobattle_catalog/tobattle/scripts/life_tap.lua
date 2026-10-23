return {
    api_version = 2,
    run = function(c)
        return api.perform("query_cards", {access = "rules"}, function(query)
            local changes = {}
            for _, card in ipairs(query.cards) do
                if (card.type == "creature" or card.type == "hero") and card.health > 0 then changes[#changes + 1] = {target = card.ref, operation = "add", value = -1} end
            end
            return api.perform("change_health_group", {changes = changes}, function(changed)
                local count = 0
                for _, result in ipairs(changed.results) do if result.amount < 0 then count = count + 1 end end
                local function discount(index)
                    if index > count then return api.finish() end
                    return api.perform("query_cards", {participant = c.actor_ref, zones = {"hand"}}, function(hand)
                        local options = {}
                        for _, card in ipairs(hand.cards) do
                            if card.type == "spell" and card.cost > 0 then options[#options + 1] = card.ref end
                        end
                        return api.perform("random", {choices = options}, function(random)
                            if not random.selected[1] then return api.finish() end
                            return api.perform("change_card", {target = random.selected[1], property = "cost", operation = "add", value = -1},
                                function(result) return discount(index + 1) end)
                        end)
                    end)
                end
                return discount(1)
            end)
        end)
    end
}
