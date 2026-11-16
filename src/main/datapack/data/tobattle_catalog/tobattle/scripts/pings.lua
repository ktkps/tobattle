return {
    api_version=4,
    run = function(c)
        local function ping(index)
            if index > 3 then return api.finish() end
            return api.perform("query_cards", {participant = c.opponent_ref, access = "rules"}, function(query)
                local pool = {}
                for _, card in ipairs(query.cards) do
                    if (card.type == "creature" or card.type == "hero") and card.health > 0 then pool[#pool + 1] = card.ref end
                end
                return api.perform("random", {choices = pool}, function(random)
                    if not random.selected[1] then return api.finish() end
                    return api.perform("damage", {targets = {{target = random.selected[1], amount = 1}},
                        data = {["catalog:school"] = "magical", ["tobattle:visual"] = {kind = "projectile", color = 10279679}}}, function(hit) return ping(index + 1) end)
                end)
            end)
        end
        return ping(1)
    end
}
