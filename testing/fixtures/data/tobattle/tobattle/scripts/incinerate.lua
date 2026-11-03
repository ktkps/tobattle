return function(context)
    if not context.target then return api.finish() end
    return api.perform("burn", { target = context.target }, function(result)
        return api.finish(result)
    end)
end
