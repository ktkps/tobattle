return {
continuous_zones = { "play_area" },
run = function(context)
    local effects = {}
    for _, object in ipairs(context.objects) do
        if object.zone == "play_area" and object.controller == context.actor
                and object.type == "creature" and object.health > 0 and not refs.same(object.ref, context.source) then
            effects[#effects + 1] = { key = "attack", target = object.ref, property = "attack", operation = "add", value = 1 }
            effects[#effects + 1] = { key = "health", target = object.ref, property = "maximum_health", operation = "add", value = 1 }
        end
    end
    return effects
end
}
