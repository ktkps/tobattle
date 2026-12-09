package com.ktkps.tobattle.server;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.network.PacketDistributor;
import com.ktkps.tobattle.network.SurrenderStrikeNetwork;

/** A single physical counterattack, invoked only within WorldBattles' terminal damage bypass. */
public final class SurrenderStrike {
    public static float damage(LivingEntity actor){double value=actor.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)?actor.getAttributeValue(Attributes.ATTACK_DAMAGE):1;return Double.isFinite(value)?Math.max(1,(float)Math.min(value,Float.MAX_VALUE)):1;}
    private static int projectile(LivingEntity actor){
        if(actor instanceof net.minecraft.world.entity.animal.SnowGolem)return 2;
        if(actor instanceof Ghast||actor instanceof Blaze)return 3;
        if(actor instanceof Shulker)return 4;
        if(actor instanceof Witch)return 5;
        return actor instanceof RangedAttackMob||actor.getMainHandItem().getItem() instanceof ProjectileWeaponItem?1:0;
    }
    public static void apply(ServerPlayer victim,LivingEntity actor,float storedDamage){
        victim.invulnerableTime=0;
        boolean present=actor!=null&&actor.level() instanceof net.minecraft.server.level.ServerLevel level&&level.getEntity(actor.getUUID())==actor;
        if(present){
            actor.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,victim.getEyePosition());actor.swing(InteractionHand.MAIN_HAND,true);
            if(actor instanceof net.minecraft.world.entity.animal.IronGolem)actor.level().broadcastEntityEvent(actor,(byte)4);
            int kind=projectile(actor);if(kind!=0)PacketDistributor.sendToPlayersTrackingEntityAndSelf(victim,new SurrenderStrikeNetwork.Visual(actor.getEyePosition(),victim.position().add(0,victim.getBbHeight()*.6,0),kind));
            if(actor instanceof Mob mob&&mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)&&mob.getAttributeValue(Attributes.ATTACK_DAMAGE)>0){mob.doHurtTarget(victim);return;}
        }
        var source=actor instanceof net.minecraft.world.entity.player.Player player?victim.damageSources().playerAttack(player):actor!=null?victim.damageSources().mobAttack(actor):victim.damageSources().generic();
        float amount=Math.max(1,storedDamage);
        if(actor!=null)amount=net.minecraft.world.item.enchantment.EnchantmentHelper.modifyDamage(victim.serverLevel(),actor.getMainHandItem(),victim,source,amount);
        if(victim.hurt(source,amount)&&actor!=null)net.minecraft.world.item.enchantment.EnchantmentHelper.doPostAttackEffects(victim.serverLevel(),victim,source);
    }
    private SurrenderStrike(){}
}
