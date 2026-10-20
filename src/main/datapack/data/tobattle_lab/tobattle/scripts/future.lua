return {
    api_version = 1,
    state = {serial = {type = "integer", default = 0}},
    run = function(c)
        return api.perform("read_state", {}, function(state)
            local serial = state.values.serial + 1
            return api.perform("write_state", {revision = state.revision, set = {serial = serial}}, function(written)
                return api.perform("subscribe", {key = "future/" .. serial, event = "turn_step", handler = "choose", condition = "next_start",
                    card_bound = false, once = true}, function(registered) return api.finish() end)
            end)
        end)
    end,
    conditions = {next_start = function(c)
        return c.event.values.participant == c.actor and c.event.values.step == "draw" and c.event.values.edge == "after"
    end},
    handlers = {choose = function(c)
        return api.perform("query_cards", {participant = c.actor_ref, zones = {"hand"}}, function(hand)
            local options = {}
            for _, card in ipairs(hand.cards) do options[#options + 1] = card.ref end
            return api.perform("choose", {options = options, minimum = 1, maximum = 1, prompt = "Отложенная скидка: выберите карту"}, function(choice)
                if not choice.selected[1] then return api.finish() end
                return api.perform("change_card", {target = choice.selected[1], property = "cost", operation = "add", value = -2}, function(discount) return api.finish() end)
            end)
        end)
    end}
}
