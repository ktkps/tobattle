return {
    api_version = 1,
    run = function(c)
        return api.perform("query_cards", {access = "rules"}, function(query)
            local pool = {}
            for _, card in ipairs(query.cards) do
                if card.type == "creature" and card.health > 0 then pool[#pool + 1] = card.ref end
            end
            return api.perform("random", {choices = pool}, function(random)
                if not random.selected[1] then return api.finish() end
                local victims = {}
                for _, ref in ipairs(pool) do
                    if not refs.same(ref, random.selected[1]) then victims[#victims + 1] = ref end
                end
                return api.perform("destroy_group", {targets = victims, departure = "default"}, function(deaths) return api.finish() end)
            end)
        end)
    end
}
