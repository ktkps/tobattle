-- This selector is an ordinary, replaceable datapack library, not a Java mechanic.
return {
    api_version = 2,
    run = function(c)
        local options = {}
        for _, card in ipairs(c.objects) do
            local side = c.data["catalog:side"] or "any"
            local kind = c.data["catalog:target_type"] or "character"
            if card.zone == "play_area" and (card.type == "creature" or card.type == "hero") and card.health > 0
                    and (kind == "character" or card.type == kind)
                    and (side == "any" or (side == "ally" and card.controller == c.actor)
                        or (side == "enemy" and card.controller ~= c.actor)) then
                options[#options + 1] = card.ref
            end
        end
        return options
    end
}
