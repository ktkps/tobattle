return function(context)
    return api.perform("query_cards", { participant = context.actor_ref, zones = { "discard" }, access = "own" }, function(query)
        local options = {}
        for _, card in ipairs(query.cards) do options[#options + 1] = card.ref end
        return api.perform("choose", { options = options, prompt = "Разыграйте карту из сброса бесплатно" }, function(choice)
            if not choice.selected[1] then return api.finish() end
            return api.perform("play_card", { target = choice.selected[1], from = { "discard" }, payment = "free" }, function(result)
                return api.finish()
            end)
        end)
    end)
end
