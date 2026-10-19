-- This file defines the composition. Java does not select behavior by card ID.
return function(context)
    return api.perform("draw", {
        player = context.controller,
        count = 2
    }, function(drawn)
        local targets = {}
        -- Only direct receipts supplied by the authoritative host are considered.
        -- The host will recheck the scope against live state when applying the action.
        for _, card in ipairs(drawn.received) do
            targets[#targets + 1] = card.ref
        end
        if #targets == 0 then
            return api.finish({ changed = 0 })
        end
        return api.perform("change_property", {
            targets = targets,
            scope = { zone = "hand", controller = context.controller },
            property = "cost",
            operation = "add",
            value = -1,
            until_event = "battle_end"
        }, function(result)
            return api.finish(result)
        end)
    end)
end
