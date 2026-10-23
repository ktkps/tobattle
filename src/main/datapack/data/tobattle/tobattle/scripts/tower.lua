return {
continuous_zones = { "play_area" },
run = function(context)
    local scope = context.data["tobattle:scope"]
    if scope ~= "allies" and scope ~= "enemies" and scope ~= "all" then
        error("Tower needs scope: allies, enemies or all")
    end
    local function attackTags(object)
        if object.type ~= "hero" then return object.tags end
        for _, weapon in ipairs(context.objects) do
            if weapon.type == "weapon" and weapon.zone == "play_area"
                    and weapon.controller == object.controller and weapon.durability > 0 then
                return weapon.tags
            end
        end
        return {}
    end
    local effects = {}
    for _, object in ipairs(context.objects) do
        local allied = object.controller == context.actor
        local selected = scope == "all" or scope == "allies" and allied or scope == "enemies" and not allied
        if selected and object.zone == "play_area" and (object.type == "creature" or object.type == "hero")
                and object.health > 0 then
            for _, tag in ipairs(attackTags(object)) do
                if tag == "tobattle:ranged" then
                    effects[#effects + 1] = {
                        key = "ranged_protection", target = object.ref,
                        property = "receives_retaliation", operation = "deny", value = true
                    }
                    break
                end
            end
        end
    end
    return effects
end
}
