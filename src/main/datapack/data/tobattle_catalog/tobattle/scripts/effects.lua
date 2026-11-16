-- Shared CONTENT library. Every branch below belongs to this datapack and can be replaced.
local function sequence(items, action, done, index)
    index = index or 1
    if not items[index] then return done() end
    return action(items[index], function() return sequence(items, action, done, index + 1) end)
end
local function finish() return api.finish() end
local function modify(target, entries, done)
    return sequence(entries, function(entry, next)
        return api.perform("change_card", {target = target, property = entry.property,
            operation = entry.operation or "add", value = entry.value}, next)
    end, done)
end
local function characters(c, side, kind, next)
    return api.perform("query_cards", {access = "rules"}, function(query)
        local cards = {}
        for _, card in ipairs(query.cards) do
            if (card.type == "creature" or card.type == "hero") and card.health > 0 and (not kind or card.type == kind)
                    and (side == "any" or (side == "ally" and card.controller == c.actor)
                        or (side == "enemy" and card.controller ~= c.actor)) then cards[#cards + 1] = card end
        end
        return next(cards)
    end)
end
local function sleep(targets)
    return sequence(targets, function(target, next)
        return api.perform("sleep", {target = target}, next)
    end, finish)
end
return {
    api_version=4,
    requires = {definitions = {"tobattle_catalog:useless"}},
    run = function(c)
        local kind = c.data["catalog:effect"]
        local amount = c.data["catalog:amount"] or 0
        if kind == "resource" then
            return api.perform("change_resource", {resource = c.data["catalog:resource"], token = c.data["catalog:token"],
                operation = "add", value = amount}, finish)
        elseif kind == "draw" then
            return api.perform("draw", {count = amount}, function(draw)
                return sequence(draw.received, function(card, next)
                    if not c.data["catalog:discount"] then return next() end
                    return api.perform("change_card", {target = card, property = "cost", operation = "add",
                        value = -c.data["catalog:discount"]}, next)
                end, finish)
            end)
        elseif kind == "damage" or kind == "heal" or kind == "siphon" then
            local target = c.target
            if c.data["catalog:hero"] == "own" then target = c.hero end
            if c.data["catalog:hero"] == "enemy" then
                for _, card in ipairs(c.objects) do
                    if card.type == "hero" and card.zone == "play_area" and card.controller ~= c.actor then target = card.ref end
                end
            end
            if not target then return finish() end
            if kind == "heal" then return api.perform("heal", {target = target, amount = amount}, finish) end
            return api.perform("damage", {targets = {{target = target, amount = amount}},
                    data = {["catalog:school"] = c.data["catalog:category"] or "magical",
                        ["tobattle:visual"] = c.data["tobattle:damage_visual"] or {kind = "projectile", color = 10279679}}}, function(hit)
                if kind ~= "siphon" then return finish() end
                return api.perform("heal", {target = c.hero, amount = c.data["catalog:healing"] or amount}, finish)
            end)
        elseif kind == "buff" then
            if not c.target then return finish() end
            return modify(c.target, c.data["catalog:modifiers"], finish)
        elseif kind == "sleep" then return sleep(c.targets)
        elseif kind == "steal" then
            if not c.target then return finish() end
            return api.perform("change_controller", {target = c.target, participant = c.actor_ref}, finish)
        elseif kind == "return" then
            if not c.target then return finish() end
            return api.perform("return_card", {target = c.target, preserve_effects = true}, function(returned)
                if returned.status ~= "applied" then return finish() end
                return api.perform("change_card", {target = c.target, property = "cost", operation = "add", value = -1}, finish)
            end)
        elseif kind == "summon" then
            local function summon(index)
                if index > amount then return finish() end
                return api.perform("create_card", {definition = c.data["catalog:definition"], zone = "play_area"},
                    function(result) return summon(index + 1) end)
            end
            return summon(1)
        elseif kind == "all_damage" or kind == "all_heal" or kind == "sleep_all" or kind == "drain_group" then
            return characters(c, c.data["catalog:side"] or "enemy", c.data["catalog:target_type"], function(cards)
                if kind == "sleep_all" then
                    local targets = {}
                    for _, card in ipairs(cards) do targets[#targets + 1] = card.ref end
                    return sleep(targets)
                end
                local actions = {}
                for _, card in ipairs(cards) do actions[#actions + 1] = {target = card.ref,
                    kind = kind == "all_heal" and "heal" or "damage", amount = amount,
                    data = {["catalog:school"] = "magical", ["tobattle:visual"] = kind ~= "all_heal" and
                        (c.data["tobattle:damage_visual"] or {kind = "wave", color = 10279679}) or nil}} end
                return api.perform("health_group", {actions = actions}, function(hit)
                    local function after()
                        if not c.data["catalog:discount_hand"] then return finish() end
                        return api.perform("query_cards", {participant = c.actor_ref, zones = {"hand"}}, function(hand)
                            return sequence(hand.cards, function(card, next)
                                if card.type ~= "spell" then return next() end
                                return api.perform("change_card", {target = card.ref, property = "cost", operation = "add", value = -1}, next)
                            end, finish)
                        end)
                    end
                    if kind ~= "drain_group" then return after() end
                    local total = 0
                    for _, result in ipairs(hit.results) do
                        if result.kind == "damage" then total = total + result.amount end
                    end
                    return api.perform("heal", {target = c.hero, amount = total}, after)
                end)
            end)
        elseif kind == "discount_draw" or kind == "empower_hand" then
            return api.perform("query_cards", {participant = c.actor_ref, zones = {kind == "discount_draw" and "draw" or "hand"}, access = "own"}, function(query)
                local candidates = {}
                for _, card in ipairs(query.cards) do
                    local target_type = c.data["catalog:target_card_type"]
                    if target_type and card.type == target_type then candidates[#candidates + 1] = card end
                    if not target_type and card.type == "spell" then candidates[#candidates + 1] = card end
                end
                if kind == "empower_hand" and c.data["catalog:target_card_type"] then
                    return api.perform("random", {choices = (function()
                        local refs = {}
                        for _, card in ipairs(candidates) do refs[#refs + 1] = card.ref end
                        return refs
                    end)()}, function(random)
                        if not random.selected[1] then return finish() end
                        local property = c.data["catalog:target_card_type"] == "item" and "attack" or "catalog:damage_bonus"
                        return api.perform("change_card", {target = random.selected[1], property = property,
                            operation = "add", value = amount}, function(changed)
                            if property == "attack" then
                                return api.perform("change_card", {target = random.selected[1], property = "durability",
                                    operation = "add", value = amount}, finish)
                            end
                            if property ~= "catalog:damage_bonus" or changed.status ~= "applied" then return finish() end
                            return api.perform("subscribe", {target = random.selected[1], key = "card_damage", event = "action_outgoing", handler = "card_damage",
                                while_modifier = changed.modifier, retain_on_return = true,
                                zones = {"hand", "draw", "play_area", "discard", "ash", "void"},
                                parameters = {["catalog:bonus"] = amount}}, finish)
                        end)
                    end)
                end
                return sequence(candidates, function(card, next)
                    return api.perform("change_card", {target = card.ref, property = kind == "discount_draw" and "cost" or "catalog:damage_bonus",
                        operation = "add", value = kind == "discount_draw" and -amount or amount}, function(changed)
                        if kind == "discount_draw" or changed.status ~= "applied" then return next() end
                        return api.perform("subscribe", {target = card.ref, key = "card_damage", event = "action_outgoing", handler = "card_damage",
                            while_modifier = changed.modifier, retain_on_return = true,
                            zones = {"hand", "draw", "play_area", "discard", "ash", "void"},
                            parameters = {["catalog:bonus"] = amount}}, next)
                    end)
                end, finish)
            end)
        elseif kind == "break_weapon" then
            return api.perform("query_cards", {participant = c.opponent_ref, zones = {"play_area"}, access = "rules"}, function(query)
                local pool, equipped = {}, nil
                for _, card in ipairs(query.cards) do
                    if card.type == "hero" then equipped = card.equipped_item end
                    if card.type == "item" then pool[#pool + 1] = card.ref end
                end
                local function destroy(target)
                    if not target then return finish() end
                    return api.perform("destroy_group", {targets = {target}, departure = "default"}, finish)
                end
                if equipped then return destroy(equipped) end
                if #pool == 0 then return finish() end
                return api.perform("random", {choices = pool}, function(result) return destroy(result.selected[1]) end)
            end)
        elseif kind == "attack_draw" then
            return api.perform("attack", {attacker = c.hero}, function(attack)
                return api.perform("draw", {count = 1}, finish)
            end)
        elseif kind == "chronomancy" then
            return api.perform("exchange_piles", {first = "draw", second = "discard"}, function(exchanged)
                return api.perform("change_resource", {resource = "energy_cap", operation = "set", value = math.max(10, c.resources.energy_cap)}, function(cap)
                    return api.perform("change_resource", {resource = "maximum_energy", operation = "set", value = 10}, function(maximum)
                        return api.perform("change_resource", {resource = "energy", operation = "set", value = 10}, finish)
                    end)
                end)
            end)
        elseif kind == "even_draw" then
            return api.perform("query_cards", {participant = c.actor_ref, zones = {"draw"}, access = "own"}, function(query)
                for _, card in ipairs(query.cards) do if card.cost % 2 ~= 0 then return finish() end end
                return api.perform("draw", {count = 3}, finish)
            end)
        end
        error("Unknown catalog effect: " .. (kind or "missing"))
    end,
    handlers = {card_damage = function(c)
        if c.intent.kind ~= "damage" or not c.intent.source or not refs.same(c.intent.source, c.source) then return {applies = false} end
        return {amount = c.intent.amount + c.data["catalog:bonus"]}
    end}
}
