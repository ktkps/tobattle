return {
    api_version = 1,
    run = function(c)
        return api.perform("end_scope", {scope = "conversion"}, function(ended)
            return api.perform("subscribe", {key = "conversion", scope = "conversion", event = "action_replace", handler = "convert", active = "same_turn",
                card_bound = false, parameters = {["catalog:turn"] = c.turn}}, function(registered) return api.finish() end)
        end)
    end,
    conditions = {same_turn = function(c) return c.turn == c.data["catalog:turn"] end},
    handlers = {convert = function(c)
        if c.intent.kind ~= "heal" or not refs.same(c.intent.actor, c.actor_ref) then return {applies = false} end
        return {kind = "damage"}
    end}
}
