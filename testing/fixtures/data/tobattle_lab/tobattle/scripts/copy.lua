return {
    api_version = 2,
    run = function(c)
        if not c.target then return api.finish() end
        return api.perform("copy_card", {target = c.target, zone = "hand"}, function(copy) return api.finish() end)
    end
}
