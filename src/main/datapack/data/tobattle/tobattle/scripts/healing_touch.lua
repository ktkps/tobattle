return function(context)
    return api.perform("heal", { target = context.target, amount = 3 }, function(result)
        return api.finish(result)
    end)
end
