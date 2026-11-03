return {
    api_version = 2,
    run = function(c)
        return api.perform("query_cards", {participant = c.actor_ref, zones = {"draw"}, access = "own"}, function(query)
            local pool = {}
            for _, card in ipairs(query.cards) do if card.type == "weapon" then pool[#pool + 1] = card.ref end end
            return api.perform("random", {choices = pool}, function(random)
                if not random.selected[1] then return api.finish() end
                return api.perform("draw", {count = 1, target = random.selected[1]}, function(draw)
                    if not draw.received[1] then return api.finish() end
                    local discount=c.data["catalog:discount"]
                    if discount==nil then discount=1 end
                    if discount==0 then return api.finish() end
                    return api.perform("change_card", {target = draw.received[1], property = "cost", operation = "add", value = -discount},
                        function(changed) return api.finish() end)
                end)
            end)
        end)
    end
}
