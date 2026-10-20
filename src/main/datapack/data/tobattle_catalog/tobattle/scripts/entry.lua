return {
    api_version = 1,
    run = function(c)
        local function apply(index)
            local entry = c.data["catalog:entry"][index]
            if not entry then return api.finish() end
            return api.perform("change_card", {target = c.source, property = entry.property,
                operation = entry.operation or "set", value = entry.value}, function(result) return apply(index + 1) end)
        end
        return apply(1)
    end
}
