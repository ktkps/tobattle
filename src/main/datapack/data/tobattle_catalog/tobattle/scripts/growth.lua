return {
    api_version = 2,
    run = function(c)
        if c.data["catalog:growth"] == "spell" then
            if c.event.actor ~= c.actor or c.event.card.type ~= "spell" then return api.finish() end
        elseif c.data["catalog:growth"] == "hero_loss" then
            if not c.event.card or not refs.same(c.event.card.ref, c.hero)
                    or c.event.values.before <= c.event.values.after then return api.finish() end
        end
        return api.perform("change_card", {target = c.source, property = "attack", operation = "add",
                value = c.data["catalog:attack_growth"]}, function(attack)
            if not c.data["catalog:health_growth"] then return api.finish() end
            return api.perform("change_card", {target = c.source, property = "maximum_health", operation = "add",
                value = c.data["catalog:health_growth"]}, function(health) return api.finish() end)
        end)
    end
}
