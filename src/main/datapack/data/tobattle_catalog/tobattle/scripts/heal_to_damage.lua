return {
    api_version = 2,
    run = function(c)
        return api.perform("subscribe", {key = "enemy_healing_to_damage", scope = "hero", event = "action_replace",
            handler = "convert", condition = "enemy_heal", zones = {"play_area"}, lifetime = "source"},
            function(registered) return api.finish() end)
    end,
    conditions = {enemy_heal = function(c)
        if c.intent.kind ~= "heal" or not refs.same(c.intent.actor, c.actor_ref) then return false end
        for _, card in ipairs(c.objects) do
            if refs.same(card.ref, c.intent.target) then return card.controller ~= c.actor end
        end
        return false
    end},
    handlers = {convert = function(c) return {kind = "damage"} end}
}
