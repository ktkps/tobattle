return function(context)
    local source, count = nil, 0
    for _, card in ipairs(context.objects) do
        if refs.same(card.ref, context.source) then source = card end
    end
    for _, card in ipairs(context.objects) do
        if card.zone == "play_area" and card.controller == context.actor and card.properties["tobattle:armed"] then
            count = count + 1
            if source and card.definition == source.definition then return false end
        end
    end
    return count < 5
end
