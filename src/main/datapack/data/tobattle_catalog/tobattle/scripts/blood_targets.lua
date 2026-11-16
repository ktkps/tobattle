return {api_version=4,run=function(c)
 local options={}
 for _,card in ipairs(c.objects) do
  if card.zone=='play_area' and card.health and card.health>0 then
   local creature=card.type=='creature'
   local character=creature or card.type=='hero' or card.type=='structure'
   if (c.data['catalog:selector']=='creature' and creature and not refs.same(card.ref,c.source)
       and (not c.data['catalog:maximum_target_health'] or card.health<=c.data['catalog:maximum_target_health']))
       or (c.data['catalog:selector']=='wounded' and character and card.health<card.maximum_health) then
    options[#options+1]=card.ref
   end
  end
 end
 return options
end}
