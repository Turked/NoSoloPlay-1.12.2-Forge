package com.MechGaming.NoSoloPlay.server;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.EntitySelector;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.PlayerNotFoundException;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;

public final class NoSoloPlayCommand extends CommandBase {
    static final String NAME = "noSoloPlay";
    private static final String USAGE = "nosoloplay.command.usage";
    private final ServerController controller;

    public NoSoloPlayCommand(ServerController controller) {
        this.controller = controller;
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public List<String> getAliases() {
        return Collections.singletonList(NAME.toLowerCase(Locale.ROOT));
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return USAGE;
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length == 1) {
            boolean enabled = parseToggle(args[0]);
            controller.setEnforcement(enabled);
            sender.sendMessage(new TextComponentTranslation(enabled
                ? "nosoloplay.command.enforcement.enabled" : "nosoloplay.command.enforcement.disabled"));
            return;
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("limitedPlay")) {
            if (args.length == 2) {
                boolean enabled = parseToggle(args[1]);
                controller.setLimitedPlay(enabled);
                sender.sendMessage(new TextComponentTranslation(enabled
                    ? "nosoloplay.command.limited.enabled" : "nosoloplay.command.limited.disabled"));
                return;
            }
            if (args.length == 4 && args[1].equalsIgnoreCase("setTimer")) {
                int unitSeconds = unitSeconds(args[3]);
                int seconds = parseInt(args[2], 1, 86400 / unitSeconds) * unitSeconds;
                controller.setSoloSeconds(seconds);
                sender.sendMessage(new TextComponentTranslation("nosoloplay.command.timer", seconds));
                return;
            }
            if (args.length == 3 && args[1].equalsIgnoreCase("refill")) {
                refill(server, sender, args[2]);
                return;
            }
        }
        throw new WrongUsageException(USAGE);
    }

    private void refill(MinecraftServer server, ICommandSender sender, String target) throws CommandException {
        List<EntityPlayerMP> players = EntitySelector.isSelector(target)
            ? EntitySelector.matchEntities(sender, target, Entity.class).stream()
                .filter(EntityPlayerMP.class::isInstance).map(EntityPlayerMP.class::cast).collect(Collectors.toList())
            : Collections.singletonList(getPlayer(server, sender, target));
        if (players.isEmpty()) {
            throw new PlayerNotFoundException("nosoloplay.command.refill.noPlayers");
        }
        List<String> refilled = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        for (EntityPlayerMP player : players) {
            (controller.refill(player) ? refilled : failed).add(player.getName());
        }
        if (!refilled.isEmpty()) {
            sender.sendMessage(new TextComponentTranslation("nosoloplay.command.refill.success", String.join(", ", refilled)));
        }
        if (!failed.isEmpty()) {
            throw new CommandException("nosoloplay.command.refill.failed", String.join(", ", failed));
        }
    }

    private static boolean parseToggle(String value) throws WrongUsageException {
        if (value.equalsIgnoreCase("enable")) {
            return true;
        }
        if (value.equalsIgnoreCase("disable")) {
            return false;
        }
        throw new WrongUsageException(USAGE);
    }

    private static int unitSeconds(String value) throws CommandException {
        switch (value.toLowerCase(Locale.ROOT)) {
            case "seconds":
            case "second":
                return 1;
            case "minutes":
            case "minute":
                return 60;
            case "hours":
            case "hour":
                return 3600;
            default:
                throw new CommandException("nosoloplay.command.unit");
        }
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args,
                                          @Nullable BlockPos targetPos) {
        if (args.length == 1) {
            return getListOfStringsMatchingLastWord(args, "enable", "disable", "limitedPlay");
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("limitedPlay")) {
            if (args.length == 2) {
                return getListOfStringsMatchingLastWord(args, "enable", "disable", "setTimer", "refill");
            }
            if (args.length == 4 && args[1].equalsIgnoreCase("setTimer")) {
                return getListOfStringsMatchingLastWord(args, Arrays.asList("seconds", "minutes", "hours"));
            }
            if (args.length == 3 && args[1].equalsIgnoreCase("refill")) {
                List<String> targets = new ArrayList<>(Arrays.asList(server.getOnlinePlayerNames()));
                Collections.addAll(targets, "@a", "@s", "@p", "@r", "@e");
                return getListOfStringsMatchingLastWord(args, targets);
            }
        }
        return Collections.emptyList();
    }
}
