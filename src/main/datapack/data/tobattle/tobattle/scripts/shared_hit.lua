return {
    parameters = { ["tobattle:amount"] = { type = "integer", default = 1 } },
    run = function(context)
        local hits = {}
        for _, target in ipairs(context.targets) do hits[#hits + 1] = { target = target, amount = context.data["tobattle:amount"] } end
        return api.perform("damage", { targets = hits }, function(result)
            return api.finish({ hits = result.results })
        end)
    end
}
