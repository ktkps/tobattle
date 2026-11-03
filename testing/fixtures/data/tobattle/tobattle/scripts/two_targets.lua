return function(context)
    local options = {}
    for _, object in ipairs(context.objects) do
        if object.zone == "play_area" and object.controller ~= context.actor
                and (object.type == "creature" or object.type == "hero") and object.health > 0 then
            options[#options + 1] = object.ref
        end
    end
    return { options = options, minimum = 0, maximum = 2, ordered = true,
             prompt = "Выберите до двух целей", cancelable = true }
end
