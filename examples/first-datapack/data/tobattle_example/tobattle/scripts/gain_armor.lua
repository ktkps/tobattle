return {api_version = 4, run = function(c)
  return api.perform('change_card', {
    target = c.hero,
    property = 'armor',
    operation = 'add',
    value = c.data['tobattle_example:armor']
  }, function() return api.finish() end)
end}
