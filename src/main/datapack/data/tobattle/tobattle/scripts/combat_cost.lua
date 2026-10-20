return function(context)
    return api.perform("pay_resource", { resource = "token", token = "tobattle:resolve", amount = 1 }, function(payment)
        if payment.status == "applied" then return api.finish({ allowed = true }) end
        -- This policy belongs to this datapack, not to a Java token-name branch.
        return api.finish({ allowed = true, amount = math.max(1, math.floor(context.data["engine:attack"].amount / 2)) })
    end)
end
