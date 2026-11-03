return function(context)
    local candidates = {}
    for _, object in ipairs(context.objects) do
        if object.zone == "play_area" and object.controller ~= context.actor
                and (object.type == "creature" or object.type == "hero") and object.health > 0 then
            candidates[#candidates + 1] = object.ref
        end
    end
    return candidates
end
