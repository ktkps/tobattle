-- Hypothetical variant for exercising a mid-effect choice, not a new deck card.
return function(context)
    return api.perform("draw", {
        player = context.controller,
        count = 2
    }, function(drawn)
        local options = {}
        for _, card in ipairs(drawn.received) do
            if card.zone == "hand" and refs.same(card.controller, context.controller) then
                options[#options + 1] = card.ref
            end
        end
        if #options == 0 then
            return api.finish({ changed = 0 })
        end
        return api.choose(options, function(selected)
            -- context and options survive; the earlier draw is never replayed.
            return api.perform("change_property", {
                targets = { selected },
                scope = { zone = "hand", controller = context.controller },
                property = "cost",
                operation = "add",
                value = -1,
                until_event = "battle_end"
            }, function(result)
                return api.finish(result)
            end)
        end)
    end)
end
