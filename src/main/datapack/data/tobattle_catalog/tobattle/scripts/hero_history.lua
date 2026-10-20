return {
    api_version = 1,
    run = function(c)
        if c.event.kind == "turn_step" then
            if c.event.values.step ~= "refill" or c.event.values.edge ~= "before" then return api.finish() end
            return api.perform("change_card", {target = c.hero, property = "catalog:health_lost", operation = "set", value = 0}, function(reset) return api.finish() end)
        end
        if not c.event.card or not refs.same(c.event.card.ref, c.hero) or c.event.values.before <= c.event.values.after then return api.finish() end
        return api.perform("change_card", {target = c.hero, property = "catalog:health_lost", operation = "add",
            value = c.event.values.before - c.event.values.after}, function(recorded) return api.finish() end)
    end
}
