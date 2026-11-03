return {
    api_version = 2,
    run = function(c)
        local effects = {}
        for _, card in ipairs(c.objects) do
            if card.controller == c.actor then
                if c.data["catalog:aura"] == "quiet" and card.zone == "play_area" and card.type == "creature"
                        and card.health > 0 and not refs.same(card.ref, c.source) then
                    effects[#effects + 1] = {key = "attack", target = card.ref, property = "attack", operation = "add", value = 3}
                    effects[#effects + 1] = {key = "health", target = card.ref, property = "maximum_health", operation = "add", value = 3}
                elseif c.data["catalog:aura"] == "mentor" and card.type == "spell" and (card.zone == "hand" or card.zone == "draw") then
                    effects[#effects + 1] = {key = "cost", target = card.ref, property = "cost", operation = "add", value = -1}
                end
            end
        end
        return effects
    end
}
