local function source(context)
    for _, object in ipairs(context.view.objects) do
        if refs.same(object.ref, context.source) then return object end
    end
end

local function active(context)
    local object = source(context)
    return object ~= nil and object.zone == "board" and object.alive and object.enabled
end

local function contributions(context)
    local owner = source(context).controller
    local result = {}
    for _, target in ipairs(context.view.objects) do
        if not refs.same(target.ref, context.source)
            and target.category == "creature"
            and target.zone == "board"
            and target.alive
            and refs.same(target.controller, owner) then
            result[#result + 1] = {
                slot = "other_allies",
                target = target.ref,
                modifiers = {
                    { property = "attack", operation = "add", value = 3 },
                    { property = "max_health", operation = "add", value = 3 }
                }
            }
        end
    end
    return result
end

return {
    activate = function()
        return api.provide({
            slot = "allied_stats",
            active = "active",
            evaluate = "contributions"
        }, function(registration)
            return api.finish(registration)
        end)
    end,
    active = active,
    contributions = contributions
}
