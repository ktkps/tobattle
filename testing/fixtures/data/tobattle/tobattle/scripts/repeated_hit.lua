return function(context)
    local payload = { program = "tobattle:shared_hit", parameters = { ["tobattle:amount"] = 2 }, targets = context.targets }
    return api.perform("call_program", payload, function(first)
        return api.perform("call_program", payload, function(second) return api.finish() end)
    end)
end
