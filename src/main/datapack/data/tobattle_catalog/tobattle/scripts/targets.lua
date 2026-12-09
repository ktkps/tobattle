-- This selector is an ordinary, replaceable datapack library, not a Java mechanic.
return {
    api_version=4,
    run = function(c)
        local options = {}
        for _, card in ipairs(c.objects) do
            local has_tag = c.data["catalog:required_tag"] == nil
            for _, tag in ipairs(card.tags or {}) do if tag == c.data["catalog:required_tag"] then has_tag = true end end
            local side = c.data["catalog:side"] or "any"
            local kind = c.data["catalog:target_type"] or "character"
            if card.zone == "play_area" and card.alive and has_tag
                    and (kind == "character" and (card.type == "creature" or card.type == "hero") or card.type == kind)
                    and (side == "any" or (side == "ally" and card.controller == c.actor)
                        or (side == "enemy" and card.controller ~= c.actor)) then
                options[#options + 1] = card.ref
            end
        end
        return options
    end
}
