local function expire(c)
    return api.perform("destroy", {target = c.source}, function(result) return api.finish() end)
end

return {
    api_version = 4,
    run = expire,
    conditions = {
        own_end = function(c)
            return c.event.values.participant == c.actor
        end
    },
    handlers = {expire = expire}
}
