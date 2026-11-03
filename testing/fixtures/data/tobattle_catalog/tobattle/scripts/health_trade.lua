return {
    api_version = 2,
    run = function(c)
        local function restore()
            return api.perform("query_cards", {participant = c.actor_ref}, function(query)
                local changes = {}
                for _, card in ipairs(query.cards) do
                    if (card.type == "creature" or card.type == "hero") and card.health > 0 then changes[#changes + 1] = {target = card.ref, operation = "add", value = 1} end
                end
                return api.perform("change_health_group", {changes = changes}, function(changed) return api.finish() end)
            end)
        end
        if not c.target then return restore() end
        return api.perform("change_card", {target = c.target, property = "maximum_health", operation = "add", value = -2}, restore)
    end
}
