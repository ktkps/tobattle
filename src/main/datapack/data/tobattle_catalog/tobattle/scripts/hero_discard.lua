local function discard(c)
    return api.perform("read_state", {}, function(state)
        if state.values.last_turn == c.turn then return api.finish() end
        return api.perform("write_state", {revision = state.revision, set = {last_turn = c.turn}}, function(written)
            return api.perform("query_cards", {participant = c.opponent_ref, zones = {"hand"}, access = "rules"}, function(query)
                local choices = {}
                for _, card in ipairs(query.cards) do choices[#choices + 1] = card.ref end
                return api.perform("random", {choices = choices}, function(chosen)
                    if not chosen.selected[1] then return api.finish() end
                    return api.perform("discard", {target = chosen.selected[1]}, function(result) return api.finish() end)
                end)
            end)
        end)
    end)
end

return {
    api_version = 4,
    state = {last_turn = {type = "string", default = ""}},
    conditions = {
        enemy_hero = function(c)
            if c.event.values.skipped or not c.event.card or not refs.same(c.event.card.ref, c.source) then return false end
            for _, card in ipairs(c.objects) do
                if refs.same(card.ref, c.event.values.target) then
                    return card.type == "hero" and card.controller ~= c.actor
                end
            end
            return false
        end
    },
    run = discard,
    handlers = {discard = discard}
}
