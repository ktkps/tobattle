-- SPEED is authored here; the kernel only owns permission to attack on entry.
return function(context)
    return api.perform("change_card", {
        target = context.source,
        property = "entry_attack_allowed",
        operation = "set",
        value = 1
    }, function(result)
        return api.finish(result)
    end)
end
