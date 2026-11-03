return function(context)
    local function nextSacrifice(left)
        if left == 0 then return api.finish() end
        return api.perform("invoke_sacrifice", {}, function(result) return nextSacrifice(left - 1) end)
    end
    return nextSacrifice(4)
end
