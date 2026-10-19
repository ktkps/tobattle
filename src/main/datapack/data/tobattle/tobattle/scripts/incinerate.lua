return function(context)
    return api.perform("burn", { target = context.target }, function(result)
        return api.finish(result)
    end)
end
