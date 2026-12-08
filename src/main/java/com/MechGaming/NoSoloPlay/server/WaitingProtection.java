package com.MechGaming.NoSoloPlay.server;

import net.minecraft.command.CommandHelp;
import net.minecraft.command.ICommand;
import net.minecraft.command.server.CommandEmote;
import net.minecraft.command.server.CommandListPlayers;
import net.minecraft.command.server.CommandMessage;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.event.CommandEvent;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.living.EnderTeleportEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.PotionEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerPickupXpEvent;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

public final class WaitingProtection {
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void command(CommandEvent event) {
        if (!(event.getSender() instanceof EntityPlayerMP)) {
            return;
        }
        EntityPlayerMP player = (EntityPlayerMP) event.getSender();
        ICommand command = event.getCommand();
        if (ServerController.frozen(player) && !player.canUseCommand(2, NoSoloPlayCommand.NAME)
                && !(command instanceof CommandMessage || command instanceof CommandEmote
                    || command instanceof CommandHelp || command instanceof CommandListPlayers)) {
            event.setCanceled(true);
            player.sendMessage(new TextComponentTranslation("nosoloplay.wait.commands"));
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void attacked(LivingAttackEvent event) {
        if (ServerController.frozen(event.getEntityLiving()) || ServerController.frozen(event.getSource().getTrueSource())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void combat(LivingAttackEvent event) {
        Entity attacker = event.getSource().getTrueSource();
        if (event.getAmount() > 0 && attacker instanceof EntityLivingBase && attacker != event.getEntityLiving()) {
            ServerController.markCombat(attacker);
            ServerController.markCombat(event.getEntityLiving());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void heal(LivingHealEvent event) {
        cancel(event, event.getEntityLiving());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void potion(PotionEvent.PotionApplicableEvent event) {
        if (ServerController.frozen(event.getEntityLiving())) {
            event.setResult(Event.Result.DENY);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void interact(PlayerInteractEvent event) {
        cancel(event, event.getEntityPlayer());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void attack(AttackEntityEvent event) {
        if (ServerController.frozen(event.getEntityPlayer()) || ServerController.frozen(event.getTarget())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void breakBlock(BlockEvent.BreakEvent event) {
        cancel(event, event.getPlayer());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void placeBlock(BlockEvent.PlaceEvent event) {
        cancel(event, event.getPlayer());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void pickup(EntityItemPickupEvent event) {
        cancel(event, event.getEntityPlayer());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void pickupExperience(PlayerPickupXpEvent event) {
        cancel(event, event.getEntityPlayer());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void mount(EntityMountEvent event) {
        if (event.isMounting()) {
            cancel(event, event.getEntityMounting());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void travel(EntityTravelToDimensionEvent event) {
        cancel(event, event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void teleport(EnderTeleportEvent event) {
        cancel(event, event.getEntityLiving());
    }

    private static void cancel(Event event, Entity entity) {
        if (event.isCancelable() && ServerController.frozen(entity)) {
            event.setCanceled(true);
        }
    }
}
