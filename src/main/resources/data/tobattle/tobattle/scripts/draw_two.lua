return function(context)
    return api.perform("draw", { count = 2 }, function(result)
        return api.finish(result)
    end)
end
