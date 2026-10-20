return function(context)
    if not context.target then return api.finish() end
    return api.perform("attack", { attacker = context.target, mode = "forced" }, function(result)
        return api.finish()
    end)
end
